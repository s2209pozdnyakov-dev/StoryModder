package com.storymodder;

import net.neoforged.neoforge.common.ModConfigSpec;

public class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue AUTO_START_LLAMA = BUILDER
            .comment("Start llama-server automatically when a world / server starts.")
            .define("autoStartLlama", true);

    public static final ModConfigSpec.ConfigValue<String> LLAMA_SERVER_PATH = BUILDER
            .comment("Path to the llama-server executable. Relative paths are relative to the game directory.",
                    "On Windows '.exe' is added automatically if the file is not found.")
            .define("llamaServerPath", "storymodder/llama/llama-server");

    public static final ModConfigSpec.ConfigValue<String> MODEL_PATH = BUILDER
            .comment("Path to the GGUF model file. Relative paths are relative to the game directory.")
            .define("modelPath", "storymodder/model.gguf");

    public static final ModConfigSpec.IntValue PORT = BUILDER
            .comment("Local port for llama-server (only 127.0.0.1 is used, nothing leaves your computer).")
            .defineInRange("port", 8765, 1024, 65535);

    public static final ModConfigSpec.IntValue GPU_LAYERS = BUILDER
            .comment("How many model layers to put on the GPU (-ngl). 99 = everything, 0 = CPU only.",
                    "If Minecraft starts to lag, lower this or set 0.")
            .defineInRange("gpuLayers", 99, 0, 999);

    public static final ModConfigSpec.IntValue CONTEXT_SIZE = BUILDER
            .comment("Context size in tokens (-c). 4096 is enough for the default prompts.")
            .defineInRange("contextSize", 4096, 1024, 32768);

    public static final ModConfigSpec.IntValue MAX_TOKENS = BUILDER
            .comment("Maximum number of tokens the model may generate per chapter (chapter + character + quest).",
                    "If you see 'answer truncated' errors, increase this (and contextSize).")
            .defineInRange("maxTokens", 1400, 200, 6000);

    public static final ModConfigSpec.DoubleValue TEMPERATURE = BUILDER
            .comment("Creativity of the model. Small models usually work best around 0.7 - 0.9.")
            .defineInRange("temperature", 0.8, 0.0, 2.0);

    public static final ModConfigSpec.ConfigValue<String> LANGUAGE = BUILDER
            .comment("Language the story is written in (in English), e.g. Russian, English.")
            .define("language", "Russian");

    public static final ModConfigSpec.IntValue STARTUP_TIMEOUT_SECONDS = BUILDER
            .comment("How long to wait for llama-server to load the model.")
            .defineInRange("startupTimeoutSeconds", 180, 10, 1800);

    public static final ModConfigSpec.IntValue REQUEST_TIMEOUT_SECONDS = BUILDER
            .comment("How long to wait for one chapter to be generated.")
            .defineInRange("requestTimeoutSeconds", 300, 30, 3600);

    public static final ModConfigSpec.BooleanValue TRACK_CHAT = BUILDER
            .comment("Include what the player writes in chat in the story context.")
            .define("trackChat", true);

    public static final ModConfigSpec.IntValue MAX_NOTABLE_EVENTS = BUILDER
            .comment("How many notable events (chat messages, deaths, advancements...) to remember between chapters.")
            .defineInRange("maxNotableEvents", 40, 5, 500);

    public static final ModConfigSpec.BooleanValue AUTO_NEXT_CHAPTER = BUILDER
            .comment("After a quest is completed, write the next chapter (with a new quest) in the background.")
            .define("autoNextChapter", true);

    public static final ModConfigSpec.BooleanValue GIVE_BOOKS = BUILDER
            .comment("Give the player a written book with every new chapter.")
            .define("giveBooks", true);

    public static final ModConfigSpec.ConfigValue<String> NPC_BACKEND = BUILDER
            .comment("How story characters look in the world.",
                    "auto = use an addon (for example the Easy NPC bridge) if installed, otherwise villagers;",
                    "villager = always named villagers; or the id of an addon backend, e.g. easy_npc.")
            .define("npcBackend", "auto");

    public static final ModConfigSpec.IntValue PACK_TARGETS_PER_REQUEST = BUILDER
            .comment("How many entries of content packs (other mods) the AI is offered per quest list in one request.",
                    "Small models work better with short lists; the choice changes every time.")
            .defineInRange("packTargetsPerRequest", 12, 0, 60);

    public static final ModConfigSpec.ConfigValue<String> LLAMA_DOWNLOAD_URL = BUILDER
            .comment("Where /story install downloads the llama.cpp program from (Windows, Vulkan build, a .zip file).")
            .define("llamaDownloadUrl", "https://github.com/ggml-org/llama.cpp/releases/download/b12973/llama-b12973-bin-win-vulkan-x64.zip");

    public static final ModConfigSpec.ConfigValue<String> MODEL_DOWNLOAD_URL = BUILDER
            .comment("Where /story install downloads the model (.gguf file) from.")
            .define("modelDownloadUrl", "https://huggingface.co/Qwen/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf");

    public static final ModConfigSpec SPEC = BUILDER.build();
}
