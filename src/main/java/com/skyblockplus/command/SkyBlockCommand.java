package com.skyblockplus.command;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.island.Island;
import com.skyblockplus.island.IslandTemplate;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.lobby.CrateType;
import com.skyblockplus.lobby.NpcManager;
import com.skyblockplus.lobby.NpcType;
import com.skyblockplus.progression.WarpManager;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class SkyBlockCommand implements CommandExecutor, TabCompleter {
    private final SkyBlockPlusPlugin plugin;
    private final LangManager lang;

    public SkyBlockCommand(SkyBlockPlusPlugin plugin, LangManager lang) {
        this.plugin = plugin;
        this.lang = lang;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player p)) {
            lang.sendMessage(sender, "messages.player-only");
            return true;
        }
        if (args.length == 0) {
            plugin.getGuiManager().openHub(p);
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "help" -> {
                lang.sendRaw(p, lang.format(p, "messages.help-header"));
                for (String line : lang.formatList(p, "messages.help-lines")) {
                    lang.sendRaw(p, line);
                }
            }
            case "panel", "cp" -> plugin.getGuiManager().openIslandPanel(p);
            case "create" -> {
                if (args.length >= 2) {
                    plugin.getIslandManager().createIsland(p, IslandTemplate.fromString(args[1]));
                } else {
                    plugin.getGuiManager().openTemplates(p, false);
                }
            }
            case "home", "go" -> plugin.getIslandManager().teleportHome(p, plugin.getIslandManager().getIsland(p));
            case "sethome" -> plugin.getIslandManager().setHome(p);
            case "regen", "reset" -> plugin.getGuiManager().openTemplates(p, true);
            case "disband", "leave" -> plugin.getIslandManager().disbandOrLeave(p);
            case "invite" -> {
                if (args.length < 2) return true;
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { lang.sendMessage(p, "messages.player-not-found"); return true; }
                plugin.getIslandManager().invitePlayer(p, target);
            }
            case "accept" -> plugin.getIslandManager().acceptInvite(p, args.length >= 2 ? args[1] : null);
            case "kick" -> {
                if (args.length < 2) return true;
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { lang.sendMessage(p, "messages.player-not-found"); return true; }
                plugin.getIslandManager().kickMember(p, target.getUniqueId());
            }
            case "coop" -> {
                if (args.length < 2) return true;
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { lang.sendMessage(p, "messages.player-not-found"); return true; }
                plugin.getIslandManager().addCoop(p, target);
            }
            case "ban" -> {
                if (args.length < 2) return true;
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { lang.sendMessage(p, "messages.player-not-found"); return true; }
                plugin.getIslandManager().banPlayer(p, target);
            }
            case "setwarp" -> {
                if (args.length < 2) return true;
                plugin.getWarpManager().createWarp(p, plugin.getIslandManager().getIsland(p), args[1]);
            }
            case "warp", "warps" -> {
                if (args.length >= 2) {
                    Island isl = plugin.getIslandManager().getIsland(p);
                    if (isl != null) {
                        for (WarpManager.IslandWarp w : plugin.getWarpManager().getIslandWarps(isl.getId())) {
                            if (w.name().equalsIgnoreCase(args[1])) {
                                plugin.getWarpManager().teleportWarp(p, w);
                                return true;
                            }
                        }
                    }
                    for (WarpManager.IslandWarp w : plugin.getWarpManager().getPublicWarps()) {
                        if (w.name().equalsIgnoreCase(args[1])) {
                            plugin.getWarpManager().teleportWarp(p, w);
                            return true;
                        }
                    }
                }
                plugin.getGuiManager().openGlobalWarps(p, 0);
            }
            case "top" -> plugin.getGuiManager().openTopIslands(p, 0);
            case "level", "calc" -> {
                Island isl = plugin.getIslandManager().getIsland(p);
                if (isl == null) lang.sendMessage(p, "messages.island-none");
                else plugin.getIslandManager().recalculateLevel(p, isl);
            }
            case "chat", "tc" -> plugin.getIslandManager().toggleTeamChat(p);
            case "bank" -> {
                if (args.length >= 3) {
                    Island isl = plugin.getIslandManager().getIsland(p);
                    if (isl == null) { lang.sendMessage(p, "messages.island-none"); return true; }
                    try {
                        double amt = Double.parseDouble(args[2]);
                        if (args[1].equalsIgnoreCase("deposit")) {
                            plugin.getBankManager().depositCoins(p, isl, amt);
                        } else if (args[1].equalsIgnoreCase("withdraw")) {
                            plugin.getBankManager().withdrawCoins(p, isl, amt);
                        }
                    } catch (NumberFormatException e) {
                        lang.sendMessage(p, "messages.invalid-number");
                    }
                } else {
                    plugin.getGuiManager().openBank(p);
                }
            }
            case "chest" -> plugin.getIslandChestManager().openChest(p, plugin.getIslandManager().getIsland(p));
            case "upgrades" -> plugin.getGuiManager().openUpgrades(p);
            case "boosters" -> plugin.getGuiManager().openBoosters(p);
            case "missions" -> plugin.getGuiManager().openMissions(p, 0);
            case "biomes" -> plugin.getGuiManager().openBiomes(p, 0);
            case "border" -> plugin.getGuiManager().openBorderColor(p);
            case "market", "shop" -> plugin.getGuiManager().openMarket(p, 0);
            case "checkin", "daily" -> plugin.getDailyCheckinManager().checkin(p);
            case "pay" -> {
                if (args.length < 3) return true;
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { lang.sendMessage(p, "messages.player-not-found"); return true; }
                try {
                    double amt = Double.parseDouble(args[2]);
                    plugin.getEconomyManager().payPlayer(p, target, amt);
                } catch (NumberFormatException e) {
                    lang.sendMessage(p, "messages.invalid-number");
                }
            }
            case "auction", "ah" -> {
                if (args.length >= 3 && args[1].equalsIgnoreCase("sell")) {
                    try {
                        double price = Double.parseDouble(args[2]);
                        double buyNow = args.length >= 4 ? Double.parseDouble(args[3]) : 0;
                        plugin.getAuctionManager().listHandItem(p, price, buyNow);
                    } catch (NumberFormatException e) {
                        lang.sendMessage(p, "messages.invalid-number");
                    }
                } else {
                    plugin.getGuiManager().openAuction(p, 0);
                }
            }
            case "fly" -> plugin.getUtilityManager().toggleFly(p);
            case "heal" -> plugin.getUtilityManager().healPlayer(p);
            case "feed" -> plugin.getUtilityManager().feedPlayer(p);
            case "wb", "craft" -> plugin.getUtilityManager().openWorkbench(p);
            case "ec" -> plugin.getUtilityManager().openEnderChest(p);
            case "trash" -> plugin.getUtilityManager().openTrash(p);
            case "spawn" -> plugin.getUtilityManager().teleportSpawn(p);
            case "back" -> plugin.getUtilityManager().teleportBack(p);
            case "sethome2", "phome" -> {
                String name = args.length >= 2 ? args[1] : "home";
                if (sub.equals("sethome2")) plugin.getUtilityManager().setHome(p, name);
                else plugin.getUtilityManager().teleportHome(p, name);
            }
            case "tpa" -> {
                if (args.length < 2) return true;
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { lang.sendMessage(p, "messages.player-not-found"); return true; }
                plugin.getUtilityManager().sendTpa(p, target);
            }
            case "tpaccept" -> plugin.getUtilityManager().acceptTpa(p);
            case "trade" -> {
                if (args.length < 2) {
                    lang.sendMessage(p, "messages.trade-usage");
                } else if (args[1].equalsIgnoreCase("accept")) {
                    plugin.getTradeManager().acceptRequest(p);
                } else {
                    Player target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) lang.sendMessage(p, "messages.player-not-found");
                    else plugin.getTradeManager().sendRequest(p, target);
                }
            }
            case "switch", "islands" -> plugin.getGuiManager().openMyIslands(p);
            case "requests" -> plugin.getGuiManager().openJoinRequests(p, 0);
            case "join" -> {
                if (args.length >= 2) {
                    Island target = plugin.getIslandManager().findIslandByQuery(args[1]);
                    if (target == null) lang.sendMessage(p, "messages.player-not-found");
                    else plugin.getIslandManager().sendJoinRequest(p, target);
                } else {
                    plugin.getGuiManager().openJoinIslands(p, 0);
                }
            }
            case "rename" -> {
                if (args.length < 2) return true;
                String newName = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
                plugin.getIslandManager().renameIsland(p, newName);
            }
            case "transfer" -> {
                if (args.length < 2) return true;
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) { lang.sendMessage(p, "messages.player-not-found"); return true; }
                plugin.getIslandManager().transferOwnership(p, target.getUniqueId());
            }
            case "eco" -> {
                if (!p.hasPermission("skyblockplus.admin")) { lang.sendMessage(p, "messages.no-permission"); return true; }
                if (args.length < 5) return true;
                String op = args[1].toLowerCase();
                OfflinePlayer target = Bukkit.getOfflinePlayer(args[2]);
                String curr = args[3].toLowerCase();
                try {
                    double amt = Double.parseDouble(args[4]);
                    if (curr.equals("coins") || curr.equals("coin")) {
                        switch (op) {
                            case "give", "add" -> plugin.getEconomyManager().depositCoins(target, amt);
                            case "take", "remove" -> plugin.getEconomyManager().withdrawCoins(target, amt);
                            case "set" -> plugin.getEconomyManager().setCoins(target, amt);
                        }
                        lang.sendMessage(p, "messages.eco-updated", args[2], "Coins", plugin.getEconomyManager().getCoins(target));
                    } else if (curr.equals("crystals") || curr.equals("crystal")) {
                        int c = (int) amt;
                        switch (op) {
                            case "give", "add" -> plugin.getEconomyManager().addCrystals(target.getUniqueId(), c);
                            case "take", "remove" -> plugin.getEconomyManager().withdrawCrystals(target.getUniqueId(), c);
                            case "set" -> plugin.getEconomyManager().setCrystals(target.getUniqueId(), c);
                        }
                        lang.sendMessage(p, "messages.eco-updated", args[2], "Crystals", plugin.getEconomyManager().getCrystals(target.getUniqueId()));
                    }
                } catch (NumberFormatException e) {
                    lang.sendMessage(p, "messages.invalid-number");
                }
            }
            case "levelup" -> {
                Island isl = plugin.getIslandManager().getIsland(p);
                plugin.getIslandManager().upgradeIslandLevelWithCrystals(p, isl);
            }
            case "nether" -> plugin.getIslandManager().teleportNether(p, plugin.getIslandManager().getIsland(p));
            case "claimend" -> plugin.getIslandManager().claimEndPortalFrames(p, plugin.getIslandManager().getIsland(p));
            case "skills" -> plugin.getGuiManager().openSkills(p);
            case "enchant", "enchants" -> plugin.getGuiManager().openEnchants(p);
            case "titles" -> plugin.getGuiManager().openTitles(p);
            case "title" -> {
                if (args.length >= 4 && args[1].equalsIgnoreCase("give")) {
                    if (!p.hasPermission("skyblockplus.admin")) { lang.sendMessage(p, "messages.no-permission"); return true; }
                    Player target = Bukkit.getPlayerExact(args[2]);
                    com.skyblockplus.essentials.UtilityManager.TitleDef def = com.skyblockplus.essentials.UtilityManager.findTitle(args[3]);
                    if (target == null || def == null) { lang.sendMessage(p, "messages.player-not-found"); return true; }
                    plugin.getUtilityManager().grantTitle(target.getUniqueId(), def.id());
                    lang.sendMessage(p, "messages.title-admin-given", target.getName(), def.getDisplay(lang.resolveLanguage(p)));
                } else {
                    plugin.getGuiManager().openTitles(p);
                }
            }
            case "config", "admin" -> plugin.getGuiManager().openAdminConfig(p, 0);
            case "visit" -> {
                if (args.length >= 2) {
                    Island target = plugin.getIslandManager().findIslandByQuery(args[1]);
                    if (target == null) lang.sendMessage(p, "messages.player-not-found");
                    else plugin.getIslandManager().visitIsland(p, target);
                } else {
                    plugin.getGuiManager().openVisitIslands(p, 0);
                }
            }
            case "lobby" -> plugin.getLobbyManager().teleportLobby(p);
            case "pvp" -> {
                if (args.length >= 2 && args[1].equalsIgnoreCase("leave")) {
                    plugin.getPvpArenaManager().leaveArena(p);
                } else if (args.length >= 2 && args[1].equalsIgnoreCase("top")) {
                    plugin.getGuiManager().openPvpLeaderboard(p);
                } else {
                    plugin.getPvpArenaManager().teleportToArena(p);
                }
            }
            case "setpvp" -> {
                if (!p.hasPermission("skyblockplus.admin")) { lang.sendMessage(p, "messages.no-permission"); return true; }
                plugin.getPvpArenaManager().setArenaSpawn(p);
            }
            case "setlobby" -> {
                if (!p.hasPermission("skyblockplus.admin")) { lang.sendMessage(p, "messages.no-permission"); return true; }
                plugin.getLobbyManager().setLobby(p);
            }
            case "buildlobby" -> {
                if (!p.hasPermission("skyblockplus.admin")) { lang.sendMessage(p, "messages.no-permission"); return true; }
                org.bukkit.Location spawn = com.skyblockplus.lobby.PresetMapBuilder.buildLobby(p.getLocation());
                p.teleport(spawn);
                plugin.getLobbyManager().setLobby(p);
                lang.sendMessage(p, "messages.lobby-built");
            }
            case "buildpvp" -> {
                if (!p.hasPermission("skyblockplus.admin")) { lang.sendMessage(p, "messages.no-permission"); return true; }
                org.bukkit.Location spawn = com.skyblockplus.lobby.PresetMapBuilder.buildPvpArena(p.getLocation());
                p.teleport(spawn);
                plugin.getPvpArenaManager().setArenaSpawn(p);
                lang.sendMessage(p, "messages.pvp-built");
            }
            case "npc" -> {
                if (!p.hasPermission("skyblockplus.admin")) { lang.sendMessage(p, "messages.no-permission"); return true; }
                if (args.length >= 3 && args[1].equalsIgnoreCase("create")) {
                    NpcType type = NpcType.fromString(args[2]);
                    if (type != null) {
                        String customName = args.length >= 4 ? String.join(" ", java.util.Arrays.copyOfRange(args, 3, args.length)) : null;
                        int id = plugin.getNpcManager().createNpc(p.getLocation(), type, customName);
                        lang.sendMessage(p, "messages.npc-created", type.name(), id);
                    }
                } else if (args.length >= 2 && args[1].equalsIgnoreCase("remove")) {
                    boolean removed = plugin.getNpcManager().removeNearestNpc(p.getLocation(), 4.0);
                    lang.sendMessage(p, removed ? "messages.npc-removed" : "messages.npc-none-nearby");
                } else if (args.length >= 2 && args[1].equalsIgnoreCase("list")) {
                    for (NpcManager.NpcRecord r : plugin.getNpcManager().listNpcs()) {
                        lang.sendRaw(p, "&7#" + r.id() + " &b" + r.type().name() + " &f" + r.displayName());
                    }
                }
            }
            case "crate", "crates" -> {
                if (args.length >= 3 && args[1].equalsIgnoreCase("set")) {
                    if (!p.hasPermission("skyblockplus.admin")) { lang.sendMessage(p, "messages.no-permission"); return true; }
                    CrateType type = CrateType.fromString(args[2]);
                    Block target = p.getTargetBlockExact(5);
                    if (type != null && target != null) {
                        plugin.getCrateManager().bindCrate(p, target, type);
                    }
                } else {
                    plugin.getGuiManager().openCrates(p);
                }
            }
            case "resource" -> {
                if (args.length >= 2 && args[1].equalsIgnoreCase("reset")) {
                    if (!p.hasPermission("skyblockplus.admin")) { lang.sendMessage(p, "messages.no-permission"); return true; }
                    plugin.getDatabaseManager().logAdminAudit(p.getName(), "RESOURCE_RESET", plugin.getConfigManager().getResourceWorldName(), "");
                    plugin.getResourceWorldManager().resetResourceWorld(p);
                } else {
                    plugin.getResourceWorldManager().teleportToResourceWorld(p);
                }
            }
            case "prefs", "settings" -> plugin.getGuiManager().openPlayerPrefs(p);
            case "horn" -> {
                if (args.length < 2) {
                    p.sendMessage(lang.component("&eUsage: /is horn <message> (costs 500 coins)"));
                    return true;
                }
                if (!plugin.getEconomyManager().withdrawCoins(p, 500.0)) {
                    lang.sendMessage(p, "messages.not-enough-coins", 500.0);
                    return true;
                }
                String msg = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (plugin.getPlayerPrefsManager() != null && !plugin.getPlayerPrefsManager().get(online.getUniqueId()).showBroadcasts) continue;
                    online.sendMessage(lang.component("&6[Horn] &e" + p.getName() + "&7: &f" + msg));
                }
            }
            case "redpacket" -> {
                if (args.length < 3) {
                    p.sendMessage(lang.component("&eUsage: /is redpacket <coins> <count>"));
                    return true;
                }
                try {
                    double coins = Double.parseDouble(args[1]);
                    int count = Integer.parseInt(args[2]);
                    plugin.getRedPacketManager().send(p, coins, count);
                } catch (NumberFormatException e) {
                    lang.sendMessage(p, "messages.invalid-number");
                }
            }
            case "grab" -> {
                if (args.length < 2) {
                    p.sendMessage(lang.component("&eUsage: /is grab <id>"));
                    return true;
                }
                try {
                    plugin.getRedPacketManager().grab(p, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    lang.sendMessage(p, "messages.invalid-number");
                }
            }
            case "snapshot" -> {
                Island isl = plugin.getIslandManager().getIsland(p);
                if (isl == null) { lang.sendMessage(p, "messages.island-none"); return true; }
                if (args.length >= 2 && args[1].equalsIgnoreCase("restore")) {
                    plugin.getIslandSnapshotManager().restoreSnapshot(p, isl);
                } else {
                    plugin.getIslandSnapshotManager().saveSnapshot(p, isl);
                }
            }
            case "audit" -> {
                if (!p.hasPermission("skyblockplus.admin")) { lang.sendMessage(p, "messages.no-permission"); return true; }
                int lim = 15;
                if (args.length >= 2) {
                    try { lim = Integer.parseInt(args[1]); } catch (NumberFormatException ignored) {}
                }
                p.sendMessage(lang.component("&b=== Recent Admin Audit Logs ==="));
                for (String line : plugin.getDatabaseManager().getRecentAuditLogs(lim)) {
                    p.sendMessage(lang.component(line));
                }
            }
            case "time" -> {
                String mode = args.length >= 2 ? args[1].toLowerCase() : "reset";
                switch (mode) {
                    case "day" -> { p.setPlayerTime(6000L, false); p.sendMessage(lang.component("&eTime set to Day (personal view).")); }
                    case "night" -> { p.setPlayerTime(18000L, false); p.sendMessage(lang.component("&9Time set to Night (personal view).")); }
                    default -> { p.resetPlayerTime(); p.sendMessage(lang.component("&aTime synced back to server.")); }
                }
            }
            case "weather" -> {
                String mode = args.length >= 2 ? args[1].toLowerCase() : "reset";
                switch (mode) {
                    case "clear", "sun" -> { p.setPlayerWeather(org.bukkit.WeatherType.CLEAR); p.sendMessage(lang.component("&eWeather set to Clear (personal view).")); }
                    case "rain" -> { p.setPlayerWeather(org.bukkit.WeatherType.DOWNFALL); p.sendMessage(lang.component("&9Weather set to Rain (personal view).")); }
                    default -> { p.resetPlayerWeather(); p.sendMessage(lang.component("&aWeather synced back to server.")); }
                }
            }
            case "minion" -> {
                if (args.length >= 3 && args[1].equalsIgnoreCase("buy")) {
                    plugin.getMinionManager().buyMinion(p, args[2]);
                } else {
                    Island isl = plugin.getIslandManager().getIsland(p);
                    if (isl == null) { lang.sendMessage(p, "messages.island-none"); return true; }
                    var list = plugin.getMinionManager().getIslandMinions(isl.getId());
                    p.sendMessage(lang.component("&b=== Island Minions (" + list.size() + "/3) ==="));
                    for (var m : list) {
                        p.sendMessage(lang.component("&e#" + m.id() + " " + m.type() + " Lv." + m.level() + " &7(stored: " + m.storedItems() + ")"));
                    }
                    p.sendMessage(lang.component("&7Buy: /is minion buy <miner|farmer|lumber> (1000 coins)"));
                }
            }
            case "boss" -> {
                if (args.length >= 2 && args[1].equalsIgnoreCase("spawn")) {
                    if (!p.hasPermission("skyblockplus.admin")) { lang.sendMessage(p, "messages.no-permission"); return true; }
                    plugin.getWorldBossManager().spawnBoss(p.getLocation());
                } else {
                    boolean active = plugin.getWorldBossManager().isBossActive();
                    p.sendMessage(lang.component(active ? "&c[World Boss] Active now!" : "&7[World Boss] Not currently spawned."));
                }
            }
            case "fish" -> plugin.getFishingCodexManager().sendStats(p);
            case "achievements", "ach" -> plugin.getAchievementManager().sendList(p);
            case "lang" -> {
                String next = lang.togglePlayerLanguage(p);
                plugin.getEconomyManager().savePlayerLanguage(p.getUniqueId(), next);
                lang.sendMessage(p, "messages.lang-changed", lang.getRaw(next, "lang-name"));
            }
            case "backup" -> {
                if (!p.hasPermission("skyblockplus.admin")) {
                    lang.sendMessage(p, "messages.no-permission");
                    return true;
                }
                try {
                    java.io.File out = plugin.getDatabaseManager().backupTo(
                            new java.io.File(plugin.getDataFolder(), "backups"),
                            plugin.getConfigManager().getBackupKeepCount());
                    lang.sendMessage(p, "messages.backup-done", out.getName());
                } catch (Exception e) {
                    lang.sendMessage(p, "messages.backup-failed", e.getMessage());
                }
            }
            case "clearlag" -> {
                if (!p.hasPermission("skyblockplus.admin")) {
                    lang.sendMessage(p, "messages.no-permission");
                    return true;
                }
                int cleared = plugin.getPerformanceManager().clearGroundDropsNow();
                lang.sendMessage(p, "messages.clearlag-done", cleared);
            }
            case "reload" -> {
                if (!p.hasPermission("skyblockplus.admin")) {
                    lang.sendMessage(p, "messages.no-permission");
                    return true;
                }
                plugin.reloadPlugin();
                lang.sendMessage(p, "messages.reload-done");
            }
            default -> plugin.getGuiManager().openHub(p);
        }
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(List.of(
                    "help", "panel", "create", "home", "sethome", "regen", "disband",
                    "invite", "accept", "kick", "coop", "ban", "setwarp", "warp",
                    "top", "level", "levelup", "nether", "claimend", "skills", "enchant", "titles", "rename", "transfer", "chat", "bank", "chest",
                    "upgrades", "boosters", "missions", "biomes", "border", "market",
                    "auction", "checkin", "pay", "fly", "heal", "feed", "wb", "ec",
                    "trash", "spawn", "back", "tpa", "tpaccept", "trade", "switch", "requests",
                    "join", "visit", "lobby", "pvp", "crate", "resource", "lang"
            ));
            if (sender.hasPermission("skyblockplus.admin")) {
                subs.addAll(List.of("setlobby", "setpvp", "buildlobby", "buildpvp", "npc", "eco", "title", "config", "admin", "backup", "clearlag", "audit", "reload"));
            }
            subs.addAll(List.of("prefs", "chat", "horn", "redpacket", "grab", "bank", "snapshot", "time", "weather", "minion", "boss", "fish", "achievements"));
            return filterPrefix(subs, args[0]);
        }
        String sub = args[0].toLowerCase();
        if (args.length == 2) {
            return switch (sub) {
                case "create" -> filterPrefix(List.of("CLASSIC_OAK", "ONE_BLOCK", "RANDOM_BLOCK", "NINE_SELECT_ONE", "CHERRY_BLOSSOM", "BAMBOO_PANDA"), args[1]);
                case "pvp" -> filterPrefix(List.of("leave", "top"), args[1]);
                case "auction", "ah" -> filterPrefix(List.of("sell"), args[1]);
                case "trade" -> {
                    List<String> opts = new ArrayList<>();
                    opts.add("accept");
                    for (Player op : Bukkit.getOnlinePlayers()) opts.add(op.getName());
                    yield filterPrefix(opts, args[1]);
                }
                case "npc" -> sender.hasPermission("skyblockplus.admin")
                        ? filterPrefix(List.of("create", "remove", "list"), args[1]) : List.of();
                case "crate", "crates" -> sender.hasPermission("skyblockplus.admin")
                        ? filterPrefix(List.of("set"), args[1]) : List.of();
                case "eco" -> sender.hasPermission("skyblockplus.admin")
                        ? filterPrefix(List.of("give", "take", "set"), args[1]) : List.of();
                case "resource" -> sender.hasPermission("skyblockplus.admin")
                        ? filterPrefix(List.of("reset"), args[1]) : List.of();
                case "title" -> sender.hasPermission("skyblockplus.admin")
                        ? filterPrefix(List.of("give"), args[1]) : List.of();
                default -> null;
            };
        }
        if (args.length == 3) {
            return switch (sub) {
                case "npc" -> args[1].equalsIgnoreCase("create") && sender.hasPermission("skyblockplus.admin")
                        ? filterPrefix(java.util.Arrays.stream(NpcType.values()).map(Enum::name).toList(), args[2]) : List.of();
                case "crate", "crates" -> args[1].equalsIgnoreCase("set") && sender.hasPermission("skyblockplus.admin")
                        ? filterPrefix(java.util.Arrays.stream(CrateType.values()).map(Enum::name).toList(), args[2]) : List.of();
                default -> null;
            };
        }
        if (args.length == 4 && sub.equals("eco") && sender.hasPermission("skyblockplus.admin")) {
            return filterPrefix(List.of("coins", "crystals"), args[3]);
        }
        return null;
    }

    private List<String> filterPrefix(List<String> options, String rawPrefix) {
        String prefix = rawPrefix.toLowerCase();
        List<String> out = new ArrayList<>();
        for (String s : options) {
            if (s.toLowerCase().startsWith(prefix)) out.add(s);
        }
        return out;
    }
}
