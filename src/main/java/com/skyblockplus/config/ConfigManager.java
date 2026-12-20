package com.skyblockplus.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Modular configuration manager for SkySuite 2.0.
 * Splits configuration into plugins/SkySuite/modules/*.yml while staying
 * 100% backward-compatible with legacy monolithic config.yml files.
 */
public class ConfigManager {
    private static final Map<String, String> SECTION_TO_MODULE = new LinkedHashMap<>();

    static {
        SECTION_TO_MODULE.put("auth", "auth.yml");
        SECTION_TO_MODULE.put("island", "island.yml");
        SECTION_TO_MODULE.put("worlds", "island.yml");
        SECTION_TO_MODULE.put("economy", "economy.yml");
        SECTION_TO_MODULE.put("market", "economy.yml");
        SECTION_TO_MODULE.put("auction", "economy.yml");
        SECTION_TO_MODULE.put("daily-checkin", "economy.yml");
        SECTION_TO_MODULE.put("skytech", "tech.yml");
        SECTION_TO_MODULE.put("lobby", "lobby_pvp.yml");
        SECTION_TO_MODULE.put("pvp-arena", "lobby_pvp.yml");
        SECTION_TO_MODULE.put("crates", "lobby_pvp.yml");
        SECTION_TO_MODULE.put("resource-world", "resource_world.yml");
        SECTION_TO_MODULE.put("performance", "performance.yml");
        SECTION_TO_MODULE.put("afk", "performance.yml");
        SECTION_TO_MODULE.put("backup", "performance.yml");
        SECTION_TO_MODULE.put("scoreboard", "performance.yml");
        SECTION_TO_MODULE.put("chat", "performance.yml");
        SECTION_TO_MODULE.put("gui", "performance.yml");
        SECTION_TO_MODULE.put("utilities", "performance.yml");
        SECTION_TO_MODULE.put("essentials-compat", "performance.yml");
    }

