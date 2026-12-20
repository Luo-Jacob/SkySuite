package com.skyblockplus.island;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.storage.DatabaseManager;
import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.sql.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

public class IslandManager {
    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final LangManager lang;
    private final DatabaseManager db;

    private final Map<Integer, Island> islandsById = new ConcurrentHashMap<>();
    private final Map<Long, Island> islandsByGrid = new ConcurrentHashMap<>();
    private final Map<UUID, List<Integer>> playerIslandsMap = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> activeIslandMap = new ConcurrentHashMap<>();
    private final Map<UUID, PendingInvite> pendingInvites = new ConcurrentHashMap<>();
    private final Map<Integer, Map<UUID, JoinRequest>> joinRequests = new ConcurrentHashMap<>();
    private final Set<UUID> teamChatPlayers = ConcurrentHashMap.newKeySet();
    private final AtomicInteger nextGridIndex = new AtomicInteger(0);

    public record PendingInvite(int islandId, UUID inviterUuid, String inviterName, long expiresAt) {}
    public record JoinRequest(UUID playerUuid, String playerName, long requestedAt) {}

    public IslandManager(SkyBlockPlusPlugin plugin, ConfigManager config, LangManager lang, DatabaseManager db) {
        this.plugin = plugin;
        this.config = config;
        this.lang = lang;
        this.db = db;
    }

    private static long packGrid(int gx, int gz) {
        return (((long) gx) << 32) | (gz & 0xffffffffL);
    }

    public void initWorldsAndLoad() {
        if (config.isCreateWorldsOnStartup()) {
            ensureWorld(config.getOverworldName(), World.Environment.NORMAL);
            ensureWorld(config.getNetherName(), World.Environment.NETHER);
            ensureWorld(config.getEndName(), World.Environment.THE_END);
        }
        loadAllFromDatabase();
    }

    public World ensureWorld(String name, World.Environment env) {
        World existing = Bukkit.getWorld(name);
        if (existing != null) return existing;
        WorldCreator wc = new WorldCreator(name);
        wc.environment(env);
        wc.generator(new VoidChunkGenerator());
        wc.generateStructures(false);
        World created = wc.createWorld();
        if (created != null) {
            created.setDifficulty(Difficulty.NORMAL);
            created.setSpawnLocation(0, config.getSpawnY(), 0);
        }
        return created;
    }

    public boolean isSkyBlockWorld(World world) {
        if (world == null) return false;
        String n = world.getName();
        return n.equalsIgnoreCase(config.getOverworldName())
                || n.equalsIgnoreCase(config.getNetherName())
                || n.equalsIgnoreCase(config.getEndName());
    }

    private void addPlayerIslandMapping(UUID uuid, int islandId) {
        List<Integer> list = playerIslandsMap.computeIfAbsent(uuid, k -> new CopyOnWriteArrayList<>());
        if (!list.contains(islandId)) {
            list.add(islandId);
        }
        activeIslandMap.putIfAbsent(uuid, islandId);
    }

    private void removePlayerIslandMapping(UUID uuid, int islandId) {
        List<Integer> list = playerIslandsMap.get(uuid);
        if (list != null) {
            list.remove(Integer.valueOf(islandId));
            if (list.isEmpty()) {
                playerIslandsMap.remove(uuid);
                activeIslandMap.remove(uuid);
            } else if (Objects.equals(activeIslandMap.get(uuid), islandId)) {
                activeIslandMap.put(uuid, list.get(0));
            }
        }
    }

