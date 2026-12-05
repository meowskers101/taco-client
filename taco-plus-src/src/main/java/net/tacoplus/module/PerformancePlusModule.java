package net.tacoplus.module;

import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.taco.client.module.ClientModule;
import net.taco.client.module.setting.BooleanSetting;
import net.taco.client.module.setting.NumberSetting;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;

/**
 * Client-side render savings that stack on top of Sodium: occlusion culling for entities and block
 * entities, per-type render distances, a particle cap and an unfocused FPS cap.
 */
public final class PerformancePlusModule extends ClientModule {
    public static volatile PerformancePlusModule active;

    private final BooleanSetting occlusion = this.addSetting("occlusion", new BooleanSetting("Occlusion Culling", true));
    private final BooleanSetting cullPlayers = this.addSetting("cull-players", new BooleanSetting("Cull Players", false));
    private final NumberSetting entityDist = this.addSetting("entity-distance", new NumberSetting("Mob Distance", 64.0F, 16.0F, 256.0F).step(8.0F));
    private final NumberSetting itemDist = this.addSetting("item-distance", new NumberSetting("Item/XP Distance", 32.0F, 8.0F, 128.0F).step(4.0F));
    private final NumberSetting standDist = this.addSetting("armorstand-distance", new NumberSetting("Armor Stand Distance", 32.0F, 8.0F, 128.0F).step(4.0F));
    private final NumberSetting blockEntityDist = this.addSetting("block-entity-distance", new NumberSetting("Block Entity Distance", 48.0F, 16.0F, 256.0F).step(8.0F));
    private final NumberSetting maxParticles = this.addSetting("max-particles", new NumberSetting("Max Particles", 2000.0F, 100.0F, 16000.0F).step(100.0F));
    private final NumberSetting particleDensity = this.addSetting("particle-density", new NumberSetting("Particle Density %", 100.0F, 0.0F, 100.0F).step(5.0F));
    private final NumberSetting hudFps = this.addSetting("hud-cache-fps", new NumberSetting("HUD Cache FPS (0 = off)", 240.0F, 0.0F, 480.0F).step(30.0F));
    private final NumberSetting unfocusedFps = this.addSetting("unfocused-fps", new NumberSetting("Unfocused FPS (0 = off)", 15.0F, 0.0F, 60.0F).step(5.0F));

    private final Int2LongOpenHashMap entityCache = new Int2LongOpenHashMap();
    private final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap blockCache = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
    private long frame;
    private Level cacheLevel;
    public static volatile int particleCount;

    public PerformancePlusModule() {
        super("tacoplus-performance", "Performance+", "Entity/block-entity occlusion culling, render distances, particle cap, HUD caching, unfocused FPS cap.", TacoPlusAddon.PLUS);
        this.hudFps.onChange(() -> {
            net.tacoplus.HudCache.INSTANCE.rateHz = this.isEnabled() ? this.hudFps.getInt() : 0;
            net.tacoplus.HudCache.INSTANCE.invalidate();
        });
    }

    @Override
    public boolean enabledByDefault() {
        return true;
    }

    @Override
    protected void onEnable() {
        this.entityCache.clear();
        this.blockCache.clear();
        active = this;
        net.tacoplus.HudCache.INSTANCE.rateHz = this.hudFps.getInt();
    }

    @Override
    protected void onDisable() {
        active = null;
        net.tacoplus.HudCache.INSTANCE.rateHz = 0;
        net.tacoplus.HudCache.INSTANCE.invalidate();
        this.entityCache.clear();
        this.blockCache.clear();
    }

    // ------------------------------------------------------------ entities

    /** True when the entity should be skipped this frame. Render thread only. */
    public boolean cullEntity(Entity e, double cx, double cy, double cz) {
        Minecraft mc = Plus.mc();
        if (e == mc.player || e == mc.getCameraEntity() || e.isCurrentlyGlowing()) {
            return false;
        }
        if (mc.player != null && (e == mc.player.getVehicle() || e.hasPassenger(mc.player))) {
            return false;
        }
        if (e instanceof Player && !this.cullPlayers.get()) {
            return false;
        }
        double max;
        if (e instanceof ItemEntity || e instanceof ExperienceOrb) {
            max = this.itemDist.get();
        } else if (e instanceof ArmorStand) {
            max = this.standDist.get();
        } else if (e instanceof Player) {
            max = Double.MAX_VALUE;
        } else {
            max = this.entityDist.get();
        }
        double dx = e.getX() - cx;
        double dy = e.getY() - cy;
        double dz = e.getZ() - cz;
        double d2 = dx * dx + dy * dy + dz * dz;
        if (d2 > max * max) {
            return true;
        }
        if (!this.occlusion.get() || d2 < 9.0) {
            return false;
        }
        this.checkLevel(mc.level);
        int id = e.getId();
        long packed = this.entityCache.getOrDefault(id, Long.MIN_VALUE);
        long nowFrame = this.frame();
        if (packed != Long.MIN_VALUE && nowFrame - (packed >> 1) < 4L) {
            return (packed & 1L) != 0L;
        }
        boolean hidden = !Occlusion.visible(mc.level, cx, cy, cz, e.getBoundingBox());
        this.entityCache.put(id, (nowFrame << 1) | (hidden ? 1L : 0L));
        if (this.entityCache.size() > 8192) {
            this.entityCache.clear();
        }
        return hidden;
    }

