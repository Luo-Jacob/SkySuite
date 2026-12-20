package com.skyblockplus.progression;

import com.skyblockplus.island.Island;
import com.skyblockplus.island.IslandFlag;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class IslandChestManager implements Listener {
    public static class ChestHolder implements InventoryHolder {
        private final int islandId;
        private Inventory inventory;

        public ChestHolder(int islandId) {
            this.islandId = islandId;
        }

        public int getIslandId() { return islandId; }
        public void setInventory(Inventory inv) { this.inventory = inv; }
        @Override
        public @NotNull Inventory getInventory() { return inventory; }
    }

    private final LangManager lang;
    private final DatabaseManager db;
    private final Map<Integer, Inventory> openChests = new ConcurrentHashMap<>();

    public IslandChestManager(LangManager lang, DatabaseManager db) {
        this.lang = lang;
        this.db = db;
    }

    public void openChest(Player player, Island island) {
        if (island == null) {
            lang.sendMessage(player, "messages.island-none");
            return;
        }
        if (!island.hasPermission(player.getUniqueId(), IslandFlag.CONTAINER_ACCESS)) {
            lang.sendMessage(player, "messages.protection-denied", "CONTAINER_ACCESS");
            return;
        }
        Inventory inv = openChests.computeIfAbsent(island.getId(), id -> loadInventory(id, player));
        player.openInventory(inv);
    }

    private Inventory loadInventory(int islandId, Player player) {
        ChestHolder holder = new ChestHolder(islandId);
        Inventory inv = Bukkit.createInventory(holder, 54, lang.component(player, "panel.chest"));
        holder.setInventory(inv);
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "SELECT contents_base64 FROM island_chests WHERE island_id=?")) {
            ps.setInt(1, islandId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    ItemStack[] items = deserializeItems(rs.getString("contents_base64"));
                    if (items != null) {
                        inv.setContents(items);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return inv;
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof ChestHolder holder) {
            saveInventory(holder.getIslandId(), event.getInventory());
            if (event.getInventory().getViewers().size() <= 1) {
                openChests.remove(holder.getIslandId());
            }
        }
    }

    public void saveAll() {
        for (Map.Entry<Integer, Inventory> entry : openChests.entrySet()) {
            saveInventory(entry.getKey(), entry.getValue());
        }
    }

    private void saveInventory(int islandId, Inventory inv) {
        String encoded = serializeItems(inv.getContents());
        if (encoded == null) return;
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO island_chests (island_id, contents_base64) VALUES (?, ?)")) {
            ps.setInt(1, islandId);
            ps.setString(2, encoded);
            ps.executeUpdate();
        } catch (Exception ignored) {
        }
    }

    public static String serializeItems(ItemStack[] items) {
        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
             BukkitObjectOutputStream dataOutput = new BukkitObjectOutputStream(outputStream)) {
            dataOutput.writeInt(items.length);
            for (ItemStack item : items) {
                dataOutput.writeObject(item);
            }
            return Base64.getEncoder().encodeToString(outputStream.toByteArray());
        } catch (Exception e) {
            return null;
        }
    }

    public static ItemStack[] deserializeItems(String base64) {
        if (base64 == null || base64.isEmpty()) return null;
        try (ByteArrayInputStream inputStream = new ByteArrayInputStream(Base64.getDecoder().decode(base64));
             BukkitObjectInputStream dataInput = new BukkitObjectInputStream(inputStream)) {
            int len = dataInput.readInt();
            ItemStack[] items = new ItemStack[len];
            for (int i = 0; i < len; i++) {
                items[i] = (ItemStack) dataInput.readObject();
            }
            return items;
        } catch (Exception e) {
            return null;
        }
    }
}
