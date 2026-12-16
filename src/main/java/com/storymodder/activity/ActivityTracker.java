package com.storymodder.activity;

import com.storymodder.Config;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Collects what each player does between two chapters. Frequent actions (mining, placing, killing)
 * are counted; rare ones (chat, deaths, advancements...) are kept as short notes.
 * The result is turned into a compact text that goes into the LLM prompt.
 */
public class ActivityTracker {

    public static class PlayerActivity {
        public final String name;
        private final Map<String, Integer> mined = new LinkedHashMap<>();
        private final Map<String, Integer> placed = new LinkedHashMap<>();
        private final Map<String, Integer> killed = new LinkedHashMap<>();
        private final Map<String, Integer> crafted = new LinkedHashMap<>();
        private final List<String> notable = new ArrayList<>();
        private int deaths;

        PlayerActivity(String name) {
            this.name = name;
        }

        public boolean isEmpty() {
            return mined.isEmpty() && placed.isEmpty() && killed.isEmpty() && crafted.isEmpty()
                    && notable.isEmpty() && deaths == 0;
        }

        private void addNote(String note) {
            int max = Config.MAX_NOTABLE_EVENTS.get();
            while (notable.size() >= max) {
                notable.remove(0);
            }
            notable.add(note);
        }

        /** Adds data collected AFTER this object's data (used when a failed request gives data back). */
        private void mergeNewer(PlayerActivity newer) {
            newer.mined.forEach((k, v) -> mined.merge(k, v, Integer::sum));
            newer.placed.forEach((k, v) -> placed.merge(k, v, Integer::sum));
            newer.killed.forEach((k, v) -> killed.merge(k, v, Integer::sum));
            newer.crafted.forEach((k, v) -> crafted.merge(k, v, Integer::sum));
            deaths += newer.deaths;
            for (String note : newer.notable) {
                addNote(note);
            }
        }

        public String render(long day) {
            StringBuilder sb = new StringBuilder();
            sb.append("Current in-game day: ").append(day).append('\n');
            appendCounts(sb, "Mined", mined);
            appendCounts(sb, "Built (placed blocks)", placed);
            appendCounts(sb, "Killed", killed);
            appendCounts(sb, "Crafted", crafted);
            if (deaths > 0) {
                sb.append("Deaths: ").append(deaths).append('\n');
            }
            if (!notable.isEmpty()) {
                sb.append("Notable moments:\n");
                for (String note : notable) {
                    sb.append("- ").append(note).append('\n');
                }
            }
            return sb.toString();
        }

        private static void appendCounts(StringBuilder sb, String label, Map<String, Integer> counts) {
            if (counts.isEmpty()) {
                return;
            }
            String line = counts.entrySet().stream()
                    .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                    .limit(6)
                    .map(e -> e.getKey() + " x" + e.getValue())
                    .collect(Collectors.joining(", "));
            sb.append(label).append(": ").append(line).append('\n');
        }
    }

    private final Map<UUID, PlayerActivity> activity = new HashMap<>();

    private PlayerActivity of(ServerPlayer player) {
        return activity.computeIfAbsent(player.getUUID(), id -> new PlayerActivity(player.getGameProfile().getName()));
    }

    public static long dayOf(ServerPlayer player) {
        return player.level().getDayTime() / 24000L;
    }

    /** "cogwheel (create)" for mod content, "oak log" for vanilla. */
    private static String pretty(String id) {
        int colon = id.indexOf(':');
        if (colon < 0) {
            return id.replace('_', ' ');
        }
        return id.substring(colon + 1).replace('_', ' ') + " (" + id.substring(0, colon) + ")";
    }

    private static String shorten(String s, int max) {
        String t = s.replace('\n', ' ').trim();
        return t.length() <= max ? t : t.substring(0, max) + "...";
    }

    public synchronized void mined(ServerPlayer p, String blockId) {
        of(p).mined.merge(pretty(blockId), 1, Integer::sum);
    }

    public synchronized void placed(ServerPlayer p, String blockId) {
        of(p).placed.merge(pretty(blockId), 1, Integer::sum);
    }

    public synchronized void killed(ServerPlayer p, String entityId) {
        of(p).killed.merge(pretty(entityId), 1, Integer::sum);
    }

    public synchronized void crafted(ServerPlayer p, String itemId, int count) {
        of(p).crafted.merge(pretty(itemId), count, Integer::sum);
    }

    public synchronized void chat(ServerPlayer p, String text) {
        of(p).addNote("Day " + dayOf(p) + ": said in chat: \"" + shorten(text, 200) + "\"");
    }

    public synchronized void died(ServerPlayer p, String cause) {
        PlayerActivity a = of(p);
        a.deaths++;
        a.addNote("Day " + dayOf(p) + ": died (" + cause.replace('_', ' ') + ")");
    }

    public synchronized void changedDimension(ServerPlayer p, String dimensionId) {
        of(p).addNote("Day " + dayOf(p) + ": travelled to " + pretty(dimensionId));
    }

    public synchronized void advancement(ServerPlayer p, String title) {
        of(p).addNote("Day " + dayOf(p) + ": achieved \"" + shorten(title, 80) + "\"");
    }

    public synchronized void joined(ServerPlayer p) {
        of(p).addNote("Day " + dayOf(p) + ": returned to the world");
    }

    /** Removes and returns the activity of the player (null if nothing recorded). */
    public synchronized PlayerActivity take(UUID id) {
        return activity.remove(id);
    }

    /** Puts activity back (for example when story generation failed) without losing newer events. */
    public synchronized void giveBack(UUID id, PlayerActivity old) {
        PlayerActivity current = activity.get(id);
        if (current != null) {
            old.mergeNewer(current);
        }
        activity.put(id, old);
    }

    /** Text of the current activity without removing it (for /story log). */
    public synchronized String peek(ServerPlayer p) {
        PlayerActivity a = activity.get(p.getUUID());
        if (a == null || a.isEmpty()) {
            return null;
        }
        return a.render(dayOf(p));
    }

    public synchronized void clear() {
        activity.clear();
    }
}
