package dev.spotifyjukebox.mixin.client;

import dev.spotifyjukebox.client.PlaybackController;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
    @Inject(method = "levelEvent(Lnet/minecraft/world/entity/Entity;ILnet/minecraft/core/BlockPos;I)V", at = @At("HEAD"))
    private void spotifyJukebox$onLevelEvent(@Nullable Entity source, int type, BlockPos pos, int data, CallbackInfo ci) {
        PlaybackController.get().onLevelEvent(type, pos, data);
    }
}
