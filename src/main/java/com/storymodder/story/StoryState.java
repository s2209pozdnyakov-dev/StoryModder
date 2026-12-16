package com.storymodder.story;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.storymodder.StoryModder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The persistent story of one world: synopsis, cast, chapters and quests. */
public class StoryState {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public String synopsis = "";
    public List<StoryCharacter> characters = new ArrayList<>();
    public List<Chapter> chapters = new ArrayList<>();
    public List<Quest> quests = new ArrayList<>();

    public static class StoryCharacter {
        public String name = "";
        public String role = "";
        public String personality = "";
        public String description = "";
        /** What the character says when the player talks to them without an open quest. */
        public List<String> lines = new ArrayList<>();
        /** UUID of the villager entity that represents this character in the world. */
        public String entityUuid = "";
    }

    public static class Chapter {
        public int number;
        public String title = "";
        public String text = "";
        public String player = "";
    }

    public static class Quest {
        public String id = "";
        public String playerUuid = "";
        public String playerName = "";
        public String npcName = "";
        public String title = "";
        public String description = "";
        /** collect | kill | mine | craft | visit_dimension */
        public String type = "";
        public String target = "";
        public int count = 1;
        public int progress = 0;
        public String rewardItem = "bread";
        public int rewardCount = 1;
        public String thanksLine = "";
        /** ACTIVE | READY | DONE | ABANDONED */
        public String status = "ACTIVE";
        public int chapter;
    }

    public StoryCharacter findCharacter(String name) {
        if (name == null) {
            return null;
        }
        for (StoryCharacter c : characters) {
            if (c.name.equalsIgnoreCase(name.trim())) {
                return c;
            }
        }
        return null;
    }

    /** The character whose body (entity) has this uuid, or null. */
    public StoryCharacter findCharacterByEntity(String entityUuid) {
        if (entityUuid == null || entityUuid.isEmpty()) {
            return null;
        }
        for (StoryCharacter c : characters) {
            if (entityUuid.equals(c.entityUuid)) {
                return c;
            }
        }
        return null;
    }

    /** The first quest of the player that is still open (active or ready to be handed in). */
    public Quest openQuestOf(String playerUuid) {
        for (Quest q : quests) {
            if (playerUuid.equals(q.playerUuid) && ("ACTIVE".equals(q.status) || "READY".equals(q.status))) {
                return q;
            }
        }
        return null;
    }

    public static StoryState load(Path file) {
        if (Files.isRegularFile(file)) {
            try {
                StoryState loaded = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), StoryState.class);
                if (loaded != null) {
                    loaded.normalize();
                    return loaded;
                }
            } catch (Exception e) {
                StoryModder.LOGGER.error("Could not read story file {}", file, e);
            }
        }
        return new StoryState();
    }

    /** Files written by older versions may miss fields. */
    private void normalize() {
        if (synopsis == null) synopsis = "";
        if (characters == null) characters = new ArrayList<>();
        if (chapters == null) chapters = new ArrayList<>();
        if (quests == null) quests = new ArrayList<>();
        for (StoryCharacter c : characters) {
            if (c.name == null) c.name = "";
            if (c.role == null) c.role = "";
            if (c.personality == null) c.personality = "";
            if (c.description == null) c.description = "";
            if (c.lines == null) c.lines = new ArrayList<>();
            if (c.entityUuid == null) c.entityUuid = "";
        }
    }

    public void save(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (IOException e) {
            StoryModder.LOGGER.error("Could not save story file {}", file, e);
        }
    }
}