    private void loadAllFromDatabase() {
        islandsById.clear();
        islandsByGrid.clear();
        playerIslandsMap.clear();
        activeIslandMap.clear();
        int maxIdx = -1;

        Connection conn = db.getConnection();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM islands")) {
            while (rs.next()) {
                int id = rs.getInt("id");
                int gridIdx = rs.getInt("grid_index");
                maxIdx = Math.max(maxIdx, gridIdx);
                int crystalLvl = 0;
                try { crystalLvl = rs.getInt("crystal_level"); } catch (SQLException ignored) {}
                boolean endClaimed = false;
                try { endClaimed = rs.getInt("end_portal_claimed") == 1; } catch (SQLException ignored) {}
                int obCount = 0;
                try { obCount = rs.getInt("oneblock_count"); } catch (SQLException ignored) {}
                int totalLvl = rs.getInt("level");
                int blockLvl = Math.max(0, totalLvl - crystalLvl);
                Island island = new Island(
                        id,
                        gridIdx,
                        rs.getString("name"),
                        UUID.fromString(rs.getString("owner_uuid")),
                        IslandTemplate.fromString(rs.getString("template")),
                        rs.getInt("center_x"),
                        rs.getInt("center_z"),
                        rs.getString("home_world"),
                        rs.getDouble("home_x"),
                        rs.getDouble("home_y"),
                        rs.getDouble("home_z"),
                        rs.getFloat("home_yaw"),
                        rs.getFloat("home_pitch"),
                        rs.getDouble("worth"),
                        blockLvl,
                        crystalLvl,
                        rs.getString("border_color"),
                        rs.getDouble("bank_coins"),
                        rs.getInt("bank_crystals"),
                        rs.getInt("bank_exp"),
                        rs.getLong("last_regen_time"),
                        rs.getLong("created_at")
                );
                island.setEndPortalClaimed(endClaimed);
                island.setOneBlockCount(obCount);
                islandsById.put(id, island);
                int[] gridCoords = IslandGrid.getGridCoords(gridIdx);
                islandsByGrid.put(packGrid(gridCoords[0], gridCoords[1]), island);
                addPlayerIslandMapping(island.getOwnerUuid(), id);
            }

            try (ResultSet mrs = st.executeQuery("SELECT * FROM island_members")) {
                while (mrs.next()) {
                    Island isl = islandsById.get(mrs.getInt("island_id"));
                    if (isl != null) {
                        UUID u = UUID.fromString(mrs.getString("player_uuid"));
                        IslandRole role = IslandRole.fromString(mrs.getString("role"), IslandRole.MEMBER);
                        isl.getMembers().put(u, role);
                        isl.getMemberNames().put(u, mrs.getString("player_name"));
                        if (role.isAtLeast(IslandRole.MEMBER)) {
                            addPlayerIslandMapping(u, isl.getId());
                        }
                    }
                }
            }
            try (ResultSet crs = st.executeQuery("SELECT * FROM island_coops")) {
                while (crs.next()) {
                    Island isl = islandsById.get(crs.getInt("island_id"));
                    if (isl != null) {
                        isl.getCoops().put(UUID.fromString(crs.getString("player_uuid")), crs.getString("player_name"));
                    }
                }
            }
            try (ResultSet brs = st.executeQuery("SELECT * FROM island_bans")) {
                while (brs.next()) {
                    Island isl = islandsById.get(brs.getInt("island_id"));
                    if (isl != null) {
                        isl.getBans().put(UUID.fromString(brs.getString("player_uuid")), brs.getString("player_name"));
                    }
                }
            }
            try (ResultSet frs = st.executeQuery("SELECT * FROM island_flags")) {
                while (frs.next()) {
                    Island isl = islandsById.get(frs.getInt("island_id"));
                    if (isl == null) continue;
                    try {
                        IslandFlag flag = IslandFlag.valueOf(frs.getString("flag_key"));
                        String val = frs.getString("flag_value");
                        if (flag.getType() == IslandFlag.Type.PROTECTION) {
                            isl.getProtectionFlags().put(flag, IslandRole.fromString(val, flag.getDefaultRole()));
                        } else {
                            isl.getSettingFlags().put(flag, Boolean.parseBoolean(val));
                        }
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            try (ResultSet urs = st.executeQuery("SELECT * FROM island_upgrades")) {
                while (urs.next()) {
                    Island isl = islandsById.get(urs.getInt("island_id"));
                    if (isl != null) {
                        isl.getUpgrades().put(urs.getString("upgrade_key"), urs.getInt("level"));
                    }
                }
            }
            try (ResultSet bsrs = st.executeQuery("SELECT * FROM island_boosters")) {
                while (bsrs.next()) {
                    Island isl = islandsById.get(bsrs.getInt("island_id"));
                    if (isl != null) {
                        isl.getBoosters().put(bsrs.getString("booster_key"), bsrs.getLong("expires_at"));
                    }
                }
            }
            try (ResultSet msrs = st.executeQuery("SELECT * FROM island_missions")) {
                while (msrs.next()) {
                    Island isl = islandsById.get(msrs.getInt("island_id"));
                    if (isl != null) {
                        String mid = msrs.getString("mission_id");
                        isl.getMissionProgress().put(mid, msrs.getInt("progress"));
                        if (msrs.getInt("claimed") == 1) {
                            isl.getMissionClaimed().add(mid);
                        }
                    }
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to load islands from SQLite: " + e.getMessage());
        }
        nextGridIndex.set(maxIdx + 1);
    }

    public Island getIsland(int id) {
        return islandsById.get(id);
    }

    public Island getIsland(Player player) {
        return getIsland(player.getUniqueId());
    }

    public Island getIsland(UUID playerUuid) {
        Integer id = activeIslandMap.get(playerUuid);
        if (id != null) {
            Island isl = islandsById.get(id);
            if (isl != null) return isl;
        }
        List<Integer> list = playerIslandsMap.get(playerUuid);
        if (list != null && !list.isEmpty()) {
            return islandsById.get(list.get(0));
        }
        return null;
    }

    public List<Island> getPlayerIslands(UUID uuid) {
        List<Integer> ids = playerIslandsMap.get(uuid);
        if (ids == null || ids.isEmpty()) return List.of();
        List<Island> out = new ArrayList<>();
        for (Integer id : ids) {
            Island isl = islandsById.get(id);
            if (isl != null) out.add(isl);
        }
        return out;
    }

    public boolean canJoinAnotherIsland(UUID uuid) {
        return getPlayerIslands(uuid).size() < config.getMaxIslandsPerPlayer();
    }

    public void switchActiveIsland(Player player, int islandId) {
        List<Integer> ids = playerIslandsMap.get(player.getUniqueId());
        if (ids == null || !ids.contains(islandId)) return;
        Island target = islandsById.get(islandId);
        if (target == null) return;
        activeIslandMap.put(player.getUniqueId(), islandId);
        lang.sendMessage(player, "messages.island-switched", target.getName());
    }

    public Island getIslandAt(Location loc) {
        if (loc == null || loc.getWorld() == null || !isSkyBlockWorld(loc.getWorld())) {
            return null;
        }
        int spacing = config.getIslandSpacing();
        int gx = IslandGrid.toGridCoord(loc.getX(), spacing);
        int gz = IslandGrid.toGridCoord(loc.getZ(), spacing);
        Island island = islandsByGrid.get(packGrid(gx, gz));
        if (island != null && island.isWithinBounds(loc.getBlockX(), loc.getBlockZ(), config.getBaseRadius())) {
            return island;
        }
        return null;
    }

    public Collection<Island> getAllIslands() {
        return islandsById.values();
    }

    public List<Island> getOpenIslands() {
        return islandsById.values().stream()
                .filter(i -> !i.getSetting(IslandFlag.LOCKED))
                .sorted(Comparator.comparingInt(Island::getLevel).reversed())
                .toList();
    }

    public static final Comparator<Island> TOP_COMPARATOR =
            Comparator.comparingInt(Island::getLevel)
                    .thenComparingDouble(Island::getWorth)
                    .reversed();

    public List<Island> getTopIslands() {
        return islandsById.values().stream()
                .sorted(TOP_COMPARATOR)
                .toList();
    }

    public Island findIslandByQuery(String query) {
        if (query == null || query.isBlank()) return null;
        Player online = Bukkit.getPlayerExact(query);
        if (online != null) {
            Island byPlayer = getIsland(online);
            if (byPlayer != null) return byPlayer;
        }
        for (Island isl : islandsById.values()) {
            if (isl.getName().equalsIgnoreCase(query)) return isl;
            for (String mName : isl.getMemberNames().values()) {
                if (mName.equalsIgnoreCase(query)) return isl;
            }
        }
        return null;
    }

    public Island createIsland(Player player, IslandTemplate template) {
        if (!canJoinAnotherIsland(player.getUniqueId())) {
            lang.sendMessage(player, "messages.island-max-limit", config.getMaxIslandsPerPlayer());
            return null;
        }
        World overworld = ensureWorld(config.getOverworldName(), World.Environment.NORMAL);
        World nether = ensureWorld(config.getNetherName(), World.Environment.NETHER);
        World end = ensureWorld(config.getEndName(), World.Environment.THE_END);

        int gridIdx = nextGridIndex.getAndIncrement();
        int spacing = config.getIslandSpacing();
        int[] gridCoords = IslandGrid.getGridCoords(gridIdx);
        int cx = gridCoords[0] * spacing;
        int cz = gridCoords[1] * spacing;
        int cy = config.getSpawnY();

        ItemStack guide = (config.isGiveTechGuideOnCreate() && plugin.getTechManager() != null)
                ? plugin.getTechManager().createGuideBook(player)
                : null;
        Location spawnLoc = template.generate(overworld, cx, cy, cz, guide);
        if (nether != null) template.generateNetherPlatform(nether, cx, cy, cz);
        if (end != null) template.generateEndPlatform(end, cx, cy, cz);

        long now = System.currentTimeMillis();
        int ordinal = getPlayerIslands(player.getUniqueId()).size() + 1;
        String islandName = ordinal == 1 ? player.getName() + "'s Island" : player.getName() + "'s Island #" + ordinal;
        int newId = -1;
        try (PreparedStatement ps = db.getConnection().prepareStatement("""
                INSERT INTO islands (grid_index, name, owner_uuid, template, center_x, center_z,
                    home_world, home_x, home_y, home_z, home_yaw, home_pitch, border_color, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, gridIdx);
            ps.setString(2, islandName);
            ps.setString(3, player.getUniqueId().toString());
            ps.setString(4, template.name());
            ps.setInt(5, cx);
            ps.setInt(6, cz);
            ps.setString(7, overworld.getName());
            ps.setDouble(8, spawnLoc.getX());
            ps.setDouble(9, spawnLoc.getY());
            ps.setDouble(10, spawnLoc.getZ());
            ps.setFloat(11, spawnLoc.getYaw());
            ps.setFloat(12, spawnLoc.getPitch());
            ps.setString(13, config.getDefaultBorderColor());
            ps.setLong(14, now);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    newId = keys.getInt(1);
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to insert island: " + e.getMessage());
            return null;
        }

        Island island = new Island(
                newId, gridIdx, islandName, player.getUniqueId(), template,
                cx, cz, overworld.getName(), spawnLoc.getX(), spawnLoc.getY(), spawnLoc.getZ(),
                spawnLoc.getYaw(), spawnLoc.getPitch(), 0.0, 0, 0, config.getDefaultBorderColor(),
                0.0, 0, 0, 0L, now
        );
        island.getSettingFlags().put(IslandFlag.VOID_TELEPORT, config.isVoidTeleportDefault());
        island.getMembers().put(player.getUniqueId(), IslandRole.OWNER);
        island.getMemberNames().put(player.getUniqueId(), player.getName());
        saveMember(island.getId(), player.getUniqueId(), player.getName(), IslandRole.OWNER);

        islandsById.put(newId, island);
        islandsByGrid.put(packGrid(gridCoords[0], gridCoords[1]), island);
        addPlayerIslandMapping(player.getUniqueId(), newId);
        activeIslandMap.put(player.getUniqueId(), newId);

        teleportHome(player, island);
        lang.sendMessage(player, "messages.island-created", lang.format(player, template.getNameKey()));
        return island;
    }

    public boolean canEnterIsland(Player player, Island island) {
        if (island == null || player.hasPermission("skyblockplus.admin")) {
            return true;
        }
        if (island.isBanned(player.getUniqueId())) {
            lang.sendMessage(player, "messages.island-player-banned");
            return false;
        }
        if (!island.isMember(player.getUniqueId())
                && !island.getCoops().containsKey(player.getUniqueId())
                && island.getSetting(IslandFlag.LOCKED)) {
            lang.sendMessage(player, "messages.island-locked");
            return false;
        }
        return true;
    }

    public boolean teleportHome(Player player, Island island) {
        if (island == null) {
            lang.sendMessage(player, "messages.island-none");
            return false;
        }
        if (island.isBanned(player.getUniqueId())) {
            lang.sendMessage(player, "messages.island-player-banned");
            return false;
        }
        if (!island.isMember(player.getUniqueId())
                && !island.getCoops().containsKey(player.getUniqueId())
                && island.getSetting(IslandFlag.LOCKED)
                && !player.hasPermission("skyblockplus.admin")) {
            lang.sendMessage(player, "messages.island-locked");
            return false;
        }
        Location home = island.getHomeLocation();
        if (home == null) {
            World ow = ensureWorld(config.getOverworldName(), World.Environment.NORMAL);
            home = new Location(ow, island.getCenterX() + 0.5, config.getSpawnY() + 1.1, island.getCenterZ() + 0.5);
        }
        if (plugin.getUtilityManager() != null) {
            plugin.getUtilityManager().recordBackLocation(player);
        }
        if (!player.teleport(home)) return false;
        syncPlayerWorldBorder(player, island);
        updateFlightForPlayer(player, island);
        return true;
    }

    public void visitIsland(Player visitor, Island target) {
        if (teleportHome(visitor, target)) {
            lang.sendMessage(visitor, "messages.island-visit-teleported", target.getName());
        }
    }

    public boolean teleportNether(Player player, Island island) {
        if (island == null) {
            lang.sendMessage(player, "messages.island-none");
            return false;
        }
        int req = config.getNetherUnlockLevel();
        if (island.getLevel() < req && !player.hasPermission("skyblockplus.admin")) {
            lang.sendMessage(player, "messages.nether-locked-level", req, island.getLevel());
            return false;
        }
        World nether = ensureWorld(config.getNetherName(), World.Environment.NETHER);
        if (nether == null) {
            plugin.getLogger().warning("Cannot open Island Nether '" + config.getNetherName()
                    + "' — check that allow-nether=true is enabled in server.properties.");
            lang.sendMessage(player, "messages.nether-disabled-server");
            return false;
        }
        if (nether.getBlockAt(island.getCenterX(), config.getSpawnY(), island.getCenterZ()).getType().isAir()) {
            island.getTemplate().generateNetherPlatform(nether, island.getCenterX(), config.getSpawnY(), island.getCenterZ());
        }
        if (plugin.getUtilityManager() != null) {
            plugin.getUtilityManager().recordBackLocation(player);
        }
        Location target = new Location(nether, island.getCenterX() + 0.5, config.getSpawnY() + 1.1, island.getCenterZ() + 0.5);
        if (!player.teleport(target)) return false;
        syncPlayerWorldBorder(player, island);
        updateFlightForPlayer(player, island);
        lang.sendMessage(player, "messages.nether-teleported");
        return true;
    }

    public boolean teleportEnd(Player player, Island island) {
        if (island == null) {
            lang.sendMessage(player, "messages.island-none");
            return false;
        }
        World end = ensureWorld(config.getEndName(), World.Environment.THE_END);
        if (end == null) {
            plugin.getLogger().warning("Cannot open Island End '" + config.getEndName()
                    + "' — check that allow-end=true is enabled in bukkit.yml.");
            lang.sendMessage(player, "messages.end-disabled-server");
            return false;
        }
        if (end.getBlockAt(island.getCenterX(), config.getSpawnY(), island.getCenterZ()).getType().isAir()) {
            island.getTemplate().generateEndPlatform(end, island.getCenterX(), config.getSpawnY(), island.getCenterZ());
        }
        if (plugin.getUtilityManager() != null) {
            plugin.getUtilityManager().recordBackLocation(player);
        }
        Location target = new Location(end, island.getCenterX() + 0.5, config.getSpawnY() + 1.1, island.getCenterZ() + 0.5);
        if (!player.teleport(target)) return false;
        syncPlayerWorldBorder(player, island);
        updateFlightForPlayer(player, island);
        return true;
    }

    public boolean claimEndPortalFrames(Player player, Island island) {
        if (island == null) {
            lang.sendMessage(player, "messages.island-none");
            return false;
        }
        if (!island.getRole(player.getUniqueId()).isAtLeast(IslandRole.MEMBER)) {
            lang.sendMessage(player, "messages.protection-denied", "MEMBER");
            return false;
        }
        int req = config.getEndPortalUnlockLevel();
        if (island.getLevel() < req && !player.hasPermission("skyblockplus.admin")) {
            lang.sendMessage(player, "messages.end-portal-locked-level", req, island.getLevel());
            return false;
        }
        if (island.isEndPortalClaimed()) {
            lang.sendMessage(player, "messages.end-portal-already-claimed");
            return false;
        }
        island.setEndPortalClaimed(true);
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "UPDATE islands SET end_portal_claimed=1 WHERE id=?")) {
            ps.setInt(1, island.getId());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
        Map<Integer, ItemStack> left = player.getInventory().addItem(new ItemStack(Material.END_PORTAL_FRAME, 12));
        for (ItemStack rem : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), rem);
        }
        lang.sendMessage(player, "messages.end-portal-claimed");
        return true;
    }

    public void setHome(Player player) {
        Island island = getIsland(player);
        if (island == null) {
            lang.sendMessage(player, "messages.island-none");
            return;
        }
        if (!island.getRole(player.getUniqueId()).isAtLeast(IslandRole.ADMIN)) {
            lang.sendMessage(player, "messages.protection-denied", "ADMIN");
            return;
        }
        Location loc = player.getLocation();
        Island at = getIslandAt(loc);
        if (at == null || at.getId() != island.getId()) {
            lang.sendMessage(player, "messages.protection-denied", "INSIDE_ISLAND");
            return;
        }
        island.setHome(loc);
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "UPDATE islands SET home_world=?, home_x=?, home_y=?, home_z=?, home_yaw=?, home_pitch=? WHERE id=?")) {
            ps.setString(1, island.getHomeWorld());
            ps.setDouble(2, island.getHomeX());
            ps.setDouble(3, island.getHomeY());
            ps.setDouble(4, island.getHomeZ());
            ps.setFloat(5, island.getHomeYaw());
            ps.setFloat(6, island.getHomePitch());
            ps.setInt(7, island.getId());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to update island home: " + e.getMessage());
        }
        lang.sendMessage(player, "messages.island-sethome");
    }

    public void regenerateIsland(Player player, IslandTemplate template) {
        Island island = getIsland(player);
        if (island == null) {
            lang.sendMessage(player, "messages.island-none");
            return;
        }
        if (!island.getOwnerUuid().equals(player.getUniqueId())) {
            lang.sendMessage(player, "messages.protection-denied", "OWNER");
            return;
        }
        long now = System.currentTimeMillis();
        long cooldownMs = config.getRegenCooldownSeconds() * 1000L;
        long elapsed = now - island.getLastRegenTime();
        if (elapsed < cooldownMs && !player.hasPermission("skyblockplus.admin")) {
            long waitSec = (cooldownMs - elapsed) / 1000L;
            lang.sendMessage(player, "messages.island-regen-cooldown", waitSec);
            return;
        }
        World ow = ensureWorld(config.getOverworldName(), World.Environment.NORMAL);
        ItemStack guide = (config.isGiveTechGuideOnCreate() && plugin.getTechManager() != null)
                ? plugin.getTechManager().createGuideBook(player)
                : null;
        Location loc = template.generate(ow, island.getCenterX(), config.getSpawnY(), island.getCenterZ(), guide);
        island.setTemplate(template);
        island.setHome(loc);
        island.setLastRegenTime(now);
        island.setOneBlockCount(0);
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "UPDATE islands SET template=?, home_world=?, home_x=?, home_y=?, home_z=?, last_regen_time=?, oneblock_count=0 WHERE id=?")) {
            ps.setString(1, template.name());
            ps.setString(2, ow.getName());
            ps.setDouble(3, loc.getX());
            ps.setDouble(4, loc.getY());
            ps.setDouble(5, loc.getZ());
            ps.setLong(6, now);
            ps.setInt(7, island.getId());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to persist island regen: " + e.getMessage());
        }
        teleportHome(player, island);
        lang.sendMessage(player, "messages.island-regenerated", lang.format(player, template.getNameKey()));
    }

    public void disbandOrLeave(Player player) {
        Island island = getIsland(player);
        if (island == null) {
            lang.sendMessage(player, "messages.island-none");
            return;
        }
        if (island.getOwnerUuid().equals(player.getUniqueId())) {
            int id = island.getId();
            int[] gridCoords = IslandGrid.getGridCoords(island.getGridIndex());
            islandsById.remove(id);
            islandsByGrid.remove(packGrid(gridCoords[0], gridCoords[1]));
            joinRequests.remove(id);
            for (UUID member : new ArrayList<>(island.getMembers().keySet())) {
                removePlayerIslandMapping(member, id);
                Player p = Bukkit.getPlayer(member);
                if (p != null) {
                    p.setWorldBorder(null);
                    lang.sendMessage(p, "messages.island-disbanded");
                }
            }
            removePlayerIslandMapping(island.getOwnerUuid(), id);
            String[] tables = {"island_members", "island_coops", "island_bans", "island_flags",
                    "island_upgrades", "island_boosters", "island_warps", "island_ratings",
                    "island_bank_logs", "island_missions", "island_chests"};
            try {
                for (String t : tables) {
                    try (PreparedStatement ps = db.getConnection().prepareStatement("DELETE FROM " + t + " WHERE island_id=?")) {
                        ps.setInt(1, id);
                        ps.executeUpdate();
                    }
                }
                try (PreparedStatement ps = db.getConnection().prepareStatement("DELETE FROM islands WHERE id=?")) {
                    ps.setInt(1, id);
                    ps.executeUpdate();
                }
            } catch (SQLException e) {
                plugin.getLogger().warning("Failed to disband island in DB: " + e.getMessage());
            }
        } else {
            island.getMembers().remove(player.getUniqueId());
            island.getMemberNames().remove(player.getUniqueId());
            removePlayerIslandMapping(player.getUniqueId(), island.getId());
            deleteMember(island.getId(), player.getUniqueId());
            lang.sendMessage(player, "messages.island-left");
        }
    }

    public void sendJoinRequest(Player applicant, Island targetIsland) {
        if (targetIsland == null) return;
        if (targetIsland.isMember(applicant.getUniqueId())) {
            return;
        }
        if (!canJoinAnotherIsland(applicant.getUniqueId())) {
            lang.sendMessage(applicant, "messages.island-max-limit", config.getMaxIslandsPerPlayer());
            return;
        }
        joinRequests.computeIfAbsent(targetIsland.getId(), k -> new ConcurrentHashMap<>())
                .put(applicant.getUniqueId(), new JoinRequest(applicant.getUniqueId(), applicant.getName(), System.currentTimeMillis()));
        lang.sendMessage(applicant, "messages.island-join-request-sent", targetIsland.getName());
        for (Map.Entry<UUID, IslandRole> m : targetIsland.getMembers().entrySet()) {
            if (m.getValue().isAtLeast(IslandRole.ADMIN)) {
                Player admin = Bukkit.getPlayer(m.getKey());
                if (admin != null) {
                    lang.sendMessage(admin, "messages.island-join-request-received", applicant.getName());
                }
            }
        }
    }

    public Collection<JoinRequest> getJoinRequests(int islandId) {
        Map<UUID, JoinRequest> map = joinRequests.get(islandId);
        return map == null ? List.of() : new ArrayList<>(map.values());
    }

    public void approveJoinRequest(Player admin, Island island, UUID applicantUuid) {
        if (island == null || !island.getRole(admin.getUniqueId()).isAtLeast(IslandRole.ADMIN)) {
            lang.sendMessage(admin, "messages.protection-denied", "ADMIN");
            return;
        }
        Map<UUID, JoinRequest> map = joinRequests.get(island.getId());
        if (map == null) return;
        JoinRequest req = map.remove(applicantUuid);
        if (req == null) return;
        if (!canJoinAnotherIsland(applicantUuid)) {
            lang.sendMessage(admin, "messages.island-max-limit", config.getMaxIslandsPerPlayer());
            return;
        }
        int limit = config.getBaseTeamLimit() + island.getUpgradeLevel("TEAM_LIMIT") * 2;
        if (island.getMembers().size() >= limit) {
            lang.sendMessage(admin, "messages.island-team-full", limit);
            return;
        }
        island.getMembers().put(applicantUuid, IslandRole.MEMBER);
        island.getMemberNames().put(applicantUuid, req.playerName());
        addPlayerIslandMapping(applicantUuid, island.getId());
        saveMember(island.getId(), applicantUuid, req.playerName(), IslandRole.MEMBER);
        lang.sendMessage(admin, "messages.island-join-approved", req.playerName());
        Player applicant = Bukkit.getPlayer(applicantUuid);
        if (applicant != null) {
            activeIslandMap.put(applicantUuid, island.getId());
            lang.sendMessage(applicant, "messages.island-joined", applicant.getName());
        }
    }

    public void denyJoinRequest(Player admin, Island island, UUID applicantUuid) {
        if (island == null || !island.getRole(admin.getUniqueId()).isAtLeast(IslandRole.ADMIN)) return;
        Map<UUID, JoinRequest> map = joinRequests.get(island.getId());
        if (map == null) return;
        JoinRequest req = map.remove(applicantUuid);
        if (req != null) {
            lang.sendMessage(admin, "messages.island-join-denied", req.playerName());
        }
    }

    public int getNextCrystalLevelCost(Island island) {
        return calculateCrystalLevelCost(island.getCrystalLevel(), config.getCrystalLevelBaseCost(), config.getCrystalLevelStepCost());
    }

    public static int calculateCrystalLevelCost(int currentCrystalLevel, int baseCost, int stepCost) {
        return baseCost + Math.max(0, currentCrystalLevel) * stepCost;
    }

    public boolean upgradeIslandLevelWithCrystals(Player player, Island island) {
        if (island == null) {
            lang.sendMessage(player, "messages.island-none");
            return false;
        }
        if (!island.getRole(player.getUniqueId()).isAtLeast(IslandRole.MEMBER)) {
            lang.sendMessage(player, "messages.protection-denied", "MEMBER");
            return false;
        }
        int cost = getNextCrystalLevelCost(island);
        if (!plugin.getEconomyManager().withdrawCrystals(player.getUniqueId(), cost)) {
            lang.sendMessage(player, "messages.not-enough-crystals", cost);
            return false;
        }
        island.setCrystalLevel(island.getCrystalLevel() + 1);
        persistLevels(island);
        if (plugin.getMissionManager() != null) {
            plugin.getMissionManager().setProgress(island, "ISLAND_LEVEL_10", island.getLevel());
        }
        lang.sendMessage(player, "messages.island-crystal-levelup", cost, island.getLevel());
        return true;
    }

    public void invitePlayer(Player inviter, Player target) {
        Island island = getIsland(inviter);
        if (island == null) {
            lang.sendMessage(inviter, "messages.island-none");
            return;
        }
        if (!island.getRole(inviter.getUniqueId()).isAtLeast(IslandRole.ADMIN)) {
            lang.sendMessage(inviter, "messages.protection-denied", "ADMIN");
            return;
        }
        if (island.isMember(target.getUniqueId()) || !canJoinAnotherIsland(target.getUniqueId())) {
            lang.sendMessage(inviter, "messages.island-max-limit", config.getMaxIslandsPerPlayer());
            return;
        }
        int limit = config.getBaseTeamLimit() + island.getUpgradeLevel("TEAM_LIMIT") * 2;
        if (island.getMembers().size() >= limit) {
            lang.sendMessage(inviter, "messages.island-team-full", limit);
            return;
        }
        pendingInvites.put(target.getUniqueId(),
                new PendingInvite(island.getId(), inviter.getUniqueId(), inviter.getName(), System.currentTimeMillis() + 60000L));
        lang.sendMessage(inviter, "messages.island-invited", target.getName());
        lang.sendMessage(target, "messages.island-invite-received", inviter.getName());
    }

    public void acceptInvite(Player player, String inviterName) {
        PendingInvite inv = pendingInvites.get(player.getUniqueId());
        if (inv == null || inv.expiresAt() < System.currentTimeMillis()
                || (inviterName != null && !inv.inviterName().equalsIgnoreCase(inviterName))) {
            lang.sendMessage(player, "messages.island-no-invite");
            return;
        }
        if (!canJoinAnotherIsland(player.getUniqueId())) {
            lang.sendMessage(player, "messages.island-max-limit", config.getMaxIslandsPerPlayer());
            return;
        }
        Island island = islandsById.get(inv.islandId());
        if (island == null) {
            lang.sendMessage(player, "messages.island-no-invite");
            return;
        }
        int limit = config.getBaseTeamLimit() + island.getUpgradeLevel("TEAM_LIMIT") * 2;
        if (island.getMembers().size() >= limit) {
            lang.sendMessage(player, "messages.island-team-full", limit);
            return;
        }
        pendingInvites.remove(player.getUniqueId());
        island.getMembers().put(player.getUniqueId(), IslandRole.MEMBER);
        island.getMemberNames().put(player.getUniqueId(), player.getName());
        addPlayerIslandMapping(player.getUniqueId(), island.getId());
        activeIslandMap.put(player.getUniqueId(), island.getId());
        saveMember(island.getId(), player.getUniqueId(), player.getName(), IslandRole.MEMBER);
        for (UUID m : island.getMembers().keySet()) {
            Player mp = Bukkit.getPlayer(m);
            if (mp != null) lang.sendMessage(mp, "messages.island-joined", player.getName());
        }
        teleportHome(player, island);
    }

    public void kickMember(Player actor, UUID targetUuid) {
        Island island = getIsland(actor);
        if (island == null || !island.getRole(actor.getUniqueId()).isAtLeast(IslandRole.ADMIN)) {
            lang.sendMessage(actor, "messages.protection-denied", "ADMIN");
            return;
        }
        if (targetUuid.equals(island.getOwnerUuid()) || targetUuid.equals(actor.getUniqueId())) {
            return;
        }
        String name = island.getMemberNames().getOrDefault(targetUuid, targetUuid.toString());
        island.getMembers().remove(targetUuid);
        island.getMemberNames().remove(targetUuid);
        removePlayerIslandMapping(targetUuid, island.getId());
        deleteMember(island.getId(), targetUuid);
        lang.sendMessage(actor, "messages.island-kicked", name);
        Player tp = Bukkit.getPlayer(targetUuid);
        if (tp != null) {
            lang.sendMessage(tp, "messages.island-kicked", name);
        }
    }

    public void changeRole(Player actor, UUID targetUuid, boolean promote) {
        Island island = getIsland(actor);
        if (island == null || !island.getOwnerUuid().equals(actor.getUniqueId())) {
            lang.sendMessage(actor, "messages.protection-denied", "OWNER");
            return;
        }
        IslandRole current = island.getMembers().get(targetUuid);
        if (current == null || current == IslandRole.OWNER) return;
        IslandRole next = promote
                ? (current == IslandRole.MEMBER ? IslandRole.ADMIN : IslandRole.ADMIN)
                : (current == IslandRole.ADMIN ? IslandRole.MEMBER : IslandRole.MEMBER);
        island.getMembers().put(targetUuid, next);
        String name = island.getMemberNames().getOrDefault(targetUuid, targetUuid.toString());
        saveMember(island.getId(), targetUuid, name, next);
        lang.sendMessage(actor, "messages.island-promoted", name, lang.format(actor, "roles." + next.name()));
    }

    public void renameIsland(Player actor, String newName) {
        Island island = getIsland(actor);
        if (island == null) {
            lang.sendMessage(actor, "messages.island-none");
            return;
        }
        if (!island.getRole(actor.getUniqueId()).isAtLeast(IslandRole.ADMIN)) {
            lang.sendMessage(actor, "messages.protection-denied", "ADMIN");
            return;
        }
        String clean = newName.trim();
        if (clean.length() > 32) clean = clean.substring(0, 32);
        island.setName(clean);
        try (PreparedStatement ps = db.getConnection().prepareStatement("UPDATE islands SET name=? WHERE id=?")) {
            ps.setString(1, clean);
            ps.setInt(2, island.getId());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
        lang.sendMessage(actor, "messages.island-renamed", clean);
    }

    public void transferOwnership(Player owner, UUID targetUuid) {
        Island island = getIsland(owner);
        if (island == null) {
            lang.sendMessage(owner, "messages.island-none");
            return;
        }
        if (!island.getOwnerUuid().equals(owner.getUniqueId())) {
            lang.sendMessage(owner, "messages.protection-denied", "OWNER");
            return;
        }
        if (!island.isMember(targetUuid) || targetUuid.equals(owner.getUniqueId())) {
            lang.sendMessage(owner, "messages.player-not-found");
            return;
        }
        String targetName = island.getMemberNames().getOrDefault(targetUuid, targetUuid.toString());
        island.setOwnerUuid(targetUuid);
        island.getMembers().put(owner.getUniqueId(), IslandRole.ADMIN);
        island.getMembers().put(targetUuid, IslandRole.OWNER);
        saveMember(island.getId(), owner.getUniqueId(), owner.getName(), IslandRole.ADMIN);
        saveMember(island.getId(), targetUuid, targetName, IslandRole.OWNER);
        try (PreparedStatement ps = db.getConnection().prepareStatement("UPDATE islands SET owner_uuid=? WHERE id=?")) {
            ps.setString(1, targetUuid.toString());
            ps.setInt(2, island.getId());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
        lang.sendMessage(owner, "messages.island-transferred", targetName);
    }

    public void addCoop(Player actor, Player target) {
        Island island = getIsland(actor);
        if (island == null || !island.getRole(actor.getUniqueId()).isAtLeast(IslandRole.ADMIN)) {
            lang.sendMessage(actor, "messages.protection-denied", "ADMIN");
            return;
        }
        island.getCoops().put(target.getUniqueId(), target.getName());
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO island_coops (island_id, player_uuid, player_name) VALUES (?, ?, ?)")) {
            ps.setInt(1, island.getId());
            ps.setString(2, target.getUniqueId().toString());
            ps.setString(3, target.getName());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
        lang.sendMessage(actor, "messages.island-cooped", target.getName());
    }

    public void removeCoop(Player actor, UUID targetUuid) {
        Island island = getIsland(actor);
        if (island == null || !island.getRole(actor.getUniqueId()).isAtLeast(IslandRole.ADMIN)) return;
        String name = island.getCoops().remove(targetUuid);
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "DELETE FROM island_coops WHERE island_id=? AND player_uuid=?")) {
            ps.setInt(1, island.getId());
            ps.setString(2, targetUuid.toString());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
        if (name != null) lang.sendMessage(actor, "messages.island-uncooped", name);
    }

    public void banPlayer(Player actor, Player target) {
        Island island = getIsland(actor);
        if (island == null || !island.getRole(actor.getUniqueId()).isAtLeast(IslandRole.ADMIN)) {
            lang.sendMessage(actor, "messages.protection-denied", "ADMIN");
            return;
        }
        if (island.isMember(target.getUniqueId())) return;
        island.getBans().put(target.getUniqueId(), target.getName());
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO island_bans (island_id, player_uuid, player_name) VALUES (?, ?, ?)")) {
            ps.setInt(1, island.getId());
            ps.setString(2, target.getUniqueId().toString());
            ps.setString(3, target.getName());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
        Island at = getIslandAt(target.getLocation());
        if (at != null && at.getId() == island.getId()) {
            if (plugin.getLobbyManager() != null) {
                plugin.getLobbyManager().teleportLobby(target);
            } else {
                target.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
            }
        }
        lang.sendMessage(actor, "messages.island-banned", target.getName());
    }

    public void unbanPlayer(Player actor, UUID targetUuid) {
        Island island = getIsland(actor);
        if (island == null || !island.getRole(actor.getUniqueId()).isAtLeast(IslandRole.ADMIN)) return;
        String name = island.getBans().remove(targetUuid);
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "DELETE FROM island_bans WHERE island_id=? AND player_uuid=?")) {
            ps.setInt(1, island.getId());
            ps.setString(2, targetUuid.toString());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
        if (name != null) lang.sendMessage(actor, "messages.island-unbanned", name);
    }

    public void cycleOrToggleFlag(Player actor, Island island, IslandFlag flag) {
        if (!island.getRole(actor.getUniqueId()).isAtLeast(IslandRole.ADMIN)) {
            lang.sendMessage(actor, "messages.protection-denied", "ADMIN");
            return;
        }
        String value;
        if (flag.getType() == IslandFlag.Type.PROTECTION) {
            IslandRole next = island.getProtectionFlags().getOrDefault(flag, flag.getDefaultRole()).nextProtectionRole();
            island.getProtectionFlags().put(flag, next);
            value = next.name();
        } else {
            boolean next = !island.getSetting(flag);
            island.getSettingFlags().put(flag, next);
            value = Boolean.toString(next);
        }
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO island_flags (island_id, flag_key, flag_value) VALUES (?, ?, ?)")) {
            ps.setInt(1, island.getId());
            ps.setString(2, flag.name());
            ps.setString(3, value);
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
    }

    public void setBorderColor(Player actor, Island island, String color) {
        if (!island.getRole(actor.getUniqueId()).isAtLeast(IslandRole.ADMIN)) {
            lang.sendMessage(actor, "messages.protection-denied", "ADMIN");
            return;
        }
        island.setBorderColor(color.toUpperCase());
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "UPDATE islands SET border_color=? WHERE id=?")) {
            ps.setString(1, island.getBorderColor());
            ps.setInt(2, island.getId());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            Island at = getIslandAt(p.getLocation());
            if (at != null && at.getId() == island.getId()) {
                syncPlayerWorldBorder(p, island);
            }
        }
        lang.sendMessage(actor, "messages.island-border-changed", lang.format(actor, "border." + island.getBorderColor()));
    }

    public void syncPlayerWorldBorder(Player player, Island island) {
        if (island == null || !isSkyBlockWorld(player.getWorld())) {
            player.setWorldBorder(null);
            return;
        }
        String color = island.getBorderColor() == null ? "BLUE" : island.getBorderColor().toUpperCase();
        if ("OFF".equals(color)) {
            player.setWorldBorder(null);
            return;
        }
        WorldBorder wb = Bukkit.createWorldBorder();
        wb.setCenter(island.getCenterX() + 0.5, island.getCenterZ() + 0.5);
        double diameter = island.getRadius(config.getBaseRadius()) * 2.0 + 1.0;
        switch (color) {
            case "RED" -> {
                wb.setSize(diameter + 0.01);
                wb.changeSize(diameter, 60_000_000L);
            }
            case "GREEN" -> {
                wb.setSize(Math.max(1.0, diameter - 0.01));
                wb.changeSize(diameter, 60_000_000L);
            }
            default -> wb.setSize(diameter);
        }
        wb.setWarningDistance(5);
        player.setWorldBorder(wb);
    }

    public void updateFlightForPlayer(Player player, Island island) {
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        if (island != null && isSkyBlockWorld(player.getWorld()) && island.isMember(player.getUniqueId())) {
            boolean allow = island.getSetting(IslandFlag.FLY_ALLOWED) || island.isBoosterActive("FLY");
            if (allow && player.hasPermission("skyblockplus.fly")) {
                player.setAllowFlight(true);
                return;
            }
        }
        if (!player.hasPermission("skyblockplus.admin")) {
            player.setFlying(false);
            player.setAllowFlight(false);
        }
    }

    public void setIslandBiome(Player actor, Island island, IslandWorthRegistry.BiomeOption option) {
        if (!island.getRole(actor.getUniqueId()).isAtLeast(IslandRole.ADMIN)) {
            lang.sendMessage(actor, "messages.protection-denied", "ADMIN");
            return;
        }
        if (plugin.getEconomyManager() != null && !plugin.getEconomyManager().withdrawCoins(actor, option.cost())) {
            lang.sendMessage(actor, "messages.not-enough-coins", option.cost());
            return;
        }
        World ow = Bukkit.getWorld(config.getOverworldName());
        if (ow != null) {
            int r = Math.min(island.getRadius(config.getBaseRadius()), 64);
            int minY = ow.getMinHeight();
            int maxY = Math.min(ow.getMaxHeight(), config.getSpawnY() + 64);
            Biome biome = option.biome();
            for (int x = island.getCenterX() - r; x <= island.getCenterX() + r; x += 4) {
                for (int z = island.getCenterZ() - r; z <= island.getCenterZ() + r; z += 4) {
                    for (int y = minY; y < maxY; y += 8) {
                        ow.setBiome(x, y, z, biome);
                    }
                }
            }
        }
        lang.sendMessage(actor, "messages.island-biome-changed", lang.format(actor, option.langKey()));
    }

    private final Map<Integer, Long> recalcCooldowns = new ConcurrentHashMap<>();
    private final Set<Integer> recalcInFlight = ConcurrentHashMap.newKeySet();
    private final Set<Integer> dirtyOneBlockIslands = ConcurrentHashMap.newKeySet();

    public void recalculateLevel(Player actor, Island island) {
        if (!recalcInFlight.add(island.getId())) {
            if (actor != null) actor.sendMessage(lang.component("&eIsland level recalculation already in progress."));
            return;
        }
        if (actor != null && !actor.hasPermission("skyblockplus.admin")) {
            long now = System.currentTimeMillis();
            long last = recalcCooldowns.getOrDefault(island.getId(), 0L);
            if (now - last < 60_000L) {
                recalcInFlight.remove(island.getId());
                long rem = Math.max(1L, (60_000L - (now - last)) / 1000L);
                actor.sendMessage(lang.component(actor, "&ePlease wait " + rem + "s before recalculating island level again."));
                return;
            }
            recalcCooldowns.put(island.getId(), now);
        }
        World ow = Bukkit.getWorld(config.getOverworldName());
        if (ow == null) {
            recalcInFlight.remove(island.getId());
            return;
        }
        int r = Math.min(island.getRadius(config.getBaseRadius()), 48);
        int minX = island.getCenterX() - r;
        int maxX = island.getCenterX() + r;
        int minZ = island.getCenterZ() - r;
        int maxZ = island.getCenterZ() + r;
        int minY = Math.max(ow.getMinHeight(), config.getSpawnY() - 32);
        int maxY = Math.min(ow.getMaxHeight() - 1, config.getSpawnY() + 64);

        // Capture lightweight ChunkSnapshots on the main thread
        List<org.bukkit.ChunkSnapshot> snapshots = new ArrayList<>();
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                if (!ow.isChunkLoaded(cx, cz)) continue;
                snapshots.add(ow.getChunkAt(cx, cz).getChunkSnapshot(false, false, false));
            }
        }

        // Compute total worth asynchronously off the main thread
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            double totalWorth = 0.0;
            for (org.bukkit.ChunkSnapshot snap : snapshots) {
                int cx = snap.getX();
                int cz = snap.getZ();
                int xStart = Math.max(minX, cx << 4) - (cx << 4);
                int xEnd = Math.min(maxX, (cx << 4) + 15) - (cx << 4);
                int zStart = Math.max(minZ, cz << 4) - (cz << 4);
                int zEnd = Math.min(maxZ, (cz << 4) + 15) - (cz << 4);
                for (int lx = xStart; lx <= xEnd; lx++) {
                    for (int lz = zStart; lz <= zEnd; lz++) {
                        for (int y = minY; y <= maxY; y++) {
                            Material type = snap.getBlockType(lx, y, lz);
                            if (!type.isAir()) {
                                totalWorth += IslandWorthRegistry.getWorth(type);
                            }
                        }
                    }
                }
            }
            double rounded = Math.round(totalWorth * 10.0) / 10.0;
            int blockLevel = IslandWorthRegistry.calculateLevel(rounded);
            Bukkit.getScheduler().runTask(plugin, () -> {
                recalcInFlight.remove(island.getId());
                island.setWorth(rounded);
                island.setBlockLevel(blockLevel);
                persistLevels(island);
                int lvl = island.getLevel();
                if (plugin.getMissionManager() != null) {
                    plugin.getMissionManager().setProgress(island, "ISLAND_LEVEL_10", lvl);
                }
                if (actor != null && actor.isOnline()) {
                    if (plugin.getAchievementManager() != null) {
                        if (lvl >= 10) plugin.getAchievementManager().unlock(actor, "ISLAND_LV10");
                        if (lvl >= 50) plugin.getAchievementManager().unlock(actor, "ISLAND_LV50");
                        if (lvl >= 100) plugin.getAchievementManager().unlock(actor, "ISLAND_LV100");
                        if (lvl >= 200) plugin.getAchievementManager().unlock(actor, "ISLAND_LV200");
                    }
                    lang.sendMessage(actor, "messages.island-recalc", lvl, rounded);
                }
            });
        });
    }

    private void persistLevels(Island island) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "UPDATE islands SET worth=?, level=?, crystal_level=? WHERE id=?")) {
            ps.setDouble(1, island.getWorth());
            ps.setInt(2, island.getLevel());
            ps.setInt(3, island.getCrystalLevel());
            ps.setInt(4, island.getId());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
    }

    public void saveOneBlockCount(Island island) {
        if (island != null) {
            dirtyOneBlockIslands.add(island.getId());
        }
    }

    public void flushDirtyOneBlockCounts() {
        if (dirtyOneBlockIslands.isEmpty()) return;
        List<Integer> batch = new ArrayList<>(dirtyOneBlockIslands);
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "UPDATE islands SET oneblock_count=? WHERE id=?")) {
            for (Integer id : batch) {
                Island isl = islandsById.get(id);
                if (isl == null) continue;
                ps.setInt(1, isl.getOneBlockCount());
                ps.setInt(2, id);
                ps.addBatch();
            }
            ps.executeBatch();
            dirtyOneBlockIslands.removeAll(batch);
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to flush dirty OneBlock counts (will retry): " + e.getMessage());
        }
    }

    public boolean toggleTeamChat(Player player) {
        if (teamChatPlayers.contains(player.getUniqueId())) {
            teamChatPlayers.remove(player.getUniqueId());
            lang.sendMessage(player, "messages.team-chat-off");
            return false;
        } else {
            teamChatPlayers.add(player.getUniqueId());
            lang.sendMessage(player, "messages.team-chat-on");
            return true;
        }
    }

    public boolean isTeamChatEnabled(UUID uuid) {
        return teamChatPlayers.contains(uuid);
    }

    private void saveMember(int islandId, UUID uuid, String name, IslandRole role) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO island_members (island_id, player_uuid, player_name, role) VALUES (?, ?, ?, ?)")) {
            ps.setInt(1, islandId);
            ps.setString(2, uuid.toString());
            ps.setString(3, name);
            ps.setString(4, role.name());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
    }

    private void deleteMember(int islandId, UUID uuid) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "DELETE FROM island_members WHERE island_id=? AND player_uuid=?")) {
            ps.setInt(1, islandId);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
    }
}