    public boolean cullBlockEntity(BlockEntity be) {
        Minecraft mc = Plus.mc();
        if (mc.gameRenderer == null) {
            return false;
        }
        var cam = mc.gameRenderer.mainCamera();
        if (cam == null || !cam.isInitialized()) {
            return false;
        }
        var c = cam.position();
        BlockPos pos = be.getBlockPos();
        double dx = pos.getX() + 0.5 - c.x;
        double dy = pos.getY() + 0.5 - c.y;
        double dz = pos.getZ() + 0.5 - c.z;
        double d2 = dx * dx + dy * dy + dz * dz;
        double max = this.blockEntityDist.get();
        if (d2 > max * max) {
            return true;
        }
        if (!this.occlusion.get() || d2 < 9.0 || mc.level == null) {
            return false;
        }
        this.checkLevel(mc.level);
        long key = pos.asLong();
        long packed = this.blockCache.getOrDefault(key, Long.MIN_VALUE);
        long nowFrame = this.frame();
        if (packed != Long.MIN_VALUE && nowFrame - (packed >> 1) < 6L) {
            return (packed & 1L) != 0L;
        }
        boolean hidden = !Occlusion.visible(mc.level, c.x, c.y, c.z, new AABB(pos).inflate(0.05));
        this.blockCache.put(key, (nowFrame << 1) | (hidden ? 1L : 0L));
        if (this.blockCache.size() > 16384) {
            this.blockCache.clear();
        }
        return hidden;
    }

    private long frame() {
        return net.taco.client.event.impl.Render3DEvent.frame() + this.frame;
    }

    private void checkLevel(Level level) {
        if (level != this.cacheLevel) {
            this.cacheLevel = level;
            this.entityCache.clear();
            this.blockCache.clear();
            this.frame += 1000;
        }
    }

    // ------------------------------------------------------------ particles / fps

    public boolean dropParticle() {
        if (particleCount >= this.maxParticles.getInt()) {
            return true;
        }
        float density = this.particleDensity.get();
        return density < 100.0F && java.util.concurrent.ThreadLocalRandom.current().nextFloat() * 100.0F >= density;
    }

    public int capFps(int limit) {
        int cap = this.unfocusedFps.getInt();
        if (cap <= 0 || Plus.mc().isWindowActive()) {
            return limit;
        }
        return Math.min(limit, cap);
    }

    /** Voxel ray marching against opaque full blocks. */
    static final class Occlusion {
        private Occlusion() {
        }

        static boolean visible(Level level, double cx, double cy, double cz, AABB box) {
            double ix = (box.maxX - box.minX) * 0.05;
            double iy = (box.maxY - box.minY) * 0.05;
            double iz = (box.maxZ - box.minZ) * 0.05;
            double x0 = box.minX + ix, x1 = box.maxX - ix;
            double y0 = box.minY + iy, y1 = box.maxY - iy;
            double z0 = box.minZ + iz, z1 = box.maxZ - iz;
            if (ray(level, cx, cy, cz, (x0 + x1) * 0.5, (y0 + y1) * 0.5, (z0 + z1) * 0.5)) {
                return true;
            }
            double[] xs = {x0, x1};
            double[] ys = {y0, y1};
            double[] zs = {z0, z1};
            for (double x : xs) {
                for (double y : ys) {
                    for (double z : zs) {
                        if (ray(level, cx, cy, cz, x, y, z)) {
                            return true;
                        }
                    }
                }
            }
            return false;
        }

        private static boolean ray(Level level, double sx, double sy, double sz, double ex, double ey, double ez) {
            double dx = ex - sx;
            double dy = ey - sy;
            double dz = ez - sz;
            int x = floor(sx), y = floor(sy), z = floor(sz);
            int tx = floor(ex), ty = floor(ey), tz = floor(ez);
            int stepX = dx > 0 ? 1 : -1, stepY = dy > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
            double tDeltaX = dx == 0 ? Double.MAX_VALUE : Math.abs(1.0 / dx);
            double tDeltaY = dy == 0 ? Double.MAX_VALUE : Math.abs(1.0 / dy);
            double tDeltaZ = dz == 0 ? Double.MAX_VALUE : Math.abs(1.0 / dz);
            double tMaxX = dx == 0 ? Double.MAX_VALUE : ((dx > 0 ? (x + 1 - sx) : (sx - x)) * tDeltaX);
            double tMaxY = dy == 0 ? Double.MAX_VALUE : ((dy > 0 ? (y + 1 - sy) : (sy - y)) * tDeltaY);
            double tMaxZ = dz == 0 ? Double.MAX_VALUE : ((dz > 0 ? (z + 1 - sz) : (sz - z)) * tDeltaZ);
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int i = 0; i < 512; i++) {
                if (x == tx && y == ty && z == tz) {
                    return true;
                }
                double next = Math.min(tMaxX, Math.min(tMaxY, tMaxZ));
                if (next > 1.0) {
                    return true;
                }
                if (tMaxX == next) {
                    x += stepX;
                    tMaxX += tDeltaX;
                } else if (tMaxY == next) {
                    y += stepY;
                    tMaxY += tDeltaY;
                } else {
                    z += stepZ;
                    tMaxZ += tDeltaZ;
                }
                if (x == tx && y == ty && z == tz) {
                    return true;
                }
                m.set(x, y, z);
                if (level.getBlockState(m).isSolidRender()) {
                    return false;
                }
            }
            return true;
        }

        private static int floor(double v) {
            int i = (int) v;
            return v < i ? i - 1 : i;
        }
    }
}
