package com.skyblockplus.island;

import com.skyblockplus.SkyBlockPlusPlugin;
import com.skyblockplus.config.ConfigManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.io.*;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Compact GZIP block snapshot & rollback for SkySuite islands (/is snapshot save|restore).
 */
public class IslandSnapshotManager {
    private final SkyBlockPlusPlugin plugin;
    private final ConfigManager config;
    private final File snapDir;
    private final Map<Integer, Long> cooldowns = new ConcurrentHashMap<>();

    public IslandSnapshotManager(SkyBlockPlusPlugin plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
        this.snapDir = new File(plugin.getDataFolder(), "snapshots");
    }

    public boolean saveSnapshot(Player actor, Island island) {
        if (!actor.hasPermission("skyblockplus.admin") && !island.getOwnerUuid().equals(actor.getUniqueId())) {
            return false;
        }
        if (!actor.hasPermission("skyblockplus.admin")) {
            long last = cooldowns.getOrDefault(island.getId(), 0L);
            if (System.currentTimeMillis() - last < 120_000L) {
                actor.sendMessage(plugin.getLangManager().component("&e[Snapshot] Please wait before saving again."));
                return false;
            }
            cooldowns.put(island.getId(), System.currentTimeMillis());
        }
        World ow = Bukkit.getWorld(config.getOverworldName());
        if (ow == null) return false;
        if (!snapDir.exists()) snapDir.mkdirs();

        int r = Math.min(island.getRadius(config.getBaseRadius()), 32);
        int minY = Math.max(ow.getMinHeight(), config.getSpawnY() - 24);
        int maxY = Math.min(ow.getMaxHeight(), config.getSpawnY() + 48);
        int cx = island.getCenterX();
        int cz = island.getCenterZ();

        File tmp = new File(snapDir, "island_" + island.getId() + ".snap.tmp");
        File out = new File(snapDir, "island_" + island.getId() + ".snap");
        java.util.List<int[]> coords = new java.util.ArrayList<>();
        java.util.List<String> mats = new java.util.ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (!ow.isChunkLoaded((cx + dx) >> 4, (cz + dz) >> 4)) continue;
                for (int y = minY; y <= maxY; y++) {
                    Material m = ow.getBlockAt(cx + dx, y, cz + dz).getType();
                    if (!m.isAir()) {
                        coords.add(new int[]{dx, y, dz});
                        mats.add(m.name());
                    }
                }
            }
        }
        try (DataOutputStream dos = new DataOutputStream(new GZIPOutputStream(new FileOutputStream(tmp)))) {
            dos.writeInt(0x53534E50); // Magic header "SSNP"
            dos.writeInt(r);
            dos.writeInt(minY);
            dos.writeInt(maxY);
            dos.writeInt(coords.size());
            for (int i = 0; i < coords.size(); i++) {
                int[] c = coords.get(i);
                dos.writeShort(c[0]);
                dos.writeShort(c[1]);
                dos.writeShort(c[2]);
                dos.writeUTF(mats.get(i));
            }
        } catch (IOException e) {
            tmp.delete();
            plugin.getLogger().warning("Failed to save island snapshot #" + island.getId() + ": " + e.getMessage());
            return false;
        }
        try {
            java.nio.file.Files.move(tmp.toPath(), out.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            try {
                java.nio.file.Files.move(tmp.toPath(), out.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                tmp.delete();
                return false;
            }
        }
        actor.sendMessage(plugin.getLangManager().component("&a[Snapshot] Saved " + coords.size() + " blocks for island #" + island.getId()));
        return true;
    }

    public boolean restoreSnapshot(Player actor, Island island) {
        if (!actor.hasPermission("skyblockplus.admin")) {
            plugin.getLangManager().sendMessage(actor, "messages.no-permission");
            return false;
        }
        File in = new File(snapDir, "island_" + island.getId() + ".snap");
        if (!in.exists()) {
            actor.sendMessage(plugin.getLangManager().component("&c[Snapshot] No snapshot found for island #" + island.getId()));
            return false;
        }
        World ow = Bukkit.getWorld(config.getOverworldName());
        if (ow == null) return false;
        int cx = island.getCenterX();
        int cz = island.getCenterZ();

        int r, minY, maxY, count;
        java.util.List<int[]> coords;
        java.util.List<Material> mats;
        try (DataInputStream dis = new DataInputStream(new GZIPInputStream(new FileInputStream(in)))) {
            int magic = dis.readInt();
            if (magic != 0x53534E50) {
                actor.sendMessage(plugin.getLangManager().component("&c[Snapshot] Invalid or legacy snapshot format."));
                return false;
            }
            r = dis.readInt();
            minY = dis.readInt();
            maxY = dis.readInt();
            count = dis.readInt();
            if (count < 0 || count > 2_000_000) {
                actor.sendMessage(plugin.getLangManager().component("&c[Snapshot] Corrupted snapshot count."));
                return false;
            }
            coords = new java.util.ArrayList<>(count);
            mats = new java.util.ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int dx = dis.readShort();
                int y = dis.readShort();
                int dz = dis.readShort();
                Material m = Material.matchMaterial(dis.readUTF());
                coords.add(new int[]{dx, y, dz});
                mats.add(m);
            }
        } catch (IOException e) {
            actor.sendMessage(plugin.getLangManager().component("&c[Snapshot] Failed to parse snapshot (aborted before modifying world)."));
            plugin.getLogger().warning("Failed to parse island snapshot #" + island.getId() + ": " + e.getMessage());
            return false;
        }

        // Only clear & restore loaded chunks after full integrity verification succeeds
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (!ow.isChunkLoaded((cx + dx) >> 4, (cz + dz) >> 4)) continue;
                for (int y = minY; y <= maxY; y++) {
                    var b = ow.getBlockAt(cx + dx, y, cz + dz);
                    if (!b.getType().isAir()) b.setType(Material.AIR, false);
                }
            }
        }
        int restored = 0;
        for (int i = 0; i < count; i++) {
            Material m = mats.get(i);
            if (m == null) continue;
            int[] c = coords.get(i);
            ow.getBlockAt(cx + c[0], c[1], cz + c[2]).setType(m, false);
            restored++;
        }
        actor.sendMessage(plugin.getLangManager().component("&a[Snapshot] Restored " + restored + " blocks for island #" + island.getId()));
        return true;
    }
}
