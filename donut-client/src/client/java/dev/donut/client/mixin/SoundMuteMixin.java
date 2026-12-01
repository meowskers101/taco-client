package dev.donut.client.mixin;

import dev.donut.client.sound.SoundMute;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Drops client-side sounds as they are dispatched while the builder asks for silence. Deliberately not
 * done through the master volume option: that writes to options.txt, so an interrupted build would
 * leave the player's saved volume at zero.
 */
@Mixin(ClientLevel.class)
abstract class SoundMuteMixin {
    @Inject(method = "playLocalSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZ)V", at = @At("HEAD"), cancellable = true)
    private void donut$muteDispatch(double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch, boolean delay, CallbackInfo ci) {
        if (SoundMute.muted()) ci.cancel();
    }
    @Inject(method = "playLocalSound(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FF)V", at = @At("HEAD"), cancellable = true)
    private void donut$muteEntity(Entity entity, SoundEvent sound, SoundSource source, float volume, float pitch, CallbackInfo ci) {
        if (SoundMute.muted()) ci.cancel();
    }
    @Inject(method = "playPlayerSound", at = @At("HEAD"), cancellable = true)
    private void donut$mutePlayer(SoundEvent sound, SoundSource source, float volume, float pitch, CallbackInfo ci) {
        if (SoundMute.muted()) ci.cancel();
    }
}
