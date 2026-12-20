package com.skyblockplus;

import com.skyblockplus.auth.AuthManager;
import com.skyblockplus.island.Island;
import com.skyblockplus.island.IslandManager;
import com.skyblockplus.island.IslandTemplate;
import com.skyblockplus.util.AfkManager;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AuthAndQQTest {
    @Test
    void pbkdf2PasswordHashVerifiesCorrectly() {
        String salt = AuthManager.generateSalt();
        String hash = AuthManager.hashPassword("SkySuite2026!", salt);
        assertTrue(AuthManager.verifyPassword("SkySuite2026!", salt, hash));
        assertFalse(AuthManager.verifyPassword("WrongPass", salt, hash));
    }

    @Test
    void combinedIslandLevelAndCrystalCostWork() {
        Island island = new Island(1, 0, "Test", UUID.randomUUID(), IslandTemplate.CLASSIC_OAK,
                0, 0, "skyblock_world", 0, 100, 0, 0, 0,
                500.0, 10, 41, "BLUE", 0, 0, 0, 0, 0);
        assertEquals(51, island.getLevel());
        assertEquals(2, IslandManager.calculateCrystalLevelCost(0, 2, 1));
        assertEquals(5, IslandManager.calculateCrystalLevelCost(3, 2, 1));
    }

    @Test
    void afkStateEvaluationWorksCorrectly() {
        long timeoutMs = 15L * 60_000L;
        long warnBeforeMs = 60_000L;
        assertEquals(AfkManager.AfkState.ACTIVE, AfkManager.evaluateAfkState(0L, timeoutMs, warnBeforeMs));
        assertEquals(AfkManager.AfkState.ACTIVE, AfkManager.evaluateAfkState(timeoutMs - warnBeforeMs - 1L, timeoutMs, warnBeforeMs));
        assertEquals(AfkManager.AfkState.WARN, AfkManager.evaluateAfkState(timeoutMs - warnBeforeMs, timeoutMs, warnBeforeMs));
        assertEquals(AfkManager.AfkState.WARN, AfkManager.evaluateAfkState(timeoutMs - 1L, timeoutMs, warnBeforeMs));
        assertEquals(AfkManager.AfkState.KICK, AfkManager.evaluateAfkState(timeoutMs, timeoutMs, warnBeforeMs));
        assertEquals(AfkManager.AfkState.ACTIVE, AfkManager.evaluateAfkState(timeoutMs - 1L, timeoutMs, 0L));
        assertEquals(AfkManager.AfkState.ACTIVE, AfkManager.evaluateAfkState(0L, 60_000L, 60_000L));
    }
}
