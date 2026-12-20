package com.skyblockplus.essentials;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.progression.IslandChestManager;
import com.skyblockplus.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.sql.*;
import java.util.*;

public class AuctionManager {
    public record AuctionListing(
            int id,
            UUID sellerUuid,
            String sellerName,
            ItemStack item,
            double currentBid,
            double buyNow,
            UUID highestBidderUuid,
            String highestBidderName,
            long expiresAt
    ) {
        public String formatTimeLeft() {
            long remSec = Math.max(0, (expiresAt - System.currentTimeMillis()) / 1000L);
            long h = remSec / 3600;
            long m = (remSec % 3600) / 60;
            return h + "h " + m + "m";
        }
    }

    public record PendingClaim(int id, UUID playerUuid, ItemStack item, String reason, long createdAt) {}

    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final LangManager lang;
    private final EconomyManager economy;
    private final DatabaseManager db;
    private BukkitTask expiryTask;

    public AuctionManager(SkyBlockPlusPlugin plugin, ConfigManager config, LangManager lang, EconomyManager economy, DatabaseManager db) {
        this.plugin = plugin;
        this.config = config;
        this.lang = lang;
        this.economy = economy;
        this.db = db;
    }

    public void startTask() {
        stopTask();
        expiryTask = Bukkit.getScheduler().runTaskTimer(plugin, this::settleExpiredListings, 20L * 30, 20L * 60);
    }

    public void stopTask() {
        if (expiryTask != null) {
            expiryTask.cancel();
            expiryTask = null;
        }
    }

