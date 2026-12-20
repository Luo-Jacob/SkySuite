package com.skyblockplus.essentials;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.storage.DatabaseManager;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class EconomyManager {
    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final LangManager lang;
    private final DatabaseManager db;
    private final Map<UUID, Double> coinCache = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> crystalCache = new ConcurrentHashMap<>();
    private Economy vaultEconomy;

    public EconomyManager(SkyBlockPlusPlugin plugin, ConfigManager config, LangManager lang, DatabaseManager db) {
        this.plugin = plugin;
        this.config = config;
        this.lang = lang;
        this.db = db;
        hookVault();
    }

    public void hookVault() {
        vaultEconomy = null;
        if (!config.isPreferVault() || Bukkit.getPluginManager().getPlugin("Vault") == null) {
            return;
        }
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        if (rsp != null) {
            vaultEconomy = rsp.getProvider();
            plugin.getLogger().info("Hooked into Vault Economy: " + vaultEconomy.getName());
        }
    }

    public void evictPlayer(UUID uuid) {
        if (uuid != null) {
            coinCache.remove(uuid);
            crystalCache.remove(uuid);
        }
    }

    public boolean isVaultActive() {
        return vaultEconomy != null;
    }

    public void ensurePlayerRow(Player player) {
        UUID uuid = player.getUniqueId();
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT OR IGNORE INTO players (uuid, name, coins, crystals) VALUES (?, ?, ?, ?)")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, player.getName());
            ps.setDouble(3, config.getStartingCoins());
            ps.setInt(4, config.getStartingCrystals());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT coins, crystals, language FROM players WHERE uuid=?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    coinCache.put(uuid, rs.getDouble("coins"));
                    crystalCache.put(uuid, rs.getInt("crystals"));
                    String savedLang = rs.getString("language");
                    if (savedLang != null && !savedLang.equals("auto")) {
                        lang.setPlayerLanguage(uuid, savedLang);
                    }
                }
            }
        } catch (SQLException ignored) {
        }
    }

    public void savePlayerLanguage(UUID uuid, String langCode) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "UPDATE players SET language=? WHERE uuid=?")) {
            ps.setString(1, langCode);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
    }

    public double getCoins(OfflinePlayer player) {
        if (vaultEconomy != null) {
            return vaultEconomy.getBalance(player);
        }
        return coinCache.computeIfAbsent(player.getUniqueId(), this::loadCoinsFromDb);
    }

    public static boolean isValidAmount(double amount) {
        return Double.isFinite(amount) && amount > 0.0;
    }

    public boolean withdrawCoins(OfflinePlayer player, double amount) {
        if (!Double.isFinite(amount) || amount < 0) return false;
        if (amount == 0) return true;
        if (vaultEconomy != null) {
            return vaultEconomy.withdrawPlayer(player, amount).transactionSuccess();
        }
        double bal = getCoins(player);
        if (!Double.isFinite(bal) || bal < amount) return false;
        double next = Math.round((bal - amount) * 100.0) / 100.0;
        if (!Double.isFinite(next) || next < 0) return false;
        coinCache.put(player.getUniqueId(), next);
        saveCoins(player.getUniqueId(), next);
        return true;
    }

    public void depositCoins(OfflinePlayer player, double amount) {
        if (!isValidAmount(amount)) return;
        if (vaultEconomy != null) {
            vaultEconomy.depositPlayer(player, amount);
            return;
        }
        double bal = getCoins(player);
        if (!Double.isFinite(bal) || bal < 0) bal = 0.0;
        double next = Math.round((bal + amount) * 100.0) / 100.0;
        if (!Double.isFinite(next)) return;
        coinCache.put(player.getUniqueId(), next);
        saveCoins(player.getUniqueId(), next);
    }

    public int getCrystals(UUID uuid) {
        return crystalCache.computeIfAbsent(uuid, this::loadCrystalsFromDb);
    }

    public boolean withdrawCrystals(UUID uuid, int amount) {
        if (amount <= 0) return true;
        int cur = getCrystals(uuid);
        if (cur < amount) return false;
        int next = cur - amount;
        crystalCache.put(uuid, next);
        saveCrystals(uuid, next);
        return true;
    }

    public void addCrystals(UUID uuid, int amount) {
        if (amount <= 0) return;
        int next = getCrystals(uuid) + amount;
        crystalCache.put(uuid, next);
        saveCrystals(uuid, next);
    }

    public void setCoins(OfflinePlayer player, double amount) {
        if (!Double.isFinite(amount)) return;
        double safe = Math.max(0.0, Math.round(amount * 100.0) / 100.0);
        if (vaultEconomy != null) {
            double cur = vaultEconomy.getBalance(player);
            if (cur > safe) vaultEconomy.withdrawPlayer(player, cur - safe);
            else if (safe > cur) vaultEconomy.depositPlayer(player, safe - cur);
            return;
        }
        coinCache.put(player.getUniqueId(), safe);
        saveCoins(player.getUniqueId(), safe);
    }

    public void setCrystals(UUID uuid, int amount) {
        int safe = Math.max(0, amount);
        crystalCache.put(uuid, safe);
        saveCrystals(uuid, safe);
    }

    public boolean payPlayer(Player sender, Player target, double rawAmount) {
        if (sender.getUniqueId().equals(target.getUniqueId())
                || !Double.isFinite(rawAmount)
                || rawAmount < config.getPayMinAmount()) {
            lang.sendMessage(sender, "messages.invalid-number");
            return false;
        }
        if (!withdrawCoins(sender, rawAmount)) {
            lang.sendMessage(sender, "messages.not-enough-coins", rawAmount);
            return false;
        }
        double tax = calculatePayTax(rawAmount, config.getPayTaxRate());
        double net = Math.round((rawAmount - tax) * 100.0) / 100.0;
        depositCoins(target, net);
        lang.sendMessage(sender, "messages.pay-success", target.getName(), net, tax);
        return true;
    }

    public static double calculatePayTax(double amount, double taxRate) {
        return Math.round(amount * Math.max(0.0, taxRate) * 100.0) / 100.0;
    }

    private double loadCoinsFromDb(UUID uuid) {
        try (PreparedStatement ps = db.getConnection().prepareStatement("SELECT coins FROM players WHERE uuid=?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getDouble("coins");
            }
        } catch (SQLException ignored) {
        }
        return config.getStartingCoins();
    }

    private int loadCrystalsFromDb(UUID uuid) {
        try (PreparedStatement ps = db.getConnection().prepareStatement("SELECT crystals FROM players WHERE uuid=?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt("crystals");
            }
        } catch (SQLException ignored) {
        }
        return config.getStartingCrystals();
    }

    private void saveCoins(UUID uuid, double coins) {
        try (PreparedStatement ps = db.getConnection().prepareStatement("UPDATE players SET coins=? WHERE uuid=?")) {
            ps.setDouble(1, coins);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
    }

    private void saveCrystals(UUID uuid, int crystals) {
        try (PreparedStatement ps = db.getConnection().prepareStatement("UPDATE players SET crystals=? WHERE uuid=?")) {
            ps.setInt(1, crystals);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
    }
}
