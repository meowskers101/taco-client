package dev.donut.client.config;

/** Frame-budget preferences for the Performance module. */
public final class PerfSettings {
    public boolean enabled = true;
    public boolean favorite = false;
    /** Off by default: each step re-culls the whole view, which reads as chunks reloading. */
    public boolean adaptiveRenderDistance = false;
    public int targetFps = 90;
    public int minRenderDistance = 6;
    public int maxRenderDistance = 16;
    public boolean entityCulling = true;
    public int entityDistance = 96;
    public boolean particleCulling = true;
    public int particleBudget = 600;
    public boolean disableClouds = true;
    public boolean disableEntityShadows = false;
    public boolean disableAmbientOcclusion = false;

    public void sanitize() {
        targetFps = Math.clamp(targetFps, 30, 480);
        minRenderDistance = Math.clamp(minRenderDistance, 2, 32);
        maxRenderDistance = Math.clamp(maxRenderDistance, minRenderDistance, 32);
        entityDistance = Math.clamp(entityDistance, 8, 512);
        particleBudget = Math.clamp(particleBudget, 50, 8000);
    }
}