    private final JavaPlugin plugin;
    private FileConfiguration config;
    private final Map<String, File> moduleFiles = new LinkedHashMap<>();
    private final Map<String, YamlConfiguration> moduleConfigs = new LinkedHashMap<>();

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
        if (plugin != null) {
            plugin.saveDefaultConfig();
            reload();
        }
    }

    public void reload() {
        if (plugin == null) return;
        plugin.reloadConfig();
        this.config = plugin.getConfig();

        File modulesDir = new File(plugin.getDataFolder(), "modules");
        if (!modulesDir.exists()) {
            modulesDir.mkdirs();
        }
        moduleFiles.clear();
        moduleConfigs.clear();

        List<String> moduleNames = List.of(
                "auth.yml", "island.yml", "economy.yml", "tech.yml",
                "lobby_pvp.yml", "resource_world.yml", "performance.yml"
        );
        for (String name : moduleNames) {
            File file = new File(modulesDir, name);
            boolean existed = file.exists();
            YamlConfiguration yaml = existed ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
            moduleFiles.put(name, file);
            moduleConfigs.put(name, yaml);
        }

        // Backward-compatible migration: copy legacy sections from config.yml into modules/*.yml
        for (Map.Entry<String, String> entry : SECTION_TO_MODULE.entrySet()) {
            String section = entry.getKey();
            String modName = entry.getValue();
            ConfigurationSection legacy = config.getConfigurationSection(section);
            YamlConfiguration target = moduleConfigs.get(modName);
            if (legacy != null && target != null) {
                copyMissingKeys(legacy, target, section);
            }
        }

        // Seed sane defaults into module files so admins can edit every option cleanly
        seedDefaults();
        for (Map.Entry<String, YamlConfiguration> entry : moduleConfigs.entrySet()) {
            try {
                entry.getValue().save(moduleFiles.get(entry.getKey()));
            } catch (IOException e) {
                plugin.getLogger().warning("Failed to save module config " + entry.getKey() + ": " + e.getMessage());
            }
        }
    }

    private void copyMissingKeys(ConfigurationSection src, YamlConfiguration dst, String prefix) {
        for (String key : src.getKeys(false)) {
            String fullPath = prefix + "." + key;
            Object val = src.get(key);
            if (val instanceof ConfigurationSection sub) {
                copyMissingKeys(sub, dst, fullPath);
            } else if (!dst.contains(fullPath)) {
                dst.set(fullPath, val);
            }
        }
    }

    private void seedDefaults() {
        setDef("auth.enabled", true);
        setDef("auth.min-password-length", 6);
        setDef("auth.max-password-length", 32);
        setDef("auth.login-timeout-seconds", 120);
        setDef("auth.session-resume-seconds", 600);
        setDef("auth.max-failed-attempts", 5);
        setDef("auth.teleport-only-first-join", true);

        setDef("worlds.overworld", "skyblock_world");
        setDef("worlds.nether", "skyblock_nether");
        setDef("worlds.end", "skyblock_end");
        setDef("worlds.create-on-startup", true);

        setDef("island.spacing", 400);
        setDef("island.base-radius", 32);
        setDef("island.spawn-y", 100);
        setDef("island.base-team-limit", 4);
        setDef("island.base-warp-limit", 3);
        setDef("island.base-bank-limit", 100000.0);
        setDef("island.max-islands-per-player", 2);
        setDef("island.crystal-level-base-cost", 2);
        setDef("island.crystal-level-step-cost", 1);
        setDef("island.nether-unlock-level", 100);
        setDef("island.end-portal-unlock-level", 200);
        setDef("island.default-border-color", "BLUE");
        setDef("island.void-teleport-default", true);
        setDef("island.regen-cooldown-seconds", 300);
        setDef("island.give-tech-guide-on-create", true);

        setDef("economy.prefer-vault", true);
        setDef("economy.starting-coins", 500.0);
        setDef("economy.starting-crystals", 10);
        setDef("economy.pay-tax-rate", 0.05);
        setDef("economy.pay-min-amount", 1.0);
        setDef("market.enabled", true);
        setDef("auction.enabled", true);
        setDef("auction.duration-hours", 168);
        setDef("auction.max-listings", 10);
        setDef("auction.min-bid-increment-percent", 0.10);
        setDef("auction.min-bid-increment-flat", 10.0);
        setDef("auction.tax-rate", 0.05);
        setDef("daily-checkin.enabled", true);
        setDef("daily-checkin.reward-coins", 100.0);
        setDef("daily-checkin.streak-bonus-coins", 20.0);
        setDef("daily-checkin.max-streak-bonus-coins", 200.0);
        setDef("daily-checkin.reward-crystals", 2);

        setDef("skytech.enabled", true);
        setDef("skytech.tick-interval-ticks", 20);
        setDef("skytech.require-research", true);
        setDef("skytech.coal-generator-consumes-fuel", false);

        setDef("lobby.world", "skyblock_lobby");
        setDef("lobby.x", 0.5);
        setDef("lobby.y", 100.0);
        setDef("lobby.z", 0.5);
        setDef("lobby.yaw", 0.0);
        setDef("lobby.pitch", 0.0);
        setDef("lobby.protect-radius", 64);
        setDef("lobby.teleport-first-join", true);
        setDef("lobby.auto-build-on-startup", true);
        setDef("crates.enabled", true);
        setDef("pvp-arena.enabled", true);
        setDef("pvp-arena.auto-build-on-startup", true);
        setDef("pvp-arena.world-name", "skyblock_pvp");
        setDef("pvp-arena.radius", 40);
        setDef("pvp-arena.keep-inventory", true);
        setDef("pvp-arena.fair-kit-enabled", false);
        setDef("pvp-arena.kill-reward-coins", 50.0);
        setDef("pvp-arena.kill-reward-crystals", 1);
        setDef("pvp-arena.kill-cooldown-seconds", 120);

        setDef("resource-world.enabled", true);
        setDef("resource-world.world-name", "skyblock_resource");
        setDef("resource-world.required-island-level", 50);
        setDef("resource-world.border-size", 10000.0);
        setDef("resource-world.reset-interval-days", 7);

        setDef("gui.play-sounds", true);
        setDef("gui.shift-f-open-menu", true);
        setDef("gui.give-menu-item", true);
        setDef("utilities.fly-in-resource-world", false);
        setDef("utilities.heal-cooldown-seconds", 60);
        setDef("utilities.feed-cooldown-seconds", 60);
        setDef("scoreboard.enabled", true);
        setDef("scoreboard.update-ticks", 20);
        setDef("chat.enabled", true);
        setDef("chat.show-dimension", true);
        setDef("chat.show-title", true);
        setDef("chat.show-island-level", true);
        setDef("essentials-compat.auto-detect-essentials", true);
        setDef("essentials-compat.register-standalone-utility-commands", true);
        setDef("backup.enabled", true);
        setDef("backup.interval-hours", 24);
        setDef("backup.keep-count", 7);
        setDef("performance.clear-drops-enabled", true);
        setDef("performance.clear-drops-interval-minutes", 10);
        setDef("performance.max-mobs-per-chunk", 40);
        setDef("afk.enabled", true);
        setDef("afk.timeout-minutes", 15);
        setDef("afk.warn-before-seconds", 60);
        setDef("afk.bypass-ops", true);
    }

    private void setDef(String path, Object val) {
        YamlConfiguration mod = moduleFor(path);
        if (mod != null && !mod.contains(path)) {
            mod.set(path, val);
        }
    }

    private String moduleNameFor(String path) {
        if (path == null) return null;
        int dot = path.indexOf('.');
        String top = dot > 0 ? path.substring(0, dot) : path;
        return SECTION_TO_MODULE.get(top);
    }

    private YamlConfiguration moduleFor(String path) {
        String name = moduleNameFor(path);
        return name != null ? moduleConfigs.get(name) : null;
    }

    private boolean getBool(String path, boolean def) {
        YamlConfiguration mod = moduleFor(path);
        if (mod != null && mod.contains(path)) return mod.getBoolean(path, def);
        return config != null ? config.getBoolean(path, def) : def;
    }

    private int getIntVal(String path, int def) {
        YamlConfiguration mod = moduleFor(path);
        if (mod != null && mod.contains(path)) return mod.getInt(path, def);
        return config != null ? config.getInt(path, def) : def;
    }

    private double getDoubleVal(String path, double def) {
        YamlConfiguration mod = moduleFor(path);
        if (mod != null && mod.contains(path)) return mod.getDouble(path, def);
        return config != null ? config.getDouble(path, def) : def;
    }

    private String getStr(String path, String def) {
        YamlConfiguration mod = moduleFor(path);
        if (mod != null && mod.contains(path)) return mod.getString(path, def);
        return config != null ? config.getString(path, def) : def;
    }

    public boolean getEffectiveBoolean(String path, boolean def) { return getBool(path, def); }
    public double getEffectiveDouble(String path, double def) { return getDoubleVal(path, def); }

    public FileConfiguration raw() {
        return config;
    }

    public void setAndSave(String path, Object value) {
        if (plugin == null) return;
        String modName = moduleNameFor(path);
        if (modName != null && moduleConfigs.containsKey(modName)) {
            YamlConfiguration mod = moduleConfigs.get(modName);
            mod.set(path, value);
            try {
                mod.save(moduleFiles.get(modName));
            } catch (IOException e) {
                plugin.getLogger().warning("Failed to save " + modName + ": " + e.getMessage());
            }
            return;
        }
        plugin.getConfig().set(path, value);
        plugin.saveConfig();
        this.config = plugin.getConfig();
    }

    public String getDefaultLanguage() { return config.getString("language.default", "auto"); }
    public boolean isAllowPlayerLanguageSwitch() { return config.getBoolean("language.allow-player-switch", true); }
    public boolean isPlaySounds() { return getBool("gui.play-sounds", true); }
    public boolean isShiftFOpenMenu() { return getBool("gui.shift-f-open-menu", true); }
    public boolean isGiveMenuItem() { return getBool("gui.give-menu-item", true); }

    // Auth
    public boolean isAuthEnabled() { return getBool("auth.enabled", true); }
    public int getMinPasswordLength() { return Math.max(4, getIntVal("auth.min-password-length", 6)); }
    public int getMaxPasswordLength() { return Math.max(8, getIntVal("auth.max-password-length", 32)); }
    public int getLoginTimeoutSeconds() { return Math.max(15, getIntVal("auth.login-timeout-seconds", 120)); }
    public int getSessionResumeSeconds() { return Math.max(0, getIntVal("auth.session-resume-seconds", 600)); }
    public int getMaxFailedAttempts() { return Math.max(1, getIntVal("auth.max-failed-attempts", 5)); }
    public boolean isTeleportOnlyFirstJoin() { return getBool("auth.teleport-only-first-join", true); }

    // Utilities
    public boolean isFlyInResourceWorld() { return getBool("utilities.fly-in-resource-world", false); }
    public int getHealCooldownSeconds() { return Math.max(0, getIntVal("utilities.heal-cooldown-seconds", 60)); }
    public int getFeedCooldownSeconds() { return Math.max(0, getIntVal("utilities.feed-cooldown-seconds", 60)); }

    // Lobby
    public String getLobbyWorld() { return getStr("lobby.world", "skyblock_lobby"); }
    public double getLobbyX() { return getDoubleVal("lobby.x", 0.5); }
    public double getLobbyY() { return getDoubleVal("lobby.y", 100.0); }
    public double getLobbyZ() { return getDoubleVal("lobby.z", 0.5); }
    public float getLobbyYaw() { return (float) getDoubleVal("lobby.yaw", 0.0); }
    public float getLobbyPitch() { return (float) getDoubleVal("lobby.pitch", 0.0); }
    public int getLobbyProtectRadius() { return Math.max(0, getIntVal("lobby.protect-radius", 64)); }
    public boolean isLobbyTeleportFirstJoin() { return getBool("lobby.teleport-first-join", true); }
    public boolean isLobbyAutoBuildOnStartup() { return getBool("lobby.auto-build-on-startup", true); }

    // Worlds
    public String getOverworldName() { return getStr("worlds.overworld", "skyblock_world"); }
    public String getNetherName() { return getStr("worlds.nether", "skyblock_nether"); }
    public String getEndName() { return getStr("worlds.end", "skyblock_end"); }
    public boolean isCreateWorldsOnStartup() { return getBool("worlds.create-on-startup", true); }

    // Island
    public int getIslandSpacing() { return Math.max(100, getIntVal("island.spacing", 400)); }
    public int getBaseRadius() { return Math.max(16, getIntVal("island.base-radius", 32)); }
    public int getSpawnY() { return getIntVal("island.spawn-y", 100); }
    public int getBaseTeamLimit() { return Math.max(1, getIntVal("island.base-team-limit", 4)); }
    public int getBaseWarpLimit() { return Math.max(1, getIntVal("island.base-warp-limit", 3)); }
    public double getBaseBankLimit() { return Math.max(1000.0, getDoubleVal("island.base-bank-limit", 100000.0)); }
    public int getMaxIslandsPerPlayer() { return Math.max(1, getIntVal("island.max-islands-per-player", 2)); }
    public int getCrystalLevelBaseCost() { return Math.max(1, getIntVal("island.crystal-level-base-cost", 2)); }
    public int getCrystalLevelStepCost() { return Math.max(0, getIntVal("island.crystal-level-step-cost", 1)); }
    public int getNetherUnlockLevel() { return Math.max(0, getIntVal("island.nether-unlock-level", 100)); }
    public int getEndPortalUnlockLevel() { return Math.max(0, getIntVal("island.end-portal-unlock-level", 200)); }
    public String getDefaultBorderColor() { return getStr("island.default-border-color", "BLUE"); }
    public boolean isVoidTeleportDefault() { return getBool("island.void-teleport-default", true); }
    public int getRegenCooldownSeconds() { return Math.max(0, getIntVal("island.regen-cooldown-seconds", 300)); }
    public boolean isGiveTechGuideOnCreate() { return getBool("island.give-tech-guide-on-create", true); }

    // Resource World
    public boolean isResourceWorldEnabled() { return getBool("resource-world.enabled", true); }
    public String getResourceWorldName() { return getStr("resource-world.world-name", "skyblock_resource"); }
    public int getResourceWorldRequiredLevel() { return Math.max(0, getIntVal("resource-world.required-island-level", 50)); }
    public double getResourceWorldBorderSize() { return Math.max(100.0, getDoubleVal("resource-world.border-size", 10000.0)); }
    public int getResourceWorldResetDays() { return Math.max(1, getIntVal("resource-world.reset-interval-days", 7)); }

    // Crates
    public boolean isCratesEnabled() { return getBool("crates.enabled", true); }

    // PvP Arena
    public boolean isPvpArenaEnabled() { return getBool("pvp-arena.enabled", true); }
    public boolean isPvpAutoBuildOnStartup() { return getBool("pvp-arena.auto-build-on-startup", true); }
    public String getPvpArenaWorldName() { return getStr("pvp-arena.world-name", "skyblock_pvp"); }
    public int getPvpArenaRadius() { return Math.max(5, getIntVal("pvp-arena.radius", 40)); }
    public boolean isPvpArenaKeepInventory() { return getBool("pvp-arena.keep-inventory", true); }
    public boolean isPvpFairKitEnabled() { return getBool("pvp-arena.fair-kit-enabled", false); }
    public double getPvpKillRewardCoins() { return Math.max(0.0, getDoubleVal("pvp-arena.kill-reward-coins", 50.0)); }
    public int getPvpKillRewardCrystals() { return Math.max(0, getIntVal("pvp-arena.kill-reward-crystals", 1)); }
    public int getPvpKillCooldownSeconds() { return Math.max(0, getIntVal("pvp-arena.kill-cooldown-seconds", 120)); }

    // Economy
    public boolean isPreferVault() { return getBool("economy.prefer-vault", true); }
    public double getStartingCoins() { return getDoubleVal("economy.starting-coins", 500.0); }
    public int getStartingCrystals() { return getIntVal("economy.starting-crystals", 10); }
    public double getPayTaxRate() { return Math.max(0.0, Math.min(0.9, getDoubleVal("economy.pay-tax-rate", 0.05))); }
    public double getPayMinAmount() { return Math.max(0.01, getDoubleVal("economy.pay-min-amount", 1.0)); }

    // Daily Checkin
    public boolean isDailyCheckinEnabled() { return getBool("daily-checkin.enabled", true); }
    public double getCheckinRewardCoins() { return getDoubleVal("daily-checkin.reward-coins", 100.0); }
    public double getCheckinStreakBonusCoins() { return getDoubleVal("daily-checkin.streak-bonus-coins", 20.0); }
    public double getCheckinMaxStreakBonusCoins() { return getDoubleVal("daily-checkin.max-streak-bonus-coins", 200.0); }
    public int getCheckinRewardCrystals() { return getIntVal("daily-checkin.reward-crystals", 2); }

    // Auction & Market
    public boolean isAuctionEnabled() { return getBool("auction.enabled", true); }
    public int getAuctionDurationHours() { return Math.max(1, getIntVal("auction.duration-hours", 168)); }
    public int getAuctionMaxListings() { return Math.max(1, getIntVal("auction.max-listings", 10)); }
    public double getAuctionMinBidIncrementPercent() { return getDoubleVal("auction.min-bid-increment-percent", 0.10); }
    public double getAuctionMinBidIncrementFlat() { return getDoubleVal("auction.min-bid-increment-flat", 10.0); }
    public double getAuctionTaxRate() { return Math.min(1.0, Math.max(0.0, getDoubleVal("auction.tax-rate", 0.05))); }
    public boolean isMarketEnabled() { return getBool("market.enabled", true); }

    // Scoreboard & Chat
    public boolean isScoreboardEnabled() { return getBool("scoreboard.enabled", true); }
    public int getScoreboardUpdateTicks() { return Math.max(10, getIntVal("scoreboard.update-ticks", 20)); }
    public boolean isChatEnabled() { return getBool("chat.enabled", true); }
    public boolean isChatShowDimension() { return getBool("chat.show-dimension", true); }
    public boolean isChatShowTitle() { return getBool("chat.show-title", true); }
    public boolean isChatShowIslandLevel() { return getBool("chat.show-island-level", true); }

    // Essentials Compat
    public boolean isAutoDetectEssentials() { return getBool("essentials-compat.auto-detect-essentials", true); }
    public boolean isRegisterStandaloneUtilityCommands() { return getBool("essentials-compat.register-standalone-utility-commands", true); }

    // SkyTech
    public boolean isSkyTechEnabled() { return getBool("skytech.enabled", true); }
    public int getSkyTechTickIntervalTicks() { return Math.max(5, getIntVal("skytech.tick-interval-ticks", 20)); }
    public boolean isSkyTechRequireResearch() { return getBool("skytech.require-research", true); }
    public boolean isCoalGeneratorConsumesFuel() { return getBool("skytech.coal-generator-consumes-fuel", false); }

    // Backup
    public boolean isBackupEnabled() { return getBool("backup.enabled", true); }
    public int getBackupIntervalHours() { return Math.max(1, getIntVal("backup.interval-hours", 24)); }
    public int getBackupKeepCount() { return Math.max(1, getIntVal("backup.keep-count", 7)); }

    // Performance
    public boolean isClearDropsEnabled() { return getBool("performance.clear-drops-enabled", true); }
    public int getClearDropsIntervalMinutes() { return Math.max(1, getIntVal("performance.clear-drops-interval-minutes", 10)); }
    public int getMaxMobsPerChunk() { return Math.max(0, getIntVal("performance.max-mobs-per-chunk", 40)); }

    // AFK Protection
    public boolean isAfkEnabled() { return getBool("afk.enabled", true); }
    public int getAfkTimeoutMinutes() { return Math.max(1, getIntVal("afk.timeout-minutes", 15)); }
    public int getAfkWarnBeforeSeconds() { return Math.max(0, getIntVal("afk.warn-before-seconds", 60)); }
    public boolean isAfkBypassOps() { return getBool("afk.bypass-ops", true); }
}
