package com.skyblockplus.tech;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import com.skyblockplus.island.Island;
import com.skyblockplus.lang.LangManager;
import com.skyblockplus.storage.DatabaseManager;
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class TechManager {
    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final LangManager lang;
    private final DatabaseManager db;
    private final NamespacedKey techKey;
    private final NamespacedKey backpackKey;
    private final NamespacedKey gpsKey;

    private final Map<UUID, Set<String>> unlockedTech = new ConcurrentHashMap<>();

    public TechManager(SkyBlockPlusPlugin plugin, ConfigManager config, LangManager lang, DatabaseManager db) {
        this.plugin = plugin;
        this.config = config;
        this.lang = lang;
        this.db = db;
        this.techKey = new NamespacedKey(plugin, "tech_id");
        this.backpackKey = new NamespacedKey(plugin, "backpack_data");
        this.gpsKey = new NamespacedKey(plugin, "gps_loc");
        loadUnlocks();
    }

    public NamespacedKey getTechKey() { return techKey; }
    public NamespacedKey getBackpackKey() { return backpackKey; }
    public NamespacedKey getGpsKey() { return gpsKey; }

    private void loadUnlocks() {
        unlockedTech.clear();
        try (Statement st = db.getConnection().createStatement();
             ResultSet rs = st.executeQuery("SELECT player_uuid, tech_id FROM player_tech")) {
            while (rs.next()) {
                UUID u = UUID.fromString(rs.getString("player_uuid"));
                unlockedTech.computeIfAbsent(u, k -> ConcurrentHashMap.newKeySet()).add(rs.getString("tech_id"));
            }
        } catch (SQLException ignored) {
        }
    }

    public boolean isUnlocked(Player player, TechItem item) {
        if (!config.isSkyTechRequireResearch() || item.researchXpLevels() <= 0 || player.hasPermission("skyblockplus.admin")) {
            return true;
        }
        Set<String> set = unlockedTech.get(player.getUniqueId());
        return set != null && set.contains(item.id());
    }

    public boolean unlock(Player player, TechItem item) {
        if (isUnlocked(player, item)) {
            lang.sendMessage(player, "messages.tech-already-unlocked");
            return false;
        }
        if (player.getLevel() < item.researchXpLevels()) {
            lang.sendMessage(player, "messages.not-enough-exp");
            return false;
        }
        player.setLevel(player.getLevel() - item.researchXpLevels());
        Set<String> set = unlockedTech.computeIfAbsent(player.getUniqueId(), k -> ConcurrentHashMap.newKeySet());
        set.add(item.id());
        try (PreparedStatement ps = db.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO player_tech (player_uuid, tech_id, unlocked_at) VALUES (?, ?, ?)")) {
            ps.setString(1, player.getUniqueId().toString());
            ps.setString(2, item.id());
            ps.setLong(3, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException ignored) {
        }
        if (plugin.getMissionManager() != null) {
            Island isl = plugin.getIslandManager().getIsland(player);
            if (isl != null) {
                plugin.getMissionManager().setProgress(isl, "TECH_UNLOCK_3", set.size());
            }
        }
        String l = lang.resolveLanguage(player);
        lang.sendMessage(player, "messages.tech-unlocked", item.getName(l));
        return true;
    }

    public ItemStack createTechItem(TechItem item, String language, int amount) {
        ItemStack stack = new ItemStack(item.material(), Math.max(1, amount));
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(lang.component(item.getName(language)));
            List<Component> lore = new ArrayList<>();
            for (String line : item.getLore(language)) {
                lore.add(lang.component(line));
            }
            String hintKey = resolveUsageHintKey(item);
            if (hintKey != null) {
                lore.add(lang.component(lang.getRaw(language, hintKey)));
            }
            lore.add(lang.component("&8[SkyTech: " + item.id() + "]"));
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            meta.getPersistentDataContainer().set(techKey, PersistentDataType.STRING, item.id());
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public ItemStack createGuideBook(Player player) {
        TechItem guide = TechRegistry.get("GUIDE_BOOK");
        return guide == null ? null : createTechItem(guide, lang.resolveLanguage(player), 1);
    }

    private String resolveUsageHintKey(TechItem item) {
        if (item.category() == TechCategory.ELECTRICITY && item.energyRate() > 0) return "tech.hint-generator";
        if (item.machine() && item.energyCapacity() > 0) return "tech.hint-electric-machine";
        if (item.machine()) return "tech.hint-multiblock";
        if (item.category() == TechCategory.TOOLS_MAGIC) return "tech.hint-tool";
        return null;
    }

    public String getTechId(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return null;
        return stack.getItemMeta().getPersistentDataContainer().get(techKey, PersistentDataType.STRING);
    }

    public boolean craftItem(Player player, TechItem item) {
        if (!isUnlocked(player, item)) {
            lang.sendMessage(player, "messages.tech-need-unlock", item.getName(lang.resolveLanguage(player)));
            return false;
        }
        Map<org.bukkit.Material, Integer> required = new HashMap<>();
        for (org.bukkit.Material m : item.recipe9()) {
            if (m != null) {
                required.merge(m, 1, Integer::sum);
            }
        }
        if (required.isEmpty()) return false;
        ItemStack[] storage = player.getInventory().getStorageContents();
        for (Map.Entry<org.bukkit.Material, Integer> entry : required.entrySet()) {
            int have = 0;
            for (ItemStack stack : storage) {
                if (stack != null && stack.getType() == entry.getKey() && !stack.hasItemMeta()) {
                    have += stack.getAmount();
                }
            }
            if (have < entry.getValue()) {
                lang.sendMessage(player, "messages.tech-missing-ingredients");
                return false;
            }
        }
        for (Map.Entry<org.bukkit.Material, Integer> entry : required.entrySet()) {
            int rem = entry.getValue();
            for (int i = 0; i < storage.length && rem > 0; i++) {
                ItemStack stack = storage[i];
                if (stack == null || stack.getType() != entry.getKey() || stack.hasItemMeta()) continue;
                int take = Math.min(stack.getAmount(), rem);
                if (take >= stack.getAmount()) {
                    storage[i] = null;
                } else {
                    stack.setAmount(stack.getAmount() - take);
                }
                rem -= take;
            }
        }
        player.getInventory().setStorageContents(storage);
        ItemStack result = createTechItem(item, lang.resolveLanguage(player), item.outputAmount());
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(result);
        for (ItemStack drop : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), drop);
        }
        lang.sendMessage(player, "messages.tech-crafted", item.getName(lang.resolveLanguage(player)));
        return true;
    }
}
