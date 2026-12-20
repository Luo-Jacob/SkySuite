package com.skyblockplus.gameplay;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.island.IslandManager;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.persistence.PersistentDataType;

/**
 * Lightweight mob stacking on SkyBlock islands to reduce entity tick overhead.
 */
public class MobStackManager implements Listener {
    private static final int MAX_STACK = 32;

    private final SkyBlockPlusPlugin plugin;
    private final NamespacedKey stackKey;

    public MobStackManager(SkyBlockPlusPlugin plugin) {
        this.plugin = plugin;
        this.stackKey = new NamespacedKey(plugin, "mob_stack");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.CUSTOM) return;
        IslandManager im = plugin.getIslandManager();
        if (im == null || !im.isSkyBlockWorld(event.getLocation().getWorld())) return;
        LivingEntity entity = event.getEntity();
        if (!(entity instanceof Monster)) return;
        if (entity.customName() != null) return;
        if (entity.getPersistentDataContainer().has(new NamespacedKey(plugin, "world_boss"), PersistentDataType.BYTE)) return;

        for (Entity nearby : entity.getNearbyEntities(5, 4, 5)) {
            if (nearby == entity || nearby.getType() != entity.getType() || !(nearby instanceof LivingEntity target)) continue;
            if (target.getPersistentDataContainer().has(new NamespacedKey(plugin, "world_boss"), PersistentDataType.BYTE)) continue;
            int cur = target.getPersistentDataContainer().getOrDefault(stackKey, PersistentDataType.INTEGER, 1);
            if (cur == 1 && target.customName() != null) continue;
            if (cur < MAX_STACK) {
                int next = cur + 1;
                target.getPersistentDataContainer().set(stackKey, PersistentDataType.INTEGER, next);
                target.customName(plugin.getLangManager().component("&e" + formatName(target.getType().name()) + " &6x" + next));
                target.setCustomNameVisible(true);
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        int stack = entity.getPersistentDataContainer().getOrDefault(stackKey, PersistentDataType.INTEGER, 1);
        if (stack <= 1) return;
        int remaining = stack - 1;
        LivingEntity replacement = (LivingEntity) entity.getWorld().spawnEntity(entity.getLocation(), entity.getType());
        replacement.getPersistentDataContainer().set(stackKey, PersistentDataType.INTEGER, remaining);
        if (remaining > 1) {
            replacement.customName(plugin.getLangManager().component("&e" + formatName(replacement.getType().name()) + " &6x" + remaining));
            replacement.setCustomNameVisible(true);
        }
    }

    private String formatName(String raw) {
        String s = raw.replace('_', ' ').toLowerCase();
        return s.substring(0, 1).toUpperCase() + s.substring(1);
    }
}
