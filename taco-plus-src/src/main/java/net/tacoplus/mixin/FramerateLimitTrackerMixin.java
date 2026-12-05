package net.tacoplus.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import net.tacoplus.module.PerformancePlusModule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FramerateLimitTracker.class)
public abstract class FramerateLimitTrackerMixin {
    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
    private void tacoplus$unfocused(CallbackInfoReturnable<Integer> cir) {
        PerformancePlusModule perf = PerformancePlusModule.active;
        if (perf != null) {
            cir.setReturnValue(perf.capFps(cir.getReturnValueI()));
        }
    }
}
