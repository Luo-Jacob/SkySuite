package com.skyblockplus.gui;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.enchants.CustomEnchant;
import com.skyblockplus.essentials.*;
import com.skyblockplus.island.*;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.lobby.CrateType;
import com.skyblockplus.lobby.PvpArenaManager;
import com.skyblockplus.progression.*;
import com.skyblockplus.skills.SkillManager;
import com.skyblockplus.skills.SkillType;
import com.skyblockplus.tech.TechCategory;
import com.skyblockplus.tech.TechItem;
import com.skyblockplus.tech.TechMachineManager;
import com.skyblockplus.tech.TechRegistry;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;

public class GuiManager {
    private static final int[] RECIPE_GRID_SLOTS = {11, 12, 13, 20, 21, 22, 29, 30, 31};

    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final LangManager lang;

    public GuiManager(SkyBlockPlusPlugin plugin, ConfigManager config, LangManager lang) {
        this.plugin = plugin;
        this.config = config;
        this.lang = lang;
    }

    private void addBottomNav(GuiHolder gui, Player player, Runnable backAction, Runnable prevAction, Runnable nextAction, String pageInfo) {
        if (prevAction != null) {
            gui.setItem(GuiHolder.SLOT_PREV,
                    new ItemBuilder(Material.ARROW).name(lang, lang.format(player, "gui.prev-page")).build(),
                    e -> prevAction.run());
        }
        if (backAction != null) {
            gui.setItem(GuiHolder.SLOT_BACK,
                    new ItemBuilder(Material.OAK_DOOR).name(lang, lang.format(player, "gui.back")).build(),
                    e -> backAction.run());
        }
        if (pageInfo != null) {
            gui.setItem(GuiHolder.SLOT_INFO,
                    new ItemBuilder(Material.PAPER).name(lang, pageInfo).build());
        } else {
            String currentLang = lang.getRaw(lang.resolveLanguage(player), "lang-name");
            gui.setItem(GuiHolder.SLOT_INFO,
                    new ItemBuilder(Material.BOOK)
                            .name(lang, lang.format(player, "gui.lang-switch"))
                            .lore(lang, lang.formatList(player, "gui.lang-switch-lore", currentLang))
                            .build(),
                    e -> {
                        if (config.isAllowPlayerLanguageSwitch()) {
                            String next = lang.togglePlayerLanguage(player);
                            plugin.getEconomyManager().savePlayerLanguage(player.getUniqueId(), next);
                            lang.sendMessage(player, "messages.lang-changed", lang.getRaw(next, "lang-name"));
                            openHub(player);
                        }
                    });
        }
        if (nextAction != null) {
            gui.setItem(GuiHolder.SLOT_NEXT,
                    new ItemBuilder(Material.ARROW).name(lang, lang.format(player, "gui.next-page")).build(),
                    e -> nextAction.run());
        }
        gui.setItem(GuiHolder.SLOT_CLOSE,
                new ItemBuilder(Material.BARRIER).name(lang, lang.format(player, "gui.close")).build(),
                e -> player.closeInventory());
    }

    // 1. MAIN HUB (54 slots, Minimalist)
    public void openHub(Player player) {
        GuiHolder gui = new GuiHolder(GuiType.HUB, lang.component(player, "hub.title"), 0, null);
        gui.fillBorder(lang, player);

        if (player.hasPermission("skyblockplus.admin")) {
            gui.setItem(4, new ItemBuilder(Material.COMMAND_BLOCK)
                    .name(lang, lang.format(player, "hub.admin-config-title"))
                    .lore(lang, lang.formatList(player, "hub.admin-config-lore"))
                    .glow(true)
                    .build(), e -> openAdminConfig(player, 0));
        }

        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) {
            gui.setItem(11, new ItemBuilder(Material.OAK_SAPLING)
                    .name(lang, lang.format(player, "hub.island-card-create-title"))
                    .lore(lang, lang.formatList(player, "hub.island-card-create-lore"))
                    .glow(true).build(), e -> openTemplates(player, false));
        } else {
            String roleStr = lang.format(player, "roles." + island.getRole(player.getUniqueId()).name());
            int teamLimit = config.getBaseTeamLimit() + island.getUpgradeLevel("TEAM_LIMIT") * 2;
            int radius = island.getRadius(config.getBaseRadius());
            gui.setItem(11, new ItemBuilder(Material.GRASS_BLOCK)
                    .name(lang, lang.format(player, "hub.island-card-title"))
                    .lore(lang, lang.formatList(player, "hub.island-card-lore",
                            island.getName(), island.getLevel(), island.getWorth(), roleStr,
                            island.getMembers().size(), teamLimit, radius))
                    .glow(true).build(), e -> {
                if (e.isRightClick()) openIslandPanel(player);
                else {
                    player.closeInventory();
                    plugin.getIslandManager().teleportHome(player, island);
                }
            });
        }

        gui.setItem(13, new ItemBuilder(Material.COMPARATOR)
                .name(lang, lang.format(player, "hub.control-title"))
                .lore(lang, lang.formatList(player, "hub.control-lore"))
                .build(), e -> {
            if (island == null) openTemplates(player, false);
            else openIslandPanel(player);
        });

        gui.setItem(15, new ItemBuilder(Material.NETHER_STAR)
                .name(lang, lang.format(player, "hub.progression-title"))
                .lore(lang, lang.formatList(player, "hub.progression-lore"))
                .build(), e -> {
            if (island == null) openTemplates(player, false);
            else openUpgrades(player);
        });

        gui.setItem(20, new ItemBuilder(Material.ENCHANTED_BOOK)
                .name(lang, lang.format(player, "hub.tech-title"))
                .lore(lang, lang.formatList(player, "hub.tech-lore"))
                .glow(true).build(), e -> openTechCategories(player));

        gui.setItem(22, new ItemBuilder(Material.EMERALD)
                .name(lang, lang.format(player, "hub.market-title"))
                .lore(lang, lang.formatList(player, "hub.market-lore"))
                .build(), e -> openMarket(player, 0));

        int activeAuctions = plugin.getAuctionManager().getActiveListings().size();
        gui.setItem(24, new ItemBuilder(Material.GOLD_INGOT)
                .name(lang, lang.format(player, "hub.auction-title"))
                .lore(lang, lang.formatList(player, "hub.auction-lore", activeAuctions))
                .build(), e -> openAuction(player, 0));

        DailyCheckinManager.CheckinStatus status = plugin.getDailyCheckinManager().getStatus(player.getUniqueId());
        String todayStr = lang.format(player, status.checkedInToday() ? "gui.status-on" : "gui.status-off");
        gui.setItem(29, new ItemBuilder(Material.CLOCK)
                .name(lang, lang.format(player, "hub.checkin-title"))
                .lore(lang, lang.formatList(player, "hub.checkin-lore", todayStr, status.streak()))
                .build(), e -> {
            plugin.getDailyCheckinManager().checkin(player);
            openHub(player);
        });

        gui.setItem(31, new ItemBuilder(Material.CHEST)
                .name(lang, lang.format(player, "hub.utilities-title"))
                .lore(lang, lang.formatList(player, "hub.utilities-lore"))
                .build(), e -> openUtilities(player));

        gui.setItem(30, new ItemBuilder(Material.DIAMOND_SWORD)
                .name(lang, lang.format(player, "hub.skills-title"))
                .lore(lang, lang.formatList(player, "hub.skills-lore"))
                .build(), e -> openSkills(player));

        gui.setItem(32, new ItemBuilder(Material.ENCHANTING_TABLE)
                .name(lang, lang.format(player, "hub.enchants-title"))
                .lore(lang, lang.formatList(player, "hub.enchants-lore"))
                .glow(true)
                .build(), e -> openEnchants(player));

        gui.setItem(33, new ItemBuilder(Material.GOLDEN_HELMET)
                .name(lang, lang.format(player, "hub.top-title"))
                .lore(lang, lang.formatList(player, "hub.top-lore"))
                .build(), e -> openTopIslands(player, 0));

        gui.setItem(34, new ItemBuilder(Material.NETHERITE_SWORD)
                .name(lang, lang.format(player, "hub.pvp-title"))
                .lore(lang, lang.formatList(player, "hub.pvp-lore"))
                .build(), e -> {
            player.closeInventory();
            plugin.getPvpArenaManager().teleportToArena(player);
        });

        gui.setItem(38, new ItemBuilder(Material.ENDER_PEARL)
                .name(lang, lang.format(player, "hub.warps-title"))
                .lore(lang, lang.formatList(player, "hub.warps-lore"))
                .build(), e -> openGlobalWarps(player, 0));

        List<Island> myIslands = plugin.getIslandManager().getPlayerIslands(player.getUniqueId());
        gui.setItem(12, new ItemBuilder(Material.COMPASS)
                .name(lang, lang.format(player, "hub.switch-island-title"))
                .lore(lang, lang.formatList(player, "hub.switch-island-lore", myIslands.size(), config.getMaxIslandsPerPlayer()))
                .build(), e -> openMyIslands(player));

        gui.setItem(14, new ItemBuilder(Material.OAK_SIGN)
                .name(lang, lang.format(player, "hub.join-island-title"))
                .lore(lang, lang.formatList(player, "hub.join-island-lore"))
                .build(), e -> openJoinIslands(player, 0));

        gui.setItem(39, new ItemBuilder(Material.SPYGLASS)
                .name(lang, lang.format(player, "hub.visit-title"))
                .lore(lang, lang.formatList(player, "hub.visit-lore"))
                .build(), e -> openVisitIslands(player, 0));

        gui.setItem(40, new ItemBuilder(Material.CHEST)
                .name(lang, lang.format(player, "hub.crate-title"))
                .lore(lang, lang.formatList(player, "hub.crate-lore"))
                .build(), e -> openCrates(player));

        int reqLvl = config.getResourceWorldRequiredLevel();
        int curLvl = island != null ? island.getLevel() : 0;
        String resetIn = plugin.getResourceWorldManager().getRemainingResetFormatted(lang.resolveLanguage(player));
        gui.setItem(41, new ItemBuilder(Material.DIAMOND_PICKAXE)
                .name(lang, lang.format(player, "hub.resource-world-title"))
                .lore(lang, lang.formatList(player, "hub.resource-world-lore", reqLvl, curLvl, resetIn))
                .build(), e -> {
            player.closeInventory();
            plugin.getResourceWorldManager().teleportToResourceWorld(player);
        });

        String l = lang.resolveLanguage(player);
        String equippedTitle = plugin.getUtilityManager().getEquippedTitleDisplay(player);
        if (equippedTitle.isEmpty()) equippedTitle = "-";
        String dim = plugin.getUtilityManager().getColoredDimensionName(player.getWorld(), l);
        gui.setItem(42, new ItemBuilder(Material.PLAYER_HEAD)
                .skullOwner(player)
                .name(lang, lang.format(player, "hub.profile-title"))
                .lore(lang, lang.formatList(player, "hub.profile-lore",
                        player.getName(),
                        String.format("%.1f", plugin.getEconomyManager().getCoins(player)),
                        plugin.getEconomyManager().getCrystals(player.getUniqueId()),
                        equippedTitle, dim))
                .build(), e -> openTitles(player));

