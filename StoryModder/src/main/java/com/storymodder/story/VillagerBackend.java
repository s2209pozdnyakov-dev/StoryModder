package com.storymodder.story;

import net.minecraft.server.level.ServerPlayer;

/** The built-in backend: named, harmless villagers. */
public final class VillagerBackend implements NpcBackend {
    @Override
    public void spawnOrMove(ServerPlayer player, StoryState.StoryCharacter npc) {
        NpcSpawner.spawnOrMove(player, npc);
    }
}
