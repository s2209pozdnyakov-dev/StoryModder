package com.storymodder.story;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.storymodder.Config;
import com.storymodder.StoryModder;
import com.storymodder.llm.LlmClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Builds the prompt for the local model and parses + validates its structured answer. */
public final class StoryGenerator {

    private static final String SYSTEM_PROMPT = """
            You are the game master and narrator of an ongoing fantasy story that takes place inside a blocky sandbox world.
            The protagonist is a real player. Every time you receive a summary of what the protagonist recently did and said,
            you write the next chapter AND give the protagonist one concrete quest from a character of the story.
            Rules:
            - Let the protagonist's behaviour shape the plot, the tone, the characters and the quest.
            - Stay consistent with the story so far and the known characters. The quest giver may be a known
              character or a new one.
            - "chapter_text" has 4 to 6 sentences. Refer to the protagonist by name, in the third person.
            - "npc" is the quest giver. "lines" are 2 or 3 short things this character says when the protagonist
              just talks to them.
            - "quest.description" is what the quest giver says to the protagonist when asking for help (1 or 2 sentences,
              first person, it must make the goal clear).
            - "quest.thanks_line" is what the quest giver says when the quest is completed.
            - Choose a quest that is easy and fun in a sandbox game and fits the story. Do not repeat earlier quests.
            - Never mention game mechanics, commands, the word "player" or this summary.
            - Write all text in %s.
            - Reply only with JSON that matches the requested schema. "synopsis" is an updated summary of the whole
              story so far in at most 4 sentences.
            """;

    /** Everything needed for one request, captured on the game thread so the worker never touches game state. */
    public record Request(String system, String user, int port, int maxTokens, double temperature, int timeoutSeconds) {
    }

    public record QuestData(String title, String description, String type, String target, int count,
                            String rewardItem, int rewardCount, String thanksLine) {
    }

    /** quest may be null if the model produced nothing usable. */
    public record Result(String title, String text, String synopsis, StoryState.StoryCharacter npc, QuestData quest) {
    }

    private StoryGenerator() {
    }

    public static Request buildRequest(StoryState state, String playerName, String activityText) {
        StringBuilder user = new StringBuilder();
        user.append("Protagonist: ").append(playerName).append("\n\n");

        user.append("Story so far:\n");
        user.append(state.synopsis.isBlank() ? "The story has just begun." : state.synopsis).append("\n\n");

        if (!state.characters.isEmpty()) {
            user.append("Known characters:\n");
            int from = Math.max(0, state.characters.size() - 8);
            for (StoryState.StoryCharacter c : state.characters.subList(from, state.characters.size())) {
                user.append("- ").append(c.name).append(" (").append(c.role).append("): ").append(c.personality).append('\n');
            }
            user.append('\n');
        }

        if (!state.chapters.isEmpty()) {
            StoryState.Chapter last = state.chapters.get(state.chapters.size() - 1);
            user.append("Title of the previous chapter: ").append(last.title).append("\n\n");
        }

        String lore = StoryDictionary.lore();
        if (!lore.isEmpty()) {
            user.append("Notes about this world: ").append(lore).append("\n\n");
        }

        if (!state.quests.isEmpty()) {
            user.append("Earlier quests (do not repeat them): ");
            int from = Math.max(0, state.quests.size() - 3);
            List<String> titles = new ArrayList<>();
            for (StoryState.Quest q : state.quests.subList(from, state.quests.size())) {
                titles.add("\"" + q.title + "\"");
            }
            user.append(String.join(", ", titles)).append("\n\n");
        }

        user.append("What the protagonist did and said recently:\n").append(activityText).append('\n');
        user.append("Write the next chapter and the quest.");

        return new Request(
                SYSTEM_PROMPT.formatted(Config.LANGUAGE.get()),
                user.toString(),
                Config.PORT.get(),
                Config.MAX_TOKENS.get(),
                Config.TEMPERATURE.get(),
                Config.REQUEST_TIMEOUT_SECONDS.get());
    }

    /** Asks the model; if the answer is unusable (bad JSON etc.) tries once more. */
    public static CompletableFuture<Result> generate(Request request) {
        JsonObject schema = buildSchema(Config.PACK_TARGETS_PER_REQUEST.get(), new Random());
        return attempt(request, schema).exceptionallyCompose(error -> {
            Throwable cause = unwrap(error);
            if (cause instanceof IllegalStateException) {
                StoryModder.LOGGER.warn("Unusable model answer ({}), trying once more", cause.getMessage());
                return attempt(request, schema);
            }
            return CompletableFuture.failedFuture(cause);
        });
    }

    private static CompletableFuture<Result> attempt(Request request, JsonObject schema) {
        return LlmClient.chatJson(request.port(), request.system(), request.user(), schema,
                        request.maxTokens(), request.temperature(), request.timeoutSeconds())
                .thenApply(StoryGenerator::parse);
    }

    private static Throwable unwrap(Throwable t) {
        Throwable cur = t;
        while (cur instanceof CompletionException && cur.getCause() != null) {
            cur = cur.getCause();
        }
        return cur;
    }

    // ---- JSON schema (the model can only answer in this shape) ---------------------------------------

