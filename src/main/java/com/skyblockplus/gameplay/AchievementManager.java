package com.skyblockplus.gameplay;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.storage.DatabaseManager;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;

/**
 * Unlockable achievements & milestones (/is achievements).
 */
public class AchievementManager {
    public record AchievementDef(String id, String nameZh, String nameEn, double coins, int crystals) {
        public String name(String l) { return LangManager.ZH_CN.equals(l) ? nameZh : nameEn; }
    }

    private static final List<AchievementDef> DEFS = List.of(
            new AchievementDef("ISLAND_LV10", "初露锋芒 (Lv.10)", "Rising Island (Lv.10)", 200, 3),
            new AchievementDef("ISLAND_LV50", "资源通行 (Lv.50)", "Resource Unlocked (Lv.50)", 500, 5),
            new AchievementDef("ISLAND_LV100", "下界领主 (Lv.100)", "Nether Lord (Lv.100)", 1000, 10),
            new AchievementDef("ISLAND_LV200", "末地征服者 (Lv.200)", "End Conqueror (Lv.200)", 2500, 20),
            new AchievementDef("FIRST_MINION", "机械管家", "First Minion", 300, 2),
            new AchievementDef("BOSS_SLAYER", "世界 Boss 猎手", "World Boss Slayer", 800, 8),
            new AchievementDef("LEGENDARY_FISH", "传说钓手", "Legendary Angler", 600, 5),
            new AchievementDef("RICH_TYCOON", "空岛富豪 (10,000金币)", "Sky Tycoon (10k Coins)", 500, 5)
    );

    private final SkyBlockPlusPlugin plugin;
    private final LangManager lang;
    private final DatabaseManager db;

    public AchievementManager(SkyBlockPlusPlugin plugin, LangManager lang, DatabaseManager db) {
        this.plugin = plugin;
        this.lang = lang;
        this.db = db;
    }

    public boolean unlock(Player p, String id) {
        AchievementDef def = DEFS.stream().filter(d -> d.id().equals(id)).findFirst().orElse(null);
        if (def == null) return false;
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT OR IGNORE INTO player_achievements (player_uuid, achievement_id, unlocked_at) VALUES (?, ?, ?)")) {
            ps.setString(1, p.getUniqueId().toString());
            ps.setString(2, id);
            ps.setLong(3, System.currentTimeMillis());
            if (ps.executeUpdate() <= 0) return false;
        } catch (SQLException e) {
            return false;
        }
        plugin.getEconomyManager().depositCoins(p, def.coins());
        plugin.getEconomyManager().addCrystals(p.getUniqueId(), def.crystals());
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.0f);
        p.sendMessage(lang.component("&6[Achievement] &aUnlocked &e" + def.name(lang.resolveLanguage(p))
                + " &7(+" + def.coins() + " coins, +" + def.crystals() + " crystals)"));
        return true;
    }

    public void sendList(Player p) {
        Set<String> unlocked = new HashSet<>();
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT achievement_id FROM player_achievements WHERE player_uuid=?")) {
            ps.setString(1, p.getUniqueId().toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) unlocked.add(rs.getString(1));
            }
        } catch (SQLException ignored) {
        }
        String l = lang.resolveLanguage(p);
        p.sendMessage(lang.component("&b=== Achievements (" + unlocked.size() + "/" + DEFS.size() + ") ==="));
        for (AchievementDef d : DEFS) {
            String status = unlocked.contains(d.id()) ? "&a[UNLOCKED]" : "&7[LOCKED]";
            p.sendMessage(lang.component(status + " &f" + d.name(l) + " &7(" + d.coins() + "c/" + d.crystals() + "cr)"));
        }
    }
}
