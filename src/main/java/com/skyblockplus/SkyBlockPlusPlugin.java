package com.skyblockplus;

import com.skyblockplus.auth.AuthListener;
import com.skyblockplus.auth.AuthManager;
import com.skyblockplus.command.*;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.enchants.CustomEnchantListener;
import com.skyblockplus.enchants.CustomEnchantManager;
import com.skyblockplus.essentials.*;
import com.skyblockplus.gui.GuiListener;
import com.skyblockplus.gui.GuiManager;
import com.skyblockplus.island.IslandManager;
import com.skyblockplus.island.IslandProtectionListener;
import com.skyblockplus.island.OneBlockListener;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.lobby.CrateManager;
import com.skyblockplus.lobby.LobbyManager;
import com.skyblockplus.lobby.NpcManager;
import com.skyblockplus.lobby.PvpArenaManager;
import com.skyblockplus.progression.*;
import com.skyblockplus.resource.ResourceWorldManager;
import com.skyblockplus.skills.SkillListener;
import com.skyblockplus.skills.SkillManager;
import com.skyblockplus.storage.DatabaseManager;
import com.skyblockplus.tech.TechListener;
import com.skyblockplus.tech.TechMachineManager;
import com.skyblockplus.tech.TechManager;
import com.skyblockplus.util.AfkManager;
import com.skyblockplus.util.PerformanceManager;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.sql.SQLException;

public class SkyBlockPlusPlugin extends JavaPlugin {
    private ConfigManager configManager;
    private LangManager langManager;
    private DatabaseManager databaseManager;
    private AuthManager authManager;
    private LobbyManager lobbyManager;
    private NpcManager npcManager;
    private CrateManager crateManager;
    private PvpArenaManager pvpArenaManager;
    private ResourceWorldManager resourceWorldManager;
    private EconomyManager economyManager;
    private DailyCheckinManager dailyCheckinManager;
    private MarketManager marketManager;
    private AuctionManager auctionManager;
    private TradeManager tradeManager;
    private UtilityManager utilityManager;
    private ScoreboardManager scoreboardManager;
    private IslandManager islandManager;
    private UpgradeManager upgradeManager;
    private BoosterManager boosterManager;
    private MissionManager missionManager;
    private BankManager bankManager;
    private IslandChestManager islandChestManager;
    private WarpManager warpManager;
    private TechManager techManager;
    private TechMachineManager techMachineManager;
    private SkillManager skillManager;
    private CustomEnchantManager customEnchantManager;
    private CustomEnchantListener customEnchantListener;
    private GuiManager guiManager;
    private GuiListener guiListener;
    private AuthListener authListener;
    private PerformanceManager performanceManager;
    private AfkManager afkManager;
    private PlayerPrefsManager playerPrefsManager;
    private ChestShopManager chestShopManager;
    private RedPacketManager redPacketManager;
    private com.skyblockplus.island.IslandSnapshotManager islandSnapshotManager;
    private com.skyblockplus.gameplay.MobStackManager mobStackManager;
    private com.skyblockplus.gameplay.MinionManager minionManager;
    private com.skyblockplus.gameplay.WorldBossManager worldBossManager;
    private com.skyblockplus.gameplay.FishingCodexManager fishingCodexManager;
    private com.skyblockplus.gameplay.AchievementManager achievementManager;
    private BukkitTask backupTask;

