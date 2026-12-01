package dev.donut.client.perf;

import dev.donut.client.config.ClientConfig;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;

/**
 * Trims work the vanilla renderer already does: it caps and adapts render distance,
 * culls distant entities, limits particle bursts and can switch off optional effects.
 * Every video option it touches is captured on enable and put back on disable.
 */
public final class PerformanceController {
    private static PerformanceController instance;
    private final ClientConfig config;
    private Minecraft client;
    private boolean applied;
    private int originalRenderDistance = -1;
    private CloudStatus originalClouds;
    private boolean originalShadows = true, originalAmbientOcclusion = true;
    private int range = -1;
    private int lowFrames, highFrames, adaptCooldown;

    public PerformanceController(ClientConfig config) {
        this.config = config;
        instance = this;
    }

    public static PerformanceController get() { return instance; }

    public static boolean active() { return instance != null && instance.config.perf.enabled; }

    /** Zero means the particle burst limiter is off. */
    public static int particleBudget() {
        return active() && instance.config.perf.particleCulling ? instance.config.perf.particleBudget : 0;
    }

    public static boolean entityCulling() { return active() && instance.config.perf.entityCulling; }

    public static double entityDistanceSq() {
        double distance = instance == null ? 0 : instance.config.perf.entityDistance;
        return distance * distance;
    }

    public void setEnabled(boolean enabled) {
        config.perf.enabled = enabled;
        if (client != null) tick(client);
    }

    public void tick(Minecraft client) {
        this.client = client;
        if (!config.perf.enabled) {
            restore();
            return;
        }
        if (!applied) apply();
        enforceEffects();
        adapt();
    }

    public void restore() {
        if (!applied || client == null) {
            applied = false;
            return;
        }
        var options = client.options;
        if (originalRenderDistance >= 0) options.renderDistance().set(originalRenderDistance);
        if (originalClouds != null) options.cloudStatus().set(originalClouds);
        options.entityShadows().set(originalShadows);
        options.ambientOcclusion().set(originalAmbientOcclusion);
        applied = false;
        range = -1;
        lowFrames = 0;
        highFrames = 0;
        adaptCooldown = 0;
    }

    public String status() {
        if (client == null) return "Waiting for the game to finish loading.";
        if (!config.perf.enabled) return "Performance is off. Your own video settings are restored.";
        String culling = config.perf.entityCulling
                ? "entity culling under " + config.perf.entityDistance + " blocks" : "entity culling off";
        int distance = range < 0 ? client.options.renderDistance().get() : range;
        return client.getFps() + " FPS · render distance " + distance + " · " + culling;
    }

    private void apply() {
        var options = client.options;
        originalRenderDistance = options.renderDistance().get();
        originalClouds = options.cloudStatus().get();
        originalShadows = options.entityShadows().get();
        originalAmbientOcclusion = options.ambientOcclusion().get();
        range = Math.min(originalRenderDistance, config.perf.maxRenderDistance);
        if (range != originalRenderDistance) options.renderDistance().set(range);
        applied = true;
        lowFrames = 0;
        highFrames = 0;
        adaptCooldown = 0;
    }

    /** Re-assert optional effect trims; the originals are only written back on disable. */
    private void enforceEffects() {
        var options = client.options;
        if (config.perf.disableClouds && options.cloudStatus().get() != CloudStatus.OFF) {
            options.cloudStatus().set(CloudStatus.OFF);
        }
        if (config.perf.disableEntityShadows && options.entityShadows().get()) options.entityShadows().set(false);
        if (config.perf.disableAmbientOcclusion && options.ambientOcclusion().get()) options.ambientOcclusion().set(false);
    }

    private void adapt() {
        var perf = config.perf;
        if (!perf.adaptiveRenderDistance || range < 0) return;
        // Every step re-culls the loaded view, so keep adjustments rare and deliberate.
        if (adaptCooldown > 0) {
            adaptCooldown--;
            return;
        }
        int fps = client.getFps();
        int target = perf.targetFps;
        if (fps < target * .85) {
            lowFrames++;
            highFrames = 0;
        } else if (fps > target * 1.1) {
            highFrames++;
            lowFrames = 0;
        } else {
            lowFrames = 0;
            highFrames = 0;
            return;
        }
        int min = Math.min(perf.minRenderDistance, perf.maxRenderDistance);
        int max = Math.max(min, Math.min(perf.maxRenderDistance, originalRenderDistance));
        int next = range;
        // Wait out short stutters before moving a chunk, and climb back slowly afterwards.
        if (lowFrames >= 60 && range > min) next = range - 1;
        else if (highFrames >= 120 && range < max) next = range + 1;
        if (next == range) return;
        range = next;
        lowFrames = 0;
        highFrames = 0;
        adaptCooldown = 100;
        client.options.renderDistance().set(range);
    }
}