    private static JsonObject buildSchema(int packLimit, Random random) {
        JsonObject props = new JsonObject();
        props.add("chapter_title", prim("string"));
        props.add("chapter_text", prim("string"));

        JsonObject npcProps = new JsonObject();
        npcProps.add("name", prim("string"));
        npcProps.add("role", prim("string"));
        npcProps.add("personality", prim("string"));
        npcProps.add("description", prim("string"));
        JsonObject lines = prim("array");
        lines.add("items", prim("string"));
        lines.addProperty("minItems", 2);
        lines.addProperty("maxItems", 3);
        npcProps.add("lines", lines);
        props.add("npc", object(npcProps));

        JsonObject rewardProps = new JsonObject();
        rewardProps.add("item", enumOf(StoryDictionary.rewardItemsForPrompt(packLimit, random)));
        rewardProps.add("count", prim("integer"));

        JsonObject questProps = new JsonObject();
        questProps.add("title", prim("string"));
        questProps.add("description", prim("string"));
        questProps.add("objective", objectiveSchema(packLimit, random));
        questProps.add("reward", object(rewardProps));
        questProps.add("thanks_line", prim("string"));
        props.add("quest", object(questProps));

        props.add("synopsis", prim("string"));
        return object(props);
    }

    /** One alternative per objective type, each with the targets that make sense for it. */
    private static JsonObject objectiveSchema(int packLimit, Random random) {
        JsonArray alternatives = new JsonArray();
        for (String type : StoryDictionary.TYPES) {
            JsonObject p = new JsonObject();
            p.add("type", enumOf(List.of(type)));
            p.add("target", enumOf(StoryDictionary.targetsForPrompt(type, packLimit, random)));
            p.add("count", prim("integer"));
            alternatives.add(object(p));
        }
        JsonObject o = new JsonObject();
        o.add("anyOf", alternatives);
        return o;
    }

    private static JsonObject object(JsonObject properties) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "object");
        o.add("properties", properties);
        JsonArray required = new JsonArray();
        for (String key : properties.keySet()) {
            required.add(key);
        }
        o.add("required", required);
        return o;
    }

    private static JsonObject prim(String type) {
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        return o;
    }

    private static JsonObject enumOf(List<String> values) {
        JsonObject o = prim("string");
        JsonArray array = new JsonArray();
        for (String v : values) {
            array.add(v);
        }
        o.add("enum", array);
        return o;
    }

    // ---- parsing and validation ------------------------------------------------------------------------

    private static Result parse(String json) {
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();

        String title = clean(str(o, "chapter_title"), 80);
        String text = clean(str(o, "chapter_text"), 2000);
        String synopsis = clean(str(o, "synopsis"), 900);
        if (text.isBlank()) {
            throw new IllegalStateException("Модель вернула пустую главу");
        }
        if (title.isBlank()) {
            title = "Без названия";
        }

        JsonObject npcObj = obj(o, "npc");
        StoryState.StoryCharacter npc = new StoryState.StoryCharacter();
        npc.name = clean(str(npcObj, "name"), 40);
        npc.role = clean(str(npcObj, "role"), 80);
        npc.personality = clean(str(npcObj, "personality"), 160);
        npc.description = clean(str(npcObj, "description"), 300);
        JsonElement linesElement = npcObj == null ? null : npcObj.get("lines");
        if (linesElement != null && linesElement.isJsonArray()) {
            for (JsonElement e : linesElement.getAsJsonArray()) {
                if (e.isJsonPrimitive() && npc.lines.size() < 3) {
                    String line = clean(e.getAsString(), 200);
                    if (!line.isBlank()) {
                        npc.lines.add(line);
                    }
                }
            }
        }
        if (npc.name.isBlank()) {
            throw new IllegalStateException("Модель не назвала персонажа");
        }

        return new Result(title, text, synopsis, npc, parseQuest(obj(o, "quest")));
    }

    private static QuestData parseQuest(JsonObject q) {
        if (q == null) {
            return null;
        }
        JsonObject objective = obj(q, "objective");
        if (objective == null) {
            return null;
        }
        StoryDictionary.Objective ob = StoryDictionary.sanitize(
                str(objective, "type"), str(objective, "target"), intOf(objective, "count"));
        if (ob == null) {
            return null;
        }
        JsonObject reward = obj(q, "reward");
        StoryDictionary.Reward rw = StoryDictionary.sanitizeReward(
                str(reward, "item"), reward == null ? 1 : intOf(reward, "count"));

        String title = clean(str(q, "title"), 60);
        if (title.isBlank()) {
            title = "Поручение";
        }
        String description = clean(str(q, "description"), 300);
        if (description.isBlank()) {
            description = "Мне нужна твоя помощь.";
        }
        return new QuestData(title, description, ob.type(), ob.target(), ob.count(),
                rw.item(), rw.count(), clean(str(q, "thanks_line"), 200));
    }

    private static JsonObject obj(JsonObject o, String key) {
        if (o == null) {
            return null;
        }
        JsonElement e = o.get(key);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
    }

    private static String str(JsonObject o, String key) {
        if (o == null) {
            return "";
        }
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    private static int intOf(JsonObject o, String key) {
        if (o == null) {
            return 1;
        }
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive()) {
            return 1;
        }
        try {
            return e.getAsInt();
        } catch (NumberFormatException ex) {
            return 1;
        }
    }

    private static String clean(String s, int max) {
        String t = s == null ? "" : s.replace('\n', ' ').replace('\r', ' ').trim();
        return t.length() <= max ? t : t.substring(0, max);
    }
}
