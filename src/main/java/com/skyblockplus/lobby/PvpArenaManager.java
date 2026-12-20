package com.skyblockplus.lobby;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.island.VoidChunkGenerator;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.storage.DatabaseManager;
import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PvpArenaManager implements Listener {
    public record PvpStatRecord(UUID uuid, String playerName, int kills, int bestStreak) {}
    private record SavedInventory(ItemStack[] contents, ItemStack[] armor, ItemStack offHand) {}

    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final LangManager lang;
    private final DatabaseManager db;
    private Location arenaSpawn;
    private final Map<String, Long> killCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> killStreaks = new ConcurrentHashMap<>();
    private final Map<UUID, SavedInventory> savedInventories = new ConcurrentHashMap<>();

    public PvpArenaManager(SkyBlockPlusPlugin plugin, ConfigManager config, LangManager lang, DatabaseManager db) {
        this.plugin = plugin;
        this.config = config;
        this.lang = lang;
        this.db = db;
        loadArenaSpawn();
    }

    public void cleanupExpired() {
        long now = System.currentTimeMillis();
        long ttlMs = Math.max(60_000L, config.getPvpKillCooldownSeconds() * 2000L);
        killCooldowns.entrySet().removeIf(e -> now - e.getValue() > ttlMs);
    }

    public World ensurePvpWorld() {
        String worldName = config.getPvpArenaWorldName();
        World w = Bukkit.getWorld(worldName);
        if (w == null) {
            WorldCreator wc = new WorldCreator(worldName);
            wc.environment(World.Environment.NORMAL);
            wc.generator(new VoidChunkGenerator());
            wc.generateStructures(false);
            w = wc.createWorld();
        }
        if (w != null) {
            w.setDifficulty(Difficulty.NORMAL);
            w.setPVP(true);
            w.setGameRule(GameRules.SPAWN_MOBS, false);
            w.setGameRule(GameRules.ADVANCE_WEATHER, false);
            w.setGameRule(GameRules.ADVANCE_TIME, false);
            w.setTime(6000L);
        }
        return w;
    }

    public void loadArenaSpawn() {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT meta_value FROM server_meta WHERE meta_key='pvp_arena_spawn'")) {
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String[] p = rs.getString("meta_value").split(";");
                    if (p.length == 6) {
                        World w = Bukkit.getWorld(p[0]);
                        if (w != null) {
                            arenaSpawn = new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]),
                                    Double.parseDouble(p[3]), Float.parseFloat(p[4]), Float.parseFloat(p[5]));
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    public Location getArenaSpawn() {
        if (arenaSpawn == null || arenaSpawn.getWorld() == null) {
            loadArenaSpawn();
        }
        return arenaSpawn;
    }

    public void setArenaSpawn(Player admin) {
        saveArenaSpawn(admin.getLocation());
        lang.sendMessage(admin, "messages.pvp-set");
    }

    public void saveArenaSpawn(Location source) {
        Location loc = source.clone();
        this.arenaSpawn = loc;
        String val = loc.getWorld().getName() + ";" + loc.getX() + ";" + loc.getY() + ";"
                + loc.getZ() + ";" + loc.getYaw() + ";" + loc.getPitch();
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO server_meta (meta_key, meta_value) VALUES ('pvp_arena_spawn', ?)")) {
            ps.setString(1, val);
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
        if (loc.getWorld() != null) {
            loc.getWorld().setSpawnLocation(loc);
        }
    }

    public void ensureBuiltOnStartup() {
        if (!config.isPvpArenaEnabled()) {
            return;
        }
        World pvpWorld = ensurePvpWorld();
        if (pvpWorld == null) return;

        loadArenaSpawn();
        boolean needsBuild = config.isPvpAutoBuildOnStartup()
                && (!hasMetaFlag("pvp_built") || arenaSpawn == null || arenaSpawn.getWorld() == null
                || !arenaSpawn.getWorld().equals(pvpWorld));
        if (!needsBuild) {
            if (arenaSpawn != null && arenaSpawn.getWorld() != null) {
                arenaSpawn.getWorld().setSpawnLocation(arenaSpawn);
            }
            return;
        }

        Location center = new Location(pvpWorld, 0.0, 100.0, 0.0);
        Location spawn = PresetMapBuilder.buildPvpArena(center);
        saveArenaSpawn(spawn);
        setMetaFlag("pvp_built");
        plugin.getLogger().info("Auto-built preset PvP Colosseum Arena in dedicated dimension '" + pvpWorld.getName()
                + "' at " + spawn.getBlockX() + "," + spawn.getBlockY() + "," + spawn.getBlockZ());
    }

    private boolean hasMetaFlag(String key) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT meta_value FROM server_meta WHERE meta_key=?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ignored) {
            return false;
        }
    }

    private void setMetaFlag(String key) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO server_meta (meta_key, meta_value) VALUES (?, '1')")) {
            ps.setString(1, key);
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
    }

    public boolean isInArena(Location loc) {
        if (!config.isPvpArenaEnabled() || loc == null || loc.getWorld() == null) return false;
        if (loc.getWorld().getName().equalsIgnoreCase(config.getPvpArenaWorldName())) {
            return true;
        }
        Location spawn = getArenaSpawn();
        int radius = config.getPvpArenaRadius();
        if (spawn == null || spawn.getWorld() == null || !spawn.getWorld().equals(loc.getWorld())) return false;
        return Math.abs(loc.getBlockX() - spawn.getBlockX()) <= radius
                && Math.abs(loc.getBlockZ() - spawn.getBlockZ()) <= radius;
    }

    public void teleportToArena(Player player) {
        if (!config.isPvpArenaEnabled()) return;
        Location spawn = getArenaSpawn();
        if (spawn == null) {
            lang.sendMessage(player, "messages.pvp-not-set");
            return;
        }
        if (plugin.getUtilityManager() != null) {
            plugin.getUtilityManager().recordBackLocation(player);
        }
        player.setWorldBorder(null);
        if (!player.hasPermission("skyblockplus.admin")
                && player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
            player.setFlying(false);
            player.setAllowFlight(false);
        }
        if (!player.teleport(spawn)) return;
        if (config.isPvpFairKitEnabled() && !savedInventories.containsKey(player.getUniqueId())) {
            saveAndEquipFairKit(player);
        }
        lang.sendMessage(player, "messages.pvp-teleported");
    }

    public void leaveArena(Player player) {
        restoreKitIfActive(player);
        killStreaks.remove(player.getUniqueId());
        if (plugin.getLobbyManager() != null) {
            plugin.getLobbyManager().teleportLobby(player);
        }
    }

    private void saveAndEquipFairKit(Player p) {
        var inv = p.getInventory();
        ItemStack[] storage = cloneArray(inv.getStorageContents());
        ItemStack[] armor = cloneArray(inv.getArmorContents());
        ItemStack offhand = inv.getItemInOffHand().clone();
        if (!persistSavedInventory(p.getUniqueId(), storage, armor, offhand)) {
            plugin.getLogger().warning("Skipping PvP fair kit for " + p.getName() + " because original inventory could not be persisted.");
            return;
        }
        savedInventories.put(p.getUniqueId(), new SavedInventory(storage, armor, offhand));
        equipFairKitOnly(p);
        lang.sendMessage(p, "messages.pvp-fair-kit-equipped");
    }

    private boolean persistSavedInventory(UUID uuid, ItemStack[] storage, ItemStack[] armor, ItemStack offhand) {
        String sB64 = com.skyblockplus.progression.IslandChestManager.serializeItems(storage);
        String aB64 = com.skyblockplus.progression.IslandChestManager.serializeItems(armor);
        String oB64 = com.skyblockplus.progression.IslandChestManager.serializeItems(new ItemStack[]{offhand});
        if (sB64 == null || aB64 == null || oB64 == null) return false;
        try (PreparedStatement ps = db.getConnection().prepareStatement("""
                INSERT OR REPLACE INTO pvp_saved_inventories (player_uuid, storage_base64, armor_base64, offhand_base64, saved_at)
                VALUES (?, ?, ?, ?, ?)
                """)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, sB64);
            ps.setString(3, aB64);
            ps.setString(4, oB64);
            ps.setLong(5, System.currentTimeMillis());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to persist PvP inventory backup: " + e.getMessage());
            return false;
        }
    }

    private void deleteSavedInventory(UUID uuid) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "DELETE FROM pvp_saved_inventories WHERE player_uuid=?")) {
            ps.setString(1, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to delete PvP inventory backup: " + e.getMessage());
        }
    }

    private SavedInventory loadSavedInventory(UUID uuid) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT storage_base64, armor_base64, offhand_base64 FROM pvp_saved_inventories WHERE player_uuid=?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    ItemStack[] storage = com.skyblockplus.progression.IslandChestManager.deserializeItems(rs.getString("storage_base64"));
                    ItemStack[] armor = com.skyblockplus.progression.IslandChestManager.deserializeItems(rs.getString("armor_base64"));
                    ItemStack[] offArr = com.skyblockplus.progression.IslandChestManager.deserializeItems(rs.getString("offhand_base64"));
                    if (storage != null && armor != null) {
                        return new SavedInventory(storage, armor, offArr != null && offArr.length > 0 ? offArr[0] : null);
                    }
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to load PvP inventory backup: " + e.getMessage());
        }
        return null;
    }

    private void equipFairKitOnly(Player p) {
        var inv = p.getInventory();
        inv.clear();
        inv.setHelmet(new ItemStack(Material.IRON_HELMET));
        inv.setChestplate(new ItemStack(Material.IRON_CHESTPLATE));
        inv.setLeggings(new ItemStack(Material.IRON_LEGGINGS));
        inv.setBoots(new ItemStack(Material.IRON_BOOTS));

        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addUnsafeEnchantment(Enchantment.SHARPNESS, 1);
        ItemStack bow = new ItemStack(Material.BOW);
        bow.addUnsafeEnchantment(Enchantment.POWER, 1);

        inv.setItem(0, sword);
        inv.setItem(1, bow);
        inv.setItem(2, new ItemStack(Material.GOLDEN_APPLE, 4));
        inv.setItem(3, new ItemStack(Material.COOKED_BEEF, 16));
        inv.setItem(8, new ItemStack(Material.ARROW, 32));
        inv.setItemInOffHand(new ItemStack(Material.SHIELD));
        p.setHealth(Math.min(20.0, p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH) != null
                ? p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue() : 20.0));
        p.setFoodLevel(20);
    }

    public void restoreKitIfActive(Player p) {
        SavedInventory saved = savedInventories.remove(p.getUniqueId());
        if (saved == null) {
            saved = loadSavedInventory(p.getUniqueId());
            if (saved == null) return;
        }
        var inv = p.getInventory();
        inv.clear();
        inv.setStorageContents(saved.contents());
        inv.setArmorContents(saved.armor());
        inv.setItemInOffHand(saved.offHand());
        deleteSavedInventory(p.getUniqueId());
        lang.sendMessage(p, "messages.pvp-fair-kit-restored");
    }

    public void restoreAllKits() {
        for (UUID uuid : new ArrayList<>(savedInventories.keySet())) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                restoreKitIfActive(p);
            }
        }
        savedInventories.clear();
    }

    private ItemStack[] cloneArray(ItemStack[] src) {
        ItemStack[] out = new ItemStack[src.length];
        for (int i = 0; i < src.length; i++) {
            out[i] = src[i] == null ? null : src[i].clone();
        }
        return out;
    }

    public int recordKill(Player killer) {
        int streak = killStreaks.merge(killer.getUniqueId(), 1, Integer::sum);
        try (PreparedStatement ps = db.getConnection().prepareStatement("""
                INSERT INTO pvp_stats (player_uuid, player_name, kills, best_streak)
                VALUES (?, ?, 1, ?)
                ON CONFLICT(player_uuid) DO UPDATE SET
                    player_name = excluded.player_name,
                    kills = pvp_stats.kills + 1,
                    best_streak = MAX(pvp_stats.best_streak, excluded.best_streak)
                """)) {
            ps.setString(1, killer.getUniqueId().toString());
            ps.setString(2, killer.getName());
            ps.setInt(3, streak);
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
        return streak;
    }

    public List<PvpStatRecord> getTopKillers(int limit) {
        List<PvpStatRecord> list = new ArrayList<>();
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT player_uuid, player_name, kills, best_streak FROM pvp_stats ORDER BY kills DESC, best_streak DESC LIMIT ?")) {
            ps.setInt(1, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new PvpStatRecord(
                            UUID.fromString(rs.getString("player_uuid")),
                            rs.getString("player_name"),
                            rs.getInt("kills"),
                            rs.getInt("best_streak")
                    ));
                }
            }
        } catch (SQLException ignored) {
        }
        return list;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVoidFallRescue(PlayerMoveEvent event) {
        Location to = event.getTo();
        if (to == null || to.getY() >= 40.0) return;
        if (!to.getWorld().getName().equalsIgnoreCase(config.getPvpArenaWorldName())) return;
        Location spawn = getArenaSpawn();
        if (spawn != null) {
            Player p = event.getPlayer();
            p.setFallDistance(0f);
            p.teleport(spawn);
            lang.sendMessage(p, "messages.void-rescued");
        }
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player p = event.getPlayer();
        if (event.getFrom().getName().equalsIgnoreCase(config.getPvpArenaWorldName())
                && !p.getWorld().getName().equalsIgnoreCase(config.getPvpArenaWorldName())) {
            restoreKitIfActive(p);
            killStreaks.remove(p.getUniqueId());
        }
    }

    @EventHandler
    public void onJoinRecoverKit(org.bukkit.event.player.PlayerJoinEvent event) {
        Player p = event.getPlayer();
        if (!p.getWorld().getName().equalsIgnoreCase(config.getPvpArenaWorldName())) {
            restoreKitIfActive(p);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        restoreKitIfActive(p);
        killStreaks.remove(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        Player p = event.getPlayer();
        if (!savedInventories.containsKey(p.getUniqueId())) return;
        boolean respawningInPvp = event.getRespawnLocation().getWorld().getName().equalsIgnoreCase(config.getPvpArenaWorldName());
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (respawningInPvp) {
                equipFairKitOnly(p);
            } else {
                restoreKitIfActive(p);
            }
        });
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (!event.getPlayer().hasPermission("skyblockplus.admin") && isInArena(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!event.getPlayer().hasPermission("skyblockplus.admin") && isInArena(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (!event.getPlayer().hasPermission("skyblockplus.admin") && isInArena(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        if (!event.getPlayer().hasPermission("skyblockplus.admin") && isInArena(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (isInArena(event.getLocation())) {
            event.blockList().clear();
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (isInArena(event.getBlock().getLocation())) {
            event.blockList().clear();
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        if (isInArena(event.getBlock().getLocation())) {
            if (event.getPlayer() == null || !event.getPlayer().hasPermission("skyblockplus.admin")) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (isInArena(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent event) {
        if (isInArena(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent event) {
        if (isInArena(event.getEntity().getLocation())) {
            if (!(event.getRemover() instanceof Player p) || !p.hasPermission("skyblockplus.admin")) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        if (isInArena(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM && isInArena(event.getLocation())) {
            if (event.getEntity() instanceof Monster || event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.COMMAND) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        if (!isInArena(victim.getLocation())) return;

        killStreaks.remove(victim.getUniqueId());
        if (savedInventories.containsKey(victim.getUniqueId())) {
            event.setKeepInventory(false);
            event.getDrops().clear();
            event.setDroppedExp(0);
            victim.getInventory().clear();
        } else if (config.isPvpArenaKeepInventory()) {
            event.setKeepInventory(true);
            event.getDrops().clear();
            event.setKeepLevel(true);
            event.setDroppedExp(0);
        }

        Player killer = victim.getKiller();
        if (killer != null && !killer.getUniqueId().equals(victim.getUniqueId())) {
            String key = killer.getUniqueId() + ":" + victim.getUniqueId();
            long now = System.currentTimeMillis();
            long cooldownMs = config.getPvpKillCooldownSeconds() * 1000L;
            Long last = killCooldowns.get(key);
            if (last == null || now - last >= cooldownMs) {
                killCooldowns.put(key, now);
                int streak = recordKill(killer);
                if (streak == 3 || streak == 5 || (streak >= 10 && streak % 5 == 0)) {
                    for (Player online : Bukkit.getOnlinePlayers()) {
                        lang.sendMessage(online, "messages.pvp-killstreak-broadcast", killer.getName(), streak);
                    }
                }
                double coins = config.getPvpKillRewardCoins();
                int crystals = config.getPvpKillRewardCrystals();
                if (coins > 0) plugin.getEconomyManager().depositCoins(killer, coins);
                if (crystals > 0) plugin.getEconomyManager().addCrystals(killer.getUniqueId(), crystals);
                killer.playSound(killer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.2f);
                lang.sendMessage(killer, "messages.pvp-kill-reward", victim.getName(), coins, crystals);
            }
        }
    }
}
