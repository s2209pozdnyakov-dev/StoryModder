# 📖 StoryModder

> ⚠️ **Note: This is the very first build (early release).** Core features are functional, though minor bugs or rough edges may occur as development continues.

**An autonomous AI Game Master & RPG generator for Minecraft 1.21.1 (NeoForge).**

**StoryModder** turns regular survival into a living, evolving RPG campaign. Instead of acting as a passive chatbot, the mod acts as an active Dungeon Master: it observes your actions, biome, and progression to write an ongoing chronicle in books, generate dynamic quests, spawn custom NPCs, and shape the world around you in real time.

---

## ✨ Key Features

* **🚀 One-Click Built-in AI Setup (`AiInstaller`):** No manual server configuration or external Python dependencies required. Run `/story install` in-game, and the mod automatically downloads `llama.cpp` and a compatible local LLM (`.gguf`).
* **📚 Living Chronicle Books:** Tracks your journey, remembers recurring characters, and compiles new chapters into physical in-game books.
* **⚔️ Dynamic Quests (`QuestManager`):** Generates procedural quests tied to the story, tracks objectives, and rewards completion.
* **🎭 Custom Story NPCs (`NpcSpawner`):** Spawns unique quest-givers and characters with custom names, roles, and gear that react to the player.
* **🧩 Content Packs & Mod Support (`ContentPacks`):** Easily teach the AI about blocks, items, and entities from other mods using simple JSON files (an example pack for **Create** is included in `examples/storymodder-pack-create.json`).
* **🔒 100% Local & Free:** Runs completely offline on your hardware after initial setup—no API keys, subscriptions, or cloud latency.

---

## 📦 Installation

1. Install **Minecraft 1.21.1** with the **NeoForge** mod loader.
2. Download the latest `storymodder-x.x.x.jar` from the [Releases](../../releases) page and place it in your `mods` folder.
3. Launch the game and enter a world.
4. Run **`/story install`** in the chat. The mod will automatically download and configure the local AI engine and model inside `.minecraft/storymodder/`.
5. Check the setup progress anytime with **`/story status`**.

> **System Requirements:** At least 8 GB of system RAM is recommended. A GPU with Vulkan support (4–6+ GB VRAM) provides the fastest generation, though CPU-only execution is also supported.

---

## 🎮 In-Game Commands

Commands marked with **[Admin]** require Server Operator permissions (OP level 2) or being the owner of a single-player world (works even with cheats disabled).

| Command | Access | Description |
| :--- | :---: | :--- |
| `/story` | Everyone | Generate the next story chapter, spawn a character, and trigger a new quest |
| `/story install` | **[Admin]** | Download and set up the local AI server and model (requires internet once) |
| `/story status` | Everyone | Check the local AI server state and view total chapters, characters, and quests |
| `/story quests` | Everyone | View your currently active quest and objectives |
| `/story call` | Everyone | Teleport/summon the current quest-giver NPC directly to your location |
| `/story abandon` | Everyone | Cancel and abandon your current active quest |
| `/story characters` | Everyone | List all known story characters, their roles, and descriptions |
| `/story log` | Everyone | Preview the recent player actions tracked so far (works even without AI running) |
| `/story packs` | Everyone | List all currently loaded custom JSON content packs |
| `/story reload` | **[Admin]** | Reload `.json` content pack files from disk without restarting the server |
| `/story reset` | **[Admin]** | Wipe the current story, characters, and quests to start fresh in this world |

---

## 🧩 Adding Content Packs (Mod Integration)

You can expand the AI's vocabulary so it incorporates items, blocks, and mobs from your favorite mods:
1. Navigate to your `.minecraft/storymodder/packs/` directory.
2. Drop any custom `.json` pack files into the folder.
3. Run **`/story reload`** in-game and verify with **`/story packs`**.

See `examples/storymodder-pack-create.json` for a ready-to-use template built for the **Create** mod.

---

## 🛠️ Building from Source

### Local Build
Requires **Java 21**:
```bash
./gradlew build
```
The compiled `.jar` will be output to `build/libs/`.

### Online Build via GitHub Actions
This repository includes a pre-configured GitHub Actions workflow (`.github/workflows/build.yml`). Pushing changes or triggering the workflow manually under the **Actions** tab automatically compiles the mod and uploads the `.jar` as a build artifact.

---

## 📄 License

Distributed under the license specified in `TEMPLATE_LICENSE.txt`.
