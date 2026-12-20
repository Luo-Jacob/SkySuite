package com.skyblockplus.lang;

import com.skyblockplus.config.ConfigManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class LangManager {
    public static final String ZH_CN = "zh_CN";
    public static final String EN = "en";

    private static final LegacyComponentSerializer AMPERSAND = LegacyComponentSerializer.legacyAmpersand();

    private final JavaPlugin plugin;
    private final ConfigManager config;
    private final Map<String, YamlConfiguration> bundles = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerLanguages = new ConcurrentHashMap<>();

    public LangManager(JavaPlugin plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
        reload();
    }

    public void evictPlayer(UUID uuid) {
        if (uuid != null) {
            playerLanguages.remove(uuid);
        }
    }

    public void reload() {
        bundles.clear();
        loadBundle(ZH_CN);
        loadBundle(EN);
    }

    private void loadBundle(String lang) {
        String resourcePath = "lang/" + lang + ".yml";
        File outFile = new File(plugin.getDataFolder(), resourcePath);
        if (!outFile.exists()) {
            plugin.saveResource(resourcePath, false);
        }
        YamlConfiguration disk = YamlConfiguration.loadConfiguration(outFile);
        try (InputStream in = plugin.getResource(resourcePath)) {
            if (in != null) {
                YamlConfiguration def = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
                disk.setDefaults(def);
                disk.options().copyDefaults(true);
            }
        } catch (Exception ignored) {
        }
        bundles.put(lang, disk);
    }

    public void setPlayerLanguage(UUID uuid, String lang) {
        if (lang == null || lang.isBlank() || lang.equalsIgnoreCase("auto")) {
            playerLanguages.remove(uuid);
        } else if (lang.equalsIgnoreCase("zh") || lang.equalsIgnoreCase("zh_cn")) {
            playerLanguages.put(uuid, ZH_CN);
        } else {
            playerLanguages.put(uuid, EN);
        }
    }

    public String getPlayerLanguageSetting(UUID uuid) {
        return playerLanguages.getOrDefault(uuid, "auto");
    }

    public String resolveLanguage(CommandSender sender) {
        if (sender instanceof Player player) {
            String override = playerLanguages.get(player.getUniqueId());
            if (override != null) {
                return override;
            }
            String def = config.getDefaultLanguage();
            if (ZH_CN.equalsIgnoreCase(def)) return ZH_CN;
            if (EN.equalsIgnoreCase(def)) return EN;
            Locale locale = player.locale();
            if (locale != null && locale.getLanguage().equalsIgnoreCase("zh")) {
                return ZH_CN;
            }
            return EN;
        }
        return ZH_CN.equalsIgnoreCase(config.getDefaultLanguage()) ? ZH_CN : EN;
    }

    public String togglePlayerLanguage(Player player) {
        String current = resolveLanguage(player);
        String next = ZH_CN.equals(current) ? EN : ZH_CN;
        playerLanguages.put(player.getUniqueId(), next);
        return next;
    }

    public String getRaw(String lang, String key) {
        YamlConfiguration cfg = bundles.getOrDefault(lang, bundles.get(EN));
        if (cfg == null) return key;
        String val = cfg.getString(key);
        if (val == null && !EN.equals(lang)) {
            YamlConfiguration fallback = bundles.get(EN);
            if (fallback != null) val = fallback.getString(key);
        }
        return val != null ? val : key;
    }

    public List<String> getRawList(String lang, String key) {
        YamlConfiguration cfg = bundles.getOrDefault(lang, bundles.get(EN));
        if (cfg == null) return List.of();
        List<String> list = cfg.getStringList(key);
        if (list.isEmpty() && !EN.equals(lang)) {
            YamlConfiguration fallback = bundles.get(EN);
            if (fallback != null) list = fallback.getStringList(key);
        }
        return list;
    }

    public String format(CommandSender sender, String key, Object... args) {
        return formatLang(resolveLanguage(sender), key, args);
    }

    public String formatLang(String lang, String key, Object... args) {
        String raw = getRaw(lang, key);
        if (args == null || args.length == 0) {
            return raw;
        }
        String result = raw;
        for (int i = 0; i < args.length; i++) {
            result = result.replace("{" + i + "}", String.valueOf(args[i]));
        }
        return result;
    }

    public List<String> formatList(CommandSender sender, String key, Object... args) {
        String lang = resolveLanguage(sender);
        List<String> rawList = getRawList(lang, key);
        List<String> out = new ArrayList<>(rawList.size());
        for (String line : rawList) {
            String formatted = line;
            if (args != null) {
                for (int i = 0; i < args.length; i++) {
                    formatted = formatted.replace("{" + i + "}", String.valueOf(args[i]));
                }
            }
            out.add(formatted);
        }
        return out;
    }

    public Component component(String legacyAmpersand) {
        return AMPERSAND.deserialize(legacyAmpersand == null ? "" : legacyAmpersand)
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public Component component(CommandSender sender, String key, Object... args) {
        return component(format(sender, key, args));
    }

    public void sendMessage(CommandSender sender, String key, Object... args) {
        String lang = resolveLanguage(sender);
        String prefix = getRaw(lang, "prefix");
        String body = formatLang(lang, key, args);
        sender.sendMessage(AMPERSAND.deserialize(prefix + body));
    }

    public void sendRaw(CommandSender sender, String legacyText) {
        String lang = resolveLanguage(sender);
        String prefix = getRaw(lang, "prefix");
        sender.sendMessage(AMPERSAND.deserialize(prefix + legacyText));
    }
}
