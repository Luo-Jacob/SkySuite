package com.skyblockplus.lobby;

public enum NpcType {
    HUB("&b综合主菜单"),
    CREATE_ISLAND("&a创建空岛"),
    JOIN_ISLAND("&a申请加入空岛"),
    MARKET("&6岛屿商店与市场"),
    AUCTION("&e玩家拍卖行"),
    TECH("&bSkyTech 科技图鉴"),
    CRATE("&6主城幸运抽奖箱"),
    RESOURCE_WORLD("&2前往资源世界 (Lv>50)"),
    VISIT("&e参观开放空岛 (/visit)"),
    TOP("&6空岛排行榜"),
    CHECKIN("&a每日签到"),
    SKILLS("&aRPG 技能训练师"),
    ENCHANT("&d自定义附魔师"),
    PVP_ARENA("&cPVP 竞技场");

    private final String defaultDisplayName;

    NpcType(String defaultDisplayName) {
        this.defaultDisplayName = defaultDisplayName;
    }

    public String getDefaultDisplayName() {
        return defaultDisplayName;
    }

    public static NpcType fromString(String s) {
        if (s == null) return null;
        try {
            return valueOf(s.toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
