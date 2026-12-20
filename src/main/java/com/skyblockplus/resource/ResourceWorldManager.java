package com.skyblockplus.resource;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.island.Island;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.storage.DatabaseManager;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.ThreadLocalRandom;

public class ResourceWorldManager implements Listener {
    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final LangManager lang;
    private final DatabaseManager db;
    private BukkitTask weeklyTask;

    public ResourceWorldManager(SkyBlockPlusPlugin plugin, ConfigManager config, LangManager lang, DatabaseManager db) {
        this.plugin = plugin;
        this.config = config;
        this.lang = lang;
        this.db = db;
    }

    public void initAndSchedule() {
        stop();
        if (!config.isResourceWorldEnabled()) return;
        ensureResourceWorld();
        if (getLastResetTime() == 0L) {
            saveLastResetTime(System.currentTimeMillis());
        }
        // Check every 30 minutes if weekly reset interval elapsed
        weeklyTask = Bukkit.getScheduler().runTaskTimer(plugin, this::checkWeeklyReset, 20L * 60, 20L * 60 * 30);
    }

    public void stop() {
        if (weeklyTask != null) {
            weeklyTask.cancel();
            weeklyTask = null;
        }
    }

    public World ensureResourceWorld() {
        String name = config.getResourceWorldName();
        World w = Bukkit.getWorld(name);
        if (w == null) {
            WorldCreator wc = new WorldCreator(name);
            wc.environment(World.Environment.NORMAL);
            wc.seed(ThreadLocalRandom.current().nextLong());
            wc.generateStructures(true);
            w = wc.createWorld();
        }
        if (w != null) {
            WorldBorder wb = w.getWorldBorder();
            wb.setCenter(0.0, 0.0);
            wb.setSize(config.getResourceWorldBorderSize());
        }
        return w;
    }

    public boolean isResourceWorld(World world) {
        return world != null && world.getName().equalsIgnoreCase(config.getResourceWorldName());
    }

    public void teleportToResourceWorld(Player player) {
        if (!config.isResourceWorldEnabled()) return;
        Island island = plugin.getIslandManager().getIsland(player);
        int req = config.getResourceWorldRequiredLevel();
        int current = island != null ? island.getLevel() : 0;
        if (island == null || (current < req && !player.hasPermission("skyblockplus.admin"))) {
            lang.sendMessage(player, "messages.resource-locked-level", req, current);
            return;
        }
        World rw = ensureResourceWorld();
        if (rw == null) return;
        Location safe = findSafeLocation(rw);
        if (plugin.getUtilityManager() != null) {
            plugin.getUtilityManager().recordBackLocation(player);
        }
        player.setWorldBorder(null);
        if (!config.isFlyInResourceWorld() && !player.hasPermission("skyblockplus.admin")
                && player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
            player.setFlying(false);
            player.setAllowFlight(false);
        }
        player.teleport(safe);
        lang.sendMessage(player, "messages.resource-teleported");
    }

    private Location findSafeLocation(World rw) {
        for (int attempt = 0; attempt < 24; attempt++) {
            int rx = ThreadLocalRandom.current().nextInt(-400, 401);
            int rz = ThreadLocalRandom.current().nextInt(-400, 401);
            int y = rw.getHighestBlockYAt(rx, rz);
            Material ground = rw.getBlockAt(rx, y, rz).getType();
            if (ground.isSolid() && ground != Material.CACTUS && ground != Material.MAGMA_BLOCK
                    && ground != Material.CAMPFIRE && ground != Material.POWDER_SNOW) {
                return new Location(rw, rx + 0.5, y + 1.1, rz + 0.5);
            }
        }
        int sy = rw.getHighestBlockYAt(0, 0) + 1;
        return new Location(rw, 0.5, sy, 0.5);
    }

    public String getRemainingResetFormatted(String language) {
        long last = getLastResetTime();
        if (last <= 0L) last = System.currentTimeMillis();
        long intervalMs = config.getResourceWorldResetDays() * 86400_000L;
        long remMs = Math.max(0L, last + intervalMs - System.currentTimeMillis());
        long totalHours = remMs / 3600_000L;
        long days = totalHours / 24;
        long hours = totalHours % 24;
        return LangManager.ZH_CN.equals(language) ? (days + "天 " + hours + "小时") : (days + "d " + hours + "h");
    }

    private void checkWeeklyReset() {
        long last = getLastResetTime();
        long intervalMs = config.getResourceWorldResetDays() * 86400_000L;
        if (System.currentTimeMillis() - last >= intervalMs) {
            resetResourceWorld(null);
        }
    }

    public void resetResourceWorld(CommandSender actor) {
        String name = config.getResourceWorldName();
        World rw = Bukkit.getWorld(name);
        if (rw != null) {
            for (Player p : rw.getPlayers()) {
                plugin.getLobbyManager().teleportLobby(p);
            }
            File folder = rw.getWorldFolder();
            boolean unloaded = Bukkit.unloadWorld(rw, false);
            if (!unloaded) {
                plugin.getLogger().warning("Failed to unload resource world '" + name + "'; aborting reset to avoid corruption.");
                return;
            }
            deleteDirectory(folder);
        }
        ensureResourceWorld();
        saveLastResetTime(System.currentTimeMillis());
        if (actor != null) {
            lang.sendMessage(actor, "messages.resource-reset-done");
        }
    }

    private void deleteDirectory(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isDirectory()) deleteDirectory(f);
                else f.delete();
            }
        }
        dir.delete();
    }

    private long getLastResetTime() {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT meta_value FROM server_meta WHERE meta_key='resource_last_reset'")) {
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return Long.parseLong(rs.getString("meta_value"));
            }
        } catch (Exception ignored) {
        }
        return 0L;
    }

    private void saveLastResetTime(long ts) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO server_meta (meta_key, meta_value) VALUES ('resource_last_reset', ?)")) {
            ps.setString(1, Long.toString(ts));
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        if (isResourceWorld(event.getFrom().getWorld())) {
            event.setCancelled(true);
            lang.sendMessage(event.getPlayer(), "messages.resource-no-portals");
        }
    }
}
