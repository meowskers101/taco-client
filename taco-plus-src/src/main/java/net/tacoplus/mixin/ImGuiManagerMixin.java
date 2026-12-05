package net.tacoplus.mixin;

import net.minecraft.client.Minecraft;
import net.taco.client.imgui.ImGuiManager;
import net.tacoplus.HudCache;
import org.lwjgl.opengl.GL30;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ImGuiManager.class, remap = false)
public abstract class ImGuiManagerMixin {
    @Shadow
    private Runnable activeRenderer;

    @Inject(method = "renderIfActive", at = @At("HEAD"), cancellable = true)
    private void tacoplus$begin(CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        int w = mc.getWindow().getWidth();
        int h = mc.getWindow().getHeight();
        if (HudCache.INSTANCE.begin(this.activeRenderer != null, w, h)) {
            ci.cancel();
        }
    }

    @Redirect(method = "renderIfActive", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL30;glBindFramebuffer(II)V"))
    private void tacoplus$bind(int target, int framebuffer) {
        HudCache.INSTANCE.bindFramebuffer(target, framebuffer);
    }

    @Inject(method = "renderIfActive", at = @At("RETURN"))
    private void tacoplus$end(CallbackInfo ci) {
        HudCache.INSTANCE.end();
    }
}