    @Override
    public void onEnable() {
        migrateLegacyDataFolder();
        this.configManager = new ConfigManager(this);
        this.langManager = new LangManager(this, configManager);
        this.databaseManager = new DatabaseManager(new File(getDataFolder(), "skyblockplus.db"), getLogger());
        try {
            this.databaseManager.init();
        } catch (SQLException e) {
            getLogger().severe("Failed to initialize SQLite database: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.authManager = new AuthManager(this, configManager, langManager, databaseManager);
        this.lobbyManager = new LobbyManager(this, configManager, langManager, databaseManager);
        this.npcManager = new NpcManager(this, langManager, databaseManager);
        this.crateManager = new CrateManager(this, configManager, langManager, databaseManager);
        this.pvpArenaManager = new PvpArenaManager(this, configManager, langManager, databaseManager);
        this.resourceWorldManager = new ResourceWorldManager(this, configManager, langManager, databaseManager);

        this.economyManager = new EconomyManager(this, configManager, langManager, databaseManager);
        this.dailyCheckinManager = new DailyCheckinManager(configManager, langManager, economyManager, databaseManager);
        this.marketManager = new MarketManager(this, langManager, economyManager);
        this.auctionManager = new AuctionManager(this, configManager, langManager, economyManager, databaseManager);
        this.tradeManager = new TradeManager(this, langManager, economyManager);
        this.utilityManager = new UtilityManager(this, configManager, langManager, databaseManager);
        this.scoreboardManager = new ScoreboardManager(this, configManager, langManager);

        this.techManager = new TechManager(this, configManager, langManager, databaseManager);
        this.techMachineManager = new TechMachineManager(this, configManager, databaseManager, techManager);

        this.islandManager = new IslandManager(this, configManager, langManager, databaseManager);
        this.islandManager.initWorldsAndLoad();
        this.lobbyManager.ensureBuiltOnStartup();
        this.pvpArenaManager.ensureBuiltOnStartup();
        this.resourceWorldManager.initAndSchedule();

        this.upgradeManager = new UpgradeManager(this, langManager, databaseManager);
        this.boosterManager = new BoosterManager(this, langManager, databaseManager);
        this.missionManager = new MissionManager(this, langManager, databaseManager);
        this.bankManager = new BankManager(this, configManager, langManager, databaseManager);
        this.islandChestManager = new IslandChestManager(langManager, databaseManager);
        this.warpManager = new WarpManager(this, configManager, langManager, databaseManager);
        this.skillManager = new SkillManager(this, langManager, databaseManager);
        this.customEnchantManager = new CustomEnchantManager(this, langManager);
        this.customEnchantListener = new CustomEnchantListener(this, customEnchantManager);
        this.guiManager = new GuiManager(this, configManager, langManager);
        this.guiListener = new GuiListener(this, configManager);
        this.authListener = new AuthListener(this, configManager, langManager, authManager);
        this.performanceManager = new PerformanceManager(this, configManager, langManager);
        this.afkManager = new AfkManager(this, configManager, langManager);
        this.playerPrefsManager = new PlayerPrefsManager(databaseManager);
        this.chestShopManager = new ChestShopManager(this, langManager);
        this.redPacketManager = new RedPacketManager(this, langManager, economyManager);
        this.islandSnapshotManager = new com.skyblockplus.island.IslandSnapshotManager(this, configManager);
        this.mobStackManager = new com.skyblockplus.gameplay.MobStackManager(this);
        this.minionManager = new com.skyblockplus.gameplay.MinionManager(this, langManager, databaseManager);
        this.worldBossManager = new com.skyblockplus.gameplay.WorldBossManager(this, langManager);
        this.fishingCodexManager = new com.skyblockplus.gameplay.FishingCodexManager(this, langManager);
        this.achievementManager = new com.skyblockplus.gameplay.AchievementManager(this, langManager, databaseManager);

        var pm = getServer().getPluginManager();
        pm.registerEvents(authListener, this);
        pm.registerEvents(lobbyManager, this);
        pm.registerEvents(npcManager, this);
        pm.registerEvents(crateManager, this);
        pm.registerEvents(pvpArenaManager, this);
        pm.registerEvents(resourceWorldManager, this);
        pm.registerEvents(guiListener, this);
        pm.registerEvents(performanceManager, this);
        pm.registerEvents(afkManager, this);
        pm.registerEvents(scoreboardManager, this);
        pm.registerEvents(playerPrefsManager, this);
        pm.registerEvents(chestShopManager, this);
        pm.registerEvents(mobStackManager, this);
        pm.registerEvents(minionManager, this);
        pm.registerEvents(worldBossManager, this);
        pm.registerEvents(fishingCodexManager, this);
        pm.registerEvents(new IslandProtectionListener(this, configManager, langManager, islandManager), this);
        pm.registerEvents(new OneBlockListener(this, configManager, langManager, islandManager), this);
        pm.registerEvents(new SkillListener(this, skillManager), this);
        pm.registerEvents(customEnchantListener, this);
        pm.registerEvents(new MissionListener(islandManager, missionManager), this);
        pm.registerEvents(islandChestManager, this);
        pm.registerEvents(new TechListener(this, langManager, islandManager, techManager, techMachineManager), this);
        pm.registerEvents(tradeManager, this);
        pm.registerEvents(new ChatListener(this, configManager, langManager), this);

        registerCommands();
        UtilityCommands.registerCompatCommands(this, configManager, langManager);

        this.auctionManager.startTask();
        this.techMachineManager.startTask();
        this.customEnchantListener.startArmorTask();
        this.scoreboardManager.start();
        this.performanceManager.startTask();
        this.afkManager.startTask();
        this.minionManager.start();
        scheduleBackupTask();
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new com.skyblockplus.hook.SkyBlockPlaceholderExpansion(this).register();
            getLogger().info("Registered PlaceholderAPI expansion: %skyblockplus_*%");
        }
        getLogger().info("SkySuite v" + getPluginMeta().getVersion() + " enabled (Paper 26.x / Modular Config / Bilingual zh_CN+en).");
    }

    private void migrateLegacyDataFolder() {
        File dataFolder = getDataFolder();
        if (dataFolder.exists()) return;
        File parent = dataFolder.getParentFile();
        if (parent == null) return;
        File legacy = new File(parent, "SkyBlockPlus");
        if (legacy.isDirectory()) {
            if (legacy.renameTo(dataFolder)) {
                getLogger().info("Migrated legacy data folder from plugins/SkyBlockPlus to plugins/" + dataFolder.getName() + ".");
            } else {
                getLogger().warning("Could not automatically rename plugins/SkyBlockPlus to plugins/" + dataFolder.getName() + ". Please rename it manually to keep existing data.");
            }
        }
    }

    private void registerCommands() {
        PluginCommand sbCmd = getCommand("skyblock");
        if (sbCmd != null) {
            SkyBlockCommand exec = new SkyBlockCommand(this, langManager);
            sbCmd.setExecutor(exec);
            sbCmd.setTabCompleter(exec);
        }
        PluginCommand stCmd = getCommand("skytech");
        if (stCmd != null) {
            SkyTechCommand exec = new SkyTechCommand(this, langManager);
            stCmd.setExecutor(exec);
            stCmd.setTabCompleter(exec);
        }
        PluginCommand menuCmd = getCommand("menu");
        if (menuCmd != null) {
            MenuCommand exec = new MenuCommand(this, langManager);
            menuCmd.setExecutor(exec);
            menuCmd.setTabCompleter(exec);
        }
        PluginCommand loginCmd = getCommand("login");
        if (loginCmd != null) {
            loginCmd.setExecutor(new LoginCommand(authManager, langManager));
        }
        PluginCommand regCmd = getCommand("register");
        if (regCmd != null) {
            regCmd.setExecutor(new RegisterCommand(authManager, langManager));
        }
        PluginCommand visitCmd = getCommand("visit");
        if (visitCmd != null) {
            VisitCommand exec = new VisitCommand(this, langManager);
            visitCmd.setExecutor(exec);
            visitCmd.setTabCompleter(exec);
        }
        PluginCommand cpwCmd = getCommand("changepassword");
        if (cpwCmd != null) {
            cpwCmd.setExecutor(new ChangePasswordCommand(authManager, langManager));
        }
        PluginCommand tradeCmd = getCommand("trade");
        if (tradeCmd != null) {
            TradeCommand exec = new TradeCommand(tradeManager, langManager);
            tradeCmd.setExecutor(exec);
            tradeCmd.setTabCompleter(exec);
        }
    }

    public void scheduleBackupTask() {
        if (backupTask != null) {
            backupTask.cancel();
            backupTask = null;
        }
        if (!configManager.isBackupEnabled()) return;
        long intervalTicks = configManager.getBackupIntervalHours() * 3600L * 20L;
        backupTask = Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            try {
                File out = databaseManager.backupTo(new File(getDataFolder(), "backups"), configManager.getBackupKeepCount());
                getLogger().info("[Backup] Auto-backed up SQLite database to " + out.getName());
            } catch (SQLException e) {
                getLogger().warning("[Backup] Auto-backup failed: " + e.getMessage());
            }
        }, intervalTicks, intervalTicks);
    }

    public void reloadPlugin() {
        configManager.reload();
        langManager.reload();
        marketManager.reload();
        crateManager.reload();
        economyManager.hookVault();
        auctionManager.startTask();
        scoreboardManager.start();
        techMachineManager.startTask();
        resourceWorldManager.initAndSchedule();
        performanceManager.startTask();
        afkManager.startTask();
        scheduleBackupTask();
    }

    @Override
    public void onDisable() {
        if (pvpArenaManager != null) pvpArenaManager.restoreAllKits();
        if (auctionManager != null) auctionManager.stopTask();
        if (customEnchantListener != null) customEnchantListener.stopArmorTask();
        if (resourceWorldManager != null) resourceWorldManager.stop();
        if (scoreboardManager != null) scoreboardManager.stop();
        if (techMachineManager != null) techMachineManager.stopTask();
        if (performanceManager != null) performanceManager.stopTask();
        if (afkManager != null) afkManager.stopTask();
        if (minionManager != null) minionManager.stop();
        if (worldBossManager != null) worldBossManager.cleanup();
        if (redPacketManager != null) redPacketManager.refundAllActive();
        if (backupTask != null) backupTask.cancel();
        if (islandChestManager != null) islandChestManager.saveAll();
        if (islandManager != null) islandManager.flushDirtyOneBlockCounts();
        if (databaseManager != null) databaseManager.close();
    }

    public ConfigManager getConfigManager() { return configManager; }
    public LangManager getLangManager() { return langManager; }
    public DatabaseManager getDatabaseManager() { return databaseManager; }
    public AuthManager getAuthManager() { return authManager; }
    public LobbyManager getLobbyManager() { return lobbyManager; }
    public NpcManager getNpcManager() { return npcManager; }
    public CrateManager getCrateManager() { return crateManager; }
    public PvpArenaManager getPvpArenaManager() { return pvpArenaManager; }
    public ResourceWorldManager getResourceWorldManager() { return resourceWorldManager; }
    public EconomyManager getEconomyManager() { return economyManager; }
    public DailyCheckinManager getDailyCheckinManager() { return dailyCheckinManager; }
    public MarketManager getMarketManager() { return marketManager; }
    public AuctionManager getAuctionManager() { return auctionManager; }
    public TradeManager getTradeManager() { return tradeManager; }
    public UtilityManager getUtilityManager() { return utilityManager; }
    public ScoreboardManager getScoreboardManager() { return scoreboardManager; }
    public IslandManager getIslandManager() { return islandManager; }
    public UpgradeManager getUpgradeManager() { return upgradeManager; }
    public BoosterManager getBoosterManager() { return boosterManager; }
    public MissionManager getMissionManager() { return missionManager; }
    public BankManager getBankManager() { return bankManager; }
    public IslandChestManager getIslandChestManager() { return islandChestManager; }
    public WarpManager getWarpManager() { return warpManager; }
    public TechManager getTechManager() { return techManager; }
    public TechMachineManager getTechMachineManager() { return techMachineManager; }
    public SkillManager getSkillManager() { return skillManager; }
    public CustomEnchantManager getCustomEnchantManager() { return customEnchantManager; }
    public GuiManager getGuiManager() { return guiManager; }
    public GuiListener getGuiListener() { return guiListener; }
    public PerformanceManager getPerformanceManager() { return performanceManager; }
    public AfkManager getAfkManager() { return afkManager; }
    public PlayerPrefsManager getPlayerPrefsManager() { return playerPrefsManager; }
    public ChestShopManager getChestShopManager() { return chestShopManager; }
    public RedPacketManager getRedPacketManager() { return redPacketManager; }
    public com.skyblockplus.island.IslandSnapshotManager getIslandSnapshotManager() { return islandSnapshotManager; }
    public com.skyblockplus.gameplay.MobStackManager getMobStackManager() { return mobStackManager; }
    public com.skyblockplus.gameplay.MinionManager getMinionManager() { return minionManager; }
    public com.skyblockplus.gameplay.WorldBossManager getWorldBossManager() { return worldBossManager; }
    public com.skyblockplus.gameplay.FishingCodexManager getFishingCodexManager() { return fishingCodexManager; }
    public com.skyblockplus.gameplay.AchievementManager getAchievementManager() { return achievementManager; }
}
