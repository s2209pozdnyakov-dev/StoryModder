package com.storymodder.story;

import com.storymodder.Config;
import com.storymodder.StoryModder;
import com.storymodder.activity.ActivityTracker;
import com.storymodder.llm.AiInstaller;
import com.storymodder.llm.LlamaServerManager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Glue between the game, the activity tracker, the local AI, quests and the persisted story. */
public final class StoryService {
    private static final ActivityTracker TRACKER = new ActivityTracker();
    private static final LlamaServerManager LLAMA = new LlamaServerManager();
    private static final AtomicBoolean BUSY = new AtomicBoolean(false);

    private static volatile StoryState state = new StoryState();
    private static volatile Path stateFile;
    private static volatile List<String> packReport = List.of();

    private StoryService() {
    }

    public static ActivityTracker tracker() {
        return TRACKER;
    }

    public static LlamaServerManager llama() {
        return LLAMA;
    }

    public static StoryState state() {
        return state;
    }

    public static Path packsDir() {
        return FMLPaths.GAMEDIR.get().resolve("storymodder").resolve("packs");
    }

    /** What the last (re)load of the content packs found, one line per pack. */
    public static List<String> packReport() {
        return packReport;
    }

    /** Reads all pack files from .minecraft/storymodder/packs. Safe to call any time on the server thread. */
    public static void reloadPacks() {
        Path dir = packsDir();
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            StoryModder.LOGGER.warn("Could not create the packs folder {}", dir, e);
        }
        ContentPacks.Result result = ContentPacks.loadAll(dir, ModList.get()::isLoaded, StoryService::existsInGame);
        StoryDictionary.setPacks(result.packs());
        packReport = result.report();
        for (String line : packReport) {
            StoryModder.LOGGER.info("Content pack: {}", line);
        }
    }

    private static boolean existsInGame(String kind, String id) {
        ResourceLocation location = ResourceLocation.fromNamespaceAndPath(
                StoryDictionary.namespaceOf(id), StoryDictionary.pathOf(id));
        return switch (kind) {
            case "item" -> BuiltInRegistries.ITEM.containsKey(location);
            case "block" -> BuiltInRegistries.BLOCK.containsKey(location);
            default -> BuiltInRegistries.ENTITY_TYPE.containsKey(location);
        };
    }

    /** /story install: downloads the llama.cpp program and the model, then starts the AI. */
    public static void installAi(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        Consumer<String> say = text -> server.execute(() -> player.sendSystemMessage(Component.literal(text)));
        AiInstaller.Settings settings = new AiInstaller.Settings(
                Config.LLAMA_DOWNLOAD_URL.get(),
                Config.MODEL_DOWNLOAD_URL.get(),
                LlamaServerManager.resolveExecutable(Config.LLAMA_SERVER_PATH.get()),
                LlamaServerManager.resolve(Config.MODEL_PATH.get()),
                System.getProperty("os.name", "").toLowerCase().contains("win"));
        AiInstaller.install(settings, say, () -> server.execute(LLAMA::startAsync));
    }

    /** Tells a joining player how to get the AI if it is not installed yet. */
    public static void hintIfAiMissing(ServerPlayer player) {
        if (LLAMA.state() == LlamaServerManager.State.FAILED && LLAMA.needsInstall() && !AiInstaller.isRunning()) {
            player.sendSystemMessage(Component.literal(
                    "StoryModder: ИИ ещё не установлен. Введи /story install, и мод сам скачает всё нужное (около 2,5 ГБ, один раз)."));
        }
    }

    public static void saveState() {
        state.save(stateFile);
    }

    // ---- lifecycle -------------------------------------------------------------------------------

    public static void onServerStarted(MinecraftServer server) {
        stateFile = server.getWorldPath(LevelResource.ROOT).resolve("storymodder_story.json");
        state = StoryState.load(stateFile);
        TRACKER.clear();
        reloadPacks();
        StoryModder.LOGGER.info("Story loaded: {} chapters, {} characters, {} quests",
                state.chapters.size(), state.characters.size(), state.quests.size());
        if (Config.AUTO_START_LLAMA.get()) {
            LLAMA.startAsync();
        }
    }

    public static void onServerStopping() {
        saveState();
        LLAMA.stop();
    }

    public static void resetStory() {
        state = new StoryState();
        saveState();
    }

    // ---- chapter generation ----------------------------------------------------------------------

    /**
     * Writes the next chapter (with a character and a quest).
     * completed is the quest the player has just finished (automatic continuation), or null for a manual /story.
     */
    public static void requestChapter(ServerPlayer player, StoryState.Quest completed) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        final boolean auto = completed != null;
        final UUID id = player.getUUID();

        if (!auto && state.openQuestOf(id.toString()) != null) {
            player.sendSystemMessage(Component.literal("Сначала закончи текущее задание или отмени его командой /story abandon."));
            QuestManager.sendStatus(player);
            return;
        }
        if (!LLAMA.isReady()) {
            player.sendSystemMessage(Component.literal(LLAMA.statusMessage()));
            if (LLAMA.state() == LlamaServerManager.State.STOPPED || LLAMA.state() == LlamaServerManager.State.FAILED) {
                player.sendSystemMessage(Component.literal("Пробую запустить ИИ ещё раз, повтори /story через минуту."));
                LLAMA.startAsync();
            }
            return;
        }
        if (!BUSY.compareAndSet(false, true)) {
            if (!auto) {
                player.sendSystemMessage(Component.literal("Глава уже пишется, подожди."));
            }
            return;
        }

        final ActivityTracker.PlayerActivity activity = TRACKER.take(id);
        final boolean hasActivity = activity != null && !activity.isEmpty();
        if (!hasActivity && !auto) {
            BUSY.set(false);
            player.sendSystemMessage(Component.literal("Пока слишком мало событий для новой главы. Поиграй ещё немного."));
            return;
        }

        final String playerName = player.getGameProfile().getName();
        StringBuilder text = new StringBuilder();
        if (hasActivity) {
            text.append(activity.render(ActivityTracker.dayOf(player)));
        }
        if (auto) {
            text.append("The protagonist just completed a quest: \"").append(completed.title)
                    .append("\" (").append(QuestManager.englishObjective(completed))
                    .append(") for ").append(completed.npcName).append(".\n");
        }
        final StoryGenerator.Request request = StoryGenerator.buildRequest(state, playerName, text.toString());

        player.sendSystemMessage(Component.literal(auto
                ? "Рассказчик пишет продолжение истории..."
                : "Пишу следующую главу..."));

        StoryGenerator.generate(request).whenComplete((result, error) -> server.execute(() -> {
            try {
                if (error != null) {
                    if (hasActivity) {
                        TRACKER.giveBack(id, activity);
                    }
                    StoryModder.LOGGER.error("Chapter generation failed", error);
                    player.sendSystemMessage(Component.literal("Не получилось написать главу: " + rootMessage(error)
                            + ". Попробуй /story ещё раз."));
                    return;
                }
                applyResult(player, playerName, result);
            } catch (RuntimeException e) {
                StoryModder.LOGGER.error("Could not apply the generated chapter", e);
                player.sendSystemMessage(Component.literal("Ошибка при добавлении главы: " + e.getMessage()));
            } finally {
                BUSY.set(false);
            }
        }));
    }

    private static void applyResult(ServerPlayer player, String playerName, StoryGenerator.Result result) {
        StoryState s = state;

        StoryState.Chapter chapter = new StoryState.Chapter();
        chapter.number = s.chapters.size() + 1;
        chapter.title = result.title();
        chapter.text = result.text();
        chapter.player = playerName;
        s.chapters.add(chapter);

        if (!result.synopsis().isBlank()) {
            s.synopsis = result.synopsis();
        }

        // The quest giver: a known character is reused (with fresh lines), a new one joins the cast.
        StoryState.StoryCharacter npc = s.findCharacter(result.npc().name);
        if (npc == null) {
            npc = result.npc();
            s.characters.add(npc);
        } else if (!result.npc().lines.isEmpty()) {
            npc.lines = result.npc().lines;
        }

        StoryState.Quest quest = null;
        StoryGenerator.QuestData data = result.quest();
        if (data != null) {
            quest = new StoryState.Quest();
            quest.id = UUID.randomUUID().toString();
            quest.playerUuid = player.getUUID().toString();
            quest.playerName = playerName;
            quest.npcName = npc.name;
            quest.title = data.title();
            quest.description = data.description();
            quest.type = data.type();
            quest.target = data.target();
            quest.count = data.count();
            quest.rewardItem = data.rewardItem();
            quest.rewardCount = data.rewardCount();
            quest.thanksLine = data.thanksLine();
            quest.chapter = chapter.number;
            s.quests.add(quest);
        }

        NpcBackends.active().spawnOrMove(player, npc);
        s.save(stateFile);

        boolean book = Config.GIVE_BOOKS.get();
        if (book) {
            ItemStack stack = BookFactory.create(chapter.number, chapter.title, playerName, chapter.text);
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
        }
        player.sendSystemMessage(Component.literal("Новая глава: «" + chapter.title + "»."
                + (book ? " Книга лежит в инвентаре." : "")));
        player.sendSystemMessage(Component.literal("Рядом появился " + npc.name + " (" + npc.role + ")."));
        if (quest != null) {
            QuestManager.announce(player, quest);
        }
    }

    private static String rootMessage(Throwable t) {
        Throwable cur = t;
        while ((cur instanceof CompletionException || cur instanceof ExecutionException) && cur.getCause() != null) {
            cur = cur.getCause();
        }
        return cur.getMessage() != null ? cur.getMessage() : cur.getClass().getSimpleName();
    }
}
