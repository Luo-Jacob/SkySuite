package com.skyblockplus.gui;

import com.skyblockplus.lang.LangManager;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.function.Consumer;

public class GuiHolder implements InventoryHolder {
    public static final int SIZE = 54;
    public static final int[] CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    public static final int SLOT_PREV = 45;
    public static final int SLOT_BACK = 48;
    public static final int SLOT_INFO = 49;
    public static final int SLOT_NEXT = 50;
    public static final int SLOT_CLOSE = 53;

    private final GuiType type;
    private final int page;
    private final Object context;
    private final Inventory inventory;
    private final Map<Integer, Consumer<org.bukkit.event.inventory.InventoryClickEvent>> actions = new HashMap<>();

    public GuiHolder(GuiType type, Component title, int page, Object context) {
        this.type = type;
        this.page = page;
        this.context = context;
        this.inventory = Bukkit.createInventory(this, SIZE, title);
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public GuiType getType() {
        return type;
    }

    public int getPage() {
        return page;
    }

    public Object getContext() {
        return context;
    }

    public void setItem(int slot, ItemStack item) {
        inventory.setItem(slot, item);
    }

    public void setItem(int slot, ItemStack item, Consumer<org.bukkit.event.inventory.InventoryClickEvent> action) {
        inventory.setItem(slot, item);
        if (action != null) {
            actions.put(slot, action);
        }
    }

    public Consumer<org.bukkit.event.inventory.InventoryClickEvent> getAction(int slot) {
        return actions.get(slot);
    }

    public void fillBorder(LangManager lang, Player player) {
        Component emptyName = lang.component(player, "gui.border-name");
        ItemStack pane = createFiller(emptyName);
        ItemStack accent = createFiller(Material.CYAN_STAINED_GLASS_PANE, emptyName);
        for (int i = 0; i < SIZE; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) {
                boolean isCorner = i == 0 || i == 1 || i == 7 || i == 8
                        || i == 9 || i == 17 || i == 36 || i == 44
                        || i == 46 || i == 52;
                inventory.setItem(i, isCorner ? accent : pane);
            }
        }
    }

    public void fillSubtleBackground(LangManager lang, Player player) {
        ItemStack bg = createFiller(Material.GRAY_STAINED_GLASS_PANE, lang.component(player, "gui.border-name"));
        for (int slot : CONTENT_SLOTS) {
            if (inventory.getItem(slot) == null) {
                inventory.setItem(slot, bg);
            }
        }
    }

    private static final Map<Material, ItemStack> FILLER_CACHE = new EnumMap<>(Material.class);

    public static ItemStack createFiller(Component name) {
        return createFiller(Material.LIGHT_GRAY_STAINED_GLASS_PANE, name);
    }

    public static ItemStack createFiller(Material material, Component name) {
        ItemStack cached = FILLER_CACHE.get(material);
        if (cached != null) {
            return cached.clone();
        }
        ItemStack pane = new ItemStack(material);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(name);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            pane.setItemMeta(meta);
        }
        FILLER_CACHE.put(material, pane);
        return pane.clone();
    }
}
