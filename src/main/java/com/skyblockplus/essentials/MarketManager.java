package com.skyblockplus.essentials;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.lang.LangManager;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.*;

public class MarketManager {
    public record MarketEntry(Material material, String nameZh, String nameEn, double buyPrice, double sellPrice) {
        public String getName(String lang) {
            return LangManager.ZH_CN.equals(lang) ? nameZh : nameEn;
        }
    }

    public record SellResult(int itemsSold, double totalEarned) {}

    private final SkyBlockPlusPlugin plugin;
    private final LangManager lang;
    private final EconomyManager economy;
    private final List<MarketEntry> items = new ArrayList<>();
    private final Map<Material, Double> sellPriceMap = new EnumMap<>(Material.class);

    public MarketManager(SkyBlockPlusPlugin plugin, LangManager lang, EconomyManager economy) {
        this.plugin = plugin;
        this.lang = lang;
        this.economy = economy;
        reload();
    }

    public void reload() {
        items.clear();
        sellPriceMap.clear();
        File file = new File(plugin.getDataFolder(), "shop.yml");
        if (!file.exists()) {
            plugin.saveResource("shop.yml", false);
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = cfg.getConfigurationSection("items");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection entry = sec.getConfigurationSection(key);
                if (entry == null) continue;
                Material mat = Material.matchMaterial(entry.getString("material", ""));
                if (mat == null) continue;
                double sell = entry.getDouble("sell", 2.0);
                items.add(new MarketEntry(
                        mat,
                        entry.getString("name_zh", mat.name()),
                        entry.getString("name_en", mat.name()),
                        entry.getDouble("buy", 10.0),
                        sell
                ));
                if (sell > 0) {
                    sellPriceMap.put(mat, sell);
                }
            }
        }
    }

    public double getSellPrice(Material mat) {
        return mat == null ? 0.0 : sellPriceMap.getOrDefault(mat, 0.0);
    }

    public int countSellable(Player player, Material mat) {
        if (mat == null) return 0;
        int total = 0;
        for (ItemStack s : player.getInventory().getStorageContents()) {
            if (s != null && s.getType() == mat && !s.hasItemMeta()) total += s.getAmount();
        }
        return total;
    }

    public MarketEntry getLiveEntry(Material mat) {
        if (mat == null) return null;
        for (MarketEntry e : items) {
            if (e.material() == mat) return e;
        }
        return null;
    }

    public SellResult sellInventoryContents(Inventory inv, double multiplier) {
        if (!plugin.getConfigManager().isMarketEnabled()) {
            return new SellResult(0, 0.0);
        }
        int soldCount = 0;
        double total = 0.0;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack == null || stack.getType().isAir() || stack.hasItemMeta()) continue;
            double unit = getSellPrice(stack.getType());
            if (unit <= 0) continue;
            int amt = stack.getAmount();
            soldCount += amt;
            total += unit * amt * multiplier;
            inv.setItem(i, null);
        }
        total = Math.round(total * 100.0) / 100.0;
        return new SellResult(soldCount, total);
    }

    public List<MarketEntry> getItems() {
        return Collections.unmodifiableList(items);
    }

    public boolean buy(Player player, MarketEntry entry, int amount) {
        if (!plugin.getConfigManager().isMarketEnabled()) {
            return false;
        }
        if (entry == null || amount <= 0 || amount > 64 || !Double.isFinite(entry.buyPrice()) || entry.buyPrice() <= 0) {
            lang.sendMessage(player, "messages.invalid-number");
            return false;
        }
        MarketEntry live = getLiveEntry(entry.material());
        if (live == null || Double.compare(live.buyPrice(), entry.buyPrice()) != 0) {
            if (plugin.getGuiManager() != null) {
                plugin.getGuiManager().openMarket(player, 0);
            }
            return false;
        }
        entry = live;
        double cost = Math.round(entry.buyPrice() * amount * 100.0) / 100.0;
        if (!Double.isFinite(cost) || cost <= 0) {
            lang.sendMessage(player, "messages.invalid-number");
            return false;
        }
        if (!economy.withdrawCoins(player, cost)) {
            lang.sendMessage(player, "messages.not-enough-coins", cost);
            return false;
        }
        Map<Integer, ItemStack> left = player.getInventory().addItem(new ItemStack(entry.material(), amount));
        for (ItemStack rem : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), rem);
        }
        lang.sendMessage(player, "messages.market-bought", entry.getName(lang.resolveLanguage(player)), amount, cost);
        return true;
    }

    public boolean sell(Player player, MarketEntry entry, boolean all) {
        if (!plugin.getConfigManager().isMarketEnabled()) {
            return false;
        }
        if (entry == null || !Double.isFinite(entry.sellPrice()) || entry.sellPrice() <= 0) {
            lang.sendMessage(player, "messages.market-no-items");
            return false;
        }
        MarketEntry live = getLiveEntry(entry.material());
        if (live == null || Double.compare(live.sellPrice(), entry.sellPrice()) != 0) {
            if (plugin.getGuiManager() != null) {
                plugin.getGuiManager().openMarket(player, 0);
            }
            return false;
        }
        entry = live;
        ItemStack[] storage = player.getInventory().getStorageContents();
        int available = 0;
        for (ItemStack stack : storage) {
            if (stack != null && stack.getType() == entry.material() && !stack.hasItemMeta()) {
                available += stack.getAmount();
            }
        }
        if (available <= 0) {
            lang.sendMessage(player, "messages.market-no-items");
            return false;
        }
        int remainingToRemove = all ? available : 1;
        int removed = 0;
        for (int i = 0; i < storage.length && remainingToRemove > 0; i++) {
            ItemStack stack = storage[i];
            if (stack == null || stack.getType() != entry.material() || stack.hasItemMeta()) continue;
            int take = Math.min(stack.getAmount(), remainingToRemove);
            if (take >= stack.getAmount()) {
                storage[i] = null;
            } else {
                stack.setAmount(stack.getAmount() - take);
            }
            removed += take;
            remainingToRemove -= take;
        }
        if (removed <= 0) {
            lang.sendMessage(player, "messages.market-no-items");
            return false;
        }
        player.getInventory().setStorageContents(storage);
        double earned = Math.round(entry.sellPrice() * removed * 100.0) / 100.0;
        if (earned > 0 && Double.isFinite(earned)) {
            economy.depositCoins(player, earned);
        }
        lang.sendMessage(player, "messages.market-sold", entry.getName(lang.resolveLanguage(player)), removed, earned);
        return true;
    }
}
