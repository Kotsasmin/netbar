package com.kotsasmin.netbar;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Instantaneous 3D movement speed in blocks/s for one player: server-side distance moved since
 * the previous sampled tick, × 20. Counted in game ticks (like the client mod's velocity × 20),
 * so server lag doesn't distort it. Real distance, so elytra, vehicles and knockback count.
 */
final class SpeedTracker {
    private UUID world;
    private double x, y, z;
    private long tick = Long.MIN_VALUE;
    private double speed;

    double sample(Player p, long nowTick) {
        Location l = p.getLocation();
        UUID w = l.getWorld().getUID();
        if (tick != Long.MIN_VALUE && w.equals(world) && nowTick > tick) {
            double dx = l.getX() - x, dy = l.getY() - y, dz = l.getZ() - z;
            speed = Math.sqrt(dx * dx + dy * dy + dz * dz) / (nowTick - tick) * 20.0;
        } else if (!w.equals(world)) {
            speed = 0;
        }
        world = w;
        x = l.getX();
        y = l.getY();
        z = l.getZ();
        tick = nowTick;
        return speed;
    }
}
