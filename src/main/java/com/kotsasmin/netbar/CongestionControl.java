package com.kotsasmin.netbar;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Turns a TCP_CONGESTION name into a label like "bbr v3".
 *
 * - "bbr": mainline Linux ships BBRv1 with no module version; Google's BBRv3 module sets
 *   MODULE_VERSION, visible at /sys/module/tcp_bbr/version. No file (or built-in) means v1.
 * - "bbr2": the BBRv2 alpha used its own name.
 * - anything else (cubic, reno, ...) is shown as-is.
 */
final class CongestionControl {
    private static final Map<String, String> LABELS = new ConcurrentHashMap<>();

    static String label(String name) {
        if (name == null) return "?";
        return LABELS.computeIfAbsent(name, CongestionControl::resolve);
    }

    static boolean isBbr(String name) {
        return name != null && name.startsWith("bbr");
    }

    private static String resolve(String name) {
        if (name.equals("bbr2")) return "bbr v2";
        if (name.equals("bbr")) {
            String v = read(Paths.get("/sys/module/tcp_bbr/version"));
            return "bbr v" + (v != null && !v.trim().isEmpty() ? v.trim() : "1");
        }
        return name;
    }

    /** System default, used only by the Netty fallback which cannot query the socket. */
    static String systemDefault() {
        String v = read(Paths.get("/proc/sys/net/ipv4/tcp_congestion_control"));
        return v == null ? null : v.trim();
    }

    private static String read(Path p) {
        try {
            return new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}
