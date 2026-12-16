package com.storymodder.story;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Reads content packs (JSON files made with the StoryModder pack maker) and merges them.
 * This class knows nothing about Minecraft: the caller says which mods are installed and which ids exist.
 */
public final class ContentPacks {

    /** Tells whether an id exists in the game. kind is item, block or entity. */
    public interface IdCheck {
        boolean exists(String kind, String id);
    }

    public record Result(StoryDictionary.Packs packs, List<String> report) {
    }

    /** A single pack file is not allowed to add more than this many entries per list (keeps modpacks sane). */
    public static final int MAX_PER_LIST = 400;

    private static final Map<String, String> KINDS = new LinkedHashMap<>();

    static {
        KINDS.put("collect", "item");
        KINDS.put("craft", "item");
        KINDS.put("mine", "block");
        KINDS.put("place", "block");
        KINDS.put("kill", "entity");
    }

    private ContentPacks() {
    }

    public static Result loadAll(Path dir, Predicate<String> modLoaded, IdCheck check) {
        List<String> report = new ArrayList<>();
        Map<String, Set<String>> targets = new LinkedHashMap<>();
        Map<String, Integer> rewards = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        List<String> lore = new ArrayList<>();
        for (String type : KINDS.keySet()) {
            targets.put(type, new LinkedHashSet<>());
        }

        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.isDirectory(dir) ? Files.list(dir) : Stream.<Path>empty()) {
            stream.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".json")).sorted().forEach(files::add);
        } catch (IOException e) {
            report.add("Не удалось прочитать папку пакетов: " + e.getMessage());
        }

        for (Path file : files) {
            String fileName = file.getFileName().toString();
            JsonObject pack;
            try {
                pack = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (Exception e) {
                report.add(fileName + ": файл не читается (" + e.getMessage() + ")");
                continue;
            }
            if (!pack.has("format") || pack.get("format").getAsInt() != 1) {
                report.add(fileName + ": неизвестный формат, пропущен");
                continue;
            }
            String name = text(pack, "name");
            if (name.isEmpty()) {
                name = fileName;
            }
            String required = text(pack, "requires_mod");
            if (!required.isEmpty() && !modLoaded.test(required)) {
                report.add(name + ": пропущен, мод «" + required + "» не установлен");
                continue;
            }

            int added = 0;
            int skipped = 0;
            int notInstalled = 0;
            StringBuilder counts = new StringBuilder();
            for (Map.Entry<String, String> kind : KINDS.entrySet()) {
                int kept = 0;
                for (JsonObject entry : entries(pack, kind.getKey())) {
                    String id = StoryDictionary.normalizeId(text(entry, "id"));
                    if (id != null && !isInstalled(id, modLoaded)) {
                        notInstalled++;
                        continue;
                    }
                    if (id == null || !check.exists(kind.getValue(), id)) {
                        skipped++;
                        continue;
                    }
                    targets.get(kind.getKey()).add(id);
                    rememberName(names, id, text(entry, "ru"));
                    kept++;
                }
                added += kept;
                if (kept > 0) {
                    counts.append(kind.getKey()).append(' ').append(kept).append(", ");
                }
            }
            int rewardCount = 0;
            for (JsonObject entry : entries(pack, "rewards")) {
                String id = StoryDictionary.normalizeId(text(entry, "id"));
                if (id != null && !isInstalled(id, modLoaded)) {
                    notInstalled++;
                    continue;
                }
                if (id == null || !check.exists("item", id)) {
                    skipped++;
                    continue;
                }
                int max = 4;
                if (entry.has("max") && entry.get("max").isJsonPrimitive()) {
                    try {
                        max = entry.get("max").getAsInt();
                    } catch (NumberFormatException ignored) {
                        // keep the default
                    }
                }
                rewards.merge(id, Math.max(1, Math.min(16, max)), Math::max);
                rememberName(names, id, text(entry, "ru"));
                rewardCount++;
            }
            String loreText = text(pack, "lore");
            if (!loreText.isEmpty()) {
                lore.add(loreText.length() <= 300 ? loreText : loreText.substring(0, 300));
            }
            report.add(name + ": " + (counts.length() > 0 ? counts : "")
                    + "наград " + rewardCount
                    + (skipped > 0 ? " (пропущено неизвестных или неверных: " + skipped + ")" : "")
                    + (notInstalled > 0 ? " (записей из не установленных модов: " + notInstalled + ")" : ""));
            if (added == 0 && rewardCount == 0 && notInstalled == 0) {
                report.add(name + ": в пакете нет ни одной подходящей записи, проверь версию мода");
            }
        }

        Map<String, List<String>> finalTargets = new LinkedHashMap<>();
        targets.forEach((type, set) -> finalTargets.put(type, new ArrayList<>(set)));
        return new Result(new StoryDictionary.Packs(finalTargets, rewards, names, lore), report);
    }

    /** Entries of mods that are not installed are skipped quietly, so one pack can serve many modpacks. */
    private static boolean isInstalled(String id, Predicate<String> modLoaded) {
        String namespace = StoryDictionary.namespaceOf(id);
        return "minecraft".equals(namespace) || modLoaded.test(namespace);
    }

    private static void rememberName(Map<String, String> names, String id, String ru) {
        if (!ru.isEmpty() && !names.containsKey(id)) {
            names.put(id, ru.length() <= 60 ? ru : ru.substring(0, 60));
        }
    }

    /** Entries of a list in the pack: objects with an id, or plain id strings. At most MAX_PER_LIST. */
    private static List<JsonObject> entries(JsonObject pack, String key) {
        List<JsonObject> out = new ArrayList<>();
        JsonElement e = pack.get(key);
        if (e == null || !e.isJsonArray()) {
            return out;
        }
        JsonArray array = e.getAsJsonArray();
        for (JsonElement item : array) {
            if (out.size() >= MAX_PER_LIST) {
                break;
            }
            if (item.isJsonObject()) {
                out.add(item.getAsJsonObject());
            } else if (item.isJsonPrimitive()) {
                JsonObject o = new JsonObject();
                o.addProperty("id", item.getAsString());
                out.add(o);
            }
        }
        return out;
    }

    private static String text(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString().trim() : "";
    }
}