    public synchronized void settleExpiredListings() {
        long now = System.currentTimeMillis();
        List<AuctionListing> expired = new ArrayList<>();
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT * FROM auctions WHERE expires_at <= ?")) {
            ps.setLong(1, now);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ItemStack[] items = IslandChestManager.deserializeItems(rs.getString("item_base64"));
                    ItemStack item = (items != null && items.length > 0) ? items[0] : null;
                    String hbStr = rs.getString("highest_bidder_uuid");
                    expired.add(new AuctionListing(
                            rs.getInt("id"),
                            UUID.fromString(rs.getString("seller_uuid")),
                            rs.getString("seller_name"),
                            item,
                            rs.getDouble("current_bid"),
                            rs.getDouble("buy_now"),
                            hbStr != null && !hbStr.isBlank() ? UUID.fromString(hbStr) : null,
                            rs.getString("highest_bidder_name"),
                            rs.getLong("expires_at")
                    ));
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to query expired auctions: " + e.getMessage());
            return;
        }
        for (AuctionListing l : expired) {
            if (!deleteListingAtomic(l.id())) continue;
            String base64 = l.item() != null ? IslandChestManager.serializeItems(new ItemStack[]{l.item()}) : null;
            if (l.highestBidderUuid() != null) {
                double net = Math.round(l.currentBid() * (1.0 - config.getAuctionTaxRate()) * 100.0) / 100.0;
                if (net > 0) economy.depositCoins(Bukkit.getOfflinePlayer(l.sellerUuid()), net);
                if (base64 != null) insertClaim(l.highestBidderUuid(), base64, "Auction Won");
            } else if (base64 != null) {
                insertClaim(l.sellerUuid(), base64, "Expired Return");
            }
        }
    }

    private void insertClaim(UUID playerUuid, String itemBase64, String reason) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT INTO auction_claims (player_uuid, item_base64, reason, created_at) VALUES (?, ?, ?, ?)")) {
            ps.setString(1, playerUuid.toString());
            ps.setString(2, itemBase64);
            ps.setString(3, reason);
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
    }

    public List<PendingClaim> getPendingClaims(UUID playerUuid) {
        List<PendingClaim> list = new ArrayList<>();
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT * FROM auction_claims WHERE player_uuid=? ORDER BY id ASC")) {
            ps.setString(1, playerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ItemStack[] items = IslandChestManager.deserializeItems(rs.getString("item_base64"));
                    if (items == null || items.length == 0 || items[0] == null) continue;
                    list.add(new PendingClaim(
                            rs.getInt("id"),
                            playerUuid,
                            items[0],
                            rs.getString("reason"),
                            rs.getLong("created_at")
                    ));
                }
            }
        } catch (SQLException ignored) {
        }
        return list;
    }

    public synchronized boolean claimItem(Player player, PendingClaim claim) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "DELETE FROM auction_claims WHERE id=? AND player_uuid=?")) {
            ps.setInt(1, claim.id());
            ps.setString(2, player.getUniqueId().toString());
            if (ps.executeUpdate() <= 0) return false;
        } catch (SQLException e) {
            return false;
        }
        Map<Integer, ItemStack> left = player.getInventory().addItem(claim.item());
        for (ItemStack rem : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), rem);
        }
        lang.sendMessage(player, "messages.auction-claimed");
        return true;
    }

    public List<AuctionListing> getActiveListings() {
        List<AuctionListing> list = new ArrayList<>();
        long now = System.currentTimeMillis();
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT * FROM auctions WHERE expires_at > ? ORDER BY id DESC")) {
            ps.setLong(1, now);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ItemStack[] items = IslandChestManager.deserializeItems(rs.getString("item_base64"));
                    if (items == null || items.length == 0 || items[0] == null) continue;
                    String hbStr = rs.getString("highest_bidder_uuid");
                    list.add(new AuctionListing(
                            rs.getInt("id"),
                            UUID.fromString(rs.getString("seller_uuid")),
                            rs.getString("seller_name"),
                            items[0],
                            rs.getDouble("current_bid"),
                            rs.getDouble("buy_now"),
                            hbStr != null ? UUID.fromString(hbStr) : null,
                            rs.getString("highest_bidder_name"),
                            rs.getLong("expires_at")
                    ));
                }
            }
        } catch (SQLException ignored) {
        }
        return list;
    }

    public synchronized boolean listHandItem(Player player, double startPrice, double buyNow) {
        if (!config.isAuctionEnabled() || !Double.isFinite(startPrice) || startPrice < 0.01
                || !Double.isFinite(buyNow) || buyNow < 0 || (buyNow > 0 && buyNow < startPrice)) {
            lang.sendMessage(player, "messages.invalid-number");
            return false;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir() || (plugin.getGuiListener() != null && plugin.getGuiListener().isMenuItem(hand))) {
            lang.sendMessage(player, "messages.auction-sell-usage");
            return false;
        }
        long count = getActiveListings().stream().filter(a -> a.sellerUuid().equals(player.getUniqueId())).count();
        if (count >= config.getAuctionMaxListings()) {
            return false;
        }
        String base64 = IslandChestManager.serializeItems(new ItemStack[]{hand.clone()});
        if (base64 == null) return false;

        long expires = System.currentTimeMillis() + config.getAuctionDurationHours() * 3600_000L;
        int inserted = 0;
        try (PreparedStatement ps = db.getConnection().prepareStatement("""
                INSERT INTO auctions (seller_uuid, seller_name, item_base64, current_bid, buy_now, expires_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """)) {
            ps.setString(1, player.getUniqueId().toString());
            ps.setString(2, player.getName());
            ps.setString(3, base64);
            ps.setDouble(4, Math.round(startPrice * 100.0) / 100.0);
            ps.setDouble(5, buyNow > 0 ? Math.round(buyNow * 100.0) / 100.0 : 0.0);
            ps.setLong(6, expires);
            inserted = ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to list auction item for " + player.getName() + ": " + e.getMessage());
            return false;
        }
        if (inserted <= 0) return false;
        player.getInventory().setItemInMainHand(null);
        lang.sendMessage(player, "messages.auction-listed", startPrice);
        return true;
    }

    public synchronized boolean placeBid(Player player, AuctionListing listing) {
        if (!config.isAuctionEnabled()) return false;
        if (listing.sellerUuid().equals(player.getUniqueId())) return false;
        AuctionListing fresh = getListingById(listing.id());
        if (fresh == null || fresh.expiresAt() <= System.currentTimeMillis()) return false;
        if (fresh.highestBidderUuid() != null && fresh.highestBidderUuid().equals(player.getUniqueId())) return false;
        double nextBid;
        if (fresh.highestBidderUuid() == null) {
            nextBid = Math.round(fresh.currentBid() * 100.0) / 100.0;
        } else {
            double inc = Math.max(config.getAuctionMinBidIncrementFlat(),
                    fresh.currentBid() * config.getAuctionMinBidIncrementPercent());
            nextBid = Math.round((fresh.currentBid() + inc) * 100.0) / 100.0;
        }
        if (fresh.buyNow() > 0 && nextBid >= fresh.buyNow()) {
            return buyNow(player, fresh);
        }
        if (!Double.isFinite(nextBid) || nextBid < 0.01 || (fresh.highestBidderUuid() != null && nextBid <= fresh.currentBid())) return false;
        if (!economy.withdrawCoins(player, nextBid)) {
            lang.sendMessage(player, "messages.not-enough-coins", nextBid);
            return false;
        }
        int updated = 0;
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "UPDATE auctions SET current_bid=?, highest_bidder_uuid=?, highest_bidder_name=? WHERE id=? AND current_bid=?")) {
            ps.setDouble(1, nextBid);
            ps.setString(2, player.getUniqueId().toString());
            ps.setString(3, player.getName());
            ps.setInt(4, fresh.id());
            ps.setDouble(5, fresh.currentBid());
            updated = ps.executeUpdate();
        } catch (SQLException ignored) {
        }
        if (updated <= 0) {
            economy.depositCoins(player, nextBid);
            return false;
        }
        if (fresh.highestBidderUuid() != null) {
            economy.depositCoins(Bukkit.getOfflinePlayer(fresh.highestBidderUuid()), fresh.currentBid());
        }
        lang.sendMessage(player, "messages.auction-bid", nextBid);
        return true;
    }

    public synchronized boolean buyNow(Player player, AuctionListing listing) {
        if (!config.isAuctionEnabled()) return false;
        if (listing.sellerUuid().equals(player.getUniqueId())) return false;
        AuctionListing fresh = getListingById(listing.id());
        if (fresh == null || fresh.expiresAt() <= System.currentTimeMillis()) return false;
        if (fresh.buyNow() <= 0) return false;
        double price = fresh.buyNow();
        if (!Double.isFinite(price) || price < 0.01) return false;
        if (!economy.withdrawCoins(player, price)) {
            lang.sendMessage(player, "messages.not-enough-coins", price);
            return false;
        }
        if (!deleteListingAtomic(fresh.id())) {
            economy.depositCoins(player, price);
            return false;
        }
        if (fresh.highestBidderUuid() != null) {
            economy.depositCoins(Bukkit.getOfflinePlayer(fresh.highestBidderUuid()), fresh.currentBid());
        }
        double net = Math.round(price * (1.0 - config.getAuctionTaxRate()) * 100.0) / 100.0;
        economy.depositCoins(Bukkit.getOfflinePlayer(fresh.sellerUuid()), net);

        Map<Integer, ItemStack> left = player.getInventory().addItem(fresh.item());
        for (ItemStack rem : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), rem);
        }
        lang.sendMessage(player, "messages.auction-bought", price);
        return true;
    }

    public synchronized boolean cancelListing(Player player, AuctionListing listing) {
        AuctionListing fresh = getListingById(listing.id());
        if (fresh == null) return false;
        if (!fresh.sellerUuid().equals(player.getUniqueId()) && !player.hasPermission("skyblockplus.admin")) {
            return false;
        }
        if (!deleteListingAtomic(fresh.id())) return false;
        if (fresh.highestBidderUuid() != null) {
            economy.depositCoins(Bukkit.getOfflinePlayer(fresh.highestBidderUuid()), fresh.currentBid());
        }
        Map<Integer, ItemStack> left = player.getInventory().addItem(fresh.item());
        for (ItemStack rem : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), rem);
        }
        lang.sendMessage(player, "messages.auction-cancelled");
        return true;
    }

    private AuctionListing getListingById(int id) {
        try (PreparedStatement ps = db.getConnection().prepareStatement("SELECT * FROM auctions WHERE id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    ItemStack[] items = IslandChestManager.deserializeItems(rs.getString("item_base64"));
                    if (items == null || items.length == 0 || items[0] == null) return null;
                    String hbStr = rs.getString("highest_bidder_uuid");
                    return new AuctionListing(
                            rs.getInt("id"),
                            UUID.fromString(rs.getString("seller_uuid")),
                            rs.getString("seller_name"),
                            items[0],
                            rs.getDouble("current_bid"),
                            rs.getDouble("buy_now"),
                            hbStr != null ? UUID.fromString(hbStr) : null,
                            rs.getString("highest_bidder_name"),
                            rs.getLong("expires_at")
                    );
                }
            }
        } catch (SQLException ignored) {
        }
        return null;
    }

    private boolean deleteListingAtomic(int id) {
        try (PreparedStatement ps = db.getConnection().prepareStatement("DELETE FROM auctions WHERE id=?")) {
            ps.setInt(1, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException ignored) {
            return false;
        }
    }

    private void deleteListing(int id) {
        deleteListingAtomic(id);
    }
}
