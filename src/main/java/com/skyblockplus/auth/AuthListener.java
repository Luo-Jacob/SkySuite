package com.skyblockplus.auth;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.lang.LangManager;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.*;

public class AuthListener implements Listener {
    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final LangManager lang;
    private final AuthManager auth;

    public AuthListener(SkyBlockPlusPlugin plugin, ConfigManager config, LangManager lang, AuthManager auth) {
        this.plugin = plugin;
        this.config = config;
        this.lang = lang;
        this.auth = auth;
    }

    private boolean isFrozen(Player p) {
        return !auth.isAuthenticated(p);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpawnLocation(org.spigotmc.event.player.PlayerSpawnLocationEvent event) {
        if (!event.getPlayer().hasPlayedBefore()
                && config.isLobbyTeleportFirstJoin()
                && plugin.getLobbyManager() != null) {
            org.bukkit.Location spawn = plugin.getLobbyManager().getLobbySpawn();
            if (spawn != null && spawn.getWorld() != null) {
                event.setSpawnLocation(spawn);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        // Players' set bed or respawn anchor overrides the default Lobby respawn
        if (event.isBedSpawn() || event.isAnchorSpawn() || plugin.getLobbyManager() == null) return;
        org.bukkit.Location spawn = plugin.getLobbyManager().getLobbySpawn();
        if (spawn != null && spawn.getWorld() != null) {
            event.setRespawnLocation(spawn);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        boolean inUnusedDefaultWorld = !"world".equalsIgnoreCase(config.getLobbyWorld())
                && "world".equalsIgnoreCase(p.getWorld().getName());
        boolean shouldTeleportLobby = config.isLobbyTeleportFirstJoin()
                && (!config.isTeleportOnlyFirstJoin() || !p.hasPlayedBefore());
        if ((shouldTeleportLobby || inUnusedDefaultWorld) && plugin.getLobbyManager() != null) {
            plugin.getLobbyManager().teleportLobby(p);
        }
        auth.onJoin(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        auth.onQuit(p);
        if (plugin.getEconomyManager() != null) {
            plugin.getEconomyManager().evictPlayer(p.getUniqueId());
        }
        lang.evictPlayer(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!isFrozen(event.getPlayer())) return;
        if (event.getTo() != null && (event.getFrom().getBlockX() != event.getTo().getBlockX()
                || event.getFrom().getBlockZ() != event.getTo().getBlockZ())) {
            event.setTo(event.getFrom().setDirection(event.getTo().getDirection()));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player p = event.getPlayer();
        if (!isFrozen(p)) return;
        String lower = event.getMessage().toLowerCase().trim();
        if (lower.startsWith("/login ") || lower.equals("/login")
                || lower.startsWith("/l ") || lower.equals("/l")
                || lower.startsWith("/register ") || lower.equals("/register")
                || lower.startsWith("/reg ") || lower.equals("/reg")) {
            return;
        }
        event.setCancelled(true);
        lang.sendMessage(p, "messages.auth-freeze-hint");
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player p = event.getPlayer();
        if (!isFrozen(p)) return;
        event.setCancelled(true);
        lang.sendMessage(p, "messages.auth-freeze-hint");
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (isFrozen(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (isFrozen(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (isFrozen(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (isFrozen(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (isFrozen(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player p && isFrozen(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player p && isFrozen(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player p && isFrozen(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player p && isFrozen(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player p && isFrozen(p)) event.setCancelled(true);
    }
}
