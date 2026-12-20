package com.skyblockplus.essentials;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.island.Island;
import com.skyblockplus.lang.LangManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ScoreboardManager implements Listener {
    private static final String[] LINE_ENTRIES = {
            "§0", "§1", "§2", "§3", "§4", "§5", "§6", "§7",
            "§8", "§9", "§a", "§b", "§c", "§d", "§e"
    };

    private static class PlayerBoard {
        final Scoreboard board;
        final Objective objective;
        final Team[] teams = new Team[LINE_ENTRIES.length];
        final String[] lastLines = new String[LINE_ENTRIES.length];

        PlayerBoard(Scoreboard board, Objective objective) {
            this.board = board;
            this.objective = objective;
        }
    }

    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final LangManager lang;
    private final Map<UUID, PlayerBoard> boards = new ConcurrentHashMap<>();
    private BukkitTask task;

    public ScoreboardManager(SkyBlockPlusPlugin plugin, ConfigManager config, LangManager lang) {
        this.plugin = plugin;
        this.config = config;
        this.lang = lang;
    }

    public void start() {
        stop();
        if (!config.isScoreboardEnabled()) return;
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                updatePlayer(p);
            }
        }, 20L, config.getScoreboardUpdateTicks());
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        Scoreboard main = Bukkit.getScoreboardManager() != null ? Bukkit.getScoreboardManager().getMainScoreboard() : null;
        if (main != null) {
            for (Map.Entry<UUID, PlayerBoard> e : boards.entrySet()) {
                Player p = Bukkit.getPlayer(e.getKey());
                if (p != null && p.getScoreboard() == e.getValue().board) {
                    p.setScoreboard(main);
                }
            }
        }
        boards.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        boards.remove(event.getPlayer().getUniqueId());
    }

    private PlayerBoard getOrCreateBoard(Player p) {
        return boards.computeIfAbsent(p.getUniqueId(), uuid -> {
            Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective obj = sb.registerNewObjective("skysuite", Criteria.DUMMY, lang.component("&b&lSkySuite"));
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
            PlayerBoard pb = new PlayerBoard(sb, obj);
            p.setScoreboard(sb);
            return pb;
        });
    }

    public void updatePlayer(Player p) {
        if (!config.isScoreboardEnabled()) return;
        if (plugin.getPlayerPrefsManager() != null && !plugin.getPlayerPrefsManager().get(p.getUniqueId()).showScoreboard) {
            PlayerBoard removed = boards.remove(p.getUniqueId());
            if (removed != null) {
                p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            }
            return;
        }
        PlayerBoard pb = getOrCreateBoard(p);
        if (p.getScoreboard() != pb.board) {
            p.setScoreboard(pb.board);
        }

        String l = lang.resolveLanguage(p);
        boolean zh = LangManager.ZH_CN.equals(l);
        Island island = plugin.getIslandManager().getIsland(p);
        int level = island != null ? island.getLevel() : 0;
        double coins = plugin.getEconomyManager().getCoins(p);
        int crystals = plugin.getEconomyManager().getCrystals(p.getUniqueId());
        String dim = plugin.getUtilityManager().getColoredDimensionName(p.getWorld(), l);
        int online = Bukkit.getOnlinePlayers().size();
        double tps = Math.min(20.0, Bukkit.getTPS()[0]);
        double mspt = Bukkit.getAverageTickTime();
        String tpsColor = tps >= 19.0 ? "&a" : tps >= 17.0 ? "&e" : "&c";
        String perfLine = String.format("&fTPS: %s%.1f &7(%.1fms)", tpsColor, tps, mspt);

        List<String> lines = zh ? List.of(
                "&7----------------",
                "&f岛屿等级: &bLv." + level,
                "&f金币: &6" + String.format("%.1f", coins),
                "&f水晶: &b" + crystals,
                "&f维度: " + dim,
                "&f在线: &a" + online,
                perfLine,
                "&8Shift+F 打开菜单"
        ) : List.of(
                "&7----------------",
                "&fIsland: &bLv." + level,
                "&fCoins: &6" + String.format("%.1f", coins),
                "&fCrystals: &b" + crystals,
                "&fWorld: " + dim,
                "&fOnline: &a" + online,
                perfLine,
                "&8Shift+F for Menu"
        );

        int count = Math.min(lines.size(), LINE_ENTRIES.length);
        for (int i = 0; i < count; i++) {
            String line = lines.get(i);
            if (line.equals(pb.lastLines[i])) continue;
            Team t = pb.teams[i];
            if (t == null) {
                t = pb.board.registerNewTeam("line_" + i);
                t.addEntry(LINE_ENTRIES[i]);
                pb.teams[i] = t;
                pb.objective.getScore(LINE_ENTRIES[i]).setScore(count - i);
            }
            t.prefix(lang.component(line));
            pb.lastLines[i] = line;
        }
    }
}
