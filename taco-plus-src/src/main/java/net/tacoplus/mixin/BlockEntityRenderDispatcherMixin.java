package net.tacoplus.mixin;

import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.tacoplus.module.PerformancePlusModule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {
    @Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true)
    private <E extends BlockEntity, S extends BlockEntityRenderState> void tacoplus$cull(E blockEntity, float partialTick,
            ModelFeatureRenderer.CrumblingOverlay crumbling, boolean flag, CallbackInfoReturnable<S> cir) {
        PerformancePlusModule perf = PerformancePlusModule.active;
        if (perf != null && crumbling == null && perf.cullBlockEntity(blockEntity)) {
            cir.setReturnValue(null);
        }
    }
}
