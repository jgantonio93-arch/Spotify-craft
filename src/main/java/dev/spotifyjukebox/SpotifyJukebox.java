package dev.spotifyjukebox;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;

public class SpotifyJukebox implements ModInitializer {
    public static final String MOD_ID = "spotify_jukebox";

    @Override
    public void onInitialize() {
        ModItems.init();
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> SpotifyCommand.register(dispatcher));
    }
}
