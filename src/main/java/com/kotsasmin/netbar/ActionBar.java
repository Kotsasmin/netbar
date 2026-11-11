package com.kotsasmin.netbar;

import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.chat.ComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * Sends a legacy-coloured (§) string to the action bar on any version 1.8 - 26.x:
 *  1. Paper Adventure: Player#sendActionBar(Component)        (Paper 1.16.5+)
 *  2. Paper legacy:    Player#sendActionBar(String)           (Paper 1.12 - 1.20)
 *  3. Spigot:          Player.Spigot#sendMessage(ACTION_BAR,…) (Spigot 1.9+)
 *  4. NMS packet:      PacketPlayOutChat(component, (byte) 2)  (1.8)
 * The first one that works is remembered; if it ever throws, the next one is tried.
 */
final class ActionBar {
    private interface Sender {
        void send(Player p, String legacy) throws Throwable;
    }

    private final Logger log;
    private Sender sender;
    private String method = "not detected yet";
    private int next = 0;

    ActionBar(Logger log) {
        this.log = log;
    }

    String method() {
        return method;
    }

    boolean available() {
        return sender != null || next < 4;
    }

    void send(Player p, String legacy) {
        while (true) {
            if (sender == null && !pickNext()) return;
            try {
                sender.send(p, legacy);
                return;
            } catch (Throwable t) {
                log.warning("Action bar via " + method + " failed (" + t + "), trying the next method.");
                sender = null;
            }
        }
    }

    /** Picks the send method up front so /netbar status and the startup log can name it. */
    void detect() {
        if (sender == null) pickNext();
    }

    void clear(Player p) {
        send(p, " ");
    }

    private boolean pickNext() {
        while (next < 4) {
            int i = next++;
            try {
                switch (i) {
                    case 0: sender = adventure(); method = "Paper Adventure API"; break;
                    case 1: sender = paperString(); method = "Paper sendActionBar(String)"; break;
                    case 2: sender = spigot(); method = "Spigot ChatMessageType.ACTION_BAR"; break;
                    default: sender = nmsPacket(); method = "1.8 chat packet (type 2)"; break;
                }
                return true;
            } catch (Throwable ignored) {
                sender = null;
            }
        }
        method = "none: no action bar method works on this server";
        return false;
    }

    private static Sender adventure() throws Exception {
        Class<?> component = Class.forName("net.kyori.adventure.text.Component");
        Class<?> serializerCls = Class.forName("net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer");
        final Object serializer = serializerCls.getMethod("legacySection").invoke(null);
        final Method deserialize = serializerCls.getMethod("deserialize", String.class);
        final Method send = Player.class.getMethod("sendActionBar", component);
        return new Sender() {
            public void send(Player p, String s) throws Throwable {
                send.invoke(p, deserialize.invoke(serializer, s));
            }
        };
    }

    private static Sender paperString() throws Exception {
        final Method send = Player.class.getMethod("sendActionBar", String.class);
        return new Sender() {
            public void send(Player p, String s) throws Throwable {
                send.invoke(p, s);
            }
        };
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Sender spigot() throws Exception {
        Class<? extends Enum> type = (Class<? extends Enum>) Class.forName("net.md_5.bungee.api.ChatMessageType");
        final Object actionBar = Enum.valueOf(type, "ACTION_BAR");
        final Method send = Player.Spigot.class.getMethod("sendMessage", type, BaseComponent[].class);
        return new Sender() {
            public void send(Player p, String s) throws Throwable {
                send.invoke(p.spigot(), actionBar, (Object) TextComponent.fromLegacyText(s));
            }
        };
    }

    private static Sender nmsPacket() throws Exception {
        String pkg = Bukkit.getServer().getClass().getPackage().getName(); // org.bukkit.craftbukkit.v1_8_R3
        String ver = pkg.substring(pkg.lastIndexOf('.') + 1);
        String nms = "net.minecraft.server." + ver + ".";
        Class<?> chatComponent = Class.forName(nms + "IChatBaseComponent");
        Class<?> serializer = Class.forName(nms + "IChatBaseComponent$ChatSerializer");
        final Method fromJson = serializer.getMethod("a", String.class);
        Class<?> packetCls = Class.forName(nms + "PacketPlayOutChat");
        final Constructor<?> ctor = packetCls.getConstructor(chatComponent, byte.class);
        final Class<?> packetIface = Class.forName(nms + "Packet");
        return new Sender() {
            Method getHandle, sendPacket;
            java.lang.reflect.Field connection;

            public void send(Player p, String s) throws Throwable {
                Object json = fromJson.invoke(null, ComponentSerializer.toString(TextComponent.fromLegacyText(s)));
                Object packet = ctor.newInstance(json, (byte) 2);
                if (getHandle == null) getHandle = p.getClass().getMethod("getHandle");
                Object handle = getHandle.invoke(p);
                if (connection == null) connection = handle.getClass().getField("playerConnection");
                Object conn = connection.get(handle);
                if (sendPacket == null) sendPacket = conn.getClass().getMethod("sendPacket", packetIface);
                sendPacket.invoke(conn, packet);
            }
        };
    }
}
