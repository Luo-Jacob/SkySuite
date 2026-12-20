package com.skyblockplus.gameplay;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.lang.LangManager;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Fishing Codex with rarity tiers and fish weights (/is fish).
 */
public class FishingCodexManager implements Listener {
    private final SkyBlockPlusPlugin plugin;
    private final LangManager lang;
    private final Map<UUID, Integer> totalCaught = new ConcurrentHashMap<>();
    private final Map<UUID, Double> heaviestKg = new ConcurrentHashMap<>();

    public FishingCodexManager(SkyBlockPlusPlugin plugin, LangManager lang) {
        this.plugin = plugin;
        this.lang = lang;
    }

    @EventHandler(ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        Player p = event.getPlayer();
        int roll = ThreadLocalRandom.current().nextInt(100);
        String rarity;
        double bonusCoins;
        double weight;
        if (roll < 3) {
            rarity = "&6[LEGENDARY]";
            bonusCoins = 200.0;
            weight = 25.0 + ThreadLocalRandom.current().nextDouble(25.0);
            if (plugin.getAchievementManager() != null) {
                plugin.getAchievementManager().unlock(p, "LEGENDARY_FISH");
            }
        } else if (roll < 15) {
            rarity = "&d[EPIC]";
            bonusCoins = 75.0;
            weight = 10.0 + ThreadLocalRandom.current().nextDouble(15.0);
        } else if (roll < 40) {
            rarity = "&b[RARE]";
            bonusCoins = 25.0;
            weight = 3.0 + ThreadLocalRandom.current().nextDouble(7.0);
        } else {
            rarity = "&7[COMMON]";
            bonusCoins = 0.0;
            weight = 0.5 + ThreadLocalRandom.current().nextDouble(2.5);
        }
        weight = Math.round(weight * 10.0) / 10.0;
        totalCaught.merge(p.getUniqueId(), 1, Integer::sum);
        heaviestKg.merge(p.getUniqueId(), weight, Math::max);
        if (bonusCoins > 0) {
            plugin.getEconomyManager().depositCoins(p, bonusCoins);
        }
        p.sendActionBar(lang.component(rarity + " &f" + weight + " kg" + (bonusCoins > 0 ? " &6(+" + bonusCoins + ")" : "")));
    }

    public void sendStats(Player p) {
        int count = totalCaught.getOrDefault(p.getUniqueId(), 0);
        double max = heaviestKg.getOrDefault(p.getUniqueId(), 0.0);
        p.sendMessage(lang.component("&b[Fishing Codex] &fSession catches: &e" + count + " &7| &fHeaviest: &a" + max + " kg"));
    }
}
