package com.skyblockplus.progression;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.island.Island;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.storage.DatabaseManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

public class MissionManager {
    public record MissionDef(String id, Material icon, String nameZh, String nameEn,
                             int target, double rewardCoins, int rewardCrystals) {
        public String getName(String lang) {
            return LangManager.ZH_CN.equals(lang) ? nameZh : nameEn;
        }
    }

    public static final List<MissionDef> MISSIONS = List.of(
            new MissionDef("MINE_COBBLE_64", Material.COBBLESTONE, "圆石矿工 (挖掘 64 个原石/圆石)", "Cobble Miner (Mine 64 Stone/Cobble)", 64, 150, 2),
            new MissionDef("MINE_ORE_32", Material.IRON_ORE, "矿脉勘探 (挖掘 32 个矿石)", "Ore Prospector (Mine 32 Ores)", 32, 350, 4),
            new MissionDef("CHOP_WOOD_32", Material.OAK_LOG, "伐木工坊 (砍伐 32 个原木)", "Lumberjack (Chop 32 Logs)", 32, 150, 2),
            new MissionDef("HARVEST_CROPS_64", Material.WHEAT, "丰收农夫 (收获 64 个农作物)", "Harvester (Harvest 64 Crops)", 64, 250, 3),
            new MissionDef("KILL_MOBS_25", Material.IRON_SWORD, "夜幕猎手 (击杀 25 只怪物)", "Mob Slayer (Kill 25 Monsters)", 25, 300, 3),
            new MissionDef("FISH_CATCH_12", Material.FISHING_ROD, "垂钓大师 (钓鱼 12 次)", "Master Angler (Catch 12 Fish)", 12, 250, 3),
            new MissionDef("CRAFT_ITEMS_32", Material.CRAFTING_TABLE, "手工匠人 (合成 32 次物品)", "Master Crafter (Craft 32 Items)", 32, 200, 2),
            new MissionDef("SMELT_ORES_32", Material.FURNACE, "熔炼专家 (烧炼 32 个物品)", "Smelting Expert (Smelt 32 Items)", 32, 250, 3),
            new MissionDef("TECH_UNLOCK_3", Material.ENCHANTED_BOOK, "科技启蒙 (解锁 3 项 SkyTech 科技)", "Tech Pioneer (Unlock 3 SkyTech Items)", 3, 500, 6),
            new MissionDef("ISLAND_LEVEL_10", Material.EMERALD_BLOCK, "空岛崛起 (岛屿等级达到 Lv.10)", "Island Rise (Reach Island Lv.10)", 10, 1000, 10)
    );

    private final SkyBlockPlusPlugin plugin;
    private final LangManager lang;
    private final DatabaseManager db;

    public MissionManager(SkyBlockPlusPlugin plugin, LangManager lang, DatabaseManager db) {
        this.plugin = plugin;
        this.lang = lang;
        this.db = db;
    }

    public void addProgress(Island island, String missionId, int delta) {
        if (island == null || delta <= 0) return;
        int current = island.getMissionProgress().getOrDefault(missionId, 0);
        setProgress(island, missionId, current + delta);
    }

    public void setProgress(Island island, String missionId, int value) {
        if (island == null) return;
        int prev = island.getMissionProgress().getOrDefault(missionId, 0);
        if (value <= prev) return;
        island.getMissionProgress().put(missionId, value);
        saveMission(island, missionId, value, island.getMissionClaimed().contains(missionId));
    }

    public boolean claim(Player player, Island island, MissionDef def) {
        if (island == null) return false;
        if (island.getMissionClaimed().contains(def.id())) return false;
        int prog = island.getMissionProgress().getOrDefault(def.id(), 0);
        if (prog < def.target()) return false;

        if (!saveMission(island, def.id(), prog, true)) {
            return false;
        }
        island.getMissionClaimed().add(def.id());
        // Deposit team mission rewards into the shared island bank
        island.setBankCoins(Math.round((island.getBankCoins() + def.rewardCoins()) * 100.0) / 100.0);
        island.setBankCrystals(island.getBankCrystals() + def.rewardCrystals());
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "UPDATE islands SET bank_coins=?, bank_crystals=? WHERE id=?")) {
            ps.setDouble(1, island.getBankCoins());
            ps.setInt(2, island.getBankCrystals());
            ps.setInt(3, island.getId());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to credit mission reward to island bank #" + island.getId() + ": " + e.getMessage());
        }
        lang.sendMessage(player, "messages.mission-claimed", def.rewardCoins(), def.rewardCrystals());
        return true;
    }

    private boolean saveMission(Island island, String missionId, int progress, boolean claimed) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO island_missions (island_id, mission_id, progress, claimed) VALUES (?, ?, ?, ?)")) {
            ps.setInt(1, island.getId());
            ps.setString(2, missionId);
            ps.setInt(3, progress);
            ps.setInt(4, claimed ? 1 : 0);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to save mission " + missionId + " for island " + island.getId() + ": " + e.getMessage());
            return false;
        }
    }
}