        gui.setItem(47, new ItemBuilder(Material.REPEATER)
                .name(lang, LangManager.ZH_CN.equals(l) ? "&b个人偏好设置" : "&bPersonal Preferences")
                .lore(lang, List.of(LangManager.ZH_CN.equals(l)
                        ? "&7开关计分板、音效、广播与自动拾取" : "&7Toggle scoreboard, sounds, broadcasts & auto-pickup"))
                .build(), e -> openPlayerPrefs(player));

        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, null, null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 2. TEMPLATE SELECTOR
    public void openTemplates(Player player, boolean regenMode) {
        GuiHolder gui = new GuiHolder(GuiType.TEMPLATES, lang.component(player, "templates.title"), 0, regenMode);
        gui.fillBorder(lang, player);
        int[] slots = {19, 20, 21, 23, 24, 25};
        IslandTemplate[] vals = IslandTemplate.values();
        for (int i = 0; i < vals.length && i < slots.length; i++) {
            IslandTemplate t = vals[i];
            gui.setItem(slots[i], new ItemBuilder(t.getIcon())
                    .name(lang, lang.format(player, t.getNameKey()))
                    .lore(lang, lang.formatList(player, t.getLoreKey()))
                    .glow(t != IslandTemplate.CLASSIC_OAK)
                    .build(), e -> {
                player.closeInventory();
                if (regenMode) plugin.getIslandManager().regenerateIsland(player, t);
                else plugin.getIslandManager().createIsland(player, t);
            });
        }
        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, () -> openHub(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 3. ISLAND CONTROL PANEL
    public void openIslandPanel(Player player) {
        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) {
            openTemplates(player, false);
            return;
        }
        GuiHolder gui = new GuiHolder(GuiType.ISLAND_PANEL, lang.component(player, "panel.title"), 0, island);
        gui.fillBorder(lang, player);

        gui.setItem(10, new ItemBuilder(Material.RED_BED).name(lang, lang.format(player, "panel.home"))
                .lore(lang, lang.formatList(player, "panel.home-lore")).build(), e -> {
            player.closeInventory();
            plugin.getIslandManager().teleportHome(player, island);
        });
        gui.setItem(11, new ItemBuilder(Material.COMPASS).name(lang, lang.format(player, "panel.sethome"))
                .lore(lang, lang.formatList(player, "panel.sethome-lore")).build(), e -> plugin.getIslandManager().setHome(player));
        gui.setItem(12, new ItemBuilder(Material.PLAYER_HEAD).name(lang, lang.format(player, "panel.members"))
                .lore(lang, lang.formatList(player, "panel.members-lore")).build(), e -> openMembers(player, 0));
        gui.setItem(13, new ItemBuilder(Material.IRON_BARS).name(lang, lang.format(player, "panel.coops"))
                .lore(lang, lang.formatList(player, "panel.coops-lore")).build(), e -> openCoopsAndBans(player, 0));
        gui.setItem(14, new ItemBuilder(Material.SHIELD).name(lang, lang.format(player, "panel.flags"))
                .lore(lang, lang.formatList(player, "panel.flags-lore")).build(), e -> openFlags(player, 0));
        gui.setItem(15, new ItemBuilder(Material.EXPERIENCE_BOTTLE).name(lang, lang.format(player, "panel.upgrades"))
                .lore(lang, lang.formatList(player, "panel.upgrades-lore")).build(), e -> openUpgrades(player));
        gui.setItem(16, new ItemBuilder(Material.AMETHYST_SHARD).name(lang, lang.format(player, "panel.boosters"))
                .lore(lang, lang.formatList(player, "panel.boosters-lore")).build(), e -> openBoosters(player));

        gui.setItem(19, new ItemBuilder(Material.WRITABLE_BOOK).name(lang, lang.format(player, "panel.missions"))
                .lore(lang, lang.formatList(player, "panel.missions-lore")).build(), e -> openMissions(player, 0));
        gui.setItem(20, new ItemBuilder(Material.GOLD_BLOCK).name(lang, lang.format(player, "panel.bank"))
                .lore(lang, lang.formatList(player, "panel.bank-lore")).build(), e -> openBank(player));
        gui.setItem(21, new ItemBuilder(Material.ENDER_CHEST).name(lang, lang.format(player, "panel.chest"))
                .lore(lang, lang.formatList(player, "panel.chest-lore")).build(), e -> plugin.getIslandChestManager().openChest(player, island));
        gui.setItem(22, new ItemBuilder(Material.OAK_SAPLING).name(lang, lang.format(player, "panel.biomes"))
                .lore(lang, lang.formatList(player, "panel.biomes-lore")).build(), e -> openBiomes(player, 0));
        gui.setItem(23, new ItemBuilder(Material.BLUE_STAINED_GLASS).name(lang, lang.format(player, "panel.border"))
                .lore(lang, lang.formatList(player, "panel.border-lore")).build(), e -> openBorderColor(player));
        gui.setItem(24, new ItemBuilder(Material.ENDER_PEARL).name(lang, lang.format(player, "panel.warps"))
                .lore(lang, lang.formatList(player, "panel.warps-lore")).build(), e -> openIslandWarps(player, 0));
        gui.setItem(25, new ItemBuilder(Material.ANVIL).name(lang, lang.format(player, "panel.recalc"))
                .lore(lang, lang.formatList(player, "panel.recalc-lore")).build(), e -> {
            plugin.getIslandManager().recalculateLevel(player, island);
            openIslandPanel(player);
        });

        gui.setItem(30, new ItemBuilder(Material.TNT).name(lang, lang.format(player, "panel.regen"))
                .lore(lang, lang.formatList(player, "panel.regen-lore")).build(), e ->
                openConfirm(player, () -> openTemplates(player, true), () -> openIslandPanel(player)));
        gui.setItem(32, new ItemBuilder(Material.BARRIER).name(lang, lang.format(player, "panel.disband"))
                .lore(lang, lang.formatList(player, "panel.disband-lore")).build(), e ->
                openConfirm(player, () -> {
                    player.closeInventory();
                    plugin.getIslandManager().disbandOrLeave(player);
                }, () -> openIslandPanel(player)));

        int nextCost = plugin.getIslandManager().getNextCrystalLevelCost(island);
        gui.setItem(28, new ItemBuilder(Material.AMETHYST_CLUSTER)
                .name(lang, lang.format(player, "panel.crystal-levelup"))
                .lore(lang, lang.formatList(player, "panel.crystal-levelup-lore",
                        island.getLevel(), island.getBlockLevel(), island.getCrystalLevel(), nextCost))
                .glow(true).build(), e -> {
            plugin.getIslandManager().upgradeIslandLevelWithCrystals(player, island);
            openIslandPanel(player);
        });

        int reqCount = plugin.getIslandManager().getJoinRequests(island.getId()).size();
        gui.setItem(29, new ItemBuilder(Material.WRITABLE_BOOK)
                .name(lang, lang.format(player, "panel.join-requests"))
                .lore(lang, lang.formatList(player, "panel.join-requests-lore", reqCount))
                .glow(reqCount > 0).build(), e -> openJoinRequests(player, 0));

        gui.setItem(34, new ItemBuilder(Material.COMPASS)
                .name(lang, lang.format(player, "panel.switch-island"))
                .lore(lang, lang.formatList(player, "panel.switch-island-lore"))
                .build(), e -> openMyIslands(player));

        gui.setItem(37, new ItemBuilder(Material.OBSIDIAN)
                .name(lang, lang.format(player, "panel.nether"))
                .lore(lang, lang.formatList(player, "panel.nether-lore", config.getNetherUnlockLevel(), island.getLevel()))
                .glow(island.getLevel() >= config.getNetherUnlockLevel())
                .build(), e -> {
            player.closeInventory();
            plugin.getIslandManager().teleportNether(player, island);
        });

        String claimedStatus = lang.format(player, island.isEndPortalClaimed() ? "gui.status-on" : "gui.status-off");
        gui.setItem(38, new ItemBuilder(Material.END_PORTAL_FRAME)
                .name(lang, lang.format(player, "panel.claim-end"))
                .lore(lang, lang.formatList(player, "panel.claim-end-lore", config.getEndPortalUnlockLevel(), island.getLevel(), claimedStatus))
                .glow(island.getLevel() >= config.getEndPortalUnlockLevel() && !island.isEndPortalClaimed())
                .build(), e -> {
            plugin.getIslandManager().claimEndPortalFrames(player, island);
            openIslandPanel(player);
        });

        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, () -> openHub(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 4. MEMBERS
    public void openMembers(Player player, int page) {
        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) return;
        GuiHolder gui = new GuiHolder(GuiType.MEMBERS, lang.component(player, "members.title"), page, island);
        gui.fillBorder(lang, player);

        gui.setItem(4, new ItemBuilder(Material.EMERALD)
                .name(lang, lang.format(player, "members.invite-btn"))
                .lore(lang, lang.formatList(player, "members.invite-btn-lore"))
                .glow(true)
                .build(), e -> openInvitePlayers(player, 0));

        List<Map.Entry<UUID, IslandRole>> list = new ArrayList<>(island.getMembers().entrySet());
        int perPage = GuiHolder.CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(list.size() / (double) perPage));
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < list.size(); i++) {
            Map.Entry<UUID, IslandRole> entry = list.get(start + i);
            UUID uuid = entry.getKey();
            String name = island.getMemberNames().getOrDefault(uuid, uuid.toString());
            String roleName = lang.format(player, "roles." + entry.getValue().name());
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(Material.PLAYER_HEAD)
                    .name(lang, "&f" + name)
                    .lore(lang, lang.formatList(player, "members.entry-lore", roleName))
                    .build(), e -> {
                if (e.isShiftClick()) {
                    plugin.getIslandManager().kickMember(player, uuid);
                } else if (e.isLeftClick()) {
                    plugin.getIslandManager().changeRole(player, uuid, true);
                } else if (e.isRightClick()) {
                    plugin.getIslandManager().changeRole(player, uuid, false);
                }
                openMembers(player, page);
            });
        }
        addBottomNav(gui, player, () -> openIslandPanel(player),
                page > 0 ? () -> openMembers(player, page - 1) : null,
                page + 1 < totalPages ? () -> openMembers(player, page + 1) : null,
                lang.format(player, "gui.page-info", page + 1, totalPages));
        player.openInventory(gui.getInventory());
    }

    // 5. COOPS & BANS
    public void openCoopsAndBans(Player player, int page) {
        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) return;
        GuiHolder gui = new GuiHolder(GuiType.COOPS_BANS, lang.component(player, "members.coops-title"), page, island);
        gui.fillBorder(lang, player);

        int idx = 0;
        for (Map.Entry<UUID, String> e : island.getCoops().entrySet()) {
            if (idx >= GuiHolder.CONTENT_SLOTS.length) break;
            gui.setItem(GuiHolder.CONTENT_SLOTS[idx++], new ItemBuilder(Material.LIME_DYE)
                    .name(lang, "&b[Co-op] " + e.getValue())
                    .build(), ev -> {
                plugin.getIslandManager().removeCoop(player, e.getKey());
                openCoopsAndBans(player, page);
            });
        }
        for (Map.Entry<UUID, String> e : island.getBans().entrySet()) {
            if (idx >= GuiHolder.CONTENT_SLOTS.length) break;
            gui.setItem(GuiHolder.CONTENT_SLOTS[idx++], new ItemBuilder(Material.RED_DYE)
                    .name(lang, "&c[Ban] " + e.getValue())
                    .lore(lang, lang.formatList(player, "members.ban-lore"))
                    .build(), ev -> {
                plugin.getIslandManager().unbanPlayer(player, e.getKey());
                openCoopsAndBans(player, page);
            });
        }
        addBottomNav(gui, player, () -> openIslandPanel(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 6. FLAGS & SETTINGS
    public void openFlags(Player player, int page) {
        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) return;
        GuiHolder gui = new GuiHolder(GuiType.FLAGS, lang.component(player, "flags.title"), page, island);
        gui.fillBorder(lang, player);

        IslandFlag[] all = IslandFlag.values();
        int perPage = GuiHolder.CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(all.length / (double) perPage));
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < all.length; i++) {
            IslandFlag flag = all[start + i];
            List<String> lore;
            boolean glow = false;
            if (flag.getType() == IslandFlag.Type.PROTECTION) {
                IslandRole role = island.getProtectionFlags().getOrDefault(flag, flag.getDefaultRole());
                lore = lang.formatList(player, "flags.lore-protection", lang.format(player, "roles." + role.name()));
            } else {
                boolean enabled = island.getSetting(flag);
                glow = enabled;
                lore = lang.formatList(player, "flags.lore-setting", lang.format(player, enabled ? "gui.status-on" : "gui.status-off"));
            }
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(flag.getIcon())
                    .name(lang, "&e" + lang.format(player, "flags." + flag.name()))
                    .lore(lang, lore)
                    .glow(glow)
                    .build(), e -> {
                plugin.getIslandManager().cycleOrToggleFlag(player, island, flag);
                openFlags(player, page);
            });
        }
        addBottomNav(gui, player, () -> openIslandPanel(player),
                page > 0 ? () -> openFlags(player, page - 1) : null,
                page + 1 < totalPages ? () -> openFlags(player, page + 1) : null,
                lang.format(player, "gui.page-info", page + 1, totalPages));
        player.openInventory(gui.getInventory());
    }

    // 7. UPGRADES
    public void openUpgrades(Player player) {
        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) return;
        GuiHolder gui = new GuiHolder(GuiType.UPGRADES, lang.component(player, "upgrades.title"), 0, island);
        gui.fillBorder(lang, player);

        UpgradeType[] types = UpgradeType.values();
        for (int i = 0; i < types.length && i < GuiHolder.CONTENT_SLOTS.length; i++) {
            UpgradeType t = types[i];
            int lvl = island.getUpgradeLevel(t.name());
            String bonus = t.describeBonus(lvl, config.getBaseRadius(), config.getBaseTeamLimit(),
                    config.getBaseWarpLimit(), config.getBaseBankLimit());
            List<String> lore = lvl >= t.getMaxLevel()
                    ? List.of(lang.format(player, "upgrades.maxed"), "&7" + bonus)
                    : lang.formatList(player, "upgrades.lore", lvl, t.getMaxLevel(), bonus, t.getCoinCost(lvl), t.getCrystalCost(lvl));
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(t.getIcon())
                    .name(lang, "&a" + lang.format(player, "upgrades." + t.name()))
                    .lore(lang, lore)
                    .glow(lvl > 0)
                    .build(), e -> {
                plugin.getUpgradeManager().upgrade(player, island, t);
                openUpgrades(player);
            });
        }
        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, () -> openIslandPanel(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 8. BOOSTERS
    public void openBoosters(Player player) {
        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) return;
        GuiHolder gui = new GuiHolder(GuiType.BOOSTERS, lang.component(player, "boosters.title"), 0, island);
        gui.fillBorder(lang, player);

        int[] slots = {20, 21, 23, 24};
        BoosterType[] types = BoosterType.values();
        for (int i = 0; i < types.length; i++) {
            BoosterType b = types[i];
            boolean active = island.isBoosterActive(b.name());
            String status = active
                    ? "&a+" + island.getBoosterRemainingMinutes(b.name()) + "m"
                    : lang.format(player, "gui.status-off");
            gui.setItem(slots[i], new ItemBuilder(b.getIcon())
                    .name(lang, "&d" + lang.format(player, "boosters." + b.name()))
                    .lore(lang, lang.formatList(player, "boosters.lore", status, b.getCrystalCost()))
                    .glow(active)
                    .build(), e -> {
                plugin.getBoosterManager().activate(player, island, b);
                openBoosters(player);
            });
        }
        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, () -> openIslandPanel(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 9. MISSIONS
    public void openMissions(Player player, int page) {
        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) return;
        GuiHolder gui = new GuiHolder(GuiType.MISSIONS, lang.component(player, "missions.title"), page, island);
        gui.fillBorder(lang, player);

        String l = lang.resolveLanguage(player);
        List<MissionManager.MissionDef> all = MissionManager.MISSIONS;
        int perPage = GuiHolder.CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(all.size() / (double) perPage));
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < all.size(); i++) {
            MissionManager.MissionDef def = all.get(start + i);
            int prog = Math.min(def.target(), island.getMissionProgress().getOrDefault(def.id(), 0));
            boolean claimed = island.getMissionClaimed().contains(def.id());
            boolean ready = !claimed && prog >= def.target();
            String status = claimed ? lang.format(player, "missions.status-claimed")
                    : ready ? lang.format(player, "missions.status-ready")
                    : lang.format(player, "missions.status-doing");
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(def.icon())
                    .name(lang, "&e" + def.getName(l))
                    .lore(lang, List.of(
                            lang.format(player, "missions.progress", prog, def.target()),
                            lang.format(player, "missions.reward", def.rewardCoins(), def.rewardCrystals()),
                            status
                    ))
                    .glow(ready || claimed)
                    .build(), e -> {
                if (ready) {
                    plugin.getMissionManager().claim(player, island, def);
                    openMissions(player, page);
                }
            });
        }
        addBottomNav(gui, player, () -> openIslandPanel(player),
                page > 0 ? () -> openMissions(player, page - 1) : null,
                page + 1 < totalPages ? () -> openMissions(player, page + 1) : null,
                lang.format(player, "gui.page-info", page + 1, totalPages));
        player.openInventory(gui.getInventory());
    }

    // 10. BANK
    public void openBank(Player player) {
        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) return;
        GuiHolder gui = new GuiHolder(GuiType.BANK, lang.component(player, "bank.title"), 0, island);
        gui.fillBorder(lang, player);

        double limit = plugin.getBankManager().getCoinsLimit(island);
        gui.setItem(11, new ItemBuilder(Material.GOLD_BLOCK)
                .name(lang, lang.format(player, "bank.coins-balance", String.format("%.1f", island.getBankCoins()), String.format("%.0f", limit))).build());
        gui.setItem(13, new ItemBuilder(Material.AMETHYST_CLUSTER)
                .name(lang, lang.format(player, "bank.crystals-balance", island.getBankCrystals())).build());
        gui.setItem(15, new ItemBuilder(Material.EXPERIENCE_BOTTLE)
                .name(lang, lang.format(player, "bank.exp-balance", island.getBankExp())).build());

        gui.setItem(19, new ItemBuilder(Material.LIME_STAINED_GLASS_PANE).name(lang, lang.format(player, "bank.deposit-coins-100")).build(),
                e -> { plugin.getBankManager().depositCoins(player, island, 100); openBank(player); });
        gui.setItem(20, new ItemBuilder(Material.GREEN_STAINED_GLASS_PANE).name(lang, lang.format(player, "bank.deposit-coins-1000")).build(),
                e -> { plugin.getBankManager().depositCoins(player, island, 1000); openBank(player); });
        gui.setItem(28, new ItemBuilder(Material.ORANGE_STAINED_GLASS_PANE).name(lang, lang.format(player, "bank.withdraw-coins-100")).build(),
                e -> { plugin.getBankManager().withdrawCoins(player, island, 100); openBank(player); });
        gui.setItem(29, new ItemBuilder(Material.RED_STAINED_GLASS_PANE).name(lang, lang.format(player, "bank.withdraw-coins-1000")).build(),
                e -> { plugin.getBankManager().withdrawCoins(player, island, 1000); openBank(player); });

        gui.setItem(22, new ItemBuilder(Material.LIGHT_BLUE_STAINED_GLASS_PANE).name(lang, lang.format(player, "bank.deposit-crystals-5")).build(),
                e -> { plugin.getBankManager().depositCrystals(player, island, 5); openBank(player); });
        gui.setItem(31, new ItemBuilder(Material.BLUE_STAINED_GLASS_PANE).name(lang, lang.format(player, "bank.withdraw-crystals-5")).build(),
                e -> { plugin.getBankManager().withdrawCrystals(player, island, 5); openBank(player); });

        gui.setItem(24, new ItemBuilder(Material.LIME_DYE).name(lang, lang.format(player, "bank.deposit-exp-100")).build(),
                e -> { plugin.getBankManager().depositExp(player, island, 100); openBank(player); });
        gui.setItem(33, new ItemBuilder(Material.GRAY_DYE).name(lang, lang.format(player, "bank.withdraw-exp-100")).build(),
                e -> { plugin.getBankManager().withdrawExp(player, island, 100); openBank(player); });

        List<String> logLines = new ArrayList<>();
        for (BankManager.BankLog log : plugin.getBankManager().getRecentLogs(island.getId(), 6)) {
            logLines.add("&7" + log.playerName() + " &e" + log.action() + " &f" + log.amount() + " " + log.currency());
        }
        gui.setItem(40, new ItemBuilder(Material.PAPER).name(lang, lang.format(player, "bank.logs-title"))
                .lore(lang, logLines).build());

        addBottomNav(gui, player, () -> openIslandPanel(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 11. BIOMES
    public void openBiomes(Player player, int page) {
        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) return;
        GuiHolder gui = new GuiHolder(GuiType.BIOMES, lang.component(player, "biomes.title"), page, island);
        gui.fillBorder(lang, player);
        List<IslandWorthRegistry.BiomeOption> all = IslandWorthRegistry.BIOMES;
        for (int i = 0; i < all.size() && i < GuiHolder.CONTENT_SLOTS.length; i++) {
            IslandWorthRegistry.BiomeOption opt = all.get(i);
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(opt.icon())
                    .name(lang, "&a" + lang.format(player, opt.langKey()))
                    .lore(lang, List.of("&6" + opt.cost() + " Coins", lang.format(player, "gui.click-to-toggle")))
                    .build(), e -> {
                plugin.getIslandManager().setIslandBiome(player, island, opt);
                player.closeInventory();
            });
        }
        addBottomNav(gui, player, () -> openIslandPanel(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 12. BORDER COLOR
    public void openBorderColor(Player player) {
        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) return;
        GuiHolder gui = new GuiHolder(GuiType.BORDER_COLOR, lang.component(player, "border.title"), 0, island);
        gui.fillBorder(lang, player);
        gui.setItem(20, new ItemBuilder(Material.BLUE_STAINED_GLASS).name(lang, lang.format(player, "border.BLUE")).build(),
                e -> { plugin.getIslandManager().setBorderColor(player, island, "BLUE"); openBorderColor(player); });
        gui.setItem(22, new ItemBuilder(Material.GREEN_STAINED_GLASS).name(lang, lang.format(player, "border.GREEN")).build(),
                e -> { plugin.getIslandManager().setBorderColor(player, island, "GREEN"); openBorderColor(player); });
        gui.setItem(24, new ItemBuilder(Material.RED_STAINED_GLASS).name(lang, lang.format(player, "border.RED")).build(),
                e -> { plugin.getIslandManager().setBorderColor(player, island, "RED"); openBorderColor(player); });
        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, () -> openIslandPanel(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 13. ISLAND WARPS
    public void openIslandWarps(Player player, int page) {
        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) return;
        GuiHolder gui = new GuiHolder(GuiType.WARPS, lang.component(player, "warps.title"), page, island);
        gui.fillBorder(lang, player);
        List<WarpManager.IslandWarp> list = plugin.getWarpManager().getIslandWarps(island.getId());
        for (int i = 0; i < list.size() && i < GuiHolder.CONTENT_SLOTS.length; i++) {
            WarpManager.IslandWarp w = list.get(i);
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(Material.ENDER_PEARL)
                    .name(lang, "&d" + w.name())
                    .lore(lang, lang.formatList(player, "warps.warp-lore", island.getName(), (int) w.x(), (int) w.y(), (int) w.z()))
                    .build(), e -> {
                if (e.isRightClick()) {
                    plugin.getWarpManager().deleteWarp(player, island, w.name());
                    openIslandWarps(player, page);
                } else {
                    player.closeInventory();
                    plugin.getWarpManager().teleportWarp(player, w);
                }
            });
        }
        addBottomNav(gui, player, () -> openIslandPanel(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 14. GLOBAL WARPS
    public void openGlobalWarps(Player player, int page) {
        GuiHolder gui = new GuiHolder(GuiType.GLOBAL_WARPS, lang.component(player, "warps.global-title"), page, null);
        gui.fillBorder(lang, player);
        List<WarpManager.IslandWarp> list = plugin.getWarpManager().getPublicWarps();
        int perPage = GuiHolder.CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(list.size() / (double) perPage));
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < list.size(); i++) {
            WarpManager.IslandWarp w = list.get(start + i);
            Island isl = plugin.getIslandManager().getIsland(w.islandId());
            String islName = isl != null ? isl.getName() : "#" + w.islandId();
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(Material.ENDER_EYE)
                    .name(lang, "&d" + w.name())
                    .lore(lang, List.of("&7" + islName, lang.format(player, "gui.click-to-open")))
                    .build(), e -> {
                player.closeInventory();
                plugin.getWarpManager().teleportWarp(player, w);
            });
        }
        addBottomNav(gui, player, () -> openHub(player),
                page > 0 ? () -> openGlobalWarps(player, page - 1) : null,
                page + 1 < totalPages ? () -> openGlobalWarps(player, page + 1) : null,
                lang.format(player, "gui.page-info", page + 1, totalPages));
        player.openInventory(gui.getInventory());
    }

    // 15. TOP ISLANDS
    public void openTopIslands(Player player, int page) {
        GuiHolder gui = new GuiHolder(GuiType.TOP_ISLANDS, lang.component(player, "warps.top-title"), page, null);
        gui.fillBorder(lang, player);
        List<Island> top = plugin.getIslandManager().getTopIslands();
        int perPage = GuiHolder.CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(top.size() / (double) perPage));
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < top.size(); i++) {
            Island isl = top.get(start + i);
            int rank = start + i + 1;
            double avg = plugin.getWarpManager().getAverageRating(isl.getId());
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(rank <= 3 ? Material.GOLD_BLOCK : Material.GRASS_BLOCK)
                    .name(lang, "&6#" + rank + " &f" + isl.getName())
                    .lore(lang, List.of(
                            "&7Level: &bLv." + isl.getLevel(),
                            "&7Worth: &e" + isl.getWorth(),
                            "&7Rating: &e" + avg + "/5",
                            "&aLeft-Click: Visit  &eRight-Click: Rate"
                    )).build(), e -> {
                if (e.isRightClick()) {
                    openRateIsland(player, isl);
                } else {
                    player.closeInventory();
                    plugin.getIslandManager().teleportHome(player, isl);
                }
            });
        }
        addBottomNav(gui, player, () -> openHub(player),
                page > 0 ? () -> openTopIslands(player, page - 1) : null,
                page + 1 < totalPages ? () -> openTopIslands(player, page + 1) : null,
                lang.format(player, "gui.page-info", page + 1, totalPages));
        player.openInventory(gui.getInventory());
    }

    public void openRateIsland(Player player, Island target) {
        GuiHolder gui = new GuiHolder(GuiType.RATE_ISLAND, lang.component(player, "warps.rating-title"), 0, target);
        gui.fillBorder(lang, player);
        for (int s = 1; s <= 5; s++) {
            int stars = s;
            gui.setItem(19 + s, new ItemBuilder(Material.NETHER_STAR).amount(stars)
                    .name(lang, "&e" + stars + "/5").build(), e -> {
                plugin.getWarpManager().rateIsland(player, target.getId(), stars);
                openTopIslands(player, 0);
            });
        }
        addBottomNav(gui, player, () -> openTopIslands(player, 0), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 16. SKYTECH GUIDE (Categories -> Items -> Recipe & Research)
    public void openTechCategories(Player player) {
        GuiHolder gui = new GuiHolder(GuiType.TECH_CATEGORIES, lang.component(player, "tech.guide-title"), 0, null);
        gui.fillBorder(lang, player);
        int[] slots = {20, 22, 24, 29, 31, 33};
        TechCategory[] cats = TechCategory.values();
        for (int i = 0; i < cats.length; i++) {
            TechCategory cat = cats[i];
            gui.setItem(slots[i], new ItemBuilder(cat.getIcon())
                    .name(lang, lang.format(player, cat.getLangKey()))
                    .lore(lang, List.of(lang.format(player, "gui.click-to-open")))
                    .build(), e -> openTechCategory(player, cat, 0));
        }
        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, () -> openHub(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    public void openTechCategory(Player player, TechCategory cat, int page) {
        String title = lang.format(player, "tech.category-title", lang.format(player, cat.getLangKey()));
        GuiHolder gui = new GuiHolder(GuiType.TECH_ITEMS, lang.component(title), page, cat);
        gui.fillBorder(lang, player);

        String l = lang.resolveLanguage(player);
        List<TechItem> items = TechRegistry.getByCategory(cat);
        int perPage = GuiHolder.CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(items.size() / (double) perPage));
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < items.size(); i++) {
            TechItem item = items.get(start + i);
            boolean unlocked = plugin.getTechManager().isUnlocked(player, item);
            List<String> lore = new ArrayList<>(item.getLore(l));
            lore.add("");
            lore.add(unlocked
                    ? lang.format(player, "tech.unlocked")
                    : lang.format(player, "tech.locked", item.researchXpLevels()));
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(item.material())
                    .name(lang, item.getName(l))
                    .lore(lang, lore)
                    .glow(unlocked)
                    .build(), e -> openTechDetail(player, item));
        }
        addBottomNav(gui, player, () -> openTechCategories(player),
                page > 0 ? () -> openTechCategory(player, cat, page - 1) : null,
                page + 1 < totalPages ? () -> openTechCategory(player, cat, page + 1) : null,
                lang.format(player, "gui.page-info", page + 1, totalPages));
        player.openInventory(gui.getInventory());
    }

    public void openTechDetail(Player player, TechItem item) {
        String l = lang.resolveLanguage(player);
        String title = lang.format(player, "tech.detail-title", item.getName(l));
        GuiHolder gui = new GuiHolder(GuiType.TECH_DETAIL, lang.component(title), 0, item);
        gui.fillBorder(lang, player);

        Material[] r = item.recipe9();
        Map<Material, Integer> neededMap = new EnumMap<>(Material.class);
        for (Material m : r) {
            if (m != null) neededMap.merge(m, 1, Integer::sum);
        }
        Map<Material, Integer> haveMap = new EnumMap<>(Material.class);
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack != null && !stack.getType().isAir() && !stack.hasItemMeta() && neededMap.containsKey(stack.getType())) {
                haveMap.merge(stack.getType(), stack.getAmount(), Integer::sum);
            }
        }
        boolean zh = LangManager.ZH_CN.equals(l);
        for (int i = 0; i < 9; i++) {
            if (r[i] != null) {
                int need = neededMap.getOrDefault(r[i], 1);
                int have = haveMap.getOrDefault(r[i], 0);
                String statusColor = have >= need ? "&a" : "&c";
                gui.setItem(RECIPE_GRID_SLOTS[i], new ItemBuilder(r[i])
                        .lore(lang, List.of(statusColor + (zh ? ("拥有 " + have + " / 需要 " + need) : ("Have " + have + " / Need " + need))))
                        .build());
            }
        }
        boolean unlocked = plugin.getTechManager().isUnlocked(player, item);
        gui.setItem(24, new ItemBuilder(item.material()).amount(item.outputAmount())
                .name(lang, item.getName(l))
                .lore(lang, item.getLore(l))
                .glow(unlocked)
                .build());

        if (!unlocked && item.researchXpLevels() > 0) {
            gui.setItem(33, new ItemBuilder(Material.EXPERIENCE_BOTTLE)
                    .name(lang, lang.format(player, "tech.locked", item.researchXpLevels()))
                    .lore(lang, List.of(zh ? "&e点击立即解锁并准备合成" : "&eClick to unlock & craft"))
                    .glow(true).build(), e -> {
                if (plugin.getTechManager().unlock(player, item)) {
                    openTechDetail(player, item);
                }
            });
        } else {
            gui.setItem(33, new ItemBuilder(Material.CRAFTING_TABLE)
                    .name(lang, lang.format(player, "tech.craft-btn"))
                    .lore(lang, List.of(lang.format(player, "tech.recipe-hint")))
                    .glow(true)
                    .build(), e -> {
                if (!unlocked) {
                    plugin.getTechManager().unlock(player, item);
                }
                plugin.getTechManager().craftItem(player, item);
                openTechDetail(player, item);
            });
        }
        addBottomNav(gui, player, () -> openTechCategory(player, item.category(), 0), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 17. MARKET
    public void openMarket(Player player, int page) {
        GuiHolder gui = new GuiHolder(GuiType.MARKET, lang.component(player, "market.title"), page, null);
        gui.fillBorder(lang, player);

        String l = lang.resolveLanguage(player);
        List<MarketManager.MarketEntry> all = plugin.getMarketManager().getItems();
        int perPage = GuiHolder.CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(all.size() / (double) perPage));
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < all.size(); i++) {
            MarketManager.MarketEntry entry = all.get(start + i);
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(entry.material())
                    .name(lang, "&f" + entry.getName(l))
                    .lore(lang, lang.formatList(player, "market.lore", entry.buyPrice(), entry.sellPrice()))
                    .build(), e -> {
                if (e.isLeftClick()) {
                    plugin.getMarketManager().buy(player, entry, e.isShiftClick() ? 16 : 1);
                } else if (e.isRightClick()) {
                    if (e.isShiftClick()) {
                        int qty = plugin.getMarketManager().countSellable(player, entry.material());
                        if (qty <= 0) {
                            lang.sendMessage(player, "messages.market-no-items");
                            return;
                        }
                        double est = Math.round(qty * entry.sellPrice() * 100.0) / 100.0;
                        openConfirm(player, () -> {
                            plugin.getMarketManager().sell(player, entry, true);
                            openMarket(player, page);
                        }, () -> openMarket(player, page));
                        player.sendMessage(lang.component("&e[Market] Confirm bulk sell: &f" + qty + "x " + entry.getName(l) + " &efor &6" + est + " coins"));
                    } else {
                        plugin.getMarketManager().sell(player, entry, false);
                    }
                }
            });
        }
        addBottomNav(gui, player, () -> openHub(player),
                page > 0 ? () -> openMarket(player, page - 1) : null,
                page + 1 < totalPages ? () -> openMarket(player, page + 1) : null,
                lang.format(player, "gui.page-info", page + 1, totalPages));
        player.openInventory(gui.getInventory());
    }

    private final Map<UUID, Integer> auctionSortMode = new java.util.concurrent.ConcurrentHashMap<>();

    // 18. AUCTION HOUSE
    public void openAuction(Player player, int page) {
        GuiHolder gui = new GuiHolder(GuiType.AUCTION, lang.component(player, "auction.title"), page, null);
        gui.fillBorder(lang, player);

        int sort = auctionSortMode.getOrDefault(player.getUniqueId(), 0);
        String sortLabel = sort == 0 ? "Newest" : (sort == 1 ? "Lowest Price" : "Highest Price");
        gui.setItem(4, new ItemBuilder(Material.HOPPER)
                .name(lang, "&eSort: &f" + sortLabel)
                .lore(lang, List.of("&7Click to cycle sort order"))
                .build(), e -> {
            auctionSortMode.put(player.getUniqueId(), (sort + 1) % 3);
            openAuction(player, 0);
        });

        gui.setItem(3, new ItemBuilder(Material.EMERALD)
                .name(lang, lang.format(player, "auction.list-hand"))
                .lore(lang, lang.formatList(player, "auction.list-hand-lore"))
                .build(), e -> {
            if (e.isRightClick()) {
                player.closeInventory();
                lang.sendMessage(player, "messages.auction-sell-usage");
            } else {
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (hand.getType().isAir()) {
                    lang.sendMessage(player, "messages.auction-empty-hand");
                } else {
                    plugin.getAuctionManager().listHandItem(player, 100.0, 0.0);
                    openAuction(player, page);
                }
            }
        });

        List<AuctionManager.PendingClaim> claims = plugin.getAuctionManager().getPendingClaims(player.getUniqueId());
        gui.setItem(5, new ItemBuilder(Material.CHEST)
                .name(lang, lang.format(player, "extra.auction-claims-btn", claims.size()))
                .lore(lang, lang.formatList(player, "extra.auction-claims-btn-lore"))
                .glow(!claims.isEmpty())
                .build(), e -> openAuctionClaims(player, 0));

        List<AuctionManager.AuctionListing> listings = new ArrayList<>(plugin.getAuctionManager().getActiveListings());
        if (sort == 1) {
            listings.sort(Comparator.comparingDouble(a -> a.buyNow() > 0 ? a.buyNow() : a.currentBid()));
        } else if (sort == 2) {
            listings.sort(Comparator.comparingDouble((AuctionManager.AuctionListing a) -> a.buyNow() > 0 ? a.buyNow() : a.currentBid()).reversed());
        }
        int perPage = GuiHolder.CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(listings.size() / (double) perPage));
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < listings.size(); i++) {
            AuctionManager.AuctionListing a = listings.get(start + i);
            String buyNowStr = a.buyNow() > 0 ? String.valueOf(a.buyNow()) : "-";
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(a.item())
                    .addLore(lang, lang.formatList(player, "auction.item-lore",
                            a.sellerName(), a.currentBid(), buyNowStr, a.formatTimeLeft()).toArray(String[]::new))
                    .build(), e -> {
                if (e.isShiftClick()) {
                    plugin.getAuctionManager().cancelListing(player, a);
                } else if (e.isRightClick()) {
                    plugin.getAuctionManager().buyNow(player, a);
                } else if (e.isLeftClick()) {
                    plugin.getAuctionManager().placeBid(player, a);
                }
                openAuction(player, page);
            });
        }
        addBottomNav(gui, player, () -> openHub(player),
                page > 0 ? () -> openAuction(player, page - 1) : null,
                page + 1 < totalPages ? () -> openAuction(player, page + 1) : null,
                lang.format(player, "gui.page-info", page + 1, totalPages));
        player.openInventory(gui.getInventory());
    }

    // 19. UTILITIES
    public void openUtilities(Player player) {
        GuiHolder gui = new GuiHolder(GuiType.UTILITIES, lang.component(player, "utilities.title"), 0, null);
        gui.fillBorder(lang, player);

        gui.setItem(19, new ItemBuilder(Material.FEATHER).name(lang, lang.format(player, "utilities.fly")).build(),
                e -> plugin.getUtilityManager().toggleFly(player));
        gui.setItem(20, new ItemBuilder(Material.GOLDEN_APPLE).name(lang, lang.format(player, "utilities.heal")).build(),
                e -> plugin.getUtilityManager().healPlayer(player));
        gui.setItem(21, new ItemBuilder(Material.COOKED_BEEF).name(lang, lang.format(player, "utilities.feed")).build(),
                e -> plugin.getUtilityManager().feedPlayer(player));
        gui.setItem(22, new ItemBuilder(Material.CRAFTING_TABLE).name(lang, lang.format(player, "utilities.workbench")).build(),
                e -> plugin.getUtilityManager().openWorkbench(player));
        gui.setItem(23, new ItemBuilder(Material.ENDER_CHEST).name(lang, lang.format(player, "utilities.enderchest")).build(),
                e -> plugin.getUtilityManager().openEnderChest(player));
        gui.setItem(24, new ItemBuilder(Material.CAULDRON).name(lang, lang.format(player, "utilities.trash")).build(),
                e -> plugin.getUtilityManager().openTrash(player));
        gui.setItem(25, new ItemBuilder(Material.BEACON).name(lang, lang.format(player, "utilities.spawn")).build(),
                e -> { player.closeInventory(); plugin.getUtilityManager().teleportSpawn(player); });
        gui.setItem(29, new ItemBuilder(Material.COMPASS).name(lang, lang.format(player, "utilities.back")).build(),
                e -> { player.closeInventory(); plugin.getUtilityManager().teleportBack(player); });
        gui.setItem(31, new ItemBuilder(Material.NAME_TAG).name(lang, lang.format(player, "utilities.titles")).build(),
                e -> openTitles(player));
        gui.setItem(33, new ItemBuilder(Material.CLOCK).name(lang, lang.format(player, "utilities.checkin")).build(),
                e -> { plugin.getDailyCheckinManager().checkin(player); openUtilities(player); });

        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, () -> openHub(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 20. TITLES
    public void openTitles(Player player) {
        GuiHolder gui = new GuiHolder(GuiType.TITLES, lang.component(player, "utilities.titles-gui-title"), 0, null);
        gui.fillBorder(lang, player);
        String l = lang.resolveLanguage(player);
        String equippedId = plugin.getUtilityManager().getEquippedTitleId(player.getUniqueId());
        for (int i = 0; i < UtilityManager.TITLES.size() && i < GuiHolder.CONTENT_SLOTS.length; i++) {
            UtilityManager.TitleDef def = UtilityManager.TITLES.get(i);
            boolean unlocked = plugin.getUtilityManager().hasUnlockedTitle(player, def);
            boolean equipped = def.id().equalsIgnoreCase(equippedId);
            String statusLine;
            if (equipped) statusLine = lang.format(player, "extra.title-equipped");
            else if (unlocked) statusLine = lang.format(player, "extra.title-unlocked");
            else if (def.requiredIslandLevel() > 0) statusLine = lang.format(player, "extra.title-locked-level", def.requiredIslandLevel());
            else if (def.crystalCost() > 0) statusLine = lang.format(player, "extra.title-locked-crystals", def.crystalCost());
            else statusLine = lang.format(player, "extra.title-locked-coins", def.coinCost());

            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(equipped ? Material.ENCHANTED_BOOK : Material.NAME_TAG)
                    .name(lang, def.getDisplay(l))
                    .lore(lang, List.of(statusLine))
                    .glow(equipped || unlocked)
                    .build(), e -> {
                plugin.getUtilityManager().unlockOrEquipTitle(player, def);
                openTitles(player);
            });
        }
        gui.setItem(40, new ItemBuilder(Material.BARRIER)
                .name(lang, lang.format(player, "utilities.title-clear")).build(), e -> {
            plugin.getUtilityManager().equipTitle(player, null);
            openTitles(player);
        });
        addBottomNav(gui, player, () -> openUtilities(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 21. MY ISLANDS (Up to 2)
    public void openMyIslands(Player player) {
        GuiHolder gui = new GuiHolder(GuiType.MY_ISLANDS, lang.component(player, "extra.my-islands-title"), 0, null);
        gui.fillBorder(lang, player);
        List<Island> mine = plugin.getIslandManager().getPlayerIslands(player.getUniqueId());
        Island active = plugin.getIslandManager().getIsland(player);
        for (int i = 0; i < mine.size() && i < GuiHolder.CONTENT_SLOTS.length; i++) {
            Island isl = mine.get(i);
            boolean isActive = active != null && active.getId() == isl.getId();
            String roleStr = lang.format(player, "roles." + isl.getRole(player.getUniqueId()).name());
            String statusStr = lang.format(player, isActive ? "extra.active-tag" : "extra.inactive-tag");
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(isActive ? Material.GRASS_BLOCK : Material.DIRT)
                    .name(lang, "&a" + isl.getName())
                    .lore(lang, lang.formatList(player, "extra.my-island-lore", isl.getLevel(), roleStr, statusStr))
                    .glow(isActive).build(), e -> {
                plugin.getIslandManager().switchActiveIsland(player, isl.getId());
                if (e.isRightClick()) openIslandPanel(player);
                else {
                    player.closeInventory();
                    plugin.getIslandManager().teleportHome(player, isl);
                }
            });
        }
        if (plugin.getIslandManager().canJoinAnotherIsland(player.getUniqueId())) {
            gui.setItem(30, new ItemBuilder(Material.OAK_SAPLING)
                    .name(lang, lang.format(player, "hub.island-card-create-title"))
                    .build(), e -> openTemplates(player, false));
            gui.setItem(32, new ItemBuilder(Material.OAK_SIGN)
                    .name(lang, lang.format(player, "hub.join-island-title"))
                    .build(), e -> openJoinIslands(player, 0));
        }
        addBottomNav(gui, player, () -> openHub(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 22. APPLY TO JOIN OTHER ISLANDS
    public void openJoinIslands(Player player, int page) {
        GuiHolder gui = new GuiHolder(GuiType.JOIN_ISLANDS, lang.component(player, "extra.join-islands-title"), page, null);
        gui.fillBorder(lang, player);
        List<Island> candidates = plugin.getIslandManager().getAllIslands().stream()
                .filter(i -> !i.isMember(player.getUniqueId()))
                .sorted(Comparator.comparingInt(Island::getLevel).reversed())
                .toList();
        int perPage = GuiHolder.CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(candidates.size() / (double) perPage));
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < candidates.size(); i++) {
            Island isl = candidates.get(start + i);
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(Material.OAK_DOOR)
                    .name(lang, "&a" + isl.getName())
                    .lore(lang, lang.formatList(player, "extra.join-island-entry-lore", isl.getLevel(), isl.getMembers().size()))
                    .build(), e -> {
                plugin.getIslandManager().sendJoinRequest(player, isl);
                player.closeInventory();
            });
        }
        addBottomNav(gui, player, () -> openHub(player),
                page > 0 ? () -> openJoinIslands(player, page - 1) : null,
                page + 1 < totalPages ? () -> openJoinIslands(player, page + 1) : null,
                lang.format(player, "gui.page-info", page + 1, totalPages));
        player.openInventory(gui.getInventory());
    }

    // 23. PENDING JOIN REQUESTS (ADMIN APPROVAL)
    public void openJoinRequests(Player player, int page) {
        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) return;
        GuiHolder gui = new GuiHolder(GuiType.JOIN_REQUESTS, lang.component(player, "extra.join-requests-title"), page, island);
        gui.fillBorder(lang, player);
        List<IslandManager.JoinRequest> list = new ArrayList<>(plugin.getIslandManager().getJoinRequests(island.getId()));
        for (int i = 0; i < list.size() && i < GuiHolder.CONTENT_SLOTS.length; i++) {
            IslandManager.JoinRequest req = list.get(i);
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(Material.PLAYER_HEAD)
                    .name(lang, "&f" + req.playerName())
                    .lore(lang, lang.formatList(player, "extra.join-request-entry-lore", req.playerName()))
                    .build(), e -> {
                if (e.isRightClick()) {
                    plugin.getIslandManager().denyJoinRequest(player, island, req.playerUuid());
                } else {
                    plugin.getIslandManager().approveJoinRequest(player, island, req.playerUuid());
                }
                openJoinRequests(player, page);
            });
        }
        addBottomNav(gui, player, () -> openIslandPanel(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 24. VISIT OPEN ISLANDS (/visit)
    public void openVisitIslands(Player player, int page) {
        GuiHolder gui = new GuiHolder(GuiType.VISIT_ISLANDS, lang.component(player, "extra.visit-title"), page, null);
        gui.fillBorder(lang, player);
        List<Island> open = plugin.getIslandManager().getOpenIslands();
        int perPage = GuiHolder.CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(open.size() / (double) perPage));
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < open.size(); i++) {
            Island isl = open.get(start + i);
            double rating = plugin.getWarpManager().getAverageRating(isl.getId());
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(Material.ENDER_PEARL)
                    .name(lang, "&e" + isl.getName())
                    .lore(lang, lang.formatList(player, "extra.visit-entry-lore", isl.getLevel(), rating))
                    .build(), e -> {
                player.closeInventory();
                plugin.getIslandManager().visitIsland(player, isl);
            });
        }
        addBottomNav(gui, player, () -> openHub(player),
                page > 0 ? () -> openVisitIslands(player, page - 1) : null,
                page + 1 < totalPages ? () -> openVisitIslands(player, page + 1) : null,
                lang.format(player, "gui.page-info", page + 1, totalPages));
        player.openInventory(gui.getInventory());
    }

    // 25. LOBBY MYSTERY CRATES
    public void openCrates(Player player) {
        GuiHolder gui = new GuiHolder(GuiType.CRATES, lang.component(player, "extra.crates-title"), 0, null);
        gui.fillBorder(lang, player);
        int[] slots = {20, 22, 24};
        CrateType[] types = CrateType.values();
        for (int i = 0; i < types.length; i++) {
            CrateType t = types[i];
            double coinCost = plugin.getCrateManager().getCoinCost(t);
            int crystalCost = plugin.getCrateManager().getCrystalCost(t);
            gui.setItem(slots[i], new ItemBuilder(t.getIcon())
                    .name(lang, lang.format(player, "extra.crate-" + t.name()))
                    .lore(lang, lang.formatList(player, "extra.crate-lore", coinCost, crystalCost))
                    .addLore(lang, LangManager.ZH_CN.equals(lang.resolveLanguage(player))
                            ? "&eShift+左键 查看奖池与概率" : "&eShift+Left-Click: Preview odds")
                    .glow(t == CrateType.EPIC)
                    .build(), e -> {
                if (e.isShiftClick() && e.isLeftClick()) {
                    openCratePreview(player, t, 0);
                } else if (!e.isShiftClick() && e.isLeftClick()) {
                    plugin.getCrateManager().openCrateRoll(player, t, false);
                } else if (!e.isShiftClick() && e.isRightClick()) {
                    plugin.getCrateManager().openCrateRoll(player, t, true);
                }
            });
        }
        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, () -> openHub(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    public void openCratePreview(Player player, CrateType type, int page) {
        String l = lang.resolveLanguage(player);
        GuiHolder gui = new GuiHolder(GuiType.CRATE_PREVIEW,
                lang.component("&8" + lang.format(player, "extra.crate-" + type.name()) + " Odds"), page, type);
        gui.fillBorder(lang, player);
        List<com.skyblockplus.lobby.CrateManager.CrateReward> pool = plugin.getCrateManager().getRewards(type);
        int totalWeight = Math.max(1, pool.stream().mapToInt(com.skyblockplus.lobby.CrateManager.CrateReward::weight).sum());
        int perPage = GuiHolder.CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(pool.size() / (double) perPage));
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < pool.size(); i++) {
            var r = pool.get(start + i);
            double pct = r.weight() * 100.0 / totalWeight;
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(r.icon())
                    .name(lang, r.getName(l))
                    .lore(lang, List.of(String.format("&eChance: &f%.2f%%", pct)))
                    .build());
        }
        addBottomNav(gui, player, () -> openCrates(player),
                page > 0 ? () -> openCratePreview(player, type, page - 1) : null,
                page + 1 < totalPages ? () -> openCratePreview(player, type, page + 1) : null,
                lang.format(player, "gui.page-info", page + 1, totalPages));
        player.openInventory(gui.getInventory());
    }

    public void openPlayerPrefs(Player player) {
        boolean zh = LangManager.ZH_CN.equals(lang.resolveLanguage(player));
        GuiHolder gui = new GuiHolder(GuiType.PLAYER_PREFS,
                lang.component(zh ? "&8个人偏好设置" : "&8Personal Preferences"), 0, null);
        gui.fillBorder(lang, player);
        var prefs = plugin.getPlayerPrefsManager().get(player.getUniqueId());

        gui.setItem(20, new ItemBuilder(prefs.showScoreboard ? Material.LIME_DYE : Material.GRAY_DYE)
                .name(lang, zh ? "&f计分板显示: " + (prefs.showScoreboard ? "&a开" : "&c关") : "&fScoreboard: " + (prefs.showScoreboard ? "&aON" : "&cOFF"))
                .build(), e -> {
            prefs.showScoreboard = !prefs.showScoreboard;
            plugin.getPlayerPrefsManager().save(player.getUniqueId(), prefs);
            plugin.getScoreboardManager().updatePlayer(player);
            openPlayerPrefs(player);
        });
        gui.setItem(21, new ItemBuilder(prefs.playSounds ? Material.LIME_DYE : Material.GRAY_DYE)
                .name(lang, zh ? "&fGUI 音效: " + (prefs.playSounds ? "&a开" : "&c关") : "&fGUI Sounds: " + (prefs.playSounds ? "&aON" : "&cOFF"))
                .build(), e -> {
            prefs.playSounds = !prefs.playSounds;
            plugin.getPlayerPrefsManager().save(player.getUniqueId(), prefs);
            openPlayerPrefs(player);
        });
        gui.setItem(23, new ItemBuilder(prefs.showBroadcasts ? Material.LIME_DYE : Material.GRAY_DYE)
                .name(lang, zh ? "&f全服广播/红包: " + (prefs.showBroadcasts ? "&a开" : "&c关") : "&fBroadcasts/Packets: " + (prefs.showBroadcasts ? "&aON" : "&cOFF"))
                .build(), e -> {
            prefs.showBroadcasts = !prefs.showBroadcasts;
            plugin.getPlayerPrefsManager().save(player.getUniqueId(), prefs);
            openPlayerPrefs(player);
        });
        gui.setItem(24, new ItemBuilder(prefs.autoPickup ? Material.LIME_DYE : Material.GRAY_DYE)
                .name(lang, zh ? "&f挖矿自动拾取: " + (prefs.autoPickup ? "&a开" : "&c关") : "&fAuto-Pickup: " + (prefs.autoPickup ? "&aON" : "&cOFF"))
                .build(), e -> {
            prefs.autoPickup = !prefs.autoPickup;
            plugin.getPlayerPrefsManager().save(player.getUniqueId(), prefs);
            openPlayerPrefs(player);
        });

        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, () -> openHub(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 26. AUCTION PENDING CLAIMS
    public void openAuctionClaims(Player player, int page) {
        GuiHolder gui = new GuiHolder(GuiType.AUCTION_CLAIMS, lang.component(player, "extra.auction-claims-title"), page, null);
        gui.fillBorder(lang, player);
        List<AuctionManager.PendingClaim> claims = plugin.getAuctionManager().getPendingClaims(player.getUniqueId());
        int perPage = GuiHolder.CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(claims.size() / (double) perPage));
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < claims.size(); i++) {
            AuctionManager.PendingClaim claim = claims.get(start + i);
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(claim.item())
                    .addLore(lang, lang.formatList(player, "extra.auction-claim-lore", claim.reason()).toArray(String[]::new))
                    .build(), e -> {
                plugin.getAuctionManager().claimItem(player, claim);
                openAuctionClaims(player, page);
            });
        }
        addBottomNav(gui, player, () -> openAuction(player, 0),
                page > 0 ? () -> openAuctionClaims(player, page - 1) : null,
                page + 1 < totalPages ? () -> openAuctionClaims(player, page + 1) : null,
                lang.format(player, "gui.page-info", page + 1, totalPages));
        player.openInventory(gui.getInventory());
    }

    // 27. SKYTECH MACHINE STATUS GUI
    public void openTechMachineStatus(Player player, TechMachineManager.PlacedMachine pm) {
        TechItem def = TechRegistry.get(pm.getTechId());
        if (def == null) return;
        String l = lang.resolveLanguage(player);
        GuiHolder gui = new GuiHolder(GuiType.TECH_MACHINE, lang.component(player, "extra.machine-status-title"), 0, pm);
        gui.fillBorder(lang, player);

        gui.setItem(13, new ItemBuilder(def.material())
                .name(lang, def.getName(l))
                .lore(lang, def.getLore(l))
                .glow(!pm.isPaused())
                .build());

        gui.setItem(20, new ItemBuilder(Material.REDSTONE_BLOCK)
                .name(lang, lang.format(player, "extra.machine-energy", pm.getEnergy(), def.energyCapacity()))
                .build());

        gui.setItem(22, new ItemBuilder(Material.LIGHTNING_ROD)
                .name(lang, lang.format(player, "extra.machine-rate", def.energyRate()))
                .build());

        String stateStr = lang.format(player, pm.isPaused() ? "gui.status-off" : "gui.status-on");
        gui.setItem(24, new ItemBuilder(pm.isPaused() ? Material.RED_WOOL : Material.LIME_WOOL)
                .name(lang, lang.format(player, "extra.machine-state", stateStr))
                .lore(lang, List.of(lang.format(player, "extra.machine-toggle")))
                .build(), e -> {
            pm.togglePaused();
            openTechMachineStatus(player, pm);
        });

        // Live diagnostics row
        boolean zh = LangManager.ZH_CN.equals(l);
        org.bukkit.Location loc = pm.getPos().toLocation();
        boolean hasChest = loc != null && plugin.getTechMachineManager().hasAdjacentContainer(loc.getBlock());
        int nearbyGens = plugin.getTechMachineManager().countNearbyGenerators(pm.getPos());
        gui.setItem(30, new ItemBuilder(hasChest ? Material.CHEST : Material.BARRIER)
                .name(lang, hasChest
                        ? (zh ? "&a容器连接正常" : "&aContainer Connected")
                        : (zh ? "&c未检测到相邻箱子" : "&cNo Adjacent Container"))
                .lore(lang, List.of(zh
                        ? "&7在机器上下左右任意一格放箱子/漏斗即可"
                        : "&7Place a Chest/Hopper adjacent (incl. below/above)"))
                .build());
        gui.setItem(32, new ItemBuilder(nearbyGens > 0 ? Material.DAYLIGHT_DETECTOR : Material.GRAY_DYE)
                .name(lang, zh ? ("&b周边电源设备: &f" + nearbyGens) : ("&bNearby Power Nodes: &f" + nearbyGens))
                .lore(lang, List.of(zh
                        ? "&78格内放置太阳能/燃煤发电机即可直连供电"
                        : "&7Place Solar/Coal Generator within 8 blocks"))
                .build());
        if ("COAL_GENERATOR".equals(def.id())) {
            int fuel = plugin.getTechMachineManager().getFuelTicks(pm.getPos());
            gui.setItem(31, new ItemBuilder(Material.COAL)
                    .name(lang, zh ? ("&6剩余燃料周期: &f" + fuel) : ("&6Fuel Ticks Left: &f" + fuel))
                    .lore(lang, List.of(zh ? "&7手持煤炭右键此发电机可直接加煤" : "&7Right-click with Coal to refuel"))
                    .build());
        }

        gui.setItem(47, new ItemBuilder(Material.REPEATER)
                .name(lang, LangManager.ZH_CN.equals(l) ? "&b个人偏好设置" : "&bPersonal Preferences")
                .lore(lang, List.of(LangManager.ZH_CN.equals(l)
                        ? "&7开关计分板、音效、广播与自动拾取" : "&7Toggle scoreboard, sounds, broadcasts & auto-pickup"))
                .build(), e -> openPlayerPrefs(player));

        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, null, null, null, null);
        player.openInventory(gui.getInventory());
    }

    private record ConfigOption(String path, Material icon, String labelZh, String labelEn,
                                boolean toggle, double step, double min, double max, boolean decimal) {
        String label(String lang) {
            return LangManager.ZH_CN.equals(lang) ? labelZh : labelEn;
        }
    }

    private static final List<ConfigOption> ADMIN_CONFIG_OPTIONS = List.of(
            new ConfigOption("auth.enabled", Material.IRON_DOOR, "启用登录注册", "Auth Enabled", true, 0, 0, 1, false),
            new ConfigOption("gui.give-menu-item", Material.COMPASS, "进服赠送菜单指南针", "Give Menu Compass", true, 0, 0, 1, false),
            new ConfigOption("auth.teleport-only-first-join", Material.CLOCK, "仅首次进服传回主城", "Lobby Teleport First Join Only", true, 0, 0, 1, false),
            new ConfigOption("auth.session-resume-seconds", Material.CLOCK, "同IP免密恢复(秒)", "Session Resume (s)", false, 60, 0, 86400, false),
            new ConfigOption("island.base-radius", Material.GRASS_BLOCK, "空岛初始半径", "Island Base Radius", false, 5, 16, 250, false),
            new ConfigOption("island.max-islands-per-player", Material.OAK_SAPLING, "单玩家最多拥有岛屿数", "Max Islands Per Player", false, 1, 1, 5, false),
            new ConfigOption("island.crystal-level-base-cost", Material.AMETHYST_SHARD, "水晶升级基础消耗", "Crystal Level Base Cost", false, 1, 1, 50, false),
            new ConfigOption("island.nether-unlock-level", Material.OBSIDIAN, "下界解锁等级门槛", "Nether Unlock Level", false, 10, 0, 500, false),
            new ConfigOption("island.end-portal-unlock-level", Material.END_PORTAL_FRAME, "末地门框架领取等级", "End Portal Unlock Level", false, 10, 0, 1000, false),
            new ConfigOption("resource-world.enabled", Material.DIAMOND_PICKAXE, "启用资源世界", "Resource World Enabled", true, 0, 0, 1, false),
            new ConfigOption("resource-world.required-island-level", Material.EXPERIENCE_BOTTLE, "资源世界等级门槛", "Resource World Min Level", false, 5, 0, 500, false),
            new ConfigOption("resource-world.border-size", Material.BARRIER, "资源世界边界直径", "Resource World Border", false, 500, 500, 50000, false),
            new ConfigOption("resource-world.reset-interval-days", Material.TNT, "资源世界重置周期(天)", "Resource Reset Days", false, 1, 1, 90, false),
            new ConfigOption("utilities.fly-in-resource-world", Material.FEATHER, "资源世界允许飞行", "Fly In Resource World", true, 0, 0, 1, false),
            new ConfigOption("utilities.heal-cooldown-seconds", Material.GOLDEN_APPLE, "/heal 冷却(秒)", "Heal Cooldown (s)", false, 10, 0, 3600, false),
            new ConfigOption("utilities.feed-cooldown-seconds", Material.COOKED_BEEF, "/feed 冷却(秒)", "Feed Cooldown (s)", false, 10, 0, 3600, false),
            new ConfigOption("economy.pay-tax-rate", Material.GOLD_INGOT, "玩家转账税率", "Pay Tax Rate", false, 0.01, 0, 0.5, true),
            new ConfigOption("daily-checkin.reward-coins", Material.GOLD_NUGGET, "每日签到基础金币", "Checkin Base Coins", false, 20, 0, 10000, true),
            new ConfigOption("daily-checkin.reward-crystals", Material.AMETHYST_CLUSTER, "每日签到水晶奖励", "Checkin Crystals", false, 1, 0, 100, false),
            new ConfigOption("crates.enabled", Material.CHEST, "启用主城抽奖箱", "Crates Enabled", true, 0, 0, 1, false),
            new ConfigOption("skytech.require-research", Material.ENCHANTED_BOOK, "SkyTech 需经验解锁", "SkyTech Require Research", true, 0, 0, 1, false),
            new ConfigOption("skytech.coal-generator-consumes-fuel", Material.COAL, "燃煤发电机消耗煤炭", "Coal Gen Consumes Fuel", true, 0, 0, 1, false),
            new ConfigOption("pvp-arena.enabled", Material.DIAMOND_SWORD, "启用 PVP 竞技场", "PvP Arena Enabled", true, 0, 0, 1, false),
            new ConfigOption("pvp-arena.keep-inventory", Material.TOTEM_OF_UNDYING, "PVP 竞技场死亡不掉落", "PvP Keep Inventory", true, 0, 0, 1, false),
            new ConfigOption("pvp-arena.fair-kit-enabled", Material.IRON_CHESTPLATE, "PVP 竞技场公平统一装备", "PvP Fair Kit", true, 0, 0, 1, false),
            new ConfigOption("pvp-arena.radius", Material.IRON_BARS, "PVP 竞技场保护半径", "PvP Arena Radius", false, 5, 5, 200, false),
            new ConfigOption("pvp-arena.kill-reward-coins", Material.GOLD_INGOT, "PVP 击杀金币奖励", "PvP Kill Reward Coins", false, 10, 0, 10000, true),
            new ConfigOption("performance.clear-drops-enabled", Material.HOPPER, "自动定时清理地面掉落物", "Auto Clear Drops", true, 0, 0, 1, false),
            new ConfigOption("afk.enabled", Material.CLOCK, "启用挂机踢出防护", "AFK Kick Protection", true, 0, 0, 1, false),
            new ConfigOption("afk.timeout-minutes", Material.RED_BED, "挂机超时时间(分钟)", "AFK Timeout (min)", false, 5, 1, 240, false)
    );

    // 28. ADMIN LIVE CONFIG GUI
    public void openAdminConfig(Player player, int page) {
        if (!player.hasPermission("skyblockplus.admin")) {
            lang.sendMessage(player, "messages.no-permission");
            return;
        }
        GuiHolder gui = new GuiHolder(GuiType.ADMIN_CONFIG, lang.component(player, "extra.admin-config-title"), page, null);
        gui.fillBorder(lang, player);

        gui.setItem(2, new ItemBuilder(Material.QUARTZ_BLOCK)
                .name(lang, lang.format(player, "extra.admin-build-lobby-btn"))
                .build(), e -> openConfirm(player, () -> {
            player.closeInventory();
            org.bukkit.Location spawn = com.skyblockplus.lobby.PresetMapBuilder.buildLobby(player.getLocation());
            player.teleport(spawn);
            plugin.getLobbyManager().setLobby(player);
            lang.sendMessage(player, "messages.lobby-built");
        }, () -> openAdminConfig(player, page)));
        gui.setItem(3, new ItemBuilder(Material.EMERALD)
                .name(lang, lang.format(player, "extra.admin-reload-btn"))
                .build(), e -> {
            plugin.reloadPlugin();
            lang.sendMessage(player, "messages.reload-done");
            openAdminConfig(player, page);
        });
        gui.setItem(5, new ItemBuilder(Material.TNT)
                .name(lang, lang.format(player, "extra.admin-reset-resource-btn"))
                .build(), e -> openConfirm(player, () -> {
            player.closeInventory();
            plugin.getResourceWorldManager().resetResourceWorld(player);
        }, () -> openAdminConfig(player, page)));
        gui.setItem(6, new ItemBuilder(Material.CRIMSON_HYPHAE)
                .name(lang, lang.format(player, "extra.admin-build-pvp-btn"))
                .build(), e -> openConfirm(player, () -> {
            player.closeInventory();
            org.bukkit.Location spawn = com.skyblockplus.lobby.PresetMapBuilder.buildPvpArena(player.getLocation());
            player.teleport(spawn);
            plugin.getPvpArenaManager().setArenaSpawn(player);
            lang.sendMessage(player, "messages.pvp-built");
        }, () -> openAdminConfig(player, page)));

        String l = lang.resolveLanguage(player);
        int perPage = GuiHolder.CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(ADMIN_CONFIG_OPTIONS.size() / (double) perPage));
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < ADMIN_CONFIG_OPTIONS.size(); i++) {
            ConfigOption opt = ADMIN_CONFIG_OPTIONS.get(start + i);
            if (opt.toggle()) {
                boolean val = config.getEffectiveBoolean(opt.path(), false);
                String statusStr = lang.format(player, val ? "gui.status-on" : "gui.status-off");
                gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(opt.icon())
                        .name(lang, "&e" + opt.label(l))
                        .lore(lang, lang.formatList(player, "extra.admin-toggle-lore", opt.path(), statusStr))
                        .glow(val)
                        .build(), e -> {
                    boolean next = !config.getEffectiveBoolean(opt.path(), false);
                    config.setAndSave(opt.path(), next);
                    plugin.getDatabaseManager().logAdminAudit(player.getName(), "CONFIG", opt.path(), String.valueOf(next));
                    lang.sendMessage(player, "messages.config-updated", opt.path(), next);
                    openAdminConfig(player, page);
                });
            } else {
                double current = config.getEffectiveDouble(opt.path(), opt.min());
                String valStr = opt.decimal() ? String.format("%.2f", current) : String.valueOf((long) Math.round(current));
                String stepStr = opt.decimal() ? String.format("%.2f", opt.step()) : String.valueOf((long) opt.step());
                String bigStepStr = opt.decimal() ? String.format("%.2f", opt.step() * 10) : String.valueOf((long) (opt.step() * 10));
                gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(opt.icon())
                        .name(lang, "&b" + opt.label(l))
                        .lore(lang, lang.formatList(player, "extra.admin-number-lore", opt.path(), valStr, stepStr, bigStepStr))
                        .build(), e -> {
                    double liveCur = config.getEffectiveDouble(opt.path(), opt.min());
                    double delta = opt.step() * (e.isShiftClick() ? 10 : 1) * (e.isRightClick() ? -1 : 1);
                    double next = Math.max(opt.min(), Math.min(opt.max(), liveCur + delta));
                    if (opt.decimal()) {
                        next = Math.round(next * 100.0) / 100.0;
                        config.setAndSave(opt.path(), next);
                        plugin.getDatabaseManager().logAdminAudit(player.getName(), "CONFIG", opt.path(), String.valueOf(next));
                        lang.sendMessage(player, "messages.config-updated", opt.path(), next);
                    } else {
                        long intVal = Math.round(next);
                        config.setAndSave(opt.path(), intVal);
                        plugin.getDatabaseManager().logAdminAudit(player.getName(), "CONFIG", opt.path(), String.valueOf(intVal));
                        lang.sendMessage(player, "messages.config-updated", opt.path(), intVal);
                    }
                    openAdminConfig(player, page);
                });
            }
        }
        addBottomNav(gui, player, () -> openHub(player),
                page > 0 ? () -> openAdminConfig(player, page - 1) : null,
                page + 1 < totalPages ? () -> openAdminConfig(player, page + 1) : null,
                lang.format(player, "gui.page-info", page + 1, totalPages));
        player.openInventory(gui.getInventory());
    }

    // 29. RPG SKILLS GUI
    public void openSkills(Player player) {
        GuiHolder gui = new GuiHolder(GuiType.SKILLS, lang.component(player, "extra.skills-gui-title"), 0, null);
        gui.fillBorder(lang, player);
        int[] slots = {20, 21, 22, 23, 24};
        String l = lang.resolveLanguage(player);
        SkillType[] types = SkillType.values();
        for (int i = 0; i < types.length; i++) {
            SkillType st = types[i];
            SkillManager.SkillProgress prog = plugin.getSkillManager().getProgress(player.getUniqueId(), st);
            double req = SkillType.xpForNextLevel(prog.getLevel());
            gui.setItem(slots[i], new ItemBuilder(st.getIcon())
                    .name(lang, lang.format(player, "extra.skill-" + st.name()))
                    .lore(lang, lang.formatList(player, "extra.skill-lore",
                            prog.getLevel(),
                            String.format("%.1f", prog.getXp()),
                            String.format("%.0f", req),
                            st.describePerk(prog.getLevel(), l)))
                    .glow(prog.getLevel() >= 5)
                    .build());
        }
        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, () -> openHub(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 30. CUSTOM ENCHANTS GUI
    public void openEnchants(Player player) {
        GuiHolder gui = new GuiHolder(GuiType.ENCHANTS, lang.component(player, "extra.enchants-gui-title"), 0, null);
        gui.fillBorder(lang, player);

        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            gui.setItem(4, new ItemBuilder(Material.BARRIER).name(lang, lang.format(player, "extra.enchant-hold-hint")).build());
        } else {
            gui.setItem(4, hand.clone());
        }

        String l = lang.resolveLanguage(player);
        CustomEnchant[] all = CustomEnchant.values();
        for (int i = 0; i < all.length && i < GuiHolder.CONTENT_SLOTS.length; i++) {
            CustomEnchant ce = all[i];
            int lvl = plugin.getCustomEnchantManager().getLevel(hand, ce);
            List<String> lore = lvl >= ce.getMaxLevel()
                    ? List.of(lang.format(player, "extra.enchant-maxed"), "&7" + ce.describeEffect(l))
                    : lang.formatList(player, "extra.enchant-lore",
                            lvl, ce.getMaxLevel(), ce.describeEffect(l),
                            ce.getCoinCost(lvl), ce.getCrystalCost(lvl));
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(ce.getIcon())
                    .name(lang, "&d" + lang.format(player, "extra.enchant-" + ce.name()))
                    .lore(lang, lore)
                    .glow(lvl > 0)
                    .build(), e -> {
                plugin.getCustomEnchantManager().applyEnchant(player, ce);
                openEnchants(player);
            });
        }
        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, () -> openHub(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 32. INVITE ONLINE PLAYERS GUI
    public void openInvitePlayers(Player player, int page) {
        Island island = plugin.getIslandManager().getIsland(player);
        if (island == null) return;
        GuiHolder gui = new GuiHolder(GuiType.INVITE_PLAYERS, lang.component(player, "members.invite-gui-title"), page, island);
        gui.fillBorder(lang, player);

        List<Player> candidates = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.getUniqueId().equals(player.getUniqueId())
                    && !island.getMembers().containsKey(online.getUniqueId())) {
                candidates.add(online);
            }
        }
        int perPage = GuiHolder.CONTENT_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(candidates.size() / (double) perPage));
        int start = page * perPage;
        for (int i = 0; i < perPage && start + i < candidates.size(); i++) {
            Player target = candidates.get(start + i);
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(Material.PLAYER_HEAD)
                    .skullOwner(target)
                    .name(lang, "&a" + target.getName())
                    .lore(lang, lang.formatList(player, "members.invite-entry-lore"))
                    .build(), e -> {
                plugin.getIslandManager().invitePlayer(player, target);
                player.closeInventory();
            });
        }
        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, () -> openMembers(player, 0),
                page > 0 ? () -> openInvitePlayers(player, page - 1) : null,
                page + 1 < totalPages ? () -> openInvitePlayers(player, page + 1) : null,
                lang.format(player, "gui.page-info", page + 1, totalPages));
        player.openInventory(gui.getInventory());
    }

    // 33. PVP ARENA KILL LEADERBOARD
    public void openPvpLeaderboard(Player player) {
        GuiHolder gui = new GuiHolder(GuiType.PVP_LEADERBOARD, lang.component(player, "extra.pvp-top-title"), 0, null);
        gui.fillBorder(lang, player);
        List<PvpArenaManager.PvpStatRecord> top = plugin.getPvpArenaManager().getTopKillers(GuiHolder.CONTENT_SLOTS.length);
        for (int i = 0; i < top.size() && i < GuiHolder.CONTENT_SLOTS.length; i++) {
            PvpArenaManager.PvpStatRecord r = top.get(i);
            gui.setItem(GuiHolder.CONTENT_SLOTS[i], new ItemBuilder(Material.PLAYER_HEAD)
                    .name(lang, "&6#" + (i + 1) + " &f" + r.playerName())
                    .lore(lang, lang.formatList(player, "extra.pvp-top-lore", r.kills(), r.bestStreak()))
                    .glow(i < 3)
                    .build());
        }
        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, () -> openHub(player), null, null, null);
        player.openInventory(gui.getInventory());
    }

    // 34. CONFIRMATION DIALOG
    public void openConfirm(Player player, Runnable onYes, Runnable onNo) {
        GuiHolder gui = new GuiHolder(GuiType.CONFIRM, lang.component(player, "gui.confirm-title"), 0, null);
        gui.fillBorder(lang, player);
        gui.setItem(20, new ItemBuilder(Material.LIME_WOOL).name(lang, lang.format(player, "gui.confirm-yes")).build(),
                e -> onYes.run());
        gui.setItem(24, new ItemBuilder(Material.RED_WOOL).name(lang, lang.format(player, "gui.confirm-no")).build(),
                e -> onNo.run());
        gui.fillSubtleBackground(lang, player);
        addBottomNav(gui, player, onNo, null, null, null);
        player.openInventory(gui.getInventory());
    }
}
