package com.storymodder.story;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Everything the AI is allowed to ask for. The model can only choose from these lists
 * (they are also written into the JSON schema), and everything it returns is validated again here.
 * Vanilla content is built in; content of other mods comes from content packs (see ContentPacks).
 *
 * Ids: vanilla ones are written without a namespace ("oak_log"), mod ones with it ("create:cogwheel").
 */
public final class StoryDictionary {

    public record Objective(String type, String target, int count) {
    }

    public record Reward(String item, int count) {
    }

    /** Content loaded from packs. Replaced as a whole when the packs are (re)loaded. */
    public record Packs(Map<String, List<String>> targets, Map<String, Integer> rewards,
                        Map<String, String> names, List<String> lore) {
        public static Packs empty() {
            return new Packs(Map.of(), Map.of(), Map.of(), List.of());
        }
    }

    public static final List<String> TYPES = List.of("collect", "kill", "mine", "craft", "place", "visit_dimension");

    private static final Pattern ID = Pattern.compile("^[a-z0-9_.-]+(:[a-z0-9_./-]+)?$");

    private static final Map<String, List<String>> VANILLA = new LinkedHashMap<>();
    private static final Map<String, Integer> MAX_COUNT = new HashMap<>();
    private static final Map<String, Integer> VANILLA_REWARDS = new LinkedHashMap<>();
    private static final Map<String, String> RU = new HashMap<>();

    private static volatile Packs packs = Packs.empty();

    static {
        VANILLA.put("collect", List.of("oak_log", "cobblestone", "coal", "iron_ingot", "gold_ingot", "wheat",
                "bread", "apple", "string", "bone", "leather", "redstone", "copper_ingot", "sand", "flint"));
        VANILLA.put("kill", List.of("zombie", "skeleton", "spider", "creeper", "pig", "cow", "sheep",
                "chicken", "enderman", "slime", "witch"));
        VANILLA.put("mine", List.of("stone", "coal_ore", "iron_ore", "copper_ore", "oak_log", "sand", "gravel"));
        VANILLA.put("craft", List.of("bread", "torch", "bucket", "chest", "furnace", "iron_pickaxe",
                "wooden_pickaxe", "crafting_table", "bow", "arrow", "shield", "stone_sword"));
        VANILLA.put("place", List.of("oak_planks", "cobblestone", "glass", "stone_bricks", "bookshelf", "ladder",
                "oak_fence", "chest"));
        VANILLA.put("visit_dimension", List.of("the_nether", "the_end"));

        MAX_COUNT.put("collect", 32);
        MAX_COUNT.put("kill", 15);
        MAX_COUNT.put("mine", 48);
        MAX_COUNT.put("craft", 8);
        MAX_COUNT.put("place", 64);
        MAX_COUNT.put("visit_dimension", 1);

        VANILLA_REWARDS.put("bread", 8);
        VANILLA_REWARDS.put("cooked_beef", 8);
        VANILLA_REWARDS.put("cooked_porkchop", 8);
        VANILLA_REWARDS.put("iron_ingot", 6);
        VANILLA_REWARDS.put("gold_ingot", 4);
        VANILLA_REWARDS.put("emerald", 4);
        VANILLA_REWARDS.put("diamond", 2);
        VANILLA_REWARDS.put("arrow", 16);
        VANILLA_REWARDS.put("torch", 16);
        VANILLA_REWARDS.put("experience_bottle", 4);
        VANILLA_REWARDS.put("golden_apple", 1);

        // collect / items
        RU.put("oak_log", "дубовое бревно");
        RU.put("cobblestone", "булыжник");
        RU.put("coal", "уголь");
        RU.put("iron_ingot", "железный слиток");
        RU.put("gold_ingot", "золотой слиток");
        RU.put("wheat", "пшеница");
        RU.put("bread", "хлеб");
        RU.put("apple", "яблоко");
        RU.put("string", "нить");
        RU.put("bone", "кость");
        RU.put("leather", "кожа");
        RU.put("redstone", "редстоун");
        RU.put("copper_ingot", "медный слиток");
        RU.put("sand", "песок");
        RU.put("flint", "кремень");
        // kill
        RU.put("zombie", "зомби");
        RU.put("skeleton", "скелет");
        RU.put("spider", "паук");
        RU.put("creeper", "крипер");
        RU.put("pig", "свинья");
        RU.put("cow", "корова");
        RU.put("sheep", "овца");
        RU.put("chicken", "курица");
        RU.put("enderman", "эндермен");
        RU.put("slime", "слизень");
        RU.put("witch", "ведьма");
        // mine
        RU.put("stone", "камень");
        RU.put("coal_ore", "угольная руда");
        RU.put("iron_ore", "железная руда");
        RU.put("copper_ore", "медная руда");
        RU.put("gravel", "гравий");
        // craft
        RU.put("torch", "факел");
        RU.put("bucket", "ведро");
        RU.put("chest", "сундук");
        RU.put("furnace", "печь");
        RU.put("iron_pickaxe", "железная кирка");
        RU.put("wooden_pickaxe", "деревянная кирка");
        RU.put("crafting_table", "верстак");
        RU.put("bow", "лук");
        RU.put("arrow", "стрела");
        RU.put("shield", "щит");
        RU.put("stone_sword", "каменный меч");
        // place
        RU.put("oak_planks", "дубовые доски");
        RU.put("glass", "стекло");
        RU.put("stone_bricks", "каменные кирпичи");
        RU.put("bookshelf", "книжная полка");
        RU.put("ladder", "лестница");
        RU.put("oak_fence", "дубовый забор");
        // dimensions
        RU.put("the_nether", "Нижний мир");
        RU.put("the_end", "Энд");
        // rewards
        RU.put("cooked_beef", "жареная говядина");
        RU.put("cooked_porkchop", "жареная свинина");
        RU.put("emerald", "изумруд");
        RU.put("diamond", "алмаз");
        RU.put("experience_bottle", "пузырёк опыта");
        RU.put("golden_apple", "золотое яблоко");
    }

