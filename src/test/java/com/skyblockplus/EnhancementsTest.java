package com.skyblockplus;

import com.skyblockplus.storage.DatabaseManager;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class EnhancementsTest {
    @TempDir
    Path tempDir;

    @Test
    void shopAndCratesConfigsLoadCleanly() throws Exception {
        try (InputStream shopIn = getClass().getClassLoader().getResourceAsStream("shop.yml");
             InputStream cratesIn = getClass().getClassLoader().getResourceAsStream("crates.yml")) {
            assertNotNull(shopIn);
            assertNotNull(cratesIn);
            YamlConfiguration shop = YamlConfiguration.loadConfiguration(new InputStreamReader(shopIn, StandardCharsets.UTF_8));
            YamlConfiguration crates = YamlConfiguration.loadConfiguration(new InputStreamReader(cratesIn, StandardCharsets.UTF_8));

            assertNotNull(shop.getConfigurationSection("items"));
            assertTrue(shop.getConfigurationSection("items").getKeys(false).size() >= 20);
            for (String tier : new String[]{"COMMON", "RARE", "EPIC"}) {
                var sec = crates.getConfigurationSection("crates." + tier + ".rewards");
                assertNotNull(sec);
                assertTrue(sec.getKeys(false).size() >= 12, tier + " crate must have >= 12 rewards");
                for (String rk : sec.getKeys(false)) {
                    String tid = sec.getString(rk + ".tech_id");
                    if (tid != null && !tid.isEmpty()) {
                        assertNotNull(com.skyblockplus.tech.TechRegistry.get(tid), "Unknown tech_id in crates.yml: " + tid);
                    }
                }
            }
        }
    }

    @Test
    void auctionClaimsTableSupportsInsertAndQuery() throws Exception {
        DatabaseManager db = new DatabaseManager(tempDir.resolve("claims.db").toFile(), Logger.getLogger("ClaimsTest"));
        db.init();
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT INTO auction_claims (player_uuid, item_base64, reason, created_at) VALUES (?, ?, ?, ?)")) {
            ps.setString(1, "00000000-0000-0000-0000-000000000099");
            ps.setString(2, "TEST_B64");
            ps.setString(3, "Auction Won");
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
        }
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT reason FROM auction_claims WHERE player_uuid=?")) {
            ps.setString(1, "00000000-0000-0000-0000-000000000099");
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals("Auction Won", rs.getString("reason"));
            }
        }
        try (ResultSet rs = db.getConnection().createStatement().executeQuery("PRAGMA table_info(islands)")) {
            boolean hasEndClaimed = false;
            while (rs.next()) {
                if ("end_portal_claimed".equalsIgnoreCase(rs.getString("name"))) {
                    hasEndClaimed = true;
                }
            }
            assertTrue(hasEndClaimed, "islands table must contain end_portal_claimed");
        }
        db.close();
    }

    @Test
    void titlesIncludeMilestonesAndEconomyTiers() {
        assertEquals(10, com.skyblockplus.essentials.UtilityManager.TITLES.size());
        assertNotNull(com.skyblockplus.essentials.UtilityManager.findTitle("NETHER_CONQUEROR"));
        assertNotNull(com.skyblockplus.essentials.UtilityManager.findTitle("END_SOVEREIGN"));
        assertEquals(101, com.skyblockplus.essentials.UtilityManager.findTitle("NETHER_CONQUEROR").requiredIslandLevel());
        assertEquals(201, com.skyblockplus.essentials.UtilityManager.findTitle("END_SOVEREIGN").requiredIslandLevel());
    }

    @Test
    void skillsOneBlockAndCustomEnchantsWork() {
        assertEquals(100.0, com.skyblockplus.skills.SkillType.xpForNextLevel(1), 0.01);
        assertTrue(com.skyblockplus.skills.SkillType.xpForNextLevel(5) > 200.0);

        assertEquals(1, com.skyblockplus.island.OneBlockListener.getPhase(0));
        assertEquals(2, com.skyblockplus.island.OneBlockListener.getPhase(50));
        assertEquals(3, com.skyblockplus.island.OneBlockListener.getPhase(150));
        assertEquals(4, com.skyblockplus.island.OneBlockListener.getPhase(300));
        assertEquals(5, com.skyblockplus.island.OneBlockListener.getPhase(500));
        assertEquals(6, com.skyblockplus.island.OneBlockListener.getPhase(800));

        assertTrue(com.skyblockplus.enchants.CustomEnchant.AUTO_SMELT.isCompatibleName("DIAMOND_PICKAXE"));
        assertFalse(com.skyblockplus.enchants.CustomEnchant.AUTO_SMELT.isCompatibleName("DIAMOND_SWORD"));
        assertTrue(com.skyblockplus.enchants.CustomEnchant.LIFESTEAL.isCompatibleName("NETHERITE_SWORD"));
        assertTrue(com.skyblockplus.enchants.CustomEnchant.TELEKINESIS.isCompatibleName("IRON_HOE"));
    }

    @Test
    void sellWandsChunkHoppersAndTradeSlotsWork() {
        assertNotNull(com.skyblockplus.tech.TechRegistry.get("SELL_WAND_BASIC"));
        assertNotNull(com.skyblockplus.tech.TechRegistry.get("SELL_WAND_GOLD"));
        assertNotNull(com.skyblockplus.tech.TechRegistry.get("SELL_WAND_MYTHIC"));
        assertNotNull(com.skyblockplus.tech.TechRegistry.get("CHUNK_HOPPER"));
        assertNotNull(com.skyblockplus.tech.TechRegistry.get("AUTO_SELL_CHEST"));

        assertEquals(16, com.skyblockplus.essentials.TradeManager.LEFT_OFFER_SLOTS.size());
        assertEquals(16, com.skyblockplus.essentials.TradeManager.RIGHT_OFFER_SLOTS.size());
        for (int slot : com.skyblockplus.essentials.TradeManager.LEFT_OFFER_SLOTS) {
            assertTrue(com.skyblockplus.essentials.TradeManager.isLeftOfferSlot(slot));
            assertFalse(com.skyblockplus.essentials.TradeManager.isRightOfferSlot(slot));
        }
    }

    @Test
    void visitorHasZeroIslandPermissionsAndPvpNpcExists() {
        assertNotNull(com.skyblockplus.lobby.NpcType.PVP_ARENA);
        com.skyblockplus.island.Island island = new com.skyblockplus.island.Island(
                9, 0, "Test", java.util.UUID.randomUUID(), com.skyblockplus.island.IslandTemplate.CLASSIC_OAK,
                0, 0, "skyblock_world", 0, 100, 0, 0, 0, 0, 0, 0, "BLUE", 0, 0, 0, 0, 0);
        java.util.UUID visitor = java.util.UUID.randomUUID();
        for (com.skyblockplus.island.IslandFlag flag : com.skyblockplus.island.IslandFlag.values()) {
            if (flag.getType() == com.skyblockplus.island.IslandFlag.Type.PROTECTION) {
                assertFalse(island.hasPermission(visitor, flag), "Visitor must not have protection permission: " + flag);
            }
        }
        assertEquals(32, island.getRadius(32));
        assertEquals(64, island.getRadius(32) * 2);

        assertEquals(20, com.skyblockplus.enchants.CustomEnchant.values().length);
        assertTrue(com.skyblockplus.enchants.CustomEnchant.SPEED_BOOTS.isCompatibleName("DIAMOND_BOOTS"));
        assertTrue(com.skyblockplus.enchants.CustomEnchant.NIGHT_VISION.isCompatibleName("NETHERITE_HELMET"));
        assertTrue(com.skyblockplus.enchants.CustomEnchant.HEALTH_BOOST.isCompatibleName("IRON_CHESTPLATE"));
        assertTrue(com.skyblockplus.enchants.CustomEnchant.SNIPER_BOW.isCompatibleName("BOW"));
        assertTrue(com.skyblockplus.enchants.CustomEnchant.VEIN_MINER.isCompatibleName("NETHERITE_PICKAXE"));
        assertTrue(com.skyblockplus.enchants.CustomEnchant.WITHER_BLADE.isCompatibleName("NETHERITE_SWORD"));
        assertTrue(com.skyblockplus.enchants.CustomEnchant.EXPLOSIVE_ARROW.isCompatibleName("CROSSBOW"));
        assertTrue(com.skyblockplus.enchants.CustomEnchant.HASTE_MINER.isCompatibleName("DIAMOND_PICKAXE"));
        assertTrue(com.skyblockplus.enchants.CustomEnchant.ABSORPTION_SHIELD.isCompatibleName("NETHERITE_CHESTPLATE"));
        assertTrue(com.skyblockplus.enchants.CustomEnchant.FEATHER_SPRING.isCompatibleName("DIAMOND_BOOTS"));
    }

    @Test
    void randomLootIsVariedTemplatesUpdatedAndNineGridMatches() {
        var templates = java.util.Arrays.stream(com.skyblockplus.island.IslandTemplate.values()).map(Enum::name).toList();
        assertEquals(6, templates.size());
        assertTrue(templates.contains("CLASSIC_OAK"));
        assertTrue(templates.contains("ONE_BLOCK"));
        assertTrue(templates.contains("RANDOM_BLOCK"));
        assertTrue(templates.contains("NINE_SELECT_ONE"));
        assertTrue(templates.contains("CHERRY_BLOSSOM"));
        assertTrue(templates.contains("BAMBOO_PANDA"));
        assertFalse(templates.contains("DESERT_OASIS"));
        assertFalse(templates.contains("TAIGA_PINE"));
        assertEquals(com.skyblockplus.island.IslandTemplate.CLASSIC_OAK,
                com.skyblockplus.island.IslandTemplate.fromString("DESERT_OASIS"));

        java.util.Random rng = new java.util.Random(42L);
        java.util.Set<String> signatures = new java.util.HashSet<>();
        for (int i = 0; i < 12; i++) {
            var loot = com.skyblockplus.island.OneBlockListener.rollBonusLoot(5, rng);
            assertTrue(loot.size() >= 3 && loot.size() <= 6);
            signatures.add(loot.toString());
        }
        assertTrue(signatures.size() >= 8, "Bonus chest rolls must be varied, got: " + signatures.size());

        java.util.Set<String> blocks = new java.util.HashSet<>();
        for (int i = 0; i < 40; i++) {
            blocks.add(com.skyblockplus.island.OneBlockListener.pickRandomBlockName(rng));
        }
        assertTrue(blocks.size() >= 10, "Random block pool must yield varied blocks");

        assertTrue(com.skyblockplus.island.OneBlockListener.isInNineSelectGrid(10, 100, -5, 10, 100, -5));
        assertTrue(com.skyblockplus.island.OneBlockListener.isInNineSelectGrid(11, 100, -6, 10, 100, -5));
        assertFalse(com.skyblockplus.island.OneBlockListener.isInNineSelectGrid(12, 100, -5, 10, 100, -5));
        assertFalse(com.skyblockplus.island.OneBlockListener.isInNineSelectGrid(10, 101, -5, 10, 100, -5));
    }
}
