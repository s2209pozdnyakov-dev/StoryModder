package com.storymodder.story;

import com.storymodder.StoryModder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Makes story villagers talkable (instead of opening a trade screen) and removes stale duplicates. */
@EventBusSubscriber(modid = StoryModder.MODID)
public class NpcListener {

    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Entity target = event.getTarget();
        String npcName = target.getPersistentData().getString(NpcSpawner.TAG);
        if (npcName.isEmpty()) {
            StoryState.StoryCharacter byBody = StoryService.state().findCharacterByEntity(target.getUUID().toString());
            if (byBody == null) {
                return;
            }
            npcName = byBody.name;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!QuestManager.talk(player, npcName)) {
            // The story was reset: this villager is a leftover.
            target.discard();
        }
    }

    /** If an old villager of a character shows up (for example from an unloaded chunk), remove it. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        Entity entity = event.getEntity();
        if (!(entity instanceof Villager)) {
            return;
        }
        String npcName = entity.getPersistentData().getString(NpcSpawner.TAG);
        if (npcName.isEmpty()) {
            return;
        }
        StoryState.StoryCharacter npc = StoryService.state().findCharacter(npcName);
        if (npc != null && !npc.entityUuid.isEmpty() && !entity.getUUID().toString().equals(npc.entityUuid)) {
            event.setCanceled(true);
        }
    }
}
