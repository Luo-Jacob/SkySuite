package com.skyblockplus.util;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.lang.LangManager;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

public class PerformanceManager implements Listener {
    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final LangManager lang;
    private BukkitTask clearTask;
    private BukkitTask warnTask;

    public PerformanceManager(SkyBlockPlusPlugin plugin, ConfigManager config, LangManager lang) {
        this.plugin = plugin;
        this.config = config;
        this.lang = lang;
    }

    public void startTask() {
        stopTask();
        if (!config.isClearDropsEnabled()) return;
        long intervalTicks = config.getClearDropsIntervalMinutes() * 60L * 20L;
        long warnOffset = Math.max(20L, intervalTicks - 30L * 20L);
        if (intervalTicks > 30L * 20L) {
            warnTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    lang.sendMessage(p, "messages.clearlag-warning");
                }
            }, warnOffset, intervalTicks);
        }
        clearTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (plugin.getAuthManager() != null) plugin.getAuthManager().cleanupExpired();
            if (plugin.getPvpArenaManager() != null) plugin.getPvpArenaManager().cleanupExpired();
            if (plugin.getIslandManager() != null) plugin.getIslandManager().flushDirtyOneBlockCounts();
            int removed = clearGroundDropsNow();
            if (removed > 0) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    lang.sendMessage(p, "messages.clearlag-done", removed);
                }
            }
        }, intervalTicks, intervalTicks);
    }

    public void stopTask() {
        if (warnTask != null) {
            warnTask.cancel();
            warnTask = null;
        }
        if (clearTask != null) {
            clearTask.cancel();
            clearTask = null;
        }
    }

    public int clearGroundDropsNow() {
        int removed = 0;
        for (World w : Bukkit.getWorlds()) {
            if (w.getPlayers().isEmpty()) continue;
            for (Item item : w.getEntitiesByClass(Item.class)) {
                ItemStack stack = item.getItemStack();
                if (isProtectedDrop(stack)) continue;
                item.remove();
                removed++;
            }
        }
        return removed;
    }

    private boolean isProtectedDrop(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        if (plugin.getTechManager() != null && plugin.getTechManager().getTechId(stack) != null) {
            return true;
        }
        if (plugin.getGuiListener() != null && plugin.getGuiListener().isMenuItem(stack)) {
            return true;
        }
        ItemMeta meta = stack.getItemMeta();
        return meta != null && (meta.hasDisplayName() || meta.hasEnchants());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        int cap = config.getMaxMobsPerChunk();
        if (cap <= 0 || event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.CUSTOM) return;
        if (!(event.getEntity() instanceof Monster)) return;
        Chunk chunk = event.getLocation().getChunk();
        int count = 0;
        for (Entity e : chunk.getEntities()) {
            if (e instanceof Monster) count++;
        }
        if (count >= cap) {
            event.setCancelled(true);
        }
    }
}
