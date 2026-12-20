package com.skyblockplus.essentials;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.lang.LangManager;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.Sign;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.Map;
import java.util.UUID;

/**
 * Lightweight native sign ChestShop for SkySuite.
 * Create a Wall Sign on a Chest:
 *   Line 1: [Shop]
 *   Line 2: <amount 1-64>
 *   Line 3: B <price>   (or B <buy> : S <sell>)
 *   Line 4: (auto-filled with item material from chest)
 */
public class ChestShopManager implements Listener {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final SkyBlockPlusPlugin plugin;
    private final LangManager lang;
    private final NamespacedKey ownerKey;
    private final NamespacedKey amountKey;
    private final NamespacedKey buyKey;
    private final NamespacedKey sellKey;
    private final NamespacedKey matKey;

    public ChestShopManager(SkyBlockPlusPlugin plugin, LangManager lang) {
        this.plugin = plugin;
        this.lang = lang;
        this.ownerKey = new NamespacedKey(plugin, "shop_owner");
        this.amountKey = new NamespacedKey(plugin, "shop_amount");
        this.buyKey = new NamespacedKey(plugin, "shop_buy");
        this.sellKey = new NamespacedKey(plugin, "shop_sell");
        this.matKey = new NamespacedKey(plugin, "shop_mat");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSignChange(SignChangeEvent event) {
        String l0 = PLAIN.serialize(event.line(0) == null ? lang.component("") : event.line(0)).trim();
        if (!"[Shop]".equalsIgnoreCase(l0) && !"[商店]".equals(l0)) return;
        Player p = event.getPlayer();
        Block attached = getAttachedChestBlock(event.getBlock());
        if (attached == null || !(attached.getState(false) instanceof Chest chest)) {
            p.sendMessage(lang.component("&c[Shop] Sign must be placed on a Chest!"));
            event.setCancelled(true);
            return;
        }
        if (plugin.getIslandManager().isSkyBlockWorld(attached.getWorld()) && !p.hasPermission("skyblockplus.admin")) {
            var isl = plugin.getIslandManager().getIslandAt(attached.getLocation());
            if (isl == null
                    || !isl.hasPermission(p.getUniqueId(), com.skyblockplus.island.IslandFlag.BLOCK_PLACE)
                    || !isl.hasPermission(p.getUniqueId(), com.skyblockplus.island.IslandFlag.CONTAINER_ACCESS)) {
                p.sendMessage(lang.component("&c[Shop] You don't have permission to create a shop here!"));
                event.setCancelled(true);
                return;
            }
        }
        String amtStr = PLAIN.serialize(event.line(1) == null ? lang.component("") : event.line(1)).trim();
        String priceStr = PLAIN.serialize(event.line(2) == null ? lang.component("") : event.line(2)).trim().toUpperCase();
        int amount;
        try {
            amount = Integer.parseInt(amtStr);
        } catch (NumberFormatException e) {
            p.sendMessage(lang.component("&c[Shop] Invalid amount on line 2 (1-64)."));
            event.setCancelled(true);
            return;
        }
        if (amount < 1 || amount > 64) {
            p.sendMessage(lang.component("&c[Shop] Amount must be between 1 and 64."));
            event.setCancelled(true);
            return;
        }
        double buyPrice = 0.0;
        double sellPrice = 0.0;
        for (String part : priceStr.split(":")) {
            String t = part.trim();
            if (t.isEmpty()) continue;
            try {
                if (t.startsWith("B")) buyPrice = Math.round(Double.parseDouble(t.substring(1).trim()) * 100.0) / 100.0;
                else if (t.startsWith("S")) sellPrice = Math.round(Double.parseDouble(t.substring(1).trim()) * 100.0) / 100.0;
                else {
                    p.sendMessage(lang.component("&c[Shop] Line 3 example: B 50  or  B 50 : S 20"));
                    event.setCancelled(true);
                    return;
                }
            } catch (NumberFormatException e) {
                p.sendMessage(lang.component("&c[Shop] Line 3 invalid price number."));
                event.setCancelled(true);
                return;
            }
        }
        if ((!Double.isFinite(buyPrice) || buyPrice < 0) || (!Double.isFinite(sellPrice) || sellPrice < 0)
                || (buyPrice < 0.01 && sellPrice < 0.01)) {
            p.sendMessage(lang.component("&c[Shop] Line 3 example: B 50  or  B 50 : S 20 (min 0.01)"));
            event.setCancelled(true);
            return;
        }
        ItemStack sample = firstNonEmpty(chest.getInventory());
        if (sample == null || sample.hasItemMeta()) {
            p.sendMessage(lang.component("&c[Shop] Put a plain item inside the chest first!"));
            event.setCancelled(true);
            return;
        }
        Material mat = sample.getType();
        if (event.getBlock().getState() instanceof Sign sign) {
            PersistentDataContainer pdc = sign.getPersistentDataContainer();
            pdc.set(ownerKey, PersistentDataType.STRING, p.getUniqueId().toString());
            pdc.set(amountKey, PersistentDataType.INTEGER, amount);
            pdc.set(buyKey, PersistentDataType.DOUBLE, Math.round(buyPrice * 100.0) / 100.0);
            pdc.set(sellKey, PersistentDataType.DOUBLE, Math.round(sellPrice * 100.0) / 100.0);
            pdc.set(matKey, PersistentDataType.STRING, mat.name());
            sign.update();
        }
        event.line(0, lang.component("&a[Shop]"));
        event.line(1, lang.component("&f" + amount + "x " + mat.name()));
        String pLine = (buyPrice > 0 ? "&eB " + buyPrice : "") + (buyPrice > 0 && sellPrice > 0 ? " &7| " : "") + (sellPrice > 0 ? "&bS " + sellPrice : "");
        event.line(2, lang.component(pLine));
        event.line(3, lang.component("&7" + p.getName()));
        p.sendMessage(lang.component("&a[Shop] Created shop for " + amount + "x " + mat.name() + "!"));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSignInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK && event.getAction() != Action.LEFT_CLICK_BLOCK) return;
        Block b = event.getClickedBlock();
        if (b == null || !(b.getState(false) instanceof Sign sign)) return;
        PersistentDataContainer pdc = sign.getPersistentDataContainer();
        String ownerStr = pdc.get(ownerKey, PersistentDataType.STRING);
        if (ownerStr == null) return;
        Player buyer = event.getPlayer();
        if (plugin.getAuthManager() != null && !plugin.getAuthManager().isAuthenticated(buyer)) return;

        UUID ownerUuid;
        try {
            ownerUuid = UUID.fromString(ownerStr);
        } catch (IllegalArgumentException e) {
            return;
        }
        if (ownerUuid.equals(buyer.getUniqueId())) return; // Owner can still break/edit normally

        event.setCancelled(true);
        Block chestBlock = getAttachedChestBlock(b);
        if (chestBlock == null || !(chestBlock.getState(false) instanceof Chest chest)) return;
        Integer amount = pdc.get(amountKey, PersistentDataType.INTEGER);
        Double buyPrice = pdc.get(buyKey, PersistentDataType.DOUBLE);
        Double sellPrice = pdc.get(sellKey, PersistentDataType.DOUBLE);
        String matName = pdc.get(matKey, PersistentDataType.STRING);
        Material mat = matName != null ? Material.matchMaterial(matName) : null;
        if (amount == null || amount <= 0 || mat == null) return;

        OfflinePlayer owner = Bukkit.getOfflinePlayer(ownerUuid);
        Inventory inv = chest.getInventory();
        EconomyManager eco = plugin.getEconomyManager();

        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && buyPrice != null && buyPrice > 0) {
            if (countPlain(inv, mat) < amount) {
                buyer.sendMessage(lang.component("&c[Shop] Out of stock!"));
                return;
            }
            if (!eco.withdrawCoins(buyer, buyPrice)) {
                lang.sendMessage(buyer, "messages.not-enough-coins", buyPrice);
                return;
            }
            removePlain(inv, mat, amount);
            eco.depositCoins(owner, buyPrice);
            Map<Integer, ItemStack> left = buyer.getInventory().addItem(new ItemStack(mat, amount));
            for (ItemStack rem : left.values()) buyer.getWorld().dropItemNaturally(buyer.getLocation(), rem);
            buyer.sendMessage(lang.component("&a[Shop] Bought " + amount + "x " + mat.name() + " for " + buyPrice));
        } else if (event.getAction() == Action.LEFT_CLICK_BLOCK && sellPrice != null && sellPrice >= 0.01) {
            if (countPlain(buyer.getInventory(), mat) < amount) {
                buyer.sendMessage(lang.component("&c[Shop] You don't have " + amount + "x " + mat.name()));
                return;
            }
            if (!canFitAll(inv, mat, amount)) {
                buyer.sendMessage(lang.component("&c[Shop] Shop chest is full!"));
                return;
            }
            if (!eco.withdrawCoins(owner, sellPrice)) {
                buyer.sendMessage(lang.component("&c[Shop] Shop owner cannot afford this sale."));
                return;
            }
            removePlain(buyer.getInventory(), mat, amount);
            inv.addItem(new ItemStack(mat, amount));
            eco.depositCoins(buyer, sellPrice);
            buyer.sendMessage(lang.component("&a[Shop] Sold " + amount + "x " + mat.name() + " for " + sellPrice));
        }
    }

    private boolean canFitAll(Inventory inv, Material mat, int amount) {
        int remaining = amount;
        int maxStack = mat.getMaxStackSize();
        for (ItemStack s : inv.getStorageContents()) {
            if (s == null || s.getType().isAir()) {
                remaining -= maxStack;
            } else if (s.getType() == mat && !s.hasItemMeta() && s.getAmount() < maxStack) {
                remaining -= (maxStack - s.getAmount());
            }
            if (remaining <= 0) return true;
        }
        return false;
    }

    private Block getAttachedChestBlock(Block signBlock) {
        if (signBlock.getBlockData() instanceof WallSign ws) {
            return signBlock.getRelative(ws.getFacing().getOppositeFace());
        }
        return null;
    }

    private ItemStack firstNonEmpty(Inventory inv) {
        for (ItemStack s : inv.getContents()) {
            if (s != null && !s.getType().isAir()) return s;
        }
        return null;
    }

    private int countPlain(Inventory inv, Material mat) {
        int c = 0;
        for (ItemStack s : inv.getStorageContents()) {
            if (s != null && s.getType() == mat && !s.hasItemMeta()) c += s.getAmount();
        }
        return c;
    }

    private void removePlain(Inventory inv, Material mat, int amount) {
        ItemStack[] arr = inv.getStorageContents();
        int rem = amount;
        for (int i = 0; i < arr.length && rem > 0; i++) {
            ItemStack s = arr[i];
            if (s == null || s.getType() != mat || s.hasItemMeta()) continue;
            int take = Math.min(s.getAmount(), rem);
            if (take >= s.getAmount()) arr[i] = null;
            else s.setAmount(s.getAmount() - take);
            rem -= take;
        }
        inv.setStorageContents(arr);
    }
}