    private StoryDictionary() {
    }

    // ---- ids ---------------------------------------------------------------------------------------------

    /** The id form used everywhere in the mod: vanilla without namespace, mods as namespace:path. */
    public static String canonical(String namespace, String path) {
        return "minecraft".equals(namespace) ? path : namespace + ":" + path;
    }

    /** Cleans an id from a pack file. Returns null if it is not a valid id. */
    public static String normalizeId(String raw) {
        if (raw == null) {
            return null;
        }
        String id = raw.trim().toLowerCase(Locale.ROOT);
        if (id.startsWith("minecraft:")) {
            id = id.substring("minecraft:".length());
        }
        return ID.matcher(id).matches() ? id : null;
    }

    public static String namespaceOf(String id) {
        int i = id.indexOf(':');
        return i < 0 ? "minecraft" : id.substring(0, i);
    }

    public static String pathOf(String id) {
        int i = id.indexOf(':');
        return i < 0 ? id : id.substring(i + 1);
    }

    /** Mining: deepslate ore counts as the normal ore ("deepslate_iron_ore" is "iron_ore"). */
    public static String stripDeepslate(String id) {
        String ns = namespaceOf(id);
        String path = pathOf(id);
        if (path.startsWith("deepslate_")) {
            path = path.substring("deepslate_".length());
        }
        return canonical(ns, path);
    }

    // ---- packs -------------------------------------------------------------------------------------------

    public static void setPacks(Packs loaded) {
        packs = loaded == null ? Packs.empty() : loaded;
    }

    public static Packs packs() {
        return packs;
    }

