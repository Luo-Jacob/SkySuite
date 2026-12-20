package com.skyblockplus.tech;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.island.Island;
import com.skyblockplus.island.IslandFlag;
import com.skyblockplus.island.IslandManager;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.progression.IslandChestManager;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class TechListener implements Listener {
    public static class BackpackHolder implements InventoryHolder {
        private final EquipmentSlot hand;
        private final int lockedSlot;
        private final int size;
        private Inventory inventory;

        public BackpackHolder(EquipmentSlot hand, int lockedSlot, int size) {
            this.hand = hand;
            this.lockedSlot = lockedSlot;
            this.size = size;
        }

        public EquipmentSlot getHand() { return hand; }
        public int getLockedSlot() { return lockedSlot; }
        public int getSize() { return size; }
        public void setInventory(Inventory inv) { this.inventory = inv; }
        @Override
        public @NotNull Inventory getInventory() { return inventory; }
    }

    private final SkyBlockPlusPlugin plugin;
    private final LangManager lang;
    private final IslandManager islands;
    private final TechManager tech;
    private final TechMachineManager machines;
    private final Set<UUID> activeBreakLoop = new HashSet<>();

    public TechListener(SkyBlockPlusPlugin plugin, LangManager lang, IslandManager islands,
                        TechManager tech, TechMachineManager machines) {
        this.plugin = plugin;
        this.lang = lang;
        this.islands = islands;
        this.tech = tech;
        this.machines = machines;
    }

    private boolean canUseTechHere(Player player, Location loc) {
        if (!islands.isSkyBlockWorld(loc.getWorld()) || player.hasPermission("skyblockplus.admin")) {
            return true;
        }
        Island island = islands.getIslandAt(loc);
        return island != null && island.hasPermission(player.getUniqueId(), IslandFlag.TECH_MACHINE_USE);
    }

    private boolean canBreakBlockHere(Player player, Location loc) {
        if (!islands.isSkyBlockWorld(loc.getWorld()) || player.hasPermission("skyblockplus.admin")) {
            return true;
        }
        Island island = islands.getIslandAt(loc);
        return island != null
                && island.hasPermission(player.getUniqueId(), IslandFlag.TECH_MACHINE_USE)
                && island.hasPermission(player.getUniqueId(), IslandFlag.BLOCK_BREAK);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        ItemStack hand = event.getItemInHand();
        String id = tech.getTechId(hand);
        if (id == null) return;
        TechItem item = TechRegistry.get(id);
        if (item == null) return;

        if (!item.machine()) {
            // Prevent placing non-machine tech items (e.g., backpacks, talismans, dusts)
            event.setCancelled(true);
            return;
        }
        Player p = event.getPlayer();
        if (!canUseTechHere(p, event.getBlock().getLocation())) {
            event.setCancelled(true);
            lang.sendMessage(p, "messages.protection-denied", "TECH_MACHINE_USE");
            return;
        }
        machines.placeMachine(event.getBlock(), item, p.getUniqueId());
        String localizedName = item.getName(lang.resolveLanguage(p));
        lang.sendMessage(p, "messages.tech-machine-placed", localizedName);
        p.sendActionBar(lang.component(p, "messages.tech-machine-actionbar", localizedName));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        Player p = event.getPlayer();
        TechMachineManager.PlacedMachine placed = machines.getMachine(block);
        if (placed != null) {
            if (!canUseTechHere(p, block.getLocation())) {
                event.setCancelled(true);
                lang.sendMessage(p, "messages.protection-denied", "TECH_MACHINE_USE");
                return;
            }
            machines.removeMachine(block);
            event.setDropItems(false);
            TechItem item = TechRegistry.get(placed.getTechId());
            if (item != null) {
                block.getWorld().dropItemNaturally(block.getLocation(),
                        tech.createTechItem(item, lang.resolveLanguage(p), 1));
                lang.sendMessage(p, "messages.tech-machine-broken", item.getName(lang.resolveLanguage(p)));
            }
            return;
        }

        if (activeBreakLoop.contains(p.getUniqueId())) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        String toolId = tech.getTechId(hand);
        if ("LUMBER_AXE".equals(toolId) && block.getType().name().endsWith("_LOG")) {
            activeBreakLoop.add(p.getUniqueId());
            try {
                fellTree(p, block);
            } finally {
                activeBreakLoop.remove(p.getUniqueId());
            }
        } else if ("EXPLOSIVE_PICKAXE".equals(toolId) && block.getType() != Material.BEDROCK) {
            if (plugin.getLobbyManager() != null && plugin.getLobbyManager().isInLobby(block.getLocation())
                    && !p.hasPermission("skyblockplus.admin")) {
                return;
            }
            activeBreakLoop.add(p.getUniqueId());
            try {
                mine3x3(p, block, hand);
            } finally {
                activeBreakLoop.remove(p.getUniqueId());
            }
        }
    }

    private void fellTree(Player p, Block start) {
        Queue<Block> queue = new ArrayDeque<>();
        Set<Block> visited = new HashSet<>();
        queue.add(start);
        visited.add(start);
        int broken = 0;
        while (!queue.isEmpty() && broken < 32) {
            Block b = queue.poll();
            if (b != start) {
                if (!canBreakBlockHere(p, b.getLocation())) continue;
                b.breakNaturally(p.getInventory().getItemInMainHand());
            }
            broken++;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = 0; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        Block rel = b.getRelative(dx, dy, dz);
                        if (!visited.contains(rel) && rel.getType().name().endsWith("_LOG")) {
                            visited.add(rel);
                            queue.add(rel);
                        }
                    }
                }
            }
        }
    }

    private void mine3x3(Player p, Block center, ItemStack pick) {
        Island island = islands.getIslandAt(center.getLocation());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    Block rel = center.getRelative(dx, dy, dz);
                    Material m = rel.getType();
                    if (m.isAir() || m == Material.BEDROCK || m == Material.WATER || m == Material.LAVA) continue;
                    if (machines.getMachine(rel) != null) continue;
                    if (island != null && island.getTemplate() == com.skyblockplus.island.IslandTemplate.ONE_BLOCK
                            && rel.getX() == island.getCenterX() && rel.getY() == plugin.getConfigManager().getSpawnY()
                            && rel.getZ() == island.getCenterZ()) continue;
                    if (plugin.getLobbyManager() != null && plugin.getLobbyManager().isInLobby(rel.getLocation())
                            && !p.hasPermission("skyblockplus.admin")) continue;
                    if (!canBreakBlockHere(p, rel.getLocation())) continue;
                    rel.breakNaturally(pick);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        Player p = event.getPlayer();
        if (plugin.getAuthManager() != null && !plugin.getAuthManager().isAuthenticated(p)) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        String itemTechId = tech.getTechId(hand);

        // 1. Sell Wands on any Container (respecting IslandFlag.CONTAINER_ACCESS & strict visitor lockdown)
        if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null
                && itemTechId != null && itemTechId.startsWith("SELL_WAND_")) {
            Block clicked = event.getClickedBlock();
            if (clicked.getState() instanceof Container container) {
                event.setCancelled(true);
                if (islands.isSkyBlockWorld(clicked.getWorld()) && !p.hasPermission("skyblockplus.admin")) {
                    Island isl = islands.getIslandAt(clicked.getLocation());
                    if (isl == null || isl.getRole(p.getUniqueId()) == com.skyblockplus.island.IslandRole.VISITOR
                            || !isl.hasPermission(p.getUniqueId(), IslandFlag.CONTAINER_ACCESS)) {
                        lang.sendMessage(p, "messages.visitor-denied");
                        return;
                    }
                }
                if (!plugin.getConfigManager().isMarketEnabled()) {
                    lang.sendMessage(p, "messages.sellwand-empty");
                    return;
                }
                double mult = switch (itemTechId) {
                    case "SELL_WAND_GOLD" -> 1.25;
                    case "SELL_WAND_MYTHIC" -> 1.5;
                    default -> 1.0;
                };
                var res = plugin.getMarketManager().sellInventoryContents(container.getInventory(), mult);
                if (res.itemsSold() <= 0) {
                    lang.sendMessage(p, "messages.sellwand-empty");
                } else {
                    plugin.getEconomyManager().depositCoins(p, res.totalEarned());
                    p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.25f);
                    lang.sendMessage(p, "messages.sellwand-sold", res.itemsSold(), res.totalEarned(), mult);
                }
                return;
            }
        }

        // 2. Placed machine interaction
        if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            Block clicked = event.getClickedBlock();
            TechMachineManager.PlacedMachine pm = machines.getMachine(clicked);
            if (pm != null) {
                if (("CHUNK_HOPPER".equals(pm.getTechId()) || "AUTO_SELL_CHEST".equals(pm.getTechId())) && !p.isSneaking()) {
                    // Normal right-click opens the hopper/barrel inventory directly
                    if (!canUseTechHere(p, clicked.getLocation())) {
                        event.setCancelled(true);
                        lang.sendMessage(p, "messages.protection-denied", "TECH_MACHINE_USE");
                    }
                    return;
                }
                event.setCancelled(true);
                if (!canUseTechHere(p, clicked.getLocation())) {
                    lang.sendMessage(p, "messages.protection-denied", "TECH_MACHINE_USE");
                    return;
                }
                handleMachineInteract(p, pm, hand);
                return;
            }
        }

        // 2. Held SkyTech item interaction
        if (itemTechId == null) return;
        switch (itemTechId) {
            case "GUIDE_BOOK" -> {
                event.setCancelled(true);
                if (plugin.getGuiManager() != null) {
                    plugin.getGuiManager().openTechCategories(p);
                }
            }
            case "SMALL_BACKPACK" -> {
                event.setCancelled(true);
                openBackpack(p, hand, 18);
            }
            case "LARGE_BACKPACK" -> {
                event.setCancelled(true);
                openBackpack(p, hand, 36);
            }
            case "GPS_TELEPORTER" -> {
                event.setCancelled(true);
                handleGps(p, hand);
            }
            default -> {}
        }
    }

    private void handleMachineInteract(Player p, TechMachineManager.PlacedMachine pm, ItemStack hand) {
        String l = lang.resolveLanguage(p);
        switch (pm.getTechId()) {
            case "ENHANCED_CRAFTING_TABLE" -> {
                if (plugin.getGuiManager() != null) plugin.getGuiManager().openTechCategories(p);
            }
            case "GRIND_STONE" -> {
                if (hand.getType() == Material.COBBLESTONE) {
                    hand.setAmount(hand.getAmount() - 1);
                    giveOrDrop(p, tech.createTechItem(TechRegistry.get("CRUSHED_ORE"), l, 2));
                    p.playSound(p.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.8f, 1f);
                } else if (hand.getType() == Material.RAW_IRON || hand.getType() == Material.RAW_GOLD || hand.getType() == Material.RAW_COPPER) {
                    String dust = hand.getType() == Material.RAW_IRON ? "IRON_DUST"
                            : hand.getType() == Material.RAW_GOLD ? "GOLD_DUST" : "COPPER_DUST";
                    hand.setAmount(hand.getAmount() - 1);
                    giveOrDrop(p, tech.createTechItem(TechRegistry.get(dust), l, 2));
                    p.playSound(p.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.8f, 1f);
                } else {
                    lang.sendMessage(p, "messages.tech-multiblock-hint");
                }
            }
            case "ORE_WASHER", "AUTO_PANNING" -> {
                if (hand.getType() == Material.GRAVEL || hand.getType() == Material.SAND || "SIFTED_DUST".equals(tech.getTechId(hand))) {
                    hand.setAmount(hand.getAmount() - 1);
                    int r = ThreadLocalRandom.current().nextInt(100);
                    ItemStack reward = r < 42 ? new ItemStack(Material.IRON_NUGGET, 2)
                            : r < 72 ? new ItemStack(Material.GOLD_NUGGET, 1)
                            : r < 96 ? tech.createTechItem(TechRegistry.get("CRUSHED_ORE"), l, 1)
                            : new ItemStack(Material.DIAMOND, 1);
                    giveOrDrop(p, reward);
                    p.playSound(p.getLocation(), Sound.ITEM_BUCKET_EMPTY, 0.7f, 1.2f);
                } else {
                    lang.sendMessage(p, "messages.tech-multiblock-hint");
                }
            }
            case "SMELTERY" -> {
                String hid = tech.getTechId(hand);
                Material ingot = switch (hid == null ? "" : hid) {
                    case "IRON_DUST" -> Material.IRON_INGOT;
                    case "GOLD_DUST" -> Material.GOLD_INGOT;
                    case "COPPER_DUST" -> Material.COPPER_INGOT;
                    case "CRUSHED_ORE" -> Material.IRON_NUGGET;
                    default -> null;
                };
                if (ingot != null) {
                    hand.setAmount(hand.getAmount() - 1);
                    giveOrDrop(p, new ItemStack(ingot, 1));
                    p.playSound(p.getLocation(), Sound.BLOCK_BLASTFURNACE_FIRE_CRACKLE, 0.8f, 1f);
                } else {
                    lang.sendMessage(p, "messages.tech-multiblock-hint");
                }
            }
            case "COAL_GENERATOR" -> {
                if (plugin.getConfigManager().isCoalGeneratorConsumesFuel()
                        && (hand.getType() == Material.COAL || hand.getType() == Material.CHARCOAL)) {
                    hand.setAmount(hand.getAmount() - 1);
                    machines.addFuel(pm.getPos(), 10);
                    p.playSound(p.getLocation(), Sound.ITEM_FIRECHARGE_USE, 0.7f, 1.1f);
                    p.sendActionBar(lang.component("&a+10 Fuel ticks (" + machines.getFuelTicks(pm.getPos()) + ")"));
                } else if (plugin.getGuiManager() != null) {
                    plugin.getGuiManager().openTechMachineStatus(p, pm);
                }
            }
            default -> {
                if (plugin.getGuiManager() != null) {
                    plugin.getGuiManager().openTechMachineStatus(p, pm);
                }
            }
        }
    }

    private void openBackpack(Player p, ItemStack bag, int size) {
        int lockedSlot = p.getInventory().getHeldItemSlot();
        BackpackHolder holder = new BackpackHolder(EquipmentSlot.HAND, lockedSlot, size);
        Inventory inv = Bukkit.createInventory(holder, size, bag.getItemMeta().displayName());
        holder.setInventory(inv);
        String encoded = bag.getItemMeta().getPersistentDataContainer().get(tech.getBackpackKey(), PersistentDataType.STRING);
        if (encoded != null) {
            ItemStack[] contents = IslandChestManager.deserializeItems(encoded);
            if (contents != null) {
                inv.setContents(Arrays.copyOf(contents, size));
            }
        }
        p.openInventory(inv);
    }

    @EventHandler
    public void onBackpackClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof BackpackHolder holder)) return;
        if (!(event.getPlayer() instanceof Player p)) return;
        ItemStack bag = p.getInventory().getItem(holder.getLockedSlot());
        if (bag == null || !bag.hasItemMeta()) return;
        String tid = tech.getTechId(bag);
        if (!"SMALL_BACKPACK".equals(tid) && !"LARGE_BACKPACK".equals(tid)) return;
        String encoded = IslandChestManager.serializeItems(event.getInventory().getContents());
        if (encoded == null) return;
        ItemMeta meta = bag.getItemMeta();
        meta.getPersistentDataContainer().set(tech.getBackpackKey(), PersistentDataType.STRING, encoded);
        bag.setItemMeta(meta);
    }

    private void handleGps(Player p, ItemStack gps) {
        ItemMeta meta = gps.getItemMeta();
        if (meta == null) return;
        if (p.isSneaking()) {
            Location loc = p.getLocation();
            String str = loc.getWorld().getName() + ";" + loc.getX() + ";" + loc.getY() + ";" + loc.getZ();
            meta.getPersistentDataContainer().set(tech.getGpsKey(), PersistentDataType.STRING, str);
            gps.setItemMeta(meta);
            lang.sendMessage(p, "messages.tech-gps-saved", loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        } else {
            String str = meta.getPersistentDataContainer().get(tech.getGpsKey(), PersistentDataType.STRING);
            if (str == null) return;
            String[] parts = str.split(";");
            if (parts.length == 4) {
                World w = Bukkit.getWorld(parts[0]);
                if (w != null) {
                    Location target = new Location(w, Double.parseDouble(parts[1]), Double.parseDouble(parts[2]), Double.parseDouble(parts[3]));
                    if (islands.isSkyBlockWorld(w)) {
                        Island targetIsl = islands.getIslandAt(target);
                        if (targetIsl != null && !islands.canEnterIsland(p, targetIsl)) {
                            return;
                        }
                    }
                    if (p.teleport(target)) {
                        lang.sendMessage(p, "messages.tech-gps-teleported");
                    }
                }
            }
        }
    }

    // Elevator jump up
    @EventHandler(ignoreCancelled = true)
    public void onElevatorJump(PlayerMoveEvent event) {
        if (event.getTo() == null || event.getTo().getY() <= event.getFrom().getY() + 0.15) return;
        Player p = event.getPlayer();
        Block standing = p.getLocation().subtract(0, 0.5, 0).getBlock();
        TechMachineManager.PlacedMachine pm = machines.getMachine(standing);
        if (pm == null || !pm.getTechId().equals("ELEVATOR_PLATE")) return;
        for (int y = standing.getY() + 2; y <= Math.min(standing.getWorld().getMaxHeight() - 2, standing.getY() + 40); y++) {
            Block candidate = standing.getWorld().getBlockAt(standing.getX(), y, standing.getZ());
            TechMachineManager.PlacedMachine target = machines.getMachine(candidate);
            if (target != null && target.getTechId().equals("ELEVATOR_PLATE")) {
                p.teleport(candidate.getLocation().add(0.5, 1.05, 0.5));
                p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.4f);
                return;
            }
        }
    }

    // Elevator sneak down
    @EventHandler(ignoreCancelled = true)
    public void onElevatorSneak(PlayerToggleSneakEvent event) {
        if (!event.isSneaking()) return;
        Player p = event.getPlayer();
        Block standing = p.getLocation().subtract(0, 0.5, 0).getBlock();
        TechMachineManager.PlacedMachine pm = machines.getMachine(standing);
        if (pm == null || !pm.getTechId().equals("ELEVATOR_PLATE")) return;
        for (int y = standing.getY() - 2; y >= Math.max(standing.getWorld().getMinHeight(), standing.getY() - 40); y--) {
            Block candidate = standing.getWorld().getBlockAt(standing.getX(), y, standing.getZ());
            TechMachineManager.PlacedMachine target = machines.getMachine(candidate);
            if (target != null && target.getTechId().equals("ELEVATOR_PLATE")) {
                p.teleport(candidate.getLocation().add(0.5, 1.05, 0.5));
                p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 0.8f);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        if (machines.tryChunkHopperVacuum(event.getLocation(), event.getEntity().getItemStack())) {
            event.setCancelled(true);
        }
    }

    // Bug Audit Fix: prevent nesting backpacks and lock the opened backpack slot
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBackpackClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof BackpackHolder holder)) return;
        if (event.getClick() == org.bukkit.event.inventory.ClickType.NUMBER_KEY
                || event.getClick() == org.bukkit.event.inventory.ClickType.SWAP_OFFHAND
                || event.getClick() == org.bukkit.event.inventory.ClickType.DROP
                || event.getClick() == org.bukkit.event.inventory.ClickType.CONTROL_DROP) {
            event.setCancelled(true);
            return;
        }
        if (event.getClickedInventory() == event.getWhoClicked().getInventory()
                && event.getSlot() == holder.getLockedSlot()) {
            event.setCancelled(true);
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        String id1 = tech.getTechId(clicked);
        String id2 = tech.getTechId(cursor);
        if ("SMALL_BACKPACK".equals(id1) || "LARGE_BACKPACK".equals(id1)
                || "SMALL_BACKPACK".equals(id2) || "LARGE_BACKPACK".equals(id2)) {
            event.setCancelled(true);
        }
    }

    private void giveOrDrop(Player p, ItemStack item) {
        if (item == null) return;
        Map<Integer, ItemStack> left = p.getInventory().addItem(item);
        for (ItemStack l : left.values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), l);
        }
    }
}
