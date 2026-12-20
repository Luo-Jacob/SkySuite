package com.skyblockplus.gui;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.lang.LangManager;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class GuiListener implements Listener {
    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final NamespacedKey menuItemKey;
    private final Set<UUID> welcomeShown = ConcurrentHashMap.newKeySet();

    public GuiListener(SkyBlockPlusPlugin plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
        this.menuItemKey = new NamespacedKey(plugin, "menu_item");
    }

    public boolean isMenuItem(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return false;
        return stack.getItemMeta().getPersistentDataContainer().has(menuItemKey, PersistentDataType.BYTE);
    }

    public ItemStack createMenuItem(Player player) {
        LangManager lang = plugin.getLangManager();
        ItemStack stack = new ItemStack(Material.COMPASS);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(lang.component(player, "hub.menu-compass-name"));
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            for (String line : lang.formatList(player, "hub.menu-compass-lore")) {
                lore.add(lang.component(line));
            }
            meta.lore(lore);
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            meta.getPersistentDataContainer().set(menuItemKey, PersistentDataType.BYTE, (byte) 1);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public void ensureMenuItem(Player player) {
        if (player == null || !player.isOnline() || !config.isGiveMenuItem()) return;
        for (ItemStack item : player.getInventory().getContents()) {
            if (isMenuItem(item)) return;
        }
        ItemStack compass = createMenuItem(player);
        if (player.getInventory().getItem(8) == null) {
            player.getInventory().setItem(8, compass);
        } else {
            player.getInventory().addItem(compass);
        }
    }

    public void sendWelcomeGuide(Player player) {
        if (player == null || !player.isOnline()) return;
        if (!welcomeShown.add(player.getUniqueId())) return;
        LangManager lang = plugin.getLangManager();
        player.showTitle(Title.title(
                lang.component(player, "messages.welcome-title"),
                lang.component(player, "messages.welcome-subtitle"),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(500))
        ));
        lang.sendMessage(player, "messages.welcome-chat-guide");
    }

    public void clearWelcomeSession(UUID uuid) {
        welcomeShown.remove(uuid);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() instanceof GuiHolder holder) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player player)) {
                return;
            }
            if (event.getRawSlot() < 0 || event.getRawSlot() >= GuiHolder.SIZE) {
                return;
            }
            Consumer<InventoryClickEvent> action = holder.getAction(event.getRawSlot());
            if (action != null) {
                if (config.isPlaySounds()
                        && (plugin.getPlayerPrefsManager() == null || plugin.getPlayerPrefsManager().get(player.getUniqueId()).playSounds)) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.15f);
                }
                action.accept(event);
            }
            return;
        }
        if (event.getView().getTopInventory().getType() != InventoryType.CRAFTING) {
            if (isMenuItem(event.getCurrentItem()) || isMenuItem(event.getCursor())) {
                event.setCancelled(true);
            } else if (event.getHotbarButton() >= 0 && event.getWhoClicked() instanceof Player p) {
                if (isMenuItem(p.getInventory().getItem(event.getHotbarButton()))) {
                    event.setCancelled(true);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof GuiHolder) {
            event.setCancelled(true);
            return;
        }
        if (isMenuItem(event.getOldCursor()) && event.getView().getTopInventory().getType() != InventoryType.CRAFTING) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCompassInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!isMenuItem(event.getItem())) return;
        Player p = event.getPlayer();
        if (plugin.getAuthManager() != null && !plugin.getAuthManager().isAuthenticated(p)) return;
        event.setCancelled(true);
        if (plugin.getGuiManager() != null) {
            plugin.getGuiManager().openHub(p);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDropMenuItem(PlayerDropItemEvent event) {
        if (isMenuItem(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            Player p = event.getPlayer();
            if (plugin.getGuiManager() != null
                    && (plugin.getAuthManager() == null || plugin.getAuthManager().isAuthenticated(p))) {
                plugin.getGuiManager().openHub(p);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(this::isMenuItem);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> ensureMenuItem(p));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        if (!config.isShiftFOpenMenu()) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isSneaking()) {
            event.setCancelled(true);
            if (plugin.getGuiManager() != null) {
                plugin.getGuiManager().openHub(player);
            }
        }
    }
}
