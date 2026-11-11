package com.kotsasmin.netbar;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.List;

/**
 * FULL mode's multi-line view: a per-admin sidebar scoreboard, one value per line.
 * The action bar can only ever show one line, so the extra values go here. Works on 1.8+:
 * each line is a team whose prefix/suffix hold the text (16 + 16 chars on 1.8 - 1.12, longer
 * on 1.13+), so lines update in place without flicker. The admin's previous scoreboard is put
 * back when the sidebar is removed.
 */
final class Sidebar {
    private static final int MAX_LINES = 15;
    /** Invisible, unique entry names: one colour code per line. */
    private static final String[] ENTRIES = new String[MAX_LINES];

    static {
        String codes = "0123456789abcde";
        for (int i = 0; i < MAX_LINES; i++) ENTRIES[i] = "§" + codes.charAt(i) + "§r";
    }

    private final Player player;
    private final Scoreboard previous;
    private final Scoreboard board;
    private final Objective objective;
    private final String[] shown = new String[MAX_LINES];
    private int lineCount = 0;
    private static Boolean longPrefixes;

    @SuppressWarnings("deprecation")
    Sidebar(Player player) {
        this.player = player;
        this.previous = player.getScoreboard();
        this.board = Bukkit.getScoreboardManager().getNewScoreboard();
        this.objective = board.registerNewObjective("netbar", "dummy");
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        objective.setDisplayName("§6§lNetBar");
        hideNumbers(objective);
        player.setScoreboard(board);
    }

    private String title = "§6§lNetBar";

    void setTitle(String t) {
        if (t.equals(title)) return;
        title = t;
        // 1.8 - 1.12 cap the title at 32 characters; newer versions take much more.
        try {
            objective.setDisplayName(t);
        } catch (IllegalArgumentException e) {
            objective.setDisplayName(t.substring(0, Math.min(32, t.length())));
        }
    }

    /** Paper 1.20.4+ can hide the red score numbers on the right; older versions keep them. */
    private static void hideNumbers(Objective o) {
        try {
            Class<?> nf = Class.forName("io.papermc.paper.scoreboard.numbers.NumberFormat");
            Object blank = nf.getMethod("blank").invoke(null);
            // Through the public interface: the server's implementation class isn't accessible.
            Objective.class.getMethod("numberFormat", nf).invoke(o, blank);
        } catch (Throwable ignored) {
        }
    }

    boolean isFor(Player p) {
        return p == player && p.getScoreboard() == board;
    }

    void update(List<String> lines) {
        int n = Math.min(lines.size(), MAX_LINES);
        for (int i = 0; i < n; i++) {
            String text = lines.get(i);
            if (text.equals(shown[i])) continue;
            Team team = board.getTeam("nb" + i);
            if (team == null) {
                team = board.registerNewTeam("nb" + i);
                team.addEntry(ENTRIES[i]);
            }
            setText(team, text);
            objective.getScore(ENTRIES[i]).setScore(MAX_LINES - i);
            shown[i] = text;
        }
        for (int i = n; i < lineCount; i++) {
            board.resetScores(ENTRIES[i]);
            shown[i] = null;
        }
        lineCount = n;
    }

    void remove() {
        if (player.isOnline() && player.getScoreboard() == board) {
            player.setScoreboard(previous != null ? previous : Bukkit.getScoreboardManager().getMainScoreboard());
        }
        objective.unregister();
    }

    /** Puts the line into prefix (+ suffix on old versions, which cap each at 16 chars). */
    private static void setText(Team team, String text) {
        if (longPrefixes == null) {
            try {
                team.setPrefix("12345678901234567890");
                longPrefixes = true;
            } catch (IllegalArgumentException e) {
                longPrefixes = false;
            }
        }
        if (longPrefixes) {
            team.setPrefix(text);
            team.setSuffix("");
            return;
        }
        if (text.length() <= 16) {
            team.setPrefix(text);
            team.setSuffix("");
            return;
        }
        int cut = 16;
        if (text.charAt(cut - 1) == '§') cut--; // don't split a colour code
        String prefix = text.substring(0, cut);
        String suffix = lastColors(prefix) + text.substring(cut);
        team.setPrefix(prefix);
        team.setSuffix(suffix.length() > 16 ? suffix.substring(0, 16) : suffix);
    }

    private static String lastColors(String s) {
        for (int i = s.length() - 2; i >= 0; i--) {
            if (s.charAt(i) == '§') return s.substring(i, i + 2);
        }
        return "";
    }
}
