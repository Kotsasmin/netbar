package com.kotsasmin.netbar;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 3D movement speed in blocks/s, measured from the server-side position between bar refreshes.
 * Uses real distance moved rather than client-reported velocity, so it also covers elytra,
 * vehicles and knockback. A world change resets the sample.
 */
final class SpeedTracker {
    private record Sample(UUID world, double x, double y, double z, long nanos) {}

    private final Map<UUID, Sample> last = new ConcurrentHashMap<>();

    double blocksPerSecond(Player p) {
        Location l = p.getLocation();
        long now = System.nanoTime();
        Sample cur = new Sample(l.getWorld().getUID(), l.getX(), l.getY(), l.getZ(), now);
        Sample prev = last.put(p.getUniqueId(), cur);
        if (prev == null || !prev.world().equals(cur.world())) return 0;
        double sec = (now - prev.nanos()) / 1e9;
        if (sec <= 0) return 0;
        double dx = cur.x() - prev.x(), dy = cur.y() - prev.y(), dz = cur.z() - prev.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz) / sec;
    }

    void forget(UUID id) {
        last.remove(id);
    }
}
