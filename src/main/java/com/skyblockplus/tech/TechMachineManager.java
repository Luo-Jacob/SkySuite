package com.skyblockplus.tech;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.storage.DatabaseManager;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class TechMachineManager {
    public record BlockPos(String world, int x, int y, int z) {
        public Location toLocation() {
            World w = Bukkit.getWorld(world);
            return w == null ? null : new Location(w, x, y, z);
        }

        public double distSq(BlockPos other) {
            if (!world.equals(other.world)) return Double.MAX_VALUE;
            double dx = x - other.x;
            double dy = y - other.y;
            double dz = z - other.z;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    public static class PlacedMachine {
        private final BlockPos pos;
        private final String techId;
        private final UUID ownerUuid;
        private int energy;
        private int tickCount;
        private boolean paused;

        public PlacedMachine(BlockPos pos, String techId, UUID ownerUuid, int energy) {
            this.pos = pos;
            this.techId = techId;
            this.ownerUuid = ownerUuid;
            this.energy = energy;
        }

        public BlockPos getPos() { return pos; }
        public String getTechId() { return techId; }
        public UUID getOwnerUuid() { return ownerUuid; }
        public int getEnergy() { return energy; }
        public void setEnergy(int energy) { this.energy = Math.max(0, energy); }
        public int incrementTick() { return ++tickCount; }
        public boolean isPaused() { return paused; }
        public void togglePaused() { this.paused = !this.paused; }
    }

    private record ChunkKey(String world, int cx, int cz) {}

    private static final BlockFace[] ADJACENT = {
            BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final DatabaseManager db;
    private final TechManager techManager;
    private record CellKey(String world, int cx, int cz) {}

    private final Map<BlockPos, PlacedMachine> machines = new ConcurrentHashMap<>();
    private final Map<ChunkKey, Set<BlockPos>> chunkHoppers = new ConcurrentHashMap<>();
    private final Map<CellKey, Set<BlockPos>> spatialIndex = new ConcurrentHashMap<>();
    private BukkitTask tickTask;

    private void indexMachine(BlockPos pos) {
        CellKey key = new CellKey(pos.world(), pos.x() >> 3, pos.z() >> 3);
        spatialIndex.computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet()).add(pos);
    }

    private void unindexMachine(BlockPos pos) {
        CellKey key = new CellKey(pos.world(), pos.x() >> 3, pos.z() >> 3);
        Set<BlockPos> set = spatialIndex.get(key);
        if (set != null) {
            set.remove(pos);
            if (set.isEmpty()) spatialIndex.remove(key);
        }
    }

    private List<PlacedMachine> getNearbyMachines(BlockPos pos) {
        int cx = pos.x() >> 3;
        int cz = pos.z() >> 3;
        List<PlacedMachine> out = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Set<BlockPos> bucket = spatialIndex.get(new CellKey(pos.world(), cx + dx, cz + dz));
                if (bucket == null) continue;
                for (BlockPos bp : bucket) {
                    PlacedMachine pm = machines.get(bp);
                    if (pm != null) out.add(pm);
                }
            }
        }
        return out;
    }

    public TechMachineManager(SkyBlockPlusPlugin plugin, ConfigManager config, DatabaseManager db, TechManager techManager) {
        this.plugin = plugin;
        this.config = config;
        this.db = db;
        this.techManager = techManager;
        loadMachines();
    }

    private void loadMachines() {
        machines.clear();
        chunkHoppers.clear();
        spatialIndex.clear();
        try (Statement st = db.getConnection().createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM tech_machines")) {
            while (rs.next()) {
                BlockPos pos = new BlockPos(rs.getString("world"), rs.getInt("x"), rs.getInt("y"), rs.getInt("z"));
                PlacedMachine m = new PlacedMachine(pos, rs.getString("tech_id"),
                        UUID.fromString(rs.getString("owner_uuid")), rs.getInt("energy"));
                machines.put(pos, m);
                indexMachine(pos);
                if ("CHUNK_HOPPER".equals(m.getTechId())) {
                    chunkHoppers.computeIfAbsent(new ChunkKey(pos.world(), pos.x() >> 4, pos.z() >> 4),
                            k -> ConcurrentHashMap.newKeySet()).add(pos);
                }
            }
        } catch (SQLException ignored) {
        }
    }

    private static final int SLICE_COUNT = 5;
    private int currentSlice = 0;
    private final Map<BlockPos, Integer> fuelTicks = new ConcurrentHashMap<>();

    public void startTask() {
        stopTask();
        if (!config.isSkyTechEnabled()) return;
        long period = Math.max(1L, config.getSkyTechTickIntervalTicks() / SLICE_COUNT);
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, 20L, period);
    }

    public void stopTask() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        saveAllEnergies();
    }

    public void placeMachine(Block block, TechItem item, UUID owner) {
        BlockPos pos = new BlockPos(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        PlacedMachine m = new PlacedMachine(pos, item.id(), owner, 0);
        machines.put(pos, m);
        indexMachine(pos);
        if ("CHUNK_HOPPER".equals(item.id())) {
            chunkHoppers.computeIfAbsent(new ChunkKey(pos.world(), pos.x() >> 4, pos.z() >> 4),
                    k -> ConcurrentHashMap.newKeySet()).add(pos);
        }
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO tech_machines (world, x, y, z, tech_id, owner_uuid, energy) VALUES (?, ?, ?, ?, ?, ?, 0)")) {
            ps.setString(1, pos.world());
            ps.setInt(2, pos.x());
            ps.setInt(3, pos.y());
            ps.setInt(4, pos.z());
            ps.setString(5, item.id());
            ps.setString(6, owner.toString());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
    }

    public PlacedMachine getMachine(Block block) {
        return machines.get(new BlockPos(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
    }

    public PlacedMachine removeMachine(Block block) {
        BlockPos pos = new BlockPos(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        PlacedMachine removed = machines.remove(pos);
        if (removed != null) {
            unindexMachine(pos);
            fuelTicks.remove(pos);
            Set<BlockPos> set = chunkHoppers.get(new ChunkKey(pos.world(), pos.x() >> 4, pos.z() >> 4));
            if (set != null) set.remove(pos);
            try (PreparedStatement ps = db.getConnection().prepareStatement(
                    "DELETE FROM tech_machines WHERE world=? AND x=? AND y=? AND z=?")) {
                ps.setString(1, pos.world());
                ps.setInt(2, pos.x());
                ps.setInt(3, pos.y());
                ps.setInt(4, pos.z());
                ps.executeUpdate();
            } catch (SQLException ignored) {
            }
        }
        return removed;
    }

    public boolean tryChunkHopperVacuum(Location itemLoc, ItemStack stack) {
        if (itemLoc == null || itemLoc.getWorld() == null || stack == null || stack.getType().isAir()) return false;
        Set<BlockPos> candidates = chunkHoppers.get(new ChunkKey(
                itemLoc.getWorld().getName(), itemLoc.getBlockX() >> 4, itemLoc.getBlockZ() >> 4));
        if (candidates == null || candidates.isEmpty()) return false;
        for (BlockPos pos : candidates) {
            PlacedMachine pm = machines.get(pos);
            if (pm == null || pm.isPaused()) continue;
            Location loc = pos.toLocation();
            if (loc == null) continue;
            Block b = loc.getBlock();
            if (b.getState() instanceof Container c) {
                Map<Integer, ItemStack> left = c.getInventory().addItem(stack.clone());
                if (left.isEmpty()) return true;
                int rem = left.values().stream().mapToInt(ItemStack::getAmount).sum();
                if (rem < stack.getAmount()) {
                    stack.setAmount(rem);
                }
            }
        }
        return false;
    }

    private void tickAll() {
        int slice = currentSlice;
        currentSlice = (currentSlice + 1) % SLICE_COUNT;

        // 1. Passive player talisman effects (once per full cycle)
        if (slice == 0) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                applyTalismans(p);
            }
        }

        // 2. Generators produce power (sliced)
        for (PlacedMachine m : machines.values()) {
            if (Math.floorMod(m.getPos().hashCode(), SLICE_COUNT) != slice) continue;
            if (m.isPaused()) continue;
            TechItem def = TechRegistry.get(m.getTechId());
            if (def == null || def.energyRate() <= 0) continue;
            Location loc = m.getPos().toLocation();
            if (loc == null || !loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) continue;

            boolean canProduce = true;
            if (def.id().equals("SOLAR_GENERATOR")) {
                long time = loc.getWorld().getTime();
                canProduce = (time < 12500) && loc.getBlock().getLightFromSky() >= 8;
            } else if (def.id().equals("COAL_GENERATOR") && config.isCoalGeneratorConsumesFuel()) {
                int rem = fuelTicks.getOrDefault(m.getPos(), 0);
                if (rem <= 0) {
                    if (consumeCoalFuel(loc.getBlock())) {
                        rem = 10;
                    } else {
                        canProduce = false;
                    }
                }
                if (rem > 0) {
                    fuelTicks.put(m.getPos(), rem - 1);
                }
            }
            if (canProduce) {
                m.setEnergy(Math.min(def.energyCapacity(), m.getEnergy() + def.energyRate()));
            }
        }

        // 3. Regulators & Capacitors distribute power within 8 blocks using spatial index O(N) (sliced)
        for (PlacedMachine m : machines.values()) {
            if (Math.floorMod(m.getPos().hashCode(), SLICE_COUNT) != slice) continue;
            if (m.isPaused()) continue;
            if (!m.getTechId().equals("ENERGY_REGULATOR") && !m.getTechId().equals("ENERGY_CAPACITOR")) continue;
            Location loc = m.getPos().toLocation();
            if (loc == null || !loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) continue;
            TechItem regDef = TechRegistry.get(m.getTechId());
            if (regDef == null) continue;
            List<PlacedMachine> nearby = getNearbyMachines(m.getPos());
            for (PlacedMachine other : nearby) {
                if (other == m || m.getPos().distSq(other.getPos()) > 64) continue;
                TechItem otherDef = TechRegistry.get(other.getTechId());
                if (otherDef == null) continue;
                if (otherDef.energyRate() > 0 && other.getEnergy() > 0 && m.getEnergy() < regDef.energyCapacity()) {
                    int move = Math.min(other.getEnergy(), regDef.energyCapacity() - m.getEnergy());
                    other.setEnergy(other.getEnergy() - move);
                    m.setEnergy(m.getEnergy() + move);
                }
            }
            for (PlacedMachine consumer : nearby) {
                if (consumer == m || m.getPos().distSq(consumer.getPos()) > 64) continue;
                TechItem cDef = TechRegistry.get(consumer.getTechId());
                if (cDef == null || cDef.energyRate() >= 0) continue;
                if (m.getEnergy() > 0 && consumer.getEnergy() < cDef.energyCapacity()) {
                    int move = Math.min(m.getEnergy(), cDef.energyCapacity() - consumer.getEnergy());
                    m.setEnergy(m.getEnergy() - move);
                    consumer.setEnergy(consumer.getEnergy() + move);
                }
            }
        }

        // 4. Direct generator -> adjacent machine transfer & consumer execution (spatial index, sliced)
        for (PlacedMachine m : machines.values()) {
            if (Math.floorMod(m.getPos().hashCode(), SLICE_COUNT) != slice) continue;
            if (m.isPaused()) continue;
            TechItem def = TechRegistry.get(m.getTechId());
            if (def == null || def.energyRate() >= 0) continue;
            Location loc = m.getPos().toLocation();
            if (loc == null || !loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) continue;

            int need = Math.abs(def.energyRate());
            if (m.getEnergy() < need) {
                // Pull directly from nearby active generators within 8 blocks (no regulator required)
                for (PlacedMachine gen : getNearbyMachines(m.getPos())) {
                    if (gen.isPaused()) continue;
                    TechItem gDef = TechRegistry.get(gen.getTechId());
                    if (gDef != null && gDef.energyRate() > 0 && gen.getEnergy() > 0 && m.getPos().distSq(gen.getPos()) <= 64) {
                        int pull = Math.min(gen.getEnergy(), def.energyCapacity() - m.getEnergy());
                        gen.setEnergy(gen.getEnergy() - pull);
                        m.setEnergy(m.getEnergy() + pull);
                    }
                }
            }
            if (m.getEnergy() >= need && hasAdjacentContainer(loc.getBlock())) {
                m.setEnergy(m.getEnergy() - need);
                if (m.incrementTick() % 3 == 0) {
                    runMachineCycle(loc.getBlock(), def);
                }
            }
        }

        // 5. Auto-Sell Chests periodically sell their own contents to market (sliced)
        for (PlacedMachine m : machines.values()) {
            if (Math.floorMod(m.getPos().hashCode(), SLICE_COUNT) != slice) continue;
            if (m.isPaused() || !"AUTO_SELL_CHEST".equals(m.getTechId())) continue;
            if (m.incrementTick() % 5 != 0) continue;
            Location loc = m.getPos().toLocation();
            if (loc == null || !loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) continue;
            if (loc.getBlock().getState() instanceof Container c && plugin.getMarketManager() != null
                    && config.isMarketEnabled()) {
                var res = plugin.getMarketManager().sellInventoryContents(c.getInventory(), 1.0);
                if (res.totalEarned() > 0 && plugin.getEconomyManager() != null) {
                    plugin.getEconomyManager().depositCoins(Bukkit.getOfflinePlayer(m.getOwnerUuid()), res.totalEarned());
                }
            }
        }
    }

    private void runMachineCycle(Block block, TechItem def) {
        Inventory adj = findAdjacentChest(block);
        if (adj == null) return;

        switch (def.id()) {
            case "AUTO_COBBLE_MINER" -> {
                int roll = ThreadLocalRandom.current().nextInt(100);
                Material drop = roll < 70 ? Material.COBBLESTONE
                        : roll < 82 ? Material.COAL
                        : roll < 91 ? Material.RAW_IRON
                        : roll < 97 ? Material.RAW_COPPER
                        : Material.RAW_GOLD;
                adj.addItem(new ItemStack(drop, 1));
            }
            case "AUTO_SIEVE" -> {
                int roll = ThreadLocalRandom.current().nextInt(100);
                Material drop = roll < 40 ? Material.IRON_NUGGET
                        : roll < 68 ? Material.GOLD_NUGGET
                        : roll < 86 ? Material.REDSTONE
                        : roll < 98 ? Material.LAPIS_LAZULI
                        : Material.DIAMOND;
                adj.addItem(new ItemStack(drop, 1));
            }
            case "ELECTRIC_FURNACE" -> {
                if (adj.firstEmpty() == -1) return;
                for (int i = 0; i < adj.getSize(); i++) {
                    ItemStack s = adj.getItem(i);
                    if (s == null || s.getType().isAir()) continue;
                    Material out = switch (s.getType()) {
                        case RAW_IRON, IRON_ORE -> Material.IRON_INGOT;
                        case RAW_GOLD, GOLD_ORE -> Material.GOLD_INGOT;
                        case RAW_COPPER, COPPER_ORE -> Material.COPPER_INGOT;
                        case COBBLESTONE -> Material.STONE;
                        case SAND -> Material.GLASS;
                        default -> null;
                    };
                    if (out != null) {
                        s.setAmount(s.getAmount() - 1);
                        adj.addItem(new ItemStack(out, 1));
                        break;
                    }
                }
            }
            case "ELECTRIC_GRINDER" -> {
                if (adj.firstEmpty() == -1) return;
                for (int i = 0; i < adj.getSize(); i++) {
                    ItemStack s = adj.getItem(i);
                    if (s == null || s.getType().isAir()) continue;
                    String dustId = switch (s.getType()) {
                        case RAW_IRON, IRON_ORE -> "IRON_DUST";
                        case RAW_GOLD, GOLD_ORE -> "GOLD_DUST";
                        case RAW_COPPER, COPPER_ORE -> "COPPER_DUST";
                        case COBBLESTONE -> "CRUSHED_ORE";
                        default -> null;
                    };
                    if (dustId != null) {
                        TechItem dust = TechRegistry.get(dustId);
                        if (dust != null) {
                            s.setAmount(s.getAmount() - 1);
                            adj.addItem(techManager.createTechItem(dust, "zh_CN", 2));
                            break;
                        }
                    }
                }
            }
            default -> {}
        }
    }

    private boolean consumeCoalFuel(Block block) {
        Inventory adj = findAdjacentChest(block);
        if (adj == null) return false;
        for (int i = 0; i < adj.getSize(); i++) {
            ItemStack s = adj.getItem(i);
            if (s != null && (s.getType() == Material.COAL || s.getType() == Material.CHARCOAL)) {
                s.setAmount(s.getAmount() - 1);
                return true;
            }
        }
        return false;
    }

    public void addFuel(BlockPos pos, int ticks) {
        fuelTicks.merge(pos, ticks, Integer::sum);
    }

    public int getFuelTicks(BlockPos pos) {
        return fuelTicks.getOrDefault(pos, 0);
    }

    public boolean hasAdjacentContainer(Block block) {
        return findAdjacentChest(block) != null;
    }

    public int countNearbyGenerators(BlockPos pos) {
        int count = 0;
        for (PlacedMachine other : getNearbyMachines(pos)) {
            if (other.getPos().equals(pos) || pos.distSq(other.getPos()) > 64) continue;
            TechItem def = TechRegistry.get(other.getTechId());
            if (def != null && (def.energyRate() > 0 || "ENERGY_REGULATOR".equals(def.id()) || "ENERGY_CAPACITOR".equals(def.id()))) {
                count++;
            }
        }
        return count;
    }

    private Inventory findAdjacentChest(Block block) {
        for (BlockFace face : ADJACENT) {
            Block rel = block.getRelative(face);
            if (rel.getState(false) instanceof Container c) {
                return c.getInventory();
            }
        }
        return null;
    }

    private void applyTalismans(Player p) {
        boolean speed = false;
        boolean haste = false;
        boolean magnet = false;
        for (ItemStack item : p.getInventory().getContents()) {
            String tid = techManager.getTechId(item);
            if (tid == null) continue;
            switch (tid) {
                case "TALISMAN_SPEED" -> speed = true;
                case "TALISMAN_HASTE" -> haste = true;
                case "TALISMAN_MAGNET" -> magnet = true;
                default -> {}
            }
        }
        if (speed) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 0, true, false));
        }
        if (haste) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 60, 0, true, false));
        }
        if (magnet) {
            for (Entity e : p.getNearbyEntities(6, 4, 6)) {
                if (e instanceof Item itemEntity && itemEntity.getPickupDelay() <= 0) {
                    itemEntity.teleport(p.getLocation());
                }
            }
        }
    }

    private void saveAllEnergies() {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "UPDATE tech_machines SET energy=? WHERE world=? AND x=? AND y=? AND z=?")) {
            for (PlacedMachine m : machines.values()) {
                ps.setInt(1, m.getEnergy());
                ps.setString(2, m.getPos().world());
                ps.setInt(3, m.getPos().x());
                ps.setInt(4, m.getPos().y());
                ps.setInt(5, m.getPos().z());
                ps.addBatch();
            }
            ps.executeBatch();
        } catch (SQLException ignored) {
        }
    }
}
