package com.storymodder.activity;

import com.storymodder.Config;
import com.storymodder.StoryModder;
import com.storymodder.story.QuestManager;
import com.storymodder.story.StoryDictionary;
import com.storymodder.story.StoryService;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Turns game events into entries of the {@link ActivityTracker} and quest progress. Server side only.
 * Fake players (used by machines of other mods, for example deployers) are ignored on purpose.
 */
@EventBusSubscriber(modid = StoryModder.MODID)
public class ActivityListener {

    private static boolean isReal(Entity entity) {
        return entity instanceof ServerPlayer && !(entity instanceof FakePlayer);
    }

    private static String id(ResourceLocation key) {
        return StoryDictionary.canonical(key.getNamespace(), key.getPath());
    }

    @SubscribeEvent
    public static void onChat(ServerChatEvent event) {
        if (!Config.TRACK_CHAT.get() || !isReal(event.getPlayer())) {
            return;
        }
        StoryService.tracker().chat(event.getPlayer(), event.getRawText());
    }

    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (isReal(event.getPlayer())) {
            ServerPlayer player = (ServerPlayer) event.getPlayer();
            String id = id(BuiltInRegistries.BLOCK.getKey(event.getState().getBlock()));
            StoryService.tracker().mined(player, id);
            QuestManager.onMine(player, id);
        }
    }

    @SubscribeEvent
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (isReal(event.getEntity())) {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            String id = id(BuiltInRegistries.BLOCK.getKey(event.getPlacedBlock().getBlock()));
            StoryService.tracker().placed(player, id);
            QuestManager.onPlace(player, id);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        DamageSource source = event.getSource();
        Entity attacker = source.getEntity();
        if (isReal(event.getEntity())) {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            String cause = attacker != null
                    ? "killed by " + id(BuiltInRegistries.ENTITY_TYPE.getKey(attacker.getType()))
                    : source.getMsgId();
            StoryService.tracker().died(player, cause);
        } else if (isReal(attacker)) {
            ServerPlayer killer = (ServerPlayer) attacker;
            String id = id(BuiltInRegistries.ENTITY_TYPE.getKey(event.getEntity().getType()));
            StoryService.tracker().killed(killer, id);
            QuestManager.onKill(killer, id);
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (isReal(event.getEntity())) {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            String dimension = event.getTo().location().getPath();
            StoryService.tracker().changedDimension(player, dimension);
            QuestManager.onDimension(player, dimension);
        }
    }

    @SubscribeEvent
    public static void onCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (isReal(event.getEntity())) {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            ItemStack stack = event.getCrafting();
            String id = id(BuiltInRegistries.ITEM.getKey(stack.getItem()));
            StoryService.tracker().crafted(player, id, stack.getCount());
            QuestManager.onCraft(player, id, stack.getCount());
        }
    }

    @SubscribeEvent
    public static void onAdvancement(AdvancementEvent.AdvancementEarnEvent event) {
        if (isReal(event.getEntity())) {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            event.getAdvancement().value().display().ifPresent(display -> {
                if (display.shouldAnnounceChat()) {
                    StoryService.tracker().advancement(player, display.getTitle().getString());
                }
            });
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (isReal(event.getEntity())) {
            StoryService.tracker().joined((ServerPlayer) event.getEntity());
            StoryService.hintIfAiMissing((ServerPlayer) event.getEntity());
        }
    }
}
