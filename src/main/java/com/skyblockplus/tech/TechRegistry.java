package com.skyblockplus.tech;

import org.bukkit.Material;

import java.util.*;

public final class TechRegistry {
    private static final Map<String, TechItem> ITEMS = new LinkedHashMap<>();

    static {
        // 1. RESOURCES
        reg(new TechItem("CRUSHED_ORE", TechCategory.RESOURCES, Material.RAW_IRON,
                "&7碎矿石", "&7Crushed Ore",
                List.of("&7由圆石研磨或筛矿获得的基础矿渣"), List.of("&7Basic crushed ore from grinding or sifting"),
                1, 2, r(Material.COBBLESTONE, null, null, Material.FLINT, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("IRON_DUST", TechCategory.RESOURCES, Material.SUGAR,
                "&f铁矿粉", "&fIron Dust",
                List.of("&7烧炼后可获得铁锭"), List.of("&7Smelts into Iron Ingot"),
                2, 2, r(Material.RAW_IRON, Material.FLINT, null, null, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("GOLD_DUST", TechCategory.RESOURCES, Material.GLOWSTONE_DUST,
                "&e金矿粉", "&eGold Dust",
                List.of("&7烧炼后可获得金锭"), List.of("&7Smelts into Gold Ingot"),
                2, 2, r(Material.RAW_GOLD, Material.FLINT, null, null, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("COPPER_DUST", TechCategory.RESOURCES, Material.BLAZE_POWDER,
                "&6铜矿粉", "&6Copper Dust",
                List.of("&7烧炼后可获得铜锭"), List.of("&7Smelts into Copper Ingot"),
                1, 2, r(Material.RAW_COPPER, Material.FLINT, null, null, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("SIFTED_DUST", TechCategory.RESOURCES, Material.GUNPOWDER,
                "&8筛滤矿粉", "&8Sifted Dust",
                List.of("&7沙砾与泥土过筛产物，可洗出随机矿物"), List.of("&7Sifted gravel/dirt, washable into ores"),
                2, 2, r(Material.GRAVEL, Material.SAND, null, null, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("CARBON", TechCategory.RESOURCES, Material.CHARCOAL,
                "&8高纯碳", "&8Carbon",
                List.of("&7由煤炭压缩提炼，用于合成钢与合金"), List.of("&7Refined carbon for steel & alloys"),
                3, 1, r(Material.COAL, Material.COAL, Material.COAL, Material.COAL, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("COMPRESSED_CARBON", TechCategory.RESOURCES, Material.COAL_BLOCK,
                "&0压缩碳块", "&0Compressed Carbon",
                List.of("&7高能工业燃料与复合材料"), List.of("&7High-density industrial carbon"),
                4, 1, r(Material.COAL_BLOCK, Material.COAL, null, null, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("SILICON", TechCategory.RESOURCES, Material.QUARTZ,
                "&f单晶硅", "&fSilicon",
                List.of("&7制造电路板与太阳能电池的核心材料"), List.of("&7Core material for circuits and solar cells"),
                4, 2, r(Material.QUARTZ, Material.SAND, null, null, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("STEEL_INGOT", TechCategory.RESOURCES, Material.IRON_INGOT,
                "&7精炼钢锭", "&7Steel Ingot",
                List.of("&7机器外壳与高级工具的标准金属"), List.of("&7Standard alloy for machines and tools"),
                5, 2, r(Material.IRON_INGOT, Material.COAL, Material.IRON_INGOT, null, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("REINFORCED_ALLOY", TechCategory.RESOURCES, Material.NETHERITE_INGOT,
                "&d强化合金锭", "&dReinforced Alloy",
                List.of("&7顶级科技机器与终极装备材料"), List.of("&7Top-tier alloy for advanced automation"),
                8, 1, r(Material.IRON_INGOT, Material.GOLD_INGOT, Material.DIAMOND, Material.REDSTONE, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("BASIC_CIRCUIT", TechCategory.RESOURCES, Material.REPEATER,
                "&a基础电路板", "&aBasic Circuit Board",
                List.of("&7所有电力机器必需的逻辑核心"), List.of("&7Logic core required for electric machines"),
                5, 1, r(Material.REDSTONE, Material.COPPER_INGOT, Material.REDSTONE, Material.QUARTZ, Material.GOLD_NUGGET, Material.QUARTZ, null, null, null), false, 0, 0));

        reg(new TechItem("SOLAR_CELL", TechCategory.RESOURCES, Material.BLUE_STAINED_GLASS_PANE,
                "&b光伏太阳能板", "&bSolar Cell",
                List.of("&7将阳光转化为清洁电能"), List.of("&7Converts sunlight into clean electricity"),
                6, 1, r(Material.GLASS, Material.GLASS, Material.GLASS, Material.LAPIS_LAZULI, Material.QUARTZ, Material.LAPIS_LAZULI, null, null, null), false, 0, 0));

        reg(new TechItem("MAGIC_RUNE", TechCategory.RESOURCES, Material.AMETHYST_SHARD,
                "&d奥术符文", "&dMagic Rune",
                List.of("&7蕴含空岛魔力的符文结晶"), List.of("&7Arcane crystal infused with skyblock magic"),
                6, 1, r(Material.AMETHYST_SHARD, Material.LAPIS_LAZULI, Material.ENDER_PEARL, null, null, null, null, null, null), false, 0, 0));

        // 2. MULTIBLOCKS (Place & right-click to operate)
        reg(new TechItem("ENHANCED_CRAFTING_TABLE", TechCategory.MULTIBLOCKS, Material.CRAFTING_TABLE,
                "&6增强合成台", "&6Enhanced Crafting Table",
                List.of("&7放置并右键快速打开 SkyTech 配方合成"), List.of("&7Place & right-click for SkyTech crafting"),
                0, 1, r(Material.CRAFTING_TABLE, Material.IRON_INGOT, null, null, null, null, null, null, null), true, 0, 0));

        reg(new TechItem("GRIND_STONE", TechCategory.MULTIBLOCKS, Material.GRINDSTONE,
                "&7科技磨石机", "&7Grind Stone",
                List.of("&7右键手持圆石/原矿，将其粉碎成双倍矿粉"), List.of("&7Right-click with cobblestone/ores to crush into dust"),
                0, 1, r(Material.SMOOTH_STONE, Material.IRON_INGOT, Material.SMOOTH_STONE, Material.STICK, Material.GRINDSTONE, Material.STICK, null, null, null), true, 0, 0));

        reg(new TechItem("ORE_WASHER", TechCategory.MULTIBLOCKS, Material.CAULDRON,
                "&b全自动洗矿盆", "&bOre Washer",
                List.of("&7右键手持筛滤矿粉/沙砾，清洗出铁/金/铜/钻石"), List.of("&7Right-click with sifted dust/gravel to wash out ores"),
                0, 1, r(Material.IRON_INGOT, Material.WATER_BUCKET, Material.IRON_INGOT, Material.CAULDRON, null, null, null, null, null), true, 0, 0));

        reg(new TechItem("SMELTERY", TechCategory.MULTIBLOCKS, Material.BLAST_FURNACE,
                "&c高级冶炼炉", "&cSmeltery",
                List.of("&7右键手持矿粉，直接熔炼为高纯度金属锭"), List.of("&7Right-click with dusts to smelt into ingots"),
                0, 1, r(Material.BRICKS, Material.FURNACE, Material.BRICKS, Material.IRON_INGOT, Material.COAL_BLOCK, Material.IRON_INGOT, null, null, null), true, 0, 0));

        reg(new TechItem("AUTO_PANNING", TechCategory.MULTIBLOCKS, Material.COMPOSTER,
                "&e淘金筛矿盘", "&eAutomated Panning Machine",
                List.of("&7右键手持沙砾/沙子，淘洗出碎矿与金粒"), List.of("&7Right-click with gravel/sand to pan nuggets & ores"),
                3, 1, r(Material.OAK_PLANKS, Material.IRON_BARS, Material.OAK_PLANKS, Material.BOWL, null, null, null, null, null), true, 0, 0));

        // 3. ELECTRICITY
        reg(new TechItem("ENERGY_REGULATOR", TechCategory.ELECTRICITY, Material.LIGHTNING_ROD,
                "&e能量调节器", "&eEnergy Regulator",
                List.of("&7电网核心节点：在 8 格范围内分配发电机电能"), List.of("&7Power grid core: distributes energy within 8 blocks"),
                0, 1, r(Material.COPPER_INGOT, Material.REDSTONE_BLOCK, Material.COPPER_INGOT, Material.IRON_INGOT, Material.REPEATER, Material.IRON_INGOT, null, null, null), true, 1000, 0));

        reg(new TechItem("ENERGY_CAPACITOR", TechCategory.ELECTRICITY, Material.COPPER_BLOCK,
                "&6能量电容箱", "&6Energy Capacitor",
                List.of("&7储存高达 5000 J 电能供给周边机器"), List.of("&7Stores up to 5000 J for nearby machines"),
                6, 1, r(Material.COPPER_INGOT, Material.REDSTONE, Material.COPPER_INGOT, Material.REDSTONE, Material.IRON_BLOCK, Material.REDSTONE, null, null, null), true, 5000, 0));

        reg(new TechItem("SOLAR_GENERATOR", TechCategory.ELECTRICITY, Material.DAYLIGHT_DETECTOR,
                "&b太阳能发电机", "&bSolar Generator",
                List.of("&7白天每秒产生 +25 J 电能 (自动输送至 8 格内机器)"), List.of("&7Generates +25 J/s during daytime (8-block range)"),
                0, 1, r(Material.GLASS, Material.LAPIS_LAZULI, Material.GLASS, Material.IRON_INGOT, Material.DAYLIGHT_DETECTOR, Material.IRON_INGOT, null, null, null), true, 500, 25));

        reg(new TechItem("COAL_GENERATOR", TechCategory.ELECTRICITY, Material.SMOKER,
                "&8火力燃煤发电机", "&8Coal Generator",
                List.of("&7全天候每秒稳定产生 +40 J 电能 (可右键直接加煤)"), List.of("&7Generates +40 J/s 24/7 (right-click with coal)"),
                0, 1, r(Material.IRON_INGOT, Material.FURNACE, Material.IRON_INGOT, Material.COAL_BLOCK, Material.REDSTONE, Material.COAL_BLOCK, null, null, null), true, 800, 40));

        // 4. AUTOMATION
        reg(new TechItem("ELECTRIC_FURNACE", TechCategory.AUTOMATION, Material.FURNACE,
                "&c电动熔炉", "&cElectric Furnace",
                List.of("&7消耗电网电能自动将矿石/原矿熔炼至上方或相邻箱子"), List.of("&7Auto-smelts ores in adjacent chests using grid power"),
                7, 1, r(Material.IRON_INGOT, Material.REPEATER, Material.IRON_INGOT, Material.FURNACE, Material.REDSTONE_BLOCK, Material.FURNACE, null, null, null), true, 400, -15));

        reg(new TechItem("ELECTRIC_GRINDER", TechCategory.AUTOMATION, Material.STONECUTTER,
                "&7电动粉碎机", "&7Electric Ore Grinder",
                List.of("&7消耗电能自动将相邻箱子内的原矿粉碎为双倍矿粉"), List.of("&7Auto-grinds raw ores in adjacent chests into 2x dust"),
                7, 1, r(Material.IRON_INGOT, Material.REPEATER, Material.IRON_INGOT, Material.GRINDSTONE, Material.DIAMOND, Material.GRINDSTONE, null, null, null), true, 400, -15));

        reg(new TechItem("AUTO_COBBLE_MINER", TechCategory.AUTOMATION, Material.OBSERVER,
                "&b自动刷石矿机", "&bAuto-Cobble Ore Miner",
                List.of("&7消耗 20 J/s 持续挖掘生成圆石与随机矿物存入相邻箱子"), List.of("&7Consumes 20 J/s to generate cobble & ores into adjacent chest"),
                0, 1, r(Material.DIAMOND_PICKAXE, Material.REPEATER, Material.OBSERVER, Material.IRON_BLOCK, Material.HOPPER, Material.IRON_BLOCK, null, null, null), true, 600, -20));

        reg(new TechItem("AUTO_SIEVE", TechCategory.AUTOMATION, Material.HOPPER,
                "&e全自动筛矿机", "&eAuto-Sieve Machine",
                List.of("&7消耗 18 J/s 定期筛选出铁粒、金粒、红石、青金石与钻石碎屑"), List.of("&7Consumes 18 J/s to automatically sift valuable minerals"),
                8, 1, r(Material.HOPPER, Material.IRON_BARS, Material.HOPPER, Material.IRON_INGOT, Material.REPEATER, Material.IRON_INGOT, null, null, null), true, 600, -18));

        reg(new TechItem("CHUNK_HOPPER", TechCategory.AUTOMATION, Material.HOPPER,
                "&b区块收集漏斗 (Chunk Hopper)", "&bChunk Hopper",
                List.of("&7自动吸取所在整个区块内的地面掉落物！", "&7Shift+右键打开管理面板，普通右键打开存储"), List.of("&7Automatically vacuums dropped items across the entire chunk!", "&7Shift+Right-Click for status, Right-Click to open"),
                7, 1, r(Material.HOPPER, Material.ENDER_PEARL, Material.HOPPER, Material.IRON_BLOCK, Material.REDSTONE_BLOCK, Material.IRON_BLOCK, null, null, null), true, 0, 0));

        reg(new TechItem("AUTO_SELL_CHEST", TechCategory.AUTOMATION, Material.BARREL,
                "&6全自动出售箱 (Auto-Sell Chest)", "&6Auto-Sell Chest",
                List.of("&7每隔数秒自动按商店价格卖出箱内物品并打款给主人", "&7Shift+右键切换运行状态，普通右键放入待卖物品"), List.of("&7Periodically sells stored items to the market and pays owner", "&7Shift+Right-Click for status, Right-Click to open"),
                8, 1, r(Material.BARREL, Material.EMERALD, Material.BARREL, Material.GOLD_INGOT, Material.REPEATER, Material.GOLD_INGOT, null, null, null), true, 0, 0));

        // 5. TOOLS & MAGIC
        reg(new TechItem("GUIDE_BOOK", TechCategory.TOOLS_MAGIC, Material.ENCHANTED_BOOK,
                "&bSkyTech 科技引导书", "&bSkyTech Guide Book",
                List.of("&7右键打开 SkyTech 科技图鉴与研究界面"), List.of("&7Right-click to open SkyTech Guide & Research"),
                0, 1, r(Material.BOOK, Material.REDSTONE, null, null, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("LUMBER_AXE", TechCategory.TOOLS_MAGIC, Material.DIAMOND_AXE,
                "&a连锁伐木斧", "&aLumber Axe",
                List.of("&7砍伐原木时自动连锁砍倒整棵树 (最多 32 格)"), List.of("&7Fells connected tree logs in one swing (up to 32 blocks)"),
                5, 1, r(Material.DIAMOND_AXE, Material.IRON_INGOT, Material.EMERALD, null, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("EXPLOSIVE_PICKAXE", TechCategory.TOOLS_MAGIC, Material.NETHERITE_PICKAXE,
                "&c爆破 3×3 镐", "&cExplosive Pickaxe",
                List.of("&7挖矿时同时破坏周围 3×3 范围内的可挖方块 (受空岛权限保护)"), List.of("&7Mines a 3x3 area respecting island protection flags"),
                9, 1, r(Material.DIAMOND_PICKAXE, Material.TNT, Material.NETHERITE_INGOT, Material.AMETHYST_SHARD, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("TALISMAN_SPEED", TechCategory.TOOLS_MAGIC, Material.FEATHER,
                "&b疾风护身符", "&bTalisman of Speed",
                List.of("&7放在背包中即可常驻获得速度 I 增益"), List.of("&7Keep in inventory for passive Speed I"),
                4, 1, r(Material.FEATHER, Material.SUGAR, Material.AMETHYST_SHARD, Material.GOLD_INGOT, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("TALISMAN_HASTE", TechCategory.TOOLS_MAGIC, Material.GOLDEN_PICKAXE,
                "&e急迫矿工护身符", "&eTalisman of Haste",
                List.of("&7放在背包中即可常驻获得急迫 I 增益"), List.of("&7Keep in inventory for passive Haste I"),
                5, 1, r(Material.GOLDEN_PICKAXE, Material.REDSTONE, Material.AMETHYST_SHARD, Material.GOLD_INGOT, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("TALISMAN_MAGNET", TechCategory.TOOLS_MAGIC, Material.IRON_NUGGET,
                "&d磁力拾取护身符", "&dMagnet Talisman",
                List.of("&7放在背包中自动吸取周围 6 格掉落物"), List.of("&7Keep in inventory to attract nearby dropped items (6 blocks)"),
                6, 1, r(Material.IRON_INGOT, Material.ENDER_PEARL, Material.AMETHYST_SHARD, Material.REDSTONE, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("SELL_WAND_BASIC", TechCategory.TOOLS_MAGIC, Material.STICK,
                "&a基础出售魔杖 (1.0x)", "&aBasic Sell Wand (1.0x)",
                List.of("&7手持右键箱子/木桶，一键卖出整箱可售物品"), List.of("&7Right-click any chest/barrel to sell contents (1.0x)"),
                3, 1, r(Material.STICK, Material.EMERALD, null, Material.GOLD_INGOT, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("SELL_WAND_GOLD", TechCategory.TOOLS_MAGIC, Material.BLAZE_ROD,
                "&6黄金出售魔杖 (1.25x)", "&6Golden Sell Wand (1.25x)",
                List.of("&7手持右键箱子/木桶，按 1.25 倍价格一键出售"), List.of("&7Right-click any container to sell contents (1.25x)"),
                6, 1, r(Material.BLAZE_ROD, Material.GOLD_BLOCK, null, Material.EMERALD_BLOCK, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("SELL_WAND_MYTHIC", TechCategory.TOOLS_MAGIC, Material.END_ROD,
                "&d神话出售魔杖 (1.5x)", "&dMythic Sell Wand (1.5x)",
                List.of("&7手持右键箱子/木桶，按 1.5 倍超高价格一键出售"), List.of("&7Right-click any container to sell contents (1.5x)"),
                9, 1, r(Material.END_ROD, Material.NETHER_STAR, null, Material.EMERALD_BLOCK, Material.DIAMOND_BLOCK, null, null, null, null), false, 0, 0));

        // 6. STORAGE & TRAVEL
        reg(new TechItem("ELEVATOR_PLATE", TechCategory.STORAGE_TRAVEL, Material.QUARTZ_BLOCK,
                "&f科技电梯方块", "&fElevator Plate",
                List.of("&7垂直对齐放置两块：站在上面 跳跃上楼 / 潜行下楼"), List.of("&7Align vertically: Jump to go up / Sneak to go down"),
                3, 2, r(Material.QUARTZ_BLOCK, Material.ENDER_PEARL, Material.QUARTZ_BLOCK, null, null, null, null, null, null), true, 0, 0));

        reg(new TechItem("SMALL_BACKPACK", TechCategory.STORAGE_TRAVEL, Material.CHEST,
                "&6小型科技背包 (18格)", "&6Small Backpack (18 slots)",
                List.of("&7右键打开随身储物空间"), List.of("&7Right-click to open portable 18-slot storage"),
                3, 1, r(Material.LEATHER, Material.CHEST, Material.LEATHER, Material.IRON_INGOT, null, null, null, null, null), false, 0, 0));

        reg(new TechItem("LARGE_BACKPACK", TechCategory.STORAGE_TRAVEL, Material.ENDER_CHEST,
                "&d大型科技背包 (36格)", "&dLarge Backpack (36 slots)",
                List.of("&7右键打开大容量随身储物空间"), List.of("&7Right-click to open portable 36-slot storage"),
                7, 1, r(Material.LEATHER, Material.CHEST, Material.LEATHER, Material.DIAMOND, Material.GOLD_INGOT, Material.DIAMOND, null, null, null), false, 0, 0));

        reg(new TechItem("GPS_TELEPORTER", TechCategory.STORAGE_TRAVEL, Material.COMPASS,
                "&bGPS 空间传送器", "&bGPS Teleporter",
                List.of("&7Shift+右键绑定当前坐标，普通右键直接传送到绑定点"), List.of("&7Shift+Right-Click to bind location, Right-Click to teleport"),
                7, 1, r(Material.COMPASS, Material.ENDER_PEARL, Material.REPEATER, Material.DIAMOND, null, null, null, null, null), false, 0, 0));
    }

    private static Material[] r(Material... mats) {
        Material[] arr = new Material[9];
        for (int i = 0; i < Math.min(9, mats.length); i++) {
            arr[i] = mats[i];
        }
        return arr;
    }

    private static void reg(TechItem item) {
        ITEMS.put(item.id(), item);
    }

    public static Collection<TechItem> getAll() {
        return ITEMS.values();
    }

    public static TechItem get(String id) {
        return id == null ? null : ITEMS.get(id);
    }

    public static List<TechItem> getByCategory(TechCategory category) {
        return ITEMS.values().stream().filter(i -> i.category() == category).toList();
    }
}
