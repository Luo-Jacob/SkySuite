package com.skyblockplus.auth;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.net.InetSocketAddress;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class AuthManager {
    private record SessionRecord(String ip, long expiresAt) {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int ITERATIONS = 65536;
    private static final int KEY_LENGTH = 256;

    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final LangManager lang;
    private final DatabaseManager db;
    private final Set<UUID> loggedIn = ConcurrentHashMap.newKeySet();
    private final Map<UUID, BukkitTask> timeoutTasks = new ConcurrentHashMap<>();
    private final Map<UUID, SessionRecord> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> failedAttempts = new ConcurrentHashMap<>();
    private final Map<String, Long> lockoutUntil = new ConcurrentHashMap<>();
    private final Set<UUID> inFlightAuth = ConcurrentHashMap.newKeySet();

    public AuthManager(SkyBlockPlusPlugin plugin, ConfigManager config, LangManager lang, DatabaseManager db) {
        this.plugin = plugin;
        this.config = config;
        this.lang = lang;
        this.db = db;
    }

    public void cleanupExpired() {
        long now = System.currentTimeMillis();
        sessions.entrySet().removeIf(e -> e.getValue().expiresAt() < now);
        lockoutUntil.entrySet().removeIf(e -> e.getValue() < now);
    }

    public boolean isAuthenticated(Player player) {
        return !config.isAuthEnabled() || loggedIn.contains(player.getUniqueId());
    }

    public boolean isRegistered(UUID uuid) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT 1 FROM player_auth WHERE uuid=?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            return false;
        }
    }

    private String getIp(Player player) {
        InetSocketAddress addr = player.getAddress();
        return (addr != null && addr.getAddress() != null) ? addr.getAddress().getHostAddress() : "";
    }

    public boolean tryResumeSession(Player player) {
        int sec = config.getSessionResumeSeconds();
        if (sec <= 0 || !isRegistered(player.getUniqueId())) return false;
        SessionRecord rec = sessions.get(player.getUniqueId());
        if (rec == null || rec.expiresAt() < System.currentTimeMillis()) return false;
        String ip = getIp(player);
        if (!ip.isEmpty() && ip.equals(rec.ip())) {
            loggedIn.add(player.getUniqueId());
            cancelTimeout(player.getUniqueId());
            lang.sendMessage(player, "messages.auth-session-resumed");
            onLoginSuccess(player);
            return true;
        }
        return false;
    }

    public void onJoin(Player player) {
        if (!config.isAuthEnabled()) {
            loggedIn.add(player.getUniqueId());
            onLoginSuccess(player);
            return;
        }
        loggedIn.remove(player.getUniqueId());
        cancelTimeout(player.getUniqueId());
        failedAttempts.remove(player.getUniqueId());

        if (tryResumeSession(player)) {
            return;
        }

        if (isRegistered(player.getUniqueId())) {
            lang.sendMessage(player, "messages.auth-please-login");
        } else {
            lang.sendMessage(player, "messages.auth-please-register");
        }

        long delayTicks = config.getLoginTimeoutSeconds() * 20L;
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && !isAuthenticated(player)) {
                player.kick(lang.component(player, "messages.auth-timeout-kick"));
            }
        }, delayTicks);
        timeoutTasks.put(player.getUniqueId(), task);
    }

    public void onQuit(Player player) {
        UUID uuid = player.getUniqueId();
        if (loggedIn.remove(uuid) && config.getSessionResumeSeconds() > 0) {
            String ip = getIp(player);
            if (!ip.isEmpty()) {
                sessions.put(uuid, new SessionRecord(ip, System.currentTimeMillis() + config.getSessionResumeSeconds() * 1000L));
            }
        }
        cancelTimeout(uuid);
        failedAttempts.remove(uuid);
        if (plugin.getGuiListener() != null) {
            plugin.getGuiListener().clearWelcomeSession(uuid);
        }
    }

    public boolean register(Player player, String password, String confirm) {
        if (!config.isAuthEnabled()) return true;
        if (isAuthenticated(player)) {
            lang.sendMessage(player, "messages.auth-already-logged-in");
            return false;
        }
        if (isRegistered(player.getUniqueId())) {
            lang.sendMessage(player, "messages.auth-already-registered");
            return false;
        }
        if (!password.equals(confirm)) {
            lang.sendMessage(player, "messages.auth-password-mismatch");
            return false;
        }
        if (password.length() < config.getMinPasswordLength() || password.length() > config.getMaxPasswordLength()) {
            lang.sendMessage(player, "messages.auth-password-length", config.getMinPasswordLength(), config.getMaxPasswordLength());
            return false;
        }

        UUID uuid = player.getUniqueId();
        if (!inFlightAuth.add(uuid)) return false;
        String name = player.getName();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String salt = generateSalt();
            String hash = hashPassword(password, salt);
            boolean ok = false;
            try (PreparedStatement ps = db.getConnection().prepareStatement("""
                    INSERT INTO player_auth (uuid, player_name, password_hash, salt, registered_at)
                    VALUES (?, ?, ?, ?, ?)
                    """)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, name);
                ps.setString(3, hash);
                ps.setString(4, salt);
                ps.setLong(5, System.currentTimeMillis());
                ok = ps.executeUpdate() > 0;
            } catch (SQLException e) {
                plugin.getLogger().warning("Failed to register " + name + ": " + e.getMessage());
            }
            boolean registered = ok;
            Bukkit.getScheduler().runTask(plugin, () -> {
                inFlightAuth.remove(uuid);
                if (!registered || !player.isOnline() || isAuthenticated(player)) return;
                loggedIn.add(uuid);
                cancelTimeout(uuid);
                lang.sendMessage(player, "messages.auth-registered");
                onLoginSuccess(player);
            });
        });
        return true;
    }

    public boolean login(Player player, String password) {
        if (!config.isAuthEnabled()) return true;
        if (isAuthenticated(player)) {
            lang.sendMessage(player, "messages.auth-already-logged-in");
            return false;
        }
        UUID uuid = player.getUniqueId();
        String ip = player.getAddress() != null && player.getAddress().getAddress() != null
                ? player.getAddress().getAddress().getHostAddress() : "";
        String rateKey = uuid + ":" + ip;
        Long locked = lockoutUntil.get(rateKey);
        if (locked != null && locked > System.currentTimeMillis()) {
            long rem = Math.max(1L, (locked - System.currentTimeMillis()) / 1000L);
            player.sendMessage(lang.component("&cToo many failed attempts. Try again in " + rem + "s."));
            return false;
        }
        if (!inFlightAuth.add(uuid)) return false;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String storedHash = null;
            String storedSalt = null;
            try (PreparedStatement ps = db.getConnection().prepareStatement(
                    "SELECT password_hash, salt FROM player_auth WHERE uuid=?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        storedHash = rs.getString("password_hash");
                        storedSalt = rs.getString("salt");
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().warning("Failed to query auth for " + uuid + ": " + e.getMessage());
            }
            if (storedHash == null || storedSalt == null) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    inFlightAuth.remove(uuid);
                    if (player.isOnline() && !isAuthenticated(player)) {
                        lang.sendMessage(player, "messages.auth-not-registered");
                    }
                });
                return;
            }
            boolean match = verifyPassword(password, storedSalt, storedHash);
            Bukkit.getScheduler().runTask(plugin, () -> {
                inFlightAuth.remove(uuid);
                if (!player.isOnline() || isAuthenticated(player)) return;
                if (!match) {
                    int fails = failedAttempts.merge(uuid, 1, Integer::sum);
                    if (fails >= config.getMaxFailedAttempts()) {
                        failedAttempts.remove(uuid);
                        lockoutUntil.put(rateKey, System.currentTimeMillis() + 5 * 60_000L);
                        for (Player op : Bukkit.getOnlinePlayers()) {
                            if (op.isOp()) {
                                op.sendMessage(lang.component("&c[Security] Brute-force lockout triggered for " + player.getName() + " (" + ip + ")"));
                            }
                        }
                        player.kick(lang.component(player, "messages.auth-too-many-failures"));
                    } else {
                        lang.sendMessage(player, "messages.auth-wrong-password");
                    }
                    return;
                }
                failedAttempts.remove(uuid);
                loggedIn.add(uuid);
                cancelTimeout(uuid);
                lang.sendMessage(player, "messages.auth-logged-in");
                onLoginSuccess(player);
            });
        });
        return true;
    }

    public boolean changePassword(Player player, String oldPassword, String newPassword) {
        if (!isRegistered(player.getUniqueId())) {
            lang.sendMessage(player, "messages.auth-not-registered");
            return false;
        }
        if (newPassword.length() < config.getMinPasswordLength() || newPassword.length() > config.getMaxPasswordLength()) {
            lang.sendMessage(player, "messages.auth-password-length", config.getMinPasswordLength(), config.getMaxPasswordLength());
            return false;
        }
        String storedHash = null;
        String storedSalt = null;
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT password_hash, salt FROM player_auth WHERE uuid=?")) {
            ps.setString(1, player.getUniqueId().toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    storedHash = rs.getString("password_hash");
                    storedSalt = rs.getString("salt");
                }
            }
        } catch (SQLException ignored) {
        }
        if (storedHash == null || !verifyPassword(oldPassword, storedSalt, storedHash)) {
            lang.sendMessage(player, "messages.auth-wrong-old-password");
            return false;
        }
        String newSalt = generateSalt();
        String newHash = hashPassword(newPassword, newSalt);
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "UPDATE player_auth SET password_hash=?, salt=? WHERE uuid=?")) {
            ps.setString(1, newHash);
            ps.setString(2, newSalt);
            ps.setString(3, player.getUniqueId().toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            return false;
        }
        sessions.remove(player.getUniqueId());
        lang.sendMessage(player, "messages.auth-password-changed");
        return true;
    }

    private void onLoginSuccess(Player player) {
        if (plugin.getGuiListener() != null) {
            plugin.getGuiListener().ensureMenuItem(player);
            plugin.getGuiListener().sendWelcomeGuide(player);
        }
    }

    private void cancelTimeout(UUID uuid) {
        BukkitTask task = timeoutTasks.remove(uuid);
        if (task != null) task.cancel();
    }

    public static String generateSalt() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    public static String hashPassword(String password, String base64Salt) {
        try {
            byte[] salt = Base64.getDecoder().decode(base64Salt);
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] hash = skf.generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(hash);
        } catch (Exception e) {
            throw new IllegalStateException("PBKDF2 hashing failed", e);
        }
    }

    public static boolean verifyPassword(String password, String base64Salt, String expectedHash) {
        String actual = hashPassword(password, base64Salt);
        return MessageDigest.isEqual(
                actual.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                expectedHash.getBytes(java.nio.charset.StandardCharsets.UTF_8)
        );
    }
}
