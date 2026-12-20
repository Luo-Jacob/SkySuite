package com.skyblockplus.essentials;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.gui.ItemBuilder;
import com.skyblockplus.lang.LangManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class TradeManager implements Listener {
    public static final Set<Integer> LEFT_OFFER_SLOTS = Set.of(
            0, 1, 2, 3,
            9, 10, 11, 12,
            18, 19, 20, 21,
            27, 28, 29, 30
    );
    public static final Set<Integer> RIGHT_OFFER_SLOTS = Set.of(
            5, 6, 7, 8,
            14, 15, 16, 17,
            23, 24, 25, 26,
            32, 33, 34, 35
    );
    private static final int[] DIVIDER_SLOTS = {4, 13, 22, 31, 40, 49};

    public record TradeRequest(UUID senderUuid, long expiresAt) {}

    public static class TradeHolder implements InventoryHolder {
        private final TradeSession session;
        private Inventory inventory;

        public TradeHolder(TradeSession session) {
            this.session = session;
        }

        public TradeSession getSession() { return session; }
        public void setInventory(Inventory inv) { this.inventory = inv; }
        @Override
        public @NotNull Inventory getInventory() { return inventory; }
    }

    public static class TradeSession {
        private final UUID playerA;
        private final UUID playerB;
        private final TradeHolder holder;
        private double coinsA = 0.0;
        private double coinsB = 0.0;
        private boolean readyA = false;
        private boolean readyB = false;
        private boolean finished = false;

        public TradeSession(UUID playerA, UUID playerB) {
            this.playerA = playerA;
            this.playerB = playerB;
            this.holder = new TradeHolder(this);
        }

        public boolean isPlayerA(UUID uuid) { return playerA.equals(uuid); }
        public boolean isPlayerB(UUID uuid) { return playerB.equals(uuid); }
        public Inventory getInventory() { return holder.getInventory(); }
    }

    private final SkyBlockPlusPlugin plugin;
    private final LangManager lang;
    private final EconomyManager economy;
    private final Map<UUID, TradeRequest> pendingRequests = new ConcurrentHashMap<>();
    private final Map<UUID, TradeSession> activeSessions = new ConcurrentHashMap<>();

    public TradeManager(SkyBlockPlusPlugin plugin, LangManager lang, EconomyManager economy) {
        this.plugin = plugin;
        this.lang = lang;
        this.economy = economy;
    }

    public static boolean isLeftOfferSlot(int slot) {
        return LEFT_OFFER_SLOTS.contains(slot);
    }

    public static boolean isRightOfferSlot(int slot) {
        return RIGHT_OFFER_SLOTS.contains(slot);
    }

    public void sendRequest(Player sender, Player target) {
        if (sender.getUniqueId().equals(target.getUniqueId())) {
            lang.sendMessage(sender, "messages.trade-self");
            return;
        }
        if (activeSessions.containsKey(sender.getUniqueId()) || activeSessions.containsKey(target.getUniqueId())) {
            lang.sendMessage(sender, "messages.trade-busy");
            return;
        }
        pendingRequests.put(target.getUniqueId(), new TradeRequest(sender.getUniqueId(), System.currentTimeMillis() + 60_000L));
        lang.sendMessage(sender, "messages.trade-sent", target.getName());
        lang.sendMessage(target, "messages.trade-received", sender.getName());
    }

    public void acceptRequest(Player target) {
        TradeRequest req = pendingRequests.remove(target.getUniqueId());
        if (req == null || req.expiresAt() < System.currentTimeMillis()) {
            lang.sendMessage(target, "messages.trade-none");
            return;
        }
        Player sender = Bukkit.getPlayer(req.senderUuid());
        if (sender == null || !sender.isOnline()) {
            lang.sendMessage(target, "messages.player-not-found");
            return;
        }
        if (activeSessions.containsKey(sender.getUniqueId()) || activeSessions.containsKey(target.getUniqueId())) {
            lang.sendMessage(target, "messages.trade-busy");
            return;
        }
        startTrade(sender, target);
    }

    private void startTrade(Player a, Player b) {
        TradeSession session = new TradeSession(a.getUniqueId(), b.getUniqueId());
        Inventory inv = Bukkit.createInventory(session.holder, 54,
                lang.component(a, "extra.trade-title", a.getName(), b.getName()));
        session.holder.setInventory(inv);
        renderControls(session, a, b);

        activeSessions.put(a.getUniqueId(), session);
        activeSessions.put(b.getUniqueId(), session);
        a.openInventory(inv);
        b.openInventory(inv);
    }

    private void renderControls(TradeSession s, Player a, Player b) {
        Inventory inv = s.getInventory();
        ItemStack divider = new ItemBuilder(Material.GRAY_STAINED_GLASS_PANE).name(lang, " ").build();
        for (int slot : DIVIDER_SLOTS) inv.setItem(slot, divider);

        // Player A controls (bottom left)
        inv.setItem(36, new ItemBuilder(Material.GOLD_NUGGET).name(lang, lang.format(a, "extra.trade-add-100")).build());
        inv.setItem(37, new ItemBuilder(Material.GOLD_INGOT).name(lang, lang.format(a, "extra.trade-add-1000")).build());
        inv.setItem(38, new ItemBuilder(Material.REDSTONE).name(lang, lang.format(a, "extra.trade-sub-100")).build());
        inv.setItem(39, new ItemBuilder(Material.EMERALD).name(lang, lang.format(a, "extra.trade-coin-display", a.getName(), s.coinsA)).build());
        inv.setItem(45, new ItemBuilder(s.readyA ? Material.LIME_WOOL : Material.RED_WOOL)
                .name(lang, lang.format(a, s.readyA ? "extra.trade-ready-on" : "extra.trade-ready-off")).build());
        inv.setItem(46, new ItemBuilder(Material.BARRIER).name(lang, lang.format(a, "extra.trade-cancel")).build());
        inv.setItem(47, divider);
        inv.setItem(48, divider);

        // Player B controls (bottom right)
        inv.setItem(41, new ItemBuilder(Material.EMERALD).name(lang, lang.format(b, "extra.trade-coin-display", b.getName(), s.coinsB)).build());
        inv.setItem(42, new ItemBuilder(Material.REDSTONE).name(lang, lang.format(b, "extra.trade-sub-100")).build());
        inv.setItem(43, new ItemBuilder(Material.GOLD_NUGGET).name(lang, lang.format(b, "extra.trade-add-100")).build());
        inv.setItem(44, new ItemBuilder(Material.GOLD_INGOT).name(lang, lang.format(b, "extra.trade-add-1000")).build());
        inv.setItem(50, divider);
        inv.setItem(51, divider);
        inv.setItem(52, new ItemBuilder(Material.BARRIER).name(lang, lang.format(b, "extra.trade-cancel")).build());
        inv.setItem(53, new ItemBuilder(s.readyB ? Material.LIME_WOOL : Material.RED_WOOL)
                .name(lang, lang.format(b, s.readyB ? "extra.trade-ready-on" : "extra.trade-ready-off")).build());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof TradeHolder holder)) return;
        if (!(event.getWhoClicked() instanceof Player p)) return;
        TradeSession s = holder.getSession();
        if (s.finished) {
            event.setCancelled(true);
            return;
        }

        int raw = event.getRawSlot();
        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR
                || event.getClick() == ClickType.NUMBER_KEY
                || event.isShiftClick()) {
            // Prevent cross-side shift/double-click/hotbar-swap exploits
            event.setCancelled(true);
            return;
        }
        if (raw < 0 || raw >= 54) {
            return; // Allow normal picking/placing inside player's own bottom inventory
        }

        boolean isA = s.isPlayerA(p.getUniqueId());
        Player pa = Bukkit.getPlayer(s.playerA);
        Player pb = Bukkit.getPlayer(s.playerB);
        if (pa == null || pb == null) {
            event.setCancelled(true);
            cancelSession(s);
            return;
        }

        if ((isA && isLeftOfferSlot(raw)) || (!isA && isRightOfferSlot(raw))) {
            // Reject placing protected menu compass into trade slots
            if (plugin.getGuiListener() != null
                    && (plugin.getGuiListener().isMenuItem(event.getCursor())
                    || plugin.getGuiListener().isMenuItem(event.getCurrentItem()))) {
                event.setCancelled(true);
                return;
            }
            // Offer item changed -> reset both ready flags
            s.readyA = false;
            s.readyB = false;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!s.finished) renderControls(s, pa, pb);
            });
            return;
        }

        event.setCancelled(true);
        if (isA) {
            switch (raw) {
                case 36 -> adjustCoins(s, pa, true, 100.0);
                case 37 -> adjustCoins(s, pa, true, 1000.0);
                case 38 -> adjustCoins(s, pa, true, -100.0);
                case 45 -> {
                    s.readyA = !s.readyA;
                    checkCompletion(s, pa, pb);
                }
                case 46 -> cancelSession(s);
                default -> {}
            }
        } else {
            switch (raw) {
                case 43 -> adjustCoins(s, pb, false, 100.0);
                case 44 -> adjustCoins(s, pb, false, 1000.0);
                case 42 -> adjustCoins(s, pb, false, -100.0);
                case 53 -> {
                    s.readyB = !s.readyB;
                    checkCompletion(s, pa, pb);
                }
                case 52 -> cancelSession(s);
                default -> {}
            }
        }
        if (!s.finished) {
            renderControls(s, pa, pb);
        }
    }

    private void adjustCoins(TradeSession s, Player p, boolean isA, double delta) {
        if (!Double.isFinite(delta)) return;
        double cur = isA ? s.coinsA : s.coinsB;
        double next = Math.max(0.0, Math.round((cur + delta) * 100.0) / 100.0);
        if (!Double.isFinite(next) || next > economy.getCoins(p)) {
            lang.sendMessage(p, "messages.not-enough-coins", next);
            return;
        }
        if (isA) s.coinsA = next;
        else s.coinsB = next;
        s.readyA = false;
        s.readyB = false;
    }

    private void checkCompletion(TradeSession s, Player a, Player b) {
        if (!s.readyA || !s.readyB || s.finished) return;
        if (!Double.isFinite(s.coinsA) || s.coinsA < 0 || economy.getCoins(a) < s.coinsA) {
            s.readyA = false;
            lang.sendMessage(a, "messages.not-enough-coins", s.coinsA);
            return;
        }
        if (!Double.isFinite(s.coinsB) || s.coinsB < 0 || economy.getCoins(b) < s.coinsB) {
            s.readyB = false;
            lang.sendMessage(b, "messages.not-enough-coins", s.coinsB);
            return;
        }

        // Withdraw both sides BEFORE depositing either side
        boolean paidA = s.coinsA <= 0 || economy.withdrawCoins(a, s.coinsA);
        if (!paidA) {
            s.readyA = false;
            lang.sendMessage(a, "messages.not-enough-coins", s.coinsA);
            return;
        }
        boolean paidB = s.coinsB <= 0 || economy.withdrawCoins(b, s.coinsB);
        if (!paidB) {
            if (s.coinsA > 0) economy.depositCoins(a, s.coinsA);
            s.readyB = false;
            lang.sendMessage(b, "messages.not-enough-coins", s.coinsB);
            return;
        }

        s.finished = true;
        activeSessions.remove(s.playerA);
        activeSessions.remove(s.playerB);

        if (s.coinsA > 0) economy.depositCoins(b, s.coinsA);
        if (s.coinsB > 0) economy.depositCoins(a, s.coinsB);

        // Transfer left offers -> B, right offers -> A
        Inventory inv = s.getInventory();
        for (int slot : LEFT_OFFER_SLOTS) {
            ItemStack item = inv.getItem(slot);
            if (item != null && !item.getType().isAir()) {
                giveOrDrop(b, item);
            }
            inv.setItem(slot, null);
        }
        for (int slot : RIGHT_OFFER_SLOTS) {
            ItemStack item = inv.getItem(slot);
            if (item != null && !item.getType().isAir()) {
                giveOrDrop(a, item);
            }
            inv.setItem(slot, null);
        }

        a.closeInventory();
        b.closeInventory();
        a.playSound(a.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
        b.playSound(b.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
        lang.sendMessage(a, "messages.trade-completed");
        lang.sendMessage(b, "messages.trade-completed");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof TradeHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof TradeHolder holder) {
            TradeSession s = holder.getSession();
            if (!s.finished) {
                cancelSession(s);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        TradeSession s = activeSessions.get(event.getPlayer().getUniqueId());
        if (s != null && !s.finished) {
            cancelSession(s);
        }
    }

    private void cancelSession(TradeSession s) {
        if (s.finished) return;
        s.finished = true;
        activeSessions.remove(s.playerA);
        activeSessions.remove(s.playerB);

        Player a = Bukkit.getPlayer(s.playerA);
        Player b = Bukkit.getPlayer(s.playerB);
        Inventory inv = s.getInventory();

        for (int slot : LEFT_OFFER_SLOTS) {
            ItemStack item = inv.getItem(slot);
            if (item != null && !item.getType().isAir() && a != null) {
                giveOrDrop(a, item);
            }
            inv.setItem(slot, null);
        }
        for (int slot : RIGHT_OFFER_SLOTS) {
            ItemStack item = inv.getItem(slot);
            if (item != null && !item.getType().isAir() && b != null) {
                giveOrDrop(b, item);
            }
            inv.setItem(slot, null);
        }
        if (a != null && a.isOnline()) {
            a.closeInventory();
            lang.sendMessage(a, "messages.trade-cancelled");
        }
        if (b != null && b.isOnline()) {
            b.closeInventory();
            lang.sendMessage(b, "messages.trade-cancelled");
        }
    }

    private void giveOrDrop(Player p, ItemStack item) {
        Map<Integer, ItemStack> left = p.getInventory().addItem(item);
        for (ItemStack rem : left.values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), rem);
        }
    }
}
