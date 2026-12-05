package dev.spotifyjukebox.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.spotifyjukebox.ModItems;
import dev.spotifyjukebox.client.hud.NowPlaying;
import dev.spotifyjukebox.client.hud.NowPlayingHud;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public class SpotifyJukeboxClient implements ClientModInitializer {
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(ModItems.id("main"));
    public static KeyMapping openKey;

    @Override
    public void onInitializeClient() {
        openKey = KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.spotify_jukebox.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, CATEGORY));

        PlaybackController controller = PlaybackController.get();
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.consumeClick()) client.setScreen(new SpotifyScreen(client.screen));
            controller.tick(client);
            NowPlaying.get().tick(client);
        });
        HudElementRegistry.addLast(ModItems.id("now_playing"), new NowPlayingHud());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> controller.onDisconnect());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> controller.onGameClosing());

        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            if (!stack.is(ModItems.SPOTIFY_DISC)) return;
            if (ModItems.uriOf(stack).isEmpty())
                lines.add(Component.translatable("tooltip.spotify_jukebox.empty").withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("tooltip.spotify_jukebox.howto").withStyle(ChatFormatting.DARK_GRAY));
        });
    }
}
