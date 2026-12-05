package dev.spotifyjukebox.mixin.client;

import dev.spotifyjukebox.client.PlaybackController;
import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** In global mode, Minecraft's own background music stays quiet while Spotify plays. */
@Mixin(MusicManager.class)
public abstract class MusicManagerMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void spotifyJukebox$muteVanillaMusic(CallbackInfo ci) {
        if (PlaybackController.get().shouldMuteVanillaMusic()) ci.cancel();
    }
}
