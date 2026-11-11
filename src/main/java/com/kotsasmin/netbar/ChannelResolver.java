package com.kotsasmin.netbar;

import io.netty.channel.Channel;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds a player's Netty channel without compiling against server internals:
 * CraftPlayer#getHandle() -> player connection (packet listener) -> network manager -> Channel.
 *
 * Fields are matched by type, not name, so it works with 1.8 - 1.16 Spigot names
 * (playerConnection -> NetworkManager), obfuscated 1.17+ Spigot names, and Mojang-mapped
 * Paper (connection -> Connection).
 */
final class ChannelResolver {
    private static final Map<Class<?>, Field[]> PATH = new ConcurrentHashMap<Class<?>, Field[]>();
    private static final Field[] NONE = new Field[0];
    private static volatile Method getHandle;

    static Channel channelOf(Player player) {
        try {
            Method gh = getHandle;
            if (gh == null || !gh.getDeclaringClass().isInstance(player)) {
                gh = player.getClass().getMethod("getHandle");
                getHandle = gh;
            }
            Object handle = gh.invoke(player);
            Field[] path = PATH.get(handle.getClass());
            if (path == null) {
                path = findPath(handle.getClass());
                PATH.put(handle.getClass(), path);
            }
            if (path.length == 0) return null;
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

    /** handle -> listener/connection -> network manager -> Channel. */
    private static Field[] findPath(Class<?> handleClass) {
        for (Field listener : allFields(handleClass)) {
            Class<?> lt = listener.getType();
            if (!isMinecraft(lt)) continue;
            String n = lt.getSimpleName();
            if (!n.contains("Listener") && !n.contains("Connection")) continue;
            for (Field conn : allFields(lt)) {
                if (!isMinecraft(conn.getType())) continue;
                for (Field ch : allFields(conn.getType())) {
                    if (Channel.class.isAssignableFrom(ch.getType())) {
                        return new Field[]{listener, conn, ch};
                    }
                }
            }
        }
        return NONE;
    }

    private static boolean isMinecraft(Class<?> c) {
        return c.getName().startsWith("net.minecraft.");
    }

    private static List<Field> allFields(Class<?> c) {
        List<Field> out = new ArrayList<Field>();
        for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
            for (Field f : k.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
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
