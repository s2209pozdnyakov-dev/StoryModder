package com.storymodder.story;

import com.storymodder.Config;
import com.storymodder.StoryModder;

import java.util.LinkedHashMap;
import java.util.Map;

/** Registry of NPC backends. Addons call {@link #register(String, NpcBackend)} while the mod loads. */
public final class NpcBackends {
    private static final NpcBackend DEFAULT = new VillagerBackend();
    private static final Map<String, NpcBackend> ADDONS = new LinkedHashMap<>();

    private NpcBackends() {
    }

    public static synchronized void register(String id, NpcBackend backend) {
        ADDONS.put(id, backend);
        StoryModder.LOGGER.info("NPC backend registered: {}", id);
    }

    /**
     * Config value npcBackend: "auto" = first addon backend if there is one, otherwise villagers;
     * "villager" = always villagers; any other value = the addon backend with that id.
     */
    public static synchronized NpcBackend active() {
        String choice = Config.NPC_BACKEND.get().trim().toLowerCase();
        if (choice.equals("villager")) {
            return DEFAULT;
        }
        if (!choice.equals("auto") && ADDONS.containsKey(choice)) {
            return ADDONS.get(choice);
        }
        if (choice.equals("auto") && !ADDONS.isEmpty()) {
            return ADDONS.values().iterator().next();
        }
        return DEFAULT;
    }

    public static NpcBackend fallback() {
        return DEFAULT;
    }
}
