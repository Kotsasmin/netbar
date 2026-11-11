package com.kotsasmin.netbar;

import io.netty.channel.Channel;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds a player's Netty channel without compiling against server internals:
 * CraftPlayer#getHandle() -> ServerPlayer.connection (packet listener) -> Connection -> Channel.
 * Walks fields by type, so it survives remapping between Paper versions.
 */
final class ChannelResolver {
    private static final Map<Class<?>, Field[]> PATH = new ConcurrentHashMap<>();

    static Channel channelOf(Player player) {
        try {
            Method getHandle = player.getClass().getMethod("getHandle");
            Object handle = getHandle.invoke(player);
            Field[] path = PATH.computeIfAbsent(handle.getClass(), ChannelResolver::findPath);
            if (path == null || path.length == 0) return null;
            Object cur = handle;
            for (Field f : path) {
                if (cur == null) return null;
                cur = f.get(cur);
            }
            return (Channel) cur;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Breadth-limited search: handle -> listener -> connection -> Channel. */
    private static Field[] findPath(Class<?> handleClass) {
        for (Field listener : allFields(handleClass)) {
            if (!isMinecraft(listener.getType()) || !listener.getType().getSimpleName().contains("Listener")) continue;
            for (Field conn : allFields(listener.getType())) {
                if (!isMinecraft(conn.getType())) continue;
                for (Field ch : allFields(conn.getType())) {
                    if (Channel.class.isAssignableFrom(ch.getType())) {
                        return new Field[]{listener, conn, ch};
                    }
                }
            }
        }
        return new Field[0];
    }

    private static boolean isMinecraft(Class<?> c) {
        return c.getName().startsWith("net.minecraft.");
    }

    private static java.util.List<Field> allFields(Class<?> c) {
        java.util.List<Field> out = new java.util.ArrayList<>();
        for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
            for (Field f : k.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                try {
                    f.setAccessible(true);
                    out.add(f);
                } catch (RuntimeException ignored) {
                }
            }
        }
        return out;
    }
}
