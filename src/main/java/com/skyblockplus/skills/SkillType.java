package com.skyblockplus.skills;

import org.bukkit.Material;

public enum SkillType {
    MINING(Material.DIAMOND_PICKAXE),
    FARMING(Material.GOLDEN_HOE),
    FORAGING(Material.IRON_AXE),
    COMBAT(Material.DIAMOND_SWORD),
    FISHING(Material.FISHING_ROD);

    private final Material icon;

    SkillType(Material icon) {
        this.icon = icon;
    }

    public Material getIcon() {
        return icon;
    }

    public static double xpForNextLevel(int currentLevel) {
        return Math.round(100.0 * Math.pow(1.25, Math.max(0, currentLevel - 1)));
    }

    public String describePerk(int level, String lang) {
        boolean zh = "zh_CN".equals(lang);
        int cappedPct = Math.min(80, level * 2);
        int crystalPct = Math.min(16, (int) Math.round(cappedPct * 0.2));
        return switch (this) {
            case MINING -> zh ? ("+" + cappedPct + "% 挖矿双倍掉落概率") : ("+" + cappedPct + "% Double Ore/Stone Drop");
            case FARMING -> zh ? ("+" + cappedPct + "% 作物双倍收获") : ("+" + cappedPct + "% Double Crop Harvest");
            case FORAGING -> zh ? ("+" + cappedPct + "% 原木双倍掉落") : ("+" + cappedPct + "% Double Log Drop");
            case COMBAT -> zh ? ("+" + (level * 2) + "% 近战攻击伤害") : ("+" + (level * 2) + "% Melee Damage");
            case FISHING -> zh ? ("+" + cappedPct + "% 钓鱼金币 / +" + crystalPct + "% 水晶爆率") : ("+" + cappedPct + "% Fishing Coins / +" + crystalPct + "% Crystal Chance");
        };
    }
}
