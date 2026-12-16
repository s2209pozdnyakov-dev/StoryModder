package com.storymodder;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(StoryModder.MODID)
public class StoryModder {
    public static final String MODID = "storymodder";
    public static final Logger LOGGER = LogUtils.getLogger();

    public StoryModder(IEventBus modEventBus, ModContainer modContainer) {
        // Creates config/storymodder-common.toml
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        LOGGER.info("StoryModder loaded");
    }
}
