package com.storymodder;

import com.storymodder.command.StoryCommand;
import com.storymodder.story.StoryService;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

@EventBusSubscriber(modid = StoryModder.MODID)
public class ServerHooks {

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        StoryCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        StoryService.onServerStarted(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        StoryService.onServerStopping();
    }
}
