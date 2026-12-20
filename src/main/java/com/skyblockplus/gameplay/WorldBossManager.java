package com.skyblockplus.gameplay;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.lang.LangManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Native World Boss with BossBar and Top-3 damage rewards (/is boss spawn|status).
 */
public class WorldBossManager implements Listener {
    private final SkyBlockPlusPlugin plugin;
    private final LangManager lang;
    private final NamespacedKey bossKey;
    private UUID activeBossId;
    private BossBar bossBar;
    private final Map<UUID, Double> damageMap = new ConcurrentHashMap<>();

    public WorldBossManager(SkyBlockPlusPlugin plugin, LangManager lang) {
        this.plugin = plugin;
        this.lang = lang;
        this.bossKey = new NamespacedKey(plugin, "world_boss");
    }

    public boolean isBossActive() {
        return activeBossId != null && Bukkit.getEntity(activeBossId) != null;
    }

    public void spawnBoss(Location loc) {
        if (isBossActive() || loc == null || loc.getWorld() == null) return;
        World w = loc.getWorld();
        damageMap.clear();
        WitherSkeleton boss = w.spawn(loc, WitherSkeleton.class, e -> {
            e.customName(lang.component("&c&lVoid Titan (World Boss)"));
            e.setCustomNameVisible(true);
            e.setRemoveWhenFarAway(false);
            if (e.getAttribute(Attribute.MAX_HEALTH) != null) {
                e.getAttribute(Attribute.MAX_HEALTH).setBaseValue(300.0);
                e.setHealth(300.0);
            }
            if (e.getAttribute(Attribute.ATTACK_DAMAGE) != null) {
                e.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(10.0);
            }
            e.getPersistentDataContainer().set(bossKey, PersistentDataType.BYTE, (byte) 1);
        });
        activeBossId = boss.getUniqueId();
        bossBar = Bukkit.createBossBar("Void Titan (World Boss)", BarColor.RED, BarStyle.SOLID);
        for (Player p : Bukkit.getOnlinePlayers()) {
            bossBar.addPlayer(p);
            p.sendMessage(lang.component("&c&l[World Boss] &eVoid Titan has spawned in &f" + w.getName()
                    + " &eat &b(" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + ")&e!"));
        }
    }

    public void cleanup() {
        if (activeBossId != null) {
            Entity existing = Bukkit.getEntity(activeBossId);
            if (existing != null) existing.remove();
        }
        if (bossBar != null) {
            bossBar.removeAll();
            bossBar = null;
        }
        activeBossId = null;
        damageMap.clear();
    }

    @EventHandler
    public void onBossDamage(EntityDamageByEntityEvent event) {
        Entity e = event.getEntity();
        if (!e.getPersistentDataContainer().has(bossKey, PersistentDataType.BYTE)) return;
        Player attacker = null;
        if (event.getDamager() instanceof Player p) {
            attacker = p;
        } else if (event.getDamager() instanceof org.bukkit.entity.Projectile proj
                && proj.getShooter() instanceof Player p) {
            attacker = p;
        }
        if (attacker != null) {
            damageMap.merge(attacker.getUniqueId(), event.getFinalDamage(), Double::sum);
        }
        if (bossBar != null && e instanceof WitherSkeleton ws && ws.getAttribute(Attribute.MAX_HEALTH) != null) {
            double max = ws.getAttribute(Attribute.MAX_HEALTH).getValue();
            double pct = Math.max(0.0, Math.min(1.0, (ws.getHealth() - event.getFinalDamage()) / max));
            bossBar.setProgress(pct);
        }
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent event) {
        if (!event.getEntity().getPersistentDataContainer().has(bossKey, PersistentDataType.BYTE)) return;
        List<Map.Entry<UUID, Double>> top = damageMap.entrySet().stream()
                .sorted(Map.Entry.<UUID, Double>comparingByValue().reversed())
                .limit(3)
                .toList();
        double[] coins = {500.0, 300.0, 150.0};
        int[] crystals = {5, 3, 2};
        for (int i = 0; i < top.size(); i++) {
            Player p = Bukkit.getPlayer(top.get(i).getKey());
            if (p != null) {
                plugin.getEconomyManager().depositCoins(p, coins[i]);
                plugin.getEconomyManager().addCrystals(p.getUniqueId(), crystals[i]);
                if (plugin.getAchievementManager() != null) {
                    plugin.getAchievementManager().unlock(p, "BOSS_SLAYER");
                }
                p.sendMessage(lang.component("&a[World Boss] Rank #" + (i + 1) + " reward: &6" + coins[i] + " coins &a& &b" + crystals[i] + " crystals!"));
            }
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            online.sendMessage(lang.component("&6[World Boss] &eVoid Titan has been defeated!"));
        }
        cleanup();
    }
}
