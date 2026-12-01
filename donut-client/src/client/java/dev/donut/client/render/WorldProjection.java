package dev.donut.client.render;

import dev.donut.client.mixin.BaseFinderProjectionAccessor;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldExtractionContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Captures the view-projection once per frame. Screen overlays such as nametags need it because
 * the HUD is drawn after the world matrices are gone.
 */
public final class WorldProjection {
    private static Matrix4f viewProjection;
    private static Vec3 camera;
    private static ClientLevel level;

    private WorldProjection() { }

    public static void capture(WorldExtractionContext context) {
        Minecraft client = Minecraft.getInstance();
        float delta = context.tickCounter().getGameTimeDeltaPartialTick(false);
        float fov = ((BaseFinderProjectionAccessor) client.gameRenderer).donut$worldFov(context.camera(), delta, true);
        viewProjection = client.gameRenderer.getProjectionMatrix(fov).mul(context.viewMatrix());
        camera = context.camera().position();
        level = context.world();
    }

    /** GUI-space position of a world point, or null when it is behind the camera. */
    public static float[] project(Vec3 world, int width, int height) {
        if (viewProjection == null || camera == null || level == null || level != Minecraft.getInstance().level) return null;
        Vec3 relative = world.subtract(camera);
        Vector4f clip = viewProjection.transform(new Vector4f((float) relative.x, (float) relative.y,
                (float) relative.z, 1));
        if (!Float.isFinite(clip.w) || clip.w <= 0) return null;
        float x = (clip.x / clip.w + 1) * .5f * width;
        float y = (1 - clip.y / clip.w) * .5f * height;
        return Float.isFinite(x) && Float.isFinite(y) ? new float[]{x, y} : null;
    }
}
