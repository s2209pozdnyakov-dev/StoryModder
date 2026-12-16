package com.storymodder.story;

import net.minecraft.server.level.ServerPlayer;

/**
 * Decides what a story character looks like in the world. StoryModder itself uses named villagers;
 * addon mods (for example the Easy NPC bridge) can register their own backend.
 */
public interface NpcBackend {

    /** Creates the character's body next to the player, or moves the existing one there. */
    void spawnOrMove(ServerPlayer player, StoryState.StoryCharacter npc);

    /** Optional extra: show what the character says above their head (speech bubble). */
    default void speak(ServerPlayer player, StoryState.StoryCharacter npc, String text) {
    }
}
