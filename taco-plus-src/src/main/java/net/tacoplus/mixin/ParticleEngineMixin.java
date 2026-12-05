package net.tacoplus.mixin;

import java.util.Map;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.ParticleRenderType;
import net.tacoplus.module.PerformancePlusModule;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    @Shadow
    @Final
    private Map<ParticleRenderType, ParticleGroup<?>> particles;

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void tacoplus$limit(Particle particle, CallbackInfo ci) {
        PerformancePlusModule perf = PerformancePlusModule.active;
        if (perf != null) {
            if (perf.dropParticle()) {
                ci.cancel();
            } else {
                PerformancePlusModule.particleCount++;
            }
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void tacoplus$count(CallbackInfo ci) {
        int n = 0;
        for (ParticleGroup<?> g : this.particles.values()) {
            n += g.size();
        }
        PerformancePlusModule.particleCount = n;
    }
}
