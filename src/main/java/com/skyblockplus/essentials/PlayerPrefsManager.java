package com.skyblockplus.essentials;

import com.skyblockplus.storage.DatabaseManager;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PlayerPrefsManager implements Listener {
    public static class Prefs {
        public boolean showScoreboard = true;
        public boolean playSounds = true;
        public boolean showBroadcasts = true;
        public boolean autoPickup = false;
    }

    private final DatabaseManager db;
    private final Map<UUID, Prefs> cache = new ConcurrentHashMap<>();

    public PlayerPrefsManager(DatabaseManager db) {
        this.db = db;
    }

    public Prefs get(UUID uuid) {
        return cache.computeIfAbsent(uuid, this::load);
    }

    private Prefs load(UUID uuid) {
        Prefs p = new Prefs();
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT show_scoreboard, play_sounds, show_broadcasts, auto_pickup FROM player_prefs WHERE player_uuid=?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    p.showScoreboard = rs.getInt(1) != 0;
                    p.playSounds = rs.getInt(2) != 0;
                    p.showBroadcasts = rs.getInt(3) != 0;
                    p.autoPickup = rs.getInt(4) != 0;
                }
            }
        } catch (SQLException ignored) {
        }
        return p;
    }

    public void save(UUID uuid, Prefs p) {
        cache.put(uuid, p);
        try (PreparedStatement ps = db.getConnection().prepareStatement("""
                INSERT OR REPLACE INTO player_prefs (player_uuid, show_scoreboard, play_sounds, show_broadcasts, auto_pickup)
                VALUES (?, ?, ?, ?, ?)
                """)) {
            ps.setString(1, uuid.toString());
            ps.setInt(2, p.showScoreboard ? 1 : 0);
            ps.setInt(3, p.playSounds ? 1 : 0);
            ps.setInt(4, p.showBroadcasts ? 1 : 0);
            ps.setInt(5, p.autoPickup ? 1 : 0);
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockDrop(BlockDropItemEvent event) {
        Player p = event.getPlayer();
        if (!get(p.getUniqueId()).autoPickup) return;
        event.getItems().removeIf(itemEntity -> {
            ItemStack stack = itemEntity.getItemStack();
            Map<Integer, ItemStack> left = p.getInventory().addItem(stack);
            if (left.isEmpty()) return true;
            itemEntity.setItemStack(left.values().iterator().next());
            return false;
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cache.remove(event.getPlayer().getUniqueId());
    }
}
