package com.kotsasmin.netbar;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Instantaneous 3D movement speed in blocks/s: server-side distance moved since the previous
 * tick it was sampled, × 20. Measured per game tick (like the client mod's velocity × 20), so
 * server lag doesn't distort it. Uses real distance, so elytra, vehicles and knockback count.
 * A world change resets the sample.
 */
final class SpeedTracker {
    private record Sample(UUID world, double x, double y, double z, int tick) {}

    private final Map<UUID, Sample> last = new ConcurrentHashMap<>();
    private final Map<UUID, Double> lastSpeed = new ConcurrentHashMap<>();

    double blocksPerSecond(Player p) {
        Location l = p.getLocation();
        int tick = Bukkit.getCurrentTick();
        Sample cur = new Sample(l.getWorld().getUID(), l.getX(), l.getY(), l.getZ(), tick);
        Sample prev = last.put(p.getUniqueId(), cur);
        if (prev == null || !prev.world().equals(cur.world())) return 0;
        int ticks = tick - prev.tick();
        if (ticks <= 0) return lastSpeed.getOrDefault(p.getUniqueId(), 0.0);
        double dx = cur.x() - prev.x(), dy = cur.y() - prev.y(), dz = cur.z() - prev.z();
        double bps = Math.sqrt(dx * dx + dy * dy + dz * dz) / ticks * 20.0;
        lastSpeed.put(p.getUniqueId(), bps);
        return bps;
    }

    void forget(UUID id) {
        last.remove(id);
        lastSpeed.remove(id);
    }
}
