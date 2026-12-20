package com.skyblockplus.essentials;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.lang.LangManager;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Server-wide lucky red packets (/is redpacket <coins> <count> and /is grab <id>).
 */
public class RedPacketManager {
    private static class Packet {
        final int id;
        final UUID sender;
        final String senderName;
        double remainingCoins;
        int remainingCount;
        final long expiresAt;
        final Set<UUID> claimed = ConcurrentHashMap.newKeySet();

        Packet(int id, UUID sender, String senderName, double totalCoins, int count) {
            this.id = id;
            this.sender = sender;
            this.senderName = senderName;
            this.remainingCoins = totalCoins;
            this.remainingCount = count;
            this.expiresAt = System.currentTimeMillis() + 5 * 60_000L;
        }
    }

    private final SkyBlockPlusPlugin plugin;
    private final LangManager lang;
    private final EconomyManager economy;
    private final AtomicInteger seq = new AtomicInteger(1);
    private final Map<Integer, Packet> active = new ConcurrentHashMap<>();

    public RedPacketManager(SkyBlockPlusPlugin plugin, LangManager lang, EconomyManager economy) {
        this.plugin = plugin;
        this.lang = lang;
        this.economy = economy;
    }

    public synchronized boolean send(Player sender, double totalCoins, int count) {
        if (!Double.isFinite(totalCoins) || totalCoins < 10.0 || count < 1 || count > 50 || totalCoins / count < 1.0) {
            lang.sendMessage(sender, "messages.invalid-number");
            return false;
        }
        double rounded = Math.round(totalCoins * 100.0) / 100.0;
        if (!economy.withdrawCoins(sender, rounded)) {
            lang.sendMessage(sender, "messages.not-enough-coins", rounded);
            return false;
        }
        int id = seq.getAndIncrement();
        active.put(id, new Packet(id, sender.getUniqueId(), sender.getName(), rounded, count));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (plugin.getPlayerPrefsManager() != null && !plugin.getPlayerPrefsManager().get(p.getUniqueId()).showBroadcasts) continue;
            p.sendMessage(lang.component("&6[RedPacket] &e" + sender.getName()
                    + " &fsent &6" + rounded + " coins &f(" + count + " packs)! Type &a/is grab " + id));
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> refundIfExpired(id), 20L * 60 * 5);
        return true;
    }

    public synchronized boolean grab(Player player, int id) {
        Packet pkt = active.get(id);
        if (pkt == null || pkt.expiresAt < System.currentTimeMillis() || pkt.remainingCount <= 0) {
            player.sendMessage(lang.component("&c[RedPacket] Expired or fully claimed."));
            return false;
        }
        if (!pkt.claimed.add(player.getUniqueId())) {
            player.sendMessage(lang.component("&c[RedPacket] You already grabbed this red packet!"));
            return false;
        }
        double gain;
        if (pkt.remainingCount == 1) {
            gain = Math.round(pkt.remainingCoins * 100.0) / 100.0;
        } else {
            double max = Math.max(0.01, (pkt.remainingCoins / pkt.remainingCount) * 2.0);
            gain = Math.round((0.01 + ThreadLocalRandom.current().nextDouble(max)) * 100.0) / 100.0;
            gain = Math.min(gain, pkt.remainingCoins - (pkt.remainingCount - 1) * 0.01);
        }
        pkt.remainingCoins = Math.max(0.0, pkt.remainingCoins - gain);
        pkt.remainingCount--;
        if (pkt.remainingCount <= 0) active.remove(id);
        economy.depositCoins(player, gain);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
        player.sendMessage(lang.component("&a[RedPacket] You grabbed &6" + gain + " coins &afrom &e" + pkt.senderName + "&a!"));
        return true;
    }

    private synchronized void refundIfExpired(int id) {
        Packet pkt = active.remove(id);
        if (pkt != null && pkt.remainingCoins >= 0.01) {
            economy.depositCoins(Bukkit.getOfflinePlayer(pkt.sender), Math.round(pkt.remainingCoins * 100.0) / 100.0);
        }
    }

    public synchronized void refundAllActive() {
        for (Integer id : new ArrayList<>(active.keySet())) {
            refundIfExpired(id);
        }
    }
}
