package com.storymodder.story;

import com.storymodder.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Tracks quest progress, talks to NPCs on behalf of the story and hands out rewards. */
public final class QuestManager {
    public static final String ACTIVE = "ACTIVE";
    public static final String READY = "READY";
    public static final String DONE = "DONE";
    public static final String ABANDONED = "ABANDONED";

    private QuestManager() {
    }

    private static StoryState state() {
        return StoryService.state();
    }

    // ---- progress hooks (called from the event listener) -----------------------------------------------

    public static void onKill(ServerPlayer player, String entityId) {
        progress(player, "kill", entityId, 1);
    }

    public static void onMine(ServerPlayer player, String blockId) {
        progress(player, "mine", StoryDictionary.stripDeepslate(blockId), 1);
    }

    public static void onPlace(ServerPlayer player, String blockId) {
        progress(player, "place", blockId, 1);
    }

    public static void onCraft(ServerPlayer player, String itemId, int count) {
        progress(player, "craft", itemId, count);
    }

    public static void onDimension(ServerPlayer player, String dimensionId) {
        progress(player, "visit_dimension", dimensionId, 1);
    }

    private static void progress(ServerPlayer player, String type, String target, int amount) {
        String uuid = player.getUUID().toString();
        for (StoryState.Quest q : state().quests) {
            if (!ACTIVE.equals(q.status) || !uuid.equals(q.playerUuid)
                    || !type.equals(q.type) || !target.equals(q.target)) {
                continue;
            }
            q.progress = Math.min(q.count, q.progress + amount);
            if (q.progress >= q.count) {
                q.status = READY;
                player.sendSystemMessage(Component.literal("Задание «" + q.title + "» выполнено! Вернись к "
                        + q.npcName + ".").withStyle(ChatFormatting.GREEN));
                StoryService.saveState();
            } else {
                player.displayClientMessage(Component.literal("Задание: "
                        + describe(q) + " (" + q.progress + "/" + q.count + ")"), true);
            }
        }
    }

    // ---- talking to NPCs ---------------------------------------------------------------------------------

    /** Returns false if this villager does not belong to the current story any more. */
    public static boolean talk(ServerPlayer player, String npcName) {
        StoryState.StoryCharacter npc = state().findCharacter(npcName);
        if (npc == null) {
            return false;
        }
        StoryState.Quest q = state().openQuestOf(player.getUUID().toString());
        if (q == null || !q.npcName.equalsIgnoreCase(npc.name)) {
            say(player, npc.name, idleLine(player, npc));
            return true;
        }

        if (READY.equals(q.status)) {
            complete(player, q, npc);
            return true;
        }
        if ("collect".equals(q.type)) {
            int have = countItems(player, q.target);
            if (have >= q.count) {
                takeItems(player, q.target, q.count);
                complete(player, q, npc);
                return true;
            }
            say(player, npc.name, q.description);
            player.sendSystemMessage(Component.literal(describe(q) + ". У тебя: " + have + ".")
                    .withStyle(ChatFormatting.YELLOW));
            return true;
        }
        say(player, npc.name, q.description);
        player.sendSystemMessage(Component.literal(describe(q) + " (" + q.progress + "/" + q.count + ")")
                .withStyle(ChatFormatting.YELLOW));
        return true;
    }

    private static String idleLine(ServerPlayer player, StoryState.StoryCharacter npc) {
        if (npc.lines.isEmpty()) {
            return "Рад тебя видеть.";
        }
        return npc.lines.get(player.getRandom().nextInt(npc.lines.size()));
    }

    private static void complete(ServerPlayer player, StoryState.Quest q, StoryState.StoryCharacter npc) {
        q.status = DONE;
        q.progress = q.count;
        say(player, npc.name, q.thanksLine.isBlank() ? "Спасибо тебе!" : q.thanksLine);
        giveReward(player, q);
        player.sendSystemMessage(Component.literal("Задание «" + q.title + "» завершено. Награда: "
                + rewardText(q) + ".").withStyle(ChatFormatting.GREEN));
        StoryService.saveState();
        if (Config.AUTO_NEXT_CHAPTER.get()) {
            StoryService.requestChapter(player, q);
        }
    }

    // ---- announcements and commands ----------------------------------------------------------------------

