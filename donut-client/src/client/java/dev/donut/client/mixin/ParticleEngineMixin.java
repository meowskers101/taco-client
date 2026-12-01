package dev.donut.client.mixin;

import dev.donut.client.perf.PerformanceController;
import java.util.Queue;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Caps a single tick's queued particle burst so farms and rain stop costing frames. */
@Mixin(ParticleEngine.class)
abstract class ParticleEngineMixin {
    @Shadow @Final private Queue<Particle> particlesToAdd;

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void donut$capParticleBurst(Particle particle, CallbackInfo ci) {
        int budget = PerformanceController.particleBudget();
        if (budget > 0 && particlesToAdd.size() >= budget) ci.cancel();
    }
}