    /** All allowed targets for a type (vanilla + packs). Used to validate answers. */
    public static List<String> targets(String type) {
        Set<String> all = new LinkedHashSet<>(VANILLA.getOrDefault(type, List.of()));
        all.addAll(packs.targets().getOrDefault(type, List.of()));
        return new ArrayList<>(all);
    }

    public static boolean validTarget(String type, String target) {
        return VANILLA.getOrDefault(type, List.of()).contains(target)
                || packs.targets().getOrDefault(type, List.of()).contains(target);
    }

    /** Targets offered to the model in one request: everything vanilla plus a random slice of the pack content. */
    public static List<String> targetsForPrompt(String type, int packLimit, Random random) {
        List<String> out = new ArrayList<>(VANILLA.getOrDefault(type, List.of()));
        out.addAll(slice(packs.targets().getOrDefault(type, List.of()), out, packLimit, random));
        return out;
    }

    public static List<String> rewardItemsForPrompt(int packLimit, Random random) {
        List<String> out = new ArrayList<>(VANILLA_REWARDS.keySet());
        out.addAll(slice(new ArrayList<>(packs.rewards().keySet()), out, packLimit, random));
        return out;
    }

    private static List<String> slice(List<String> source, List<String> alreadyThere, int limit, Random random) {
        List<String> copy = new ArrayList<>(source);
        copy.removeAll(alreadyThere);
        Collections.shuffle(copy, random);
        return copy.subList(0, Math.min(limit, copy.size()));
    }

    /** Short notes of the packs about the world, for the prompt. */
    public static String lore() {
        String joined = String.join(" ", packs.lore()).trim();
        return joined.length() <= 600 ? joined : joined.substring(0, 600);
    }

    // ---- names and validation ----------------------------------------------------------------------------

    /** Human readable (Russian if known) name of an item / mob / block / dimension id. */
    public static String ru(String id) {
        String fromPack = packs.names().get(id);
        if (fromPack != null && !fromPack.isBlank()) {
            return fromPack;
        }
        String builtIn = RU.get(id);
        return builtIn != null ? builtIn : pathOf(id).replace('_', ' ');
    }

    /**
     * Makes a model-provided objective safe: fixes mismatching type/target pairs, clamps the count.
     * Returns null if nothing sensible can be made out of it.
     */
    public static Objective sanitize(String type, String target, int count) {
        String t = type == null ? "" : type.trim().toLowerCase(Locale.ROOT);
        String id = target == null ? "" : target.trim().toLowerCase(Locale.ROOT);

        if (!TYPES.contains(t) || !validTarget(t, id)) {
            String fixed = null;
            for (String candidate : TYPES) {
                if (validTarget(candidate, id)) {
                    fixed = candidate;
                    break;
                }
            }
            if (fixed == null) {
                return null;
            }
            t = fixed;
        }
        int max = MAX_COUNT.getOrDefault(t, 1);
        int c = Math.max(1, Math.min(max, count));
        return new Objective(t, id, c);
    }

    public static Reward sanitizeReward(String item, int count) {
        String id = item == null ? "" : item.trim().toLowerCase(Locale.ROOT);
        Integer max = VANILLA_REWARDS.get(id);
        if (max == null) {
            max = packs.rewards().get(id);
        }
        if (max == null) {
            id = "bread";
            max = VANILLA_REWARDS.get("bread");
        }
        return new Reward(id, Math.max(1, Math.min(max, count)));
    }

    /** Short Russian description of an objective, for chat messages. */
    public static String describeObjective(String type, String target, int count) {
        String name = ru(target);
        return switch (type) {
            case "collect" -> "Принести: " + name + " ×" + count;
            case "kill" -> "Убить: " + name + " ×" + count;
            case "mine" -> "Добыть: " + name + " ×" + count;
            case "craft" -> "Создать: " + name + " ×" + count;
            case "place" -> "Построить: " + name + " ×" + count;
            case "visit_dimension" -> "Побывать в измерении: " + name;
            default -> type + " " + target + " ×" + count;
        };
    }
}
