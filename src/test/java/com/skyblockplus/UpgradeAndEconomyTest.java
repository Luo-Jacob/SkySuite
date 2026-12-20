package com.skyblockplus;

import com.skyblockplus.essentials.DailyCheckinManager;
import com.skyblockplus.essentials.EconomyManager;
import com.skyblockplus.island.Island;
import com.skyblockplus.island.IslandManager;
import com.skyblockplus.island.IslandTemplate;
import com.skyblockplus.progression.BankManager;
import com.skyblockplus.progression.UpgradeType;
import com.skyblockplus.tech.TechCategory;
import com.skyblockplus.tech.TechRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class UpgradeAndEconomyTest {
    @Test
    void upgradeCostsScaleProperly() {
        double lv0 = UpgradeType.ISLAND_SIZE.getCoinCost(0);
        double lv1 = UpgradeType.ISLAND_SIZE.getCoinCost(1);
        assertTrue(lv1 > lv0);
        assertEquals(2, UpgradeType.ISLAND_SIZE.getCrystalCost(0));
        assertEquals(4, UpgradeType.ISLAND_SIZE.getCrystalCost(1));
    }

    @Test
    void payTaxAndCheckinStreakCalculateAccurately() {
        assertEquals(5.0, EconomyManager.calculatePayTax(100.0, 0.05), 0.001);
        assertEquals(100.0, DailyCheckinManager.calculateCheckinReward(100.0, 20.0, 200.0, 1), 0.001);
        assertEquals(140.0, DailyCheckinManager.calculateCheckinReward(100.0, 20.0, 200.0, 3), 0.001);
        assertEquals(300.0, DailyCheckinManager.calculateCheckinReward(100.0, 20.0, 200.0, 99), 0.001);
    }

    @Test
    void skyTechRegistryHasAllCategoriesPopulated() {
        for (TechCategory cat : TechCategory.values()) {
            assertFalse(TechRegistry.getByCategory(cat).isEmpty(), "Empty SkyTech category: " + cat);
        }
    }

    @Test
    void topIslandsComparatorAndEconomyGuardsWork() {
        Island low = new Island(1, 0, "Low", UUID.randomUUID(), IslandTemplate.CLASSIC_OAK,
                0, 0, "w", 0, 64, 0, 0, 0, 100.0, 5, 0, "BLUE", 0, 0, 0, 0, 0);
        Island mid = new Island(2, 1, "Mid", UUID.randomUUID(), IslandTemplate.CLASSIC_OAK,
                0, 0, "w", 0, 64, 0, 0, 0, 500.0, 10, 0, "BLUE", 0, 0, 0, 0, 0);
        Island high = new Island(3, 2, "High", UUID.randomUUID(), IslandTemplate.CLASSIC_OAK,
                0, 0, "w", 0, 64, 0, 0, 0, 900.0, 10, 2, "BLUE", 0, 0, 0, 0, 0);
        Island midWorth = new Island(4, 3, "MidWorth", UUID.randomUUID(), IslandTemplate.CLASSIC_OAK,
                0, 0, "w", 0, 64, 0, 0, 0, 800.0, 10, 0, "BLUE", 0, 0, 0, 0, 0);

        List<Island> sorted = List.of(low, mid, high, midWorth).stream()
                .sorted(IslandManager.TOP_COMPARATOR)
                .toList();
        assertEquals(List.of(3, 4, 2, 1), sorted.stream().map(Island::getId).toList());

        assertFalse(EconomyManager.isValidAmount(Double.NaN));
        assertFalse(EconomyManager.isValidAmount(Double.POSITIVE_INFINITY));
        assertFalse(EconomyManager.isValidAmount(-10.0));
        assertFalse(EconomyManager.isValidAmount(0.0));
        assertTrue(EconomyManager.isValidAmount(0.01));

        assertEquals(0, BankManager.getExpAtLevel(0));
        assertEquals(352, BankManager.getExpAtLevel(16));
        assertEquals(1395, BankManager.getExpAtLevel(30));
    }
}
