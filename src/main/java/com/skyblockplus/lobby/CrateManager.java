package com.skyblockplus.lobby;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.gui.GuiHolder;
import com.skyblockplus.gui.GuiType;
import com.skyblockplus.gui.ItemBuilder;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.storage.DatabaseManager;
import com.skyblockplus.tech.TechItem;
import com.skyblockplus.tech.TechRegistry;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class CrateManager implements Listener {
    public record CrateReward(String nameZh, String nameEn, Material icon, int weight, double coins, int crystals, ItemStack item, String techId) {
        public String getName(String lang) {
            return LangManager.ZH_CN.equals(lang) ? nameZh : nameEn;
        }
    }

    public record CrateConfig(double coinCost, int crystalCost, List<CrateReward> rewards) {}
    private record CratePos(String world, int x, int y, int z) {}

    private static final int[] ROLL_SLOTS = {19, 20, 21, 22, 23, 24, 25};

    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final LangManager lang;
    private final DatabaseManager db;
    private final Map<CratePos, CrateType> boundCrates = new ConcurrentHashMap<>();
    private final Map<CrateType, CrateConfig> crateConfigs = new EnumMap<>(CrateType.class);
    private final Set<UUID> rollingPlayers = ConcurrentHashMap.newKeySet();

    public CrateManager(SkyBlockPlusPlugin plugin, ConfigManager config, LangManager lang, DatabaseManager db) {
        this.plugin = plugin;
        this.config = config;
        this.lang = lang;
        this.db = db;
        loadCrates();
        reload();
    }

    public void reload() {
        Map<CrateType, CrateConfig> nextConfigs = new EnumMap<>(CrateType.class);
        File file = new File(plugin.getDataFolder(), "crates.yml");
        if (!file.exists()) {
            plugin.saveResource("crates.yml", false);
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = cfg.getConfigurationSection("crates");
        for (CrateType type : CrateType.values()) {
            ConfigurationSection sec = root != null ? root.getConfigurationSection(type.name()) : null;
            if (sec == null) continue;
            double coinCost = sec.getDouble("coin-cost", type.getCoinCost());
            int crystalCost = sec.getInt("crystal-cost", type.getCrystalCost());
            List<CrateReward> list = new ArrayList<>();
            ConfigurationSection rewSec = sec.getConfigurationSection("rewards");
            if (rewSec != null) {
                for (String key : rewSec.getKeys(false)) {
                    ConfigurationSection r = rewSec.getConfigurationSection(key);
                    if (r == null) continue;
                    Material icon = Material.matchMaterial(r.getString("icon", "CHEST"));
                    if (icon == null) icon = Material.CHEST;
                    ItemStack stack = null;
                    String itemName = r.getString("item", "");
                    if (!itemName.isBlank()) {
                        Material im = Material.matchMaterial(itemName);
                        if (im != null) stack = new ItemStack(im, Math.max(1, r.getInt("amount", 1)));
                    }
                    String techId = r.getString("tech_id", null);
                    list.add(new CrateReward(
                            r.getString("name_zh", key),
                            r.getString("name_en", key),
                            icon,
                            Math.max(1, r.getInt("weight", 10)),
                            r.getDouble("coins", 0.0),
                            r.getInt("crystals", 0),
                            stack,
                            techId
                    ));
                }
            }
            if (!list.isEmpty()) {
                nextConfigs.put(type, new CrateConfig(coinCost, crystalCost, list));
            }
        }
        if (!nextConfigs.isEmpty()) {
            crateConfigs.clear();
            crateConfigs.putAll(nextConfigs);
        }
    }

    private void loadCrates() {
        boundCrates.clear();
        try (Statement st = db.getConnection().createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM crate_locations")) {
            while (rs.next()) {
                CrateType t = CrateType.fromString(rs.getString("crate_type"));
                if (t != null) {
                    boundCrates.put(new CratePos(rs.getString("world"), rs.getInt("x"), rs.getInt("y"), rs.getInt("z")), t);
                }
            }
        } catch (SQLException ignored) {
        }
    }

    public void bindCrate(Player admin, Block block, CrateType type) {
        CratePos pos = new CratePos(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        boundCrates.put(pos, type);
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO crate_locations (world, x, y, z, crate_type) VALUES (?, ?, ?, ?, ?)")) {
            ps.setString(1, pos.world());
            ps.setInt(2, pos.x());
            ps.setInt(3, pos.y());
            ps.setInt(4, pos.z());
            ps.setString(5, type.name());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
        lang.sendMessage(admin, "messages.crate-bound", lang.format(admin, "extra.crate-" + type.name()));
    }

    public double getCoinCost(CrateType type) {
        CrateConfig cc = crateConfigs.get(type);
        return cc != null ? cc.coinCost() : type.getCoinCost();
    }

    public int getCrystalCost(CrateType type) {
        CrateConfig cc = crateConfigs.get(type);
        return cc != null ? cc.crystalCost() : type.getCrystalCost();
    }

    public List<CrateReward> getRewards(CrateType type) {
        CrateConfig cc = crateConfigs.get(type);
        if (cc != null && !cc.rewards().isEmpty()) {
            return cc.rewards();
        }
        return List.of(new CrateReward("&6200 金币", "&6200 Coins", Material.GOLD_NUGGET, 100, 200, 0, null, null));
    }

    public void openCrateRoll(Player player, CrateType type, boolean useCrystals) {
        if (!config.isCratesEnabled() || !rollingPlayers.add(player.getUniqueId())) return;
        CrateConfig cc = crateConfigs.get(type);
        if (cc == null || cc.rewards().isEmpty()) {
            rollingPlayers.remove(player.getUniqueId());
            plugin.getLogger().warning("Crate " + type.name() + " has no configured rewards; refusing to charge " + player.getName());
            return;
        }
        double coinCost = getCoinCost(type);
        int crystalCost = getCrystalCost(type);
        if (useCrystals) {
            if (crystalCost <= 0 || !plugin.getEconomyManager().withdrawCrystals(player.getUniqueId(), crystalCost)) {
                rollingPlayers.remove(player.getUniqueId());
                lang.sendMessage(player, "messages.not-enough-crystals", Math.max(1, crystalCost));
                return;
            }
        } else {
            if (!Double.isFinite(coinCost) || coinCost <= 0 || !plugin.getEconomyManager().withdrawCoins(player, coinCost)) {
                rollingPlayers.remove(player.getUniqueId());
                lang.sendMessage(player, "messages.not-enough-coins", Math.max(1.0, coinCost));
                return;
            }
        }

        List<CrateReward> pool = getRewards(type);
        CrateReward winner = pickWeighted(pool);
        String l = lang.resolveLanguage(player);
        long pendingId = persistPendingReward(player.getUniqueId(), winner, l);
        if (pendingId <= 0) {
            if (useCrystals) {
                plugin.getEconomyManager().addCrystals(player.getUniqueId(), crystalCost);
            } else {
                plugin.getEconomyManager().depositCoins(player, coinCost);
            }
            rollingPlayers.remove(player.getUniqueId());
            return;
        }

        GuiHolder gui = new GuiHolder(GuiType.CRATE_ROLL, lang.component(player, "extra.crate-roll-title"), 0, type);
        gui.fillBorder(lang, player);
        gui.setItem(13, new ItemBuilder(Material.HOPPER).name(lang, "&e[Prize]").build());
        gui.setItem(31, new ItemBuilder(Material.REDSTONE_TORCH).name(lang, "&e[Prize]").build());
        player.openInventory(gui.getInventory());

        List<CrateReward> reel = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            reel.add(pool.get(ThreadLocalRandom.current().nextInt(pool.size())));
        }
        reel.set(20, winner);

        new BukkitRunnable() {
            int step = 0;
            @Override
            public void run() {
                try {
                    if (!player.isOnline()) {
                        rollingPlayers.remove(player.getUniqueId());
                        if (consumePendingReward(pendingId)) {
                            grantRewardOfflineSafe(player, winner, l);
                        }
                        cancel();
                        return;
                    }
                    for (int i = 0; i < ROLL_SLOTS.length; i++) {
                        CrateReward r = reel.get(step + i);
                        gui.setItem(ROLL_SLOTS[i], new ItemBuilder(r.icon())
                                .name(lang, r.getName(l))
                                .glow(i == 3 && step == 17)
                                .build());
                    }
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, 1.0f + step * 0.03f);
                    if (step >= 17) {
                        rollingPlayers.remove(player.getUniqueId());
                        if (consumePendingReward(pendingId)) {
                            grantReward(player, winner, l);
                        }
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.2f);
                        cancel();
                        return;
                    }
                    step++;
                } catch (Exception ex) {
                    plugin.getLogger().warning("Crate roll error for " + player.getName() + ": " + ex.getMessage());
                    rollingPlayers.remove(player.getUniqueId());
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 2L, 3L);
    }

    private long persistPendingReward(UUID uuid, CrateReward r, String l) {
        ItemStack toGive = r.item() != null ? r.item().clone() : null;
        if (r.techId() != null && plugin.getTechManager() != null) {
            TechItem ti = TechRegistry.get(r.techId());
            if (ti != null) toGive = plugin.getTechManager().createTechItem(ti, l, 1);
        }
        String base64 = toGive != null
                ? com.skyblockplus.progression.IslandChestManager.serializeItems(new ItemStack[]{toGive})
                : null;
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT INTO crate_pending_rewards (player_uuid, coins, crystals, item_base64, reward_name, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, uuid.toString());
            ps.setDouble(2, Math.max(0.0, r.coins()));
            ps.setInt(3, Math.max(0, r.crystals()));
            ps.setString(4, base64);
            ps.setString(5, r.getName(l));
            ps.setLong(6, System.currentTimeMillis());
            if (ps.executeUpdate() > 0) {
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) return keys.getLong(1);
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to persist pending crate reward: " + e.getMessage());
        }
        return -1L;
    }

    private boolean consumePendingReward(long id) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "DELETE FROM crate_pending_rewards WHERE id=?")) {
            ps.setLong(1, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to consume pending crate reward #" + id + ": " + e.getMessage());
            return false;
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        List<Object[]> rows = new ArrayList<>();
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT id, coins, crystals, item_base64, reward_name FROM crate_pending_rewards WHERE player_uuid=? ORDER BY id ASC")) {
            ps.setString(1, p.getUniqueId().toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new Object[]{
                            rs.getLong("id"),
                            rs.getDouble("coins"),
                            rs.getInt("crystals"),
                            rs.getString("item_base64"),
                            rs.getString("reward_name")
                    });
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to load pending crate rewards for " + p.getName() + ": " + e.getMessage());
            return;
        }
        for (Object[] row : rows) {
            long id = (long) row[0];
            if (!consumePendingReward(id)) continue;
            double coins = (double) row[1];
            int crystals = (int) row[2];
            String b64 = (String) row[3];
            String name = (String) row[4];
            if (coins > 0) plugin.getEconomyManager().depositCoins(p, coins);
            if (crystals > 0) plugin.getEconomyManager().addCrystals(p.getUniqueId(), crystals);
            if (b64 != null) {
                ItemStack[] items = com.skyblockplus.progression.IslandChestManager.deserializeItems(b64);
                if (items != null && items.length > 0 && items[0] != null) {
                    Map<Integer, ItemStack> left = p.getInventory().addItem(items[0]);
                    for (ItemStack rem : left.values()) {
                        p.getWorld().dropItemNaturally(p.getLocation(), rem);
                    }
                }
            }
            lang.sendMessage(p, "messages.crate-won", name);
        }
    }

    private void grantRewardOfflineSafe(Player player, CrateReward r, String l) {
        if (r.coins() > 0) plugin.getEconomyManager().depositCoins(player, r.coins());
        if (r.crystals() > 0) plugin.getEconomyManager().addCrystals(player.getUniqueId(), r.crystals());
        ItemStack toGive = r.item() != null ? r.item().clone() : null;
        if (r.techId() != null && plugin.getTechManager() != null) {
            TechItem ti = TechRegistry.get(r.techId());
            if (ti != null) toGive = plugin.getTechManager().createTechItem(ti, l, 1);
        }
        if (toGive != null) {
            String base64 = com.skyblockplus.progression.IslandChestManager.serializeItems(new ItemStack[]{toGive});
            if (base64 != null) {
                try (PreparedStatement ps = db.getConnection().prepareStatement(
                        "INSERT INTO auction_claims (player_uuid, item_base64, reason, created_at) VALUES (?, ?, ?, ?)")) {
                    ps.setString(1, player.getUniqueId().toString());
                    ps.setString(2, base64);
                    ps.setString(3, "Crate Reward");
                    ps.setLong(4, System.currentTimeMillis());
                    ps.executeUpdate();
                } catch (SQLException ignored) {
                }
            }
        }
    }

    private void grantReward(Player player, CrateReward r, String l) {
        if (r.coins() > 0) plugin.getEconomyManager().depositCoins(player, r.coins());
        if (r.crystals() > 0) plugin.getEconomyManager().addCrystals(player.getUniqueId(), r.crystals());
        ItemStack toGive = r.item() != null ? r.item().clone() : null;
        if (r.techId() != null && plugin.getTechManager() != null) {
            TechItem ti = TechRegistry.get(r.techId());
            if (ti != null) toGive = plugin.getTechManager().createTechItem(ti, l, 1);
        }
        if (toGive != null) {
            Map<Integer, ItemStack> left = player.getInventory().addItem(toGive);
            for (ItemStack rem : left.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), rem);
            }
        }
        lang.sendMessage(player, "messages.crate-won", r.getName(l));
    }

    private CrateReward pickWeighted(List<CrateReward> pool) {
        int total = pool.stream().mapToInt(CrateReward::weight).sum();
        int roll = ThreadLocalRandom.current().nextInt(total);
        int acc = 0;
        for (CrateReward r : pool) {
            acc += r.weight();
            if (roll < acc) return r;
        }
        return pool.get(0);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChestInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block b = event.getClickedBlock();
        if (b == null) return;
        CrateType type = boundCrates.get(new CratePos(b.getWorld().getName(), b.getX(), b.getY(), b.getZ()));
        if (type != null) {
            event.setCancelled(true);
            plugin.getGuiManager().openCrates(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChestBreak(BlockBreakEvent event) {
        Block b = event.getBlock();
        CratePos pos = new CratePos(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
        if (boundCrates.containsKey(pos)) {
            if (!event.getPlayer().hasPermission("skyblockplus.admin")) {
                event.setCancelled(true);
            } else {
                boundCrates.remove(pos);
                try (PreparedStatement ps = db.getConnection().prepareStatement(
                        "DELETE FROM crate_locations WHERE world=? AND x=? AND y=? AND z=?")) {
                    ps.setString(1, pos.world());
                    ps.setInt(2, pos.x());
                    ps.setInt(3, pos.y());
                    ps.setInt(4, pos.z());
                    ps.executeUpdate();
                } catch (SQLException ignored) {
                }
            }
        }
    }
}
