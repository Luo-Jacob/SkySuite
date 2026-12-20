package com.skyblockplus.gameplay;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.island.Island;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.storage.DatabaseManager;
import org.bukkit.*;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.sql.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Native ArmorStand island minions (Miner, Farmer, Lumber).
 */
public class MinionManager implements Listener {
    public record MinionData(int id, int islandId, UUID ownerUuid, String type, int level,
                             String world, double x, double y, double z, int storedItems) {
        public Material dropMaterial() {
            return switch (type) {
                case "FARMER" -> Material.WHEAT;
                case "LUMBER" -> Material.OAK_LOG;
                default -> Material.COBBLESTONE;
            };
        }
    }

    private final SkyBlockPlusPlugin plugin;
    private final LangManager lang;
    private final DatabaseManager db;
    private final NamespacedKey minionIdKey;
    private final Map<Integer, MinionData> minions = new ConcurrentHashMap<>();
    private BukkitTask tickTask;

    public MinionManager(SkyBlockPlusPlugin plugin, LangManager lang, DatabaseManager db) {
        this.plugin = plugin;
        this.lang = lang;
        this.db = db;
        this.minionIdKey = new NamespacedKey(plugin, "minion_id");
        loadAll();
    }

    public void start() {
        stop();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::produceAll, 20L * 15, 20L * 15);
    }

    public void stop() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
    }

    private void loadAll() {
        minions.clear();
        try (Statement st = db.getConnection().createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM island_minions")) {
            while (rs.next()) {
                MinionData md = new MinionData(
                        rs.getInt("id"),
                        rs.getInt("island_id"),
                        UUID.fromString(rs.getString("owner_uuid")),
                        rs.getString("minion_type"),
                        rs.getInt("level"),
                        rs.getString("world"),
                        rs.getDouble("x"),
                        rs.getDouble("y"),
                        rs.getDouble("z"),
                        rs.getInt("stored_items")
                );
                minions.put(md.id(), md);
            }
        } catch (SQLException ignored) {
        }
    }

    private void produceAll() {
        for (Map.Entry<Integer, MinionData> e : minions.entrySet()) {
            MinionData m = e.getValue();
            int cap = 64 * m.level();
            if (m.storedItems() >= cap) continue;
            int next = Math.min(cap, m.storedItems() + m.level());
            e.setValue(new MinionData(m.id(), m.islandId(), m.ownerUuid(), m.type(), m.level(),
                    m.world(), m.x(), m.y(), m.z(), next));
            updateStored(m.id(), next, m.level());
        }
    }

    public boolean buyMinion(Player player, String rawType) {
        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) {
            lang.sendMessage(player, "messages.island-none");
            return false;
        }
        Island standing = plugin.getIslandManager().getIslandAt(player.getLocation());
        if (standing == null || standing.getId() != island.getId()) {
            player.sendMessage(lang.component("&c[Minion] You must stand inside your own island to place a minion!"));
            return false;
        }
        String type = rawType.toUpperCase();
        if (!type.equals("MINER") && !type.equals("FARMER") && !type.equals("LUMBER")) {
            player.sendMessage(lang.component("&eUsage: /is minion buy <miner|farmer|lumber>"));
            return false;
        }
        long count = minions.values().stream().filter(m -> m.islandId() == island.getId()).count();
        if (count >= 3 && !player.hasPermission("skyblockplus.admin")) {
            player.sendMessage(lang.component("&cMax 3 minions per island!"));
            return false;
        }
        double cost = 1000.0;
        if (!plugin.getEconomyManager().withdrawCoins(player, cost)) {
            lang.sendMessage(player, "messages.not-enough-coins", cost);
            return false;
        }
        Location loc = player.getLocation();
        int id = -1;
        try (PreparedStatement ps = db.getConnection().prepareStatement("""
                INSERT INTO island_minions (island_id, owner_uuid, minion_type, level, world, x, y, z, stored_items, last_tick)
                VALUES (?, ?, ?, 1, ?, ?, ?, ?, 0, ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, island.getId());
            ps.setString(2, player.getUniqueId().toString());
            ps.setString(3, type);
            ps.setString(4, loc.getWorld().getName());
            ps.setDouble(5, loc.getX());
            ps.setDouble(6, loc.getY());
            ps.setDouble(7, loc.getZ());
            ps.setLong(8, System.currentTimeMillis());
            if (ps.executeUpdate() > 0) {
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) id = keys.getInt(1);
                }
            }
        } catch (SQLException ex) {
            plugin.getEconomyManager().depositCoins(player, cost);
            return false;
        }
        if (id <= 0) {
            plugin.getEconomyManager().depositCoins(player, cost);
            return false;
        }
        MinionData md = new MinionData(id, island.getId(), player.getUniqueId(), type, 1,
                loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ(), 0);
        minions.put(id, md);
        spawnStand(md, loc);
        if (plugin.getAchievementManager() != null) {
            plugin.getAchievementManager().unlock(player, "FIRST_MINION");
        }
        player.sendMessage(lang.component("&a[Minion] Placed " + type + " Minion Lv.1! Right-click to collect, Shift+Right-click to upgrade."));
        return true;
    }

    private void spawnStand(MinionData md, Location loc) {
        ArmorStand as = loc.getWorld().spawn(loc, ArmorStand.class, stand -> {
            stand.setSmall(true);
            stand.setBasePlate(false);
            stand.setArms(true);
            stand.setGravity(false);
            stand.setInvulnerable(true);
            stand.customName(lang.component("&b" + md.type() + " Minion &eLv." + md.level()));
            stand.setCustomNameVisible(true);
            stand.getPersistentDataContainer().set(minionIdKey, PersistentDataType.INTEGER, md.id());

            ItemStack helm = new ItemStack(Material.LEATHER_HELMET);
            if (helm.getItemMeta() instanceof LeatherArmorMeta meta) {
                meta.setColor(switch (md.type()) {
                    case "FARMER" -> Color.LIME;
                    case "LUMBER" -> Color.ORANGE;
                    default -> Color.AQUA;
                });
                helm.setItemMeta(meta);
            }
            stand.getEquipment().setHelmet(helm);
            stand.getEquipment().setItemInMainHand(new ItemStack(switch (md.type()) {
                case "FARMER" -> Material.IRON_HOE;
                case "LUMBER" -> Material.IRON_AXE;
                default -> Material.IRON_PICKAXE;
            }));
        });
    }

    public List<MinionData> getIslandMinions(int islandId) {
        return minions.values().stream().filter(m -> m.islandId() == islandId).toList();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractAtEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Entity e = event.getRightClicked();
        Integer id = e.getPersistentDataContainer().get(minionIdKey, PersistentDataType.INTEGER);
        if (id == null) return;
        event.setCancelled(true);
        MinionData md = minions.get(id);
        if (md == null) return;
        Player p = event.getPlayer();
        if (!md.ownerUuid().equals(p.getUniqueId()) && !p.hasPermission("skyblockplus.admin")) return;

        if (p.isSneaking()) {
            if (md.level() >= 5) {
                p.sendMessage(lang.component("&e[Minion] Already at max level (Lv.5)!"));
                return;
            }
            double cost = md.level() * 800.0;
            if (!plugin.getEconomyManager().withdrawCoins(p, cost)) {
                lang.sendMessage(p, "messages.not-enough-coins", cost);
                return;
            }
            int nextLvl = md.level() + 1;
            if (!updateStored(id, md.storedItems(), nextLvl)) {
                plugin.getEconomyManager().depositCoins(p, cost);
                p.sendMessage(lang.component("&c[Minion] Failed to save upgrade; coins refunded."));
                return;
            }
            MinionData updated = new MinionData(md.id(), md.islandId(), md.ownerUuid(), md.type(), nextLvl,
                    md.world(), md.x(), md.y(), md.z(), md.storedItems());
            minions.put(id, updated);
            e.customName(lang.component("&b" + md.type() + " Minion &eLv." + nextLvl));
            p.sendMessage(lang.component("&a[Minion] Upgraded to Lv." + nextLvl + "!"));
        } else {
            if (md.storedItems() <= 0) {
                p.sendMessage(lang.component("&7[Minion] Storage is empty right now."));
                return;
            }
            int give = md.storedItems();
            if (!updateStored(id, 0, md.level())) {
                p.sendMessage(lang.component("&c[Minion] Database error, please retry."));
                return;
            }
            minions.put(id, new MinionData(md.id(), md.islandId(), md.ownerUuid(), md.type(), md.level(),
                    md.world(), md.x(), md.y(), md.z(), 0));
            Map<Integer, ItemStack> left = p.getInventory().addItem(new ItemStack(md.dropMaterial(), give));
            for (ItemStack rem : left.values()) p.getWorld().dropItemNaturally(p.getLocation(), rem);
            p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.2f);
            p.sendMessage(lang.component("&a[Minion] Collected &f" + give + "x " + md.dropMaterial().name() + "&a!"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Entity e = event.getEntity();
        Integer id = e.getPersistentDataContainer().get(minionIdKey, PersistentDataType.INTEGER);
        if (id == null) return;
        event.setCancelled(true);
        if (!(event.getDamager() instanceof Player p)) return;
        MinionData md = minions.get(id);
        if (md != null && (md.ownerUuid().equals(p.getUniqueId()) || p.hasPermission("skyblockplus.admin"))) {
            minions.remove(id);
            e.remove();
            try (PreparedStatement ps = db.getConnection().prepareStatement("DELETE FROM island_minions WHERE id=?")) {
                ps.setInt(1, id);
                ps.executeUpdate();
            } catch (SQLException ignored) {
            }
            p.sendMessage(lang.component("&e[Minion] Removed " + md.type() + " Minion."));
        }
    }

    private boolean updateStored(int id, int stored, int level) {
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "UPDATE island_minions SET stored_items=?, level=? WHERE id=?")) {
            ps.setInt(1, stored);
            ps.setInt(2, level);
            ps.setInt(3, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            plugin.getLogger().warning("Failed to update minion #" + id + ": " + e.getMessage());
            return false;
        }
    }
}
