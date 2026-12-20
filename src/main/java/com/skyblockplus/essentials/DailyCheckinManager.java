package com.skyblockplus.essentials;

import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.storage.DatabaseManager;
import org.bukkit.entity.Player;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.UUID;

public class DailyCheckinManager {
    private final ConfigManager config;
    private final LangManager lang;
    private final EconomyManager economy;
    private final DatabaseManager db;

    public DailyCheckinManager(ConfigManager config, LangManager lang, EconomyManager economy, DatabaseManager db) {
        this.config = config;
        this.lang = lang;
        this.economy = economy;
        this.db = db;
    }

    public record CheckinStatus(boolean checkedInToday, int streak) {}

    public CheckinStatus getStatus(UUID uuid) {
        String today = LocalDate.now().toString();
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT last_checkin_day, checkin_streak FROM players WHERE uuid=?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String lastDay = rs.getString("last_checkin_day");
                    int streak = rs.getInt("checkin_streak");
                    return new CheckinStatus(today.equals(lastDay), streak);
                }
            }
        } catch (SQLException ignored) {
        }
        return new CheckinStatus(false, 0);
    }

    public boolean checkin(Player player) {
        if (!config.isDailyCheckinEnabled()) return false;
        String today = LocalDate.now().toString();
        String yesterday = LocalDate.now().minusDays(1).toString();
        String lastDay = "";
        int streak = 0;

        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT last_checkin_day, checkin_streak FROM players WHERE uuid=?")) {
            ps.setString(1, player.getUniqueId().toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    lastDay = rs.getString("last_checkin_day");
                    streak = rs.getInt("checkin_streak");
                }
            }
        } catch (SQLException ignored) {
        }

        if (today.equals(lastDay)) {
            lang.sendMessage(player, "messages.checkin-already");
            return false;
        }
        int newStreak = yesterday.equals(lastDay) ? streak + 1 : 1;
        double coins = calculateCheckinReward(
                config.getCheckinRewardCoins(),
                config.getCheckinStreakBonusCoins(),
                config.getCheckinMaxStreakBonusCoins(),
                newStreak
        );
        int crystals = config.getCheckinRewardCrystals();

        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "UPDATE players SET last_checkin_day=?, checkin_streak=? WHERE uuid=?")) {
            ps.setString(1, today);
            ps.setInt(2, newStreak);
            ps.setString(3, player.getUniqueId().toString());
            if (ps.executeUpdate() <= 0) return false;
        } catch (SQLException e) {
            java.util.logging.Logger.getLogger("SkySuite").warning("Failed to persist daily checkin for " + player.getName() + ": " + e.getMessage());
            return false;
        }
        economy.depositCoins(player, coins);
        economy.addCrystals(player.getUniqueId(), crystals);
        lang.sendMessage(player, "messages.checkin-success", newStreak, coins, crystals);
        return true;
    }

    public static double calculateCheckinReward(double base, double perDayBonus, double maxBonus, int streak) {
        double bonus = Math.min(maxBonus, Math.max(0, streak - 1) * perDayBonus);
        return Math.round((base + bonus) * 100.0) / 100.0;
    }
}
