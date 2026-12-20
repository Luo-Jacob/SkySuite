package com.skyblockplus.storage;

import java.io.File;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.logging.Level;
import java.util.logging.Logger;

public class DatabaseManager {
    private final String jdbcUrl;
    private final Logger logger;
    private Connection connection;

    public DatabaseManager(File dbFile, Logger logger) {
        if (dbFile.getParentFile() != null && !dbFile.getParentFile().exists()) {
            dbFile.getParentFile().mkdirs();
        }
        this.jdbcUrl = "jdbc:sqlite:" + dbFile.getAbsolutePath();
        this.logger = logger;
    }

    public DatabaseManager(String jdbcUrl, Logger logger) {
        this.jdbcUrl = jdbcUrl;
        this.logger = logger;
    }

    public synchronized void init() throws SQLException {
        if (connection != null && !connection.isClosed()) {
            return;
        }
        connection = DriverManager.getConnection(jdbcUrl);
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA journal_mode=WAL;");
            st.execute("PRAGMA synchronous=NORMAL;");
            st.execute("PRAGMA busy_timeout=5000;");
            st.execute("PRAGMA foreign_keys=ON;");
            createTables(st);
        }
    }

    private void createTables(Statement st) throws SQLException {
        st.execute("""
            CREATE TABLE IF NOT EXISTS players (
                uuid TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                language TEXT DEFAULT 'auto',
                coins REAL NOT NULL DEFAULT 500.0,
                crystals INTEGER NOT NULL DEFAULT 10,
                active_title TEXT DEFAULT '',
                last_checkin_day TEXT DEFAULT '',
                checkin_streak INTEGER NOT NULL DEFAULT 0,
                island_id INTEGER DEFAULT NULL
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS islands (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                grid_index INTEGER NOT NULL UNIQUE,
                name TEXT NOT NULL,
                owner_uuid TEXT NOT NULL,
                template TEXT NOT NULL DEFAULT 'CLASSIC_OAK',
                center_x INTEGER NOT NULL,
                center_z INTEGER NOT NULL,
                home_world TEXT NOT NULL,
                home_x REAL NOT NULL,
                home_y REAL NOT NULL,
                home_z REAL NOT NULL,
                home_yaw REAL NOT NULL DEFAULT 0,
                home_pitch REAL NOT NULL DEFAULT 0,
                worth REAL NOT NULL DEFAULT 0.0,
                level INTEGER NOT NULL DEFAULT 0,
                crystal_level INTEGER NOT NULL DEFAULT 0,
                end_portal_claimed INTEGER NOT NULL DEFAULT 0,
                oneblock_count INTEGER NOT NULL DEFAULT 0,
                border_color TEXT NOT NULL DEFAULT 'BLUE',
                bank_coins REAL NOT NULL DEFAULT 0.0,
                bank_crystals INTEGER NOT NULL DEFAULT 0,
                bank_exp INTEGER NOT NULL DEFAULT 0,
                last_regen_time INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS island_members (
                island_id INTEGER NOT NULL,
                player_uuid TEXT NOT NULL,
                player_name TEXT NOT NULL,
                role TEXT NOT NULL,
                PRIMARY KEY (island_id, player_uuid)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS island_coops (
                island_id INTEGER NOT NULL,
                player_uuid TEXT NOT NULL,
                player_name TEXT NOT NULL,
                PRIMARY KEY (island_id, player_uuid)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS island_bans (
                island_id INTEGER NOT NULL,
                player_uuid TEXT NOT NULL,
                player_name TEXT NOT NULL,
                PRIMARY KEY (island_id, player_uuid)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS island_flags (
                island_id INTEGER NOT NULL,
                flag_key TEXT NOT NULL,
                flag_value TEXT NOT NULL,
                PRIMARY KEY (island_id, flag_key)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS island_upgrades (
                island_id INTEGER NOT NULL,
                upgrade_key TEXT NOT NULL,
                level INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (island_id, upgrade_key)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS island_boosters (
                island_id INTEGER NOT NULL,
                booster_key TEXT NOT NULL,
                expires_at INTEGER NOT NULL,
                PRIMARY KEY (island_id, booster_key)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS island_warps (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                island_id INTEGER NOT NULL,
                warp_name TEXT NOT NULL,
                world TEXT NOT NULL,
                x REAL NOT NULL,
                y REAL NOT NULL,
                z REAL NOT NULL,
                yaw REAL NOT NULL DEFAULT 0,
                pitch REAL NOT NULL DEFAULT 0,
                is_public INTEGER NOT NULL DEFAULT 1,
                UNIQUE (island_id, warp_name)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS island_ratings (
                island_id INTEGER NOT NULL,
                player_uuid TEXT NOT NULL,
                stars INTEGER NOT NULL,
                PRIMARY KEY (island_id, player_uuid)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS island_bank_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                island_id INTEGER NOT NULL,
                player_name TEXT NOT NULL,
                action TEXT NOT NULL,
                currency TEXT NOT NULL,
                amount REAL NOT NULL,
                timestamp INTEGER NOT NULL
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS island_missions (
                island_id INTEGER NOT NULL,
                mission_id TEXT NOT NULL,
                progress INTEGER NOT NULL DEFAULT 0,
                claimed INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (island_id, mission_id)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS island_chests (
                island_id INTEGER PRIMARY KEY,
                contents_base64 TEXT NOT NULL
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS player_tech (
                player_uuid TEXT NOT NULL,
                tech_id TEXT NOT NULL,
                unlocked_at INTEGER NOT NULL,
                PRIMARY KEY (player_uuid, tech_id)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS tech_machines (
                world TEXT NOT NULL,
                x INTEGER NOT NULL,
                y INTEGER NOT NULL,
                z INTEGER NOT NULL,
                tech_id TEXT NOT NULL,
                owner_uuid TEXT NOT NULL,
                energy INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (world, x, y, z)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS player_homes (
                player_uuid TEXT NOT NULL,
                home_name TEXT NOT NULL,
                world TEXT NOT NULL,
                x REAL NOT NULL,
                y REAL NOT NULL,
                z REAL NOT NULL,
                yaw REAL NOT NULL DEFAULT 0,
                pitch REAL NOT NULL DEFAULT 0,
                PRIMARY KEY (player_uuid, home_name)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS auctions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                seller_uuid TEXT NOT NULL,
                seller_name TEXT NOT NULL,
                item_base64 TEXT NOT NULL,
                current_bid REAL NOT NULL,
                buy_now REAL NOT NULL DEFAULT 0,
                highest_bidder_uuid TEXT DEFAULT NULL,
                highest_bidder_name TEXT DEFAULT NULL,
                expires_at INTEGER NOT NULL
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS player_titles (
                player_uuid TEXT NOT NULL,
                title_id TEXT NOT NULL,
                PRIMARY KEY (player_uuid, title_id)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS player_auth (
                uuid TEXT PRIMARY KEY,
                player_name TEXT NOT NULL,
                password_hash TEXT NOT NULL,
                salt TEXT NOT NULL,
                registered_at INTEGER NOT NULL
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS qq_bindings (
                player_uuid TEXT PRIMARY KEY,
                player_name TEXT NOT NULL,
                qq_number TEXT NOT NULL,
                bound_at INTEGER NOT NULL
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS lobby_npcs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                npc_type TEXT NOT NULL,
                display_name TEXT NOT NULL,
                world TEXT NOT NULL,
                x REAL NOT NULL,
                y REAL NOT NULL,
                z REAL NOT NULL,
                yaw REAL NOT NULL DEFAULT 0,
                pitch REAL NOT NULL DEFAULT 0
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS crate_locations (
                world TEXT NOT NULL,
                x INTEGER NOT NULL,
                y INTEGER NOT NULL,
                z INTEGER NOT NULL,
                crate_type TEXT NOT NULL,
                PRIMARY KEY (world, x, y, z)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS server_meta (
                meta_key TEXT PRIMARY KEY,
                meta_value TEXT NOT NULL
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS auction_claims (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                player_uuid TEXT NOT NULL,
                item_base64 TEXT NOT NULL,
                reason TEXT NOT NULL,
                created_at INTEGER NOT NULL
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS player_skills (
                player_uuid TEXT NOT NULL,
                skill_type TEXT NOT NULL,
                level INTEGER NOT NULL DEFAULT 1,
                xp REAL NOT NULL DEFAULT 0.0,
                PRIMARY KEY (player_uuid, skill_type)
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS pvp_stats (
                player_uuid TEXT PRIMARY KEY,
                player_name TEXT NOT NULL,
                kills INTEGER NOT NULL DEFAULT 0,
                best_streak INTEGER NOT NULL DEFAULT 0
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS crate_pending_rewards (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                player_uuid TEXT NOT NULL,
                coins REAL NOT NULL DEFAULT 0,
                crystals INTEGER NOT NULL DEFAULT 0,
                item_base64 TEXT,
                reward_name TEXT NOT NULL,
                created_at INTEGER NOT NULL
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS pvp_saved_inventories (
                player_uuid TEXT PRIMARY KEY,
                storage_base64 TEXT NOT NULL,
                armor_base64 TEXT NOT NULL,
                offhand_base64 TEXT NOT NULL,
                saved_at INTEGER NOT NULL
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS player_prefs (
                player_uuid TEXT PRIMARY KEY,
                show_scoreboard INTEGER NOT NULL DEFAULT 1,
                play_sounds INTEGER NOT NULL DEFAULT 1,
                show_broadcasts INTEGER NOT NULL DEFAULT 1,
                auto_pickup INTEGER NOT NULL DEFAULT 0
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS admin_audit_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                actor_name TEXT NOT NULL,
                action TEXT NOT NULL,
                target TEXT NOT NULL,
                detail TEXT NOT NULL,
                created_at INTEGER NOT NULL
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS island_minions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                island_id INTEGER NOT NULL,
                owner_uuid TEXT NOT NULL,
                minion_type TEXT NOT NULL,
                level INTEGER NOT NULL DEFAULT 1,
                world TEXT NOT NULL,
                x REAL NOT NULL,
                y REAL NOT NULL,
                z REAL NOT NULL,
                stored_items INTEGER NOT NULL DEFAULT 0,
                last_tick INTEGER NOT NULL
            );
        """);

        st.execute("""
            CREATE TABLE IF NOT EXISTS player_achievements (
                player_uuid TEXT NOT NULL,
                achievement_id TEXT NOT NULL,
                unlocked_at INTEGER NOT NULL,
                PRIMARY KEY (player_uuid, achievement_id)
            );
        """);

        // Safe migration for existing islands table
        try {
            st.execute("ALTER TABLE islands ADD COLUMN crystal_level INTEGER NOT NULL DEFAULT 0;");
        } catch (SQLException ignored) {
        }
        try {
            st.execute("ALTER TABLE islands ADD COLUMN end_portal_claimed INTEGER NOT NULL DEFAULT 0;");
        } catch (SQLException ignored) {
        }
        try {
            st.execute("ALTER TABLE islands ADD COLUMN oneblock_count INTEGER NOT NULL DEFAULT 0;");
        } catch (SQLException ignored) {
        }
    }

    public synchronized Connection getConnection() {
        try {
            if (connection == null || connection.isClosed()) {
                init();
            }
        } catch (SQLException e) {
            if (logger != null) {
                logger.log(Level.SEVERE, "Failed to obtain SQLite connection", e);
            }
        }
        return connection;
    }

    public File backupTo(File backupsDir, int keepCount) throws SQLException {
        if (!backupsDir.exists() && !backupsDir.mkdirs()) {
            throw new SQLException("Failed to create backups directory: " + backupsDir.getAbsolutePath());
        }
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        File out = new File(backupsDir, "skysuite-" + stamp + ".db");
        int suffix = 1;
        while (out.exists()) {
            out = new File(backupsDir, "skysuite-" + stamp + "-" + (suffix++) + ".db");
        }
        String escapedPath = out.getAbsolutePath().replace("'", "''");
        try (Connection backupConn = DriverManager.getConnection(jdbcUrl);
             Statement st = backupConn.createStatement()) {
            st.execute("PRAGMA busy_timeout=5000;");
            st.execute("VACUUM INTO '" + escapedPath + "';");
        }
        int keep = Math.max(1, keepCount);
        File[] files = backupsDir.listFiles((dir, name) ->
                (name.startsWith("skysuite-") || name.startsWith("skyblockplus-")) && name.endsWith(".db"));
        if (files != null && files.length > keep) {
            Arrays.sort(files, Comparator.comparingLong(File::lastModified));
            for (int i = 0; i < files.length - keep; i++) {
                //noinspection ResultOfMethodCallIgnored
                files[i].delete();
            }
        }
        return out;
    }

    @FunctionalInterface
    public interface SqlRunnable {
        void run(Connection conn) throws SQLException;
    }

    public synchronized boolean runInTransaction(SqlRunnable body) {
        Connection conn = getConnection();
        if (conn == null) return false;
        boolean prevAuto = true;
        try {
            prevAuto = conn.getAutoCommit();
            conn.setAutoCommit(false);
            body.run(conn);
            conn.commit();
            return true;
        } catch (SQLException e) {
            try { conn.rollback(); } catch (SQLException ignored) {}
            if (logger != null) {
                logger.log(Level.WARNING, "SQLite transaction rolled back", e);
            }
            return false;
        } finally {
            try { conn.setAutoCommit(prevAuto); } catch (SQLException ignored) {}
        }
    }

    public synchronized void logAdminAudit(String actor, String action, String target, String detail) {
        try (PreparedStatement ps = getConnection().prepareStatement(
                "INSERT INTO admin_audit_logs (actor_name, action, target, detail, created_at) VALUES (?, ?, ?, ?, ?)")) {
            ps.setString(1, actor == null ? "CONSOLE" : actor);
            ps.setString(2, action);
            ps.setString(3, target == null ? "-" : target);
            ps.setString(4, detail == null ? "" : detail);
            ps.setLong(5, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException e) {
            if (logger != null) {
                logger.log(Level.WARNING, "Failed to log admin audit entry", e);
            }
        }
    }

    public synchronized java.util.List<String> getRecentAuditLogs(int limit) {
        java.util.List<String> out = new java.util.ArrayList<>();
        try (PreparedStatement ps = getConnection().prepareStatement(
                "SELECT actor_name, action, target, detail, created_at FROM admin_audit_logs ORDER BY id DESC LIMIT ?")) {
            ps.setInt(1, Math.max(1, Math.min(50, limit)));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(String.format("&7[%s] &e%s &f-> &b%s &7(%s)",
                            rs.getString("actor_name"),
                            rs.getString("action"),
                            rs.getString("target"),
                            rs.getString("detail")));
                }
            }
        } catch (SQLException ignored) {
        }
        return out;
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException e) {
                if (logger != null) {
                    logger.log(Level.WARNING, "Error closing SQLite connection", e);
                }
            }
            connection = null;
        }
    }
}
