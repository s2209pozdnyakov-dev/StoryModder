package com.storymodder.command;

import com.mojang.brigadier.CommandDispatcher;
import com.storymodder.story.QuestManager;
import com.storymodder.story.StoryService;
import com.storymodder.story.StoryState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class StoryCommand {
    private StoryCommand() {
    }

    /** Operators, or the owner of a single-player world (even without cheats). */
    private static boolean canManage(CommandSourceStack source) {
        return source.hasPermission(2) || source.getServer().isSingleplayer();
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("story")
                // /story -> write the next chapter (with a new character and quest)
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    StoryService.requestChapter(player, null);
                    return 1;
                })
                // /story install -> download and set up the AI (needs internet only for this)
                .then(Commands.literal("install").requires(StoryCommand::canManage).executes(ctx -> {
                    StoryService.installAi(ctx.getSource().getPlayerOrException());
                    return 1;
                }))
                // /story quests -> current quest
                .then(Commands.literal("quests").executes(ctx -> {
                    QuestManager.sendStatus(ctx.getSource().getPlayerOrException());
                    return 1;
                }))
                // /story abandon -> cancel the current quest
                .then(Commands.literal("abandon").executes(ctx -> {
                    QuestManager.abandon(ctx.getSource().getPlayerOrException());
                    return 1;
                }))
                // /story call -> bring the quest giver to you
                .then(Commands.literal("call").executes(ctx -> {
                    QuestManager.callNpc(ctx.getSource().getPlayerOrException());
                    return 1;
                }))
                // /story packs -> content packs (other mods) that are loaded
                .then(Commands.literal("packs").executes(ctx -> {
                    java.util.List<String> report = StoryService.packReport();
                    String text = report.isEmpty()
                            ? "Пакетов нет. Положи файлы .json в папку " + StoryService.packsDir() + " и введи /story reload."
                            : "Пакеты контента:\n" + String.join("\n", report);
                    ctx.getSource().sendSuccess(() -> Component.literal(text), false);
                    return 1;
                }))
                // /story reload -> read the pack files again (operators only)
                .then(Commands.literal("reload").requires(StoryCommand::canManage).executes(ctx -> {
                    StoryService.reloadPacks();
                    ctx.getSource().sendSuccess(() -> Component.literal(
                            "Пакеты перечитаны. Подробности: /story packs"), true);
                    return 1;
                }))
                // /story log -> show what the mod has collected so far (works without AI)
                .then(Commands.literal("log").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    String text = StoryService.tracker().peek(player);
                    ctx.getSource().sendSuccess(() -> Component.literal(
                            text == null ? "Пока ничего не записано." : "Собранные события:\n" + text), false);
                    return 1;
                }))
                // /story status -> state of the AI and the story
                .then(Commands.literal("status").executes(ctx -> {
                    StoryState s = StoryService.state();
                    ctx.getSource().sendSuccess(() -> Component.literal(
                            StoryService.llama().statusMessage()
                                    + "\nГлав: " + s.chapters.size() + ", персонажей: " + s.characters.size()
                                    + ", заданий: " + s.quests.size()), false);
                    return 1;
                }))
                // /story characters -> list of characters
                .then(Commands.literal("characters").executes(ctx -> {
                    StoryState s = StoryService.state();
                    StringBuilder sb = new StringBuilder();
                    if (s.characters.isEmpty()) {
                        sb.append("Персонажей пока нет.");
                    } else {
                        sb.append("Персонажи:");
                        for (StoryState.StoryCharacter c : s.characters) {
                            sb.append("\n- ").append(c.name).append(" (").append(c.role).append("): ").append(c.description);
                        }
                    }
                    ctx.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
                    return 1;
                }))
                // /story reset -> start a new story in this world (operators only)
                .then(Commands.literal("reset").requires(StoryCommand::canManage).executes(ctx -> {
                    StoryService.resetStory();
                    ctx.getSource().sendSuccess(() -> Component.literal("История начата заново."), true);
                    return 1;
                })));
    }
}