    public static void announce(ServerPlayer player, StoryState.Quest q) {
        player.sendSystemMessage(Component.literal("Новое задание: " + q.title).withStyle(ChatFormatting.AQUA));
        say(player, q.npcName, q.description);
        player.sendSystemMessage(Component.literal("Цель: " + describe(q)).withStyle(ChatFormatting.YELLOW));
        player.sendSystemMessage(Component.literal("Награда: " + rewardText(q)
                + ". Поговори с " + q.npcName + " (правый клик), когда будет готово.").withStyle(ChatFormatting.YELLOW));
    }

    public static void sendStatus(ServerPlayer player) {
        StoryState.Quest q = state().openQuestOf(player.getUUID().toString());
        if (q == null) {
            player.sendSystemMessage(Component.literal("Активных заданий нет. Введи /story, чтобы получить новое."));
            return;
        }
        String progressText = "collect".equals(q.type) ? "" : " (" + q.progress + "/" + q.count + ")";
        String ready = READY.equals(q.status) ? " Выполнено, вернись к " + q.npcName + "." : "";
        player.sendSystemMessage(Component.literal("Задание «" + q.title + "» от " + q.npcName + ": "
                + describe(q) + progressText + "." + ready).withStyle(ChatFormatting.YELLOW));
    }

    public static void abandon(ServerPlayer player) {
        StoryState.Quest q = state().openQuestOf(player.getUUID().toString());
        if (q == null) {
            player.sendSystemMessage(Component.literal("Активных заданий нет."));
            return;
        }
        q.status = ABANDONED;
        StoryService.saveState();
        player.sendSystemMessage(Component.literal("Задание «" + q.title + "» отменено. Введи /story, чтобы получить новое."));
    }

    /** Brings the quest giver to the player (useful if the villager got lost or killed). */
    public static void callNpc(ServerPlayer player) {
        StoryState.Quest q = state().openQuestOf(player.getUUID().toString());
        if (q == null) {
            player.sendSystemMessage(Component.literal("Активных заданий нет."));
            return;
        }
        StoryState.StoryCharacter npc = state().findCharacter(q.npcName);
        if (npc == null) {
            player.sendSystemMessage(Component.literal("Этот персонаж не найден в истории."));
            return;
        }
        NpcBackends.active().spawnOrMove(player, npc);
        StoryService.saveState();
        player.sendSystemMessage(Component.literal(npc.name + " пришёл к тебе."));
    }

    // ---- helpers -----------------------------------------------------------------------------------------

    public static String describe(StoryState.Quest q) {
        return StoryDictionary.describeObjective(q.type, q.target, q.count);
    }

    /** English description used inside the prompt for the model. */
    public static String englishObjective(StoryState.Quest q) {
        return q.type.replace('_', ' ') + " " + q.target.replace('_', ' ') + (q.count > 1 ? " x" + q.count : "");
    }

    private static String rewardText(StoryState.Quest q) {
        return StoryDictionary.ru(q.rewardItem) + " ×" + q.rewardCount + " и немного опыта";
    }

    private static void say(ServerPlayer player, String npcName, String text) {
        player.sendSystemMessage(Component.literal("<" + npcName + "> ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
        StoryState.StoryCharacter npc = state().findCharacter(npcName);
        if (npc != null) {
            try {
                NpcBackends.active().speak(player, npc, text);
            } catch (RuntimeException e) {
                // a broken addon must never break the quest dialogue
                com.storymodder.StoryModder.LOGGER.warn("NPC backend could not show the speech bubble", e);
            }
        }
    }

    private static String itemId(ItemStack stack) {
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return StoryDictionary.canonical(key.getNamespace(), key.getPath());
    }

    /** Resource location of a canonical id (vanilla ids have no namespace). */
    private static ResourceLocation location(String id) {
        return ResourceLocation.fromNamespaceAndPath(StoryDictionary.namespaceOf(id), StoryDictionary.pathOf(id));
    }

    private static int countItems(ServerPlayer player, String itemId) {
        Inventory inv = player.getInventory();
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && itemId(stack).equals(itemId)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static void takeItems(ServerPlayer player, String itemId, int amount) {
        Inventory inv = player.getInventory();
        int need = amount;
        for (int i = 0; i < inv.getContainerSize() && need > 0; i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && itemId(stack).equals(itemId)) {
                int take = Math.min(need, stack.getCount());
                stack.shrink(take);
                need -= take;
            }
        }
    }

    private static void giveReward(ServerPlayer player, StoryState.Quest q) {
        Item item = BuiltInRegistries.ITEM.get(location(q.rewardItem));
        if (item != Items.AIR) {
            ItemStack stack = new ItemStack(item, q.rewardCount);
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
        }
        player.giveExperiencePoints(25);
    }
}
