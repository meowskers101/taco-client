package dev.donut.client.modules.impl;

import dev.donut.client.modules.Module;
import dev.donut.client.modules.ModuleCategory;
import dev.donut.client.modules.ModuleManager;
import dev.donut.client.modules.Setting;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;

/** Client-side visuals: outlines, storage boxes, tracers, nametags, zoom and a steady camera. */
public final class RenderModules {
    public static final int TRACER_COLOR = 0xFF6FD3FF;
    public static final int STORAGE_COLOR = 0xFFD9A441;

    private static Tracers tracers;
    private static Nametags nametags;
    private static StorageEsp storage;

    private RenderModules() { }

    public static void register(ModuleManager manager) {
        manager.register(new GlowEsp());
        manager.register(new Zoom());
        manager.register(new NoHurtCam());
        manager.register(tracers = new Tracers());
        manager.register(nametags = new Nametags());
        manager.register(storage = new StorageEsp());
    }

    public static boolean tracersOn() {
        return tracers != null && tracers.isEnabled();
    }

    public static double tracerRange() {
        return tracers == null ? 0 : tracers.range.value();
    }

    public static boolean tracerPlayers() {
        return tracers != null && tracers.players.value();
    }

    public static boolean tracerMobs() {
        return tracers != null && tracers.mobs.value();
    }

    public static Nametags nametags() {
        return nametags;
    }

    public static List<BlockPos> storageTargets() {
        return storage == null ? List.of() : storage.found;
    }

    static final class GlowEsp extends Module {
        private final Setting.Number range = add(new Setting.Number("range", "Range", 64, 8, 160, 8));
        private final Setting.Toggle players = add(new Setting.Toggle("players", "Players", true));
        private final Setting.Toggle mobs = add(new Setting.Toggle("mobs", "Mobs", false));
        private final Set<UUID> marked = new HashSet<>();

        GlowEsp() {
            super("esp", "ESP", ModuleCategory.RENDER, "Outlines nearby players and mobs through walls.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || client.level == null) {
                clear();
                return;
            }
            Set<UUID> visible = new HashSet<>();
            double limit = range.value() * range.value();
            for (Entity entity : client.level.entitiesForRendering()) {
                if (entity == player || !(entity instanceof LivingEntity living) || !living.isAlive()) continue;
                boolean wanted = entity instanceof Player ? players.value() : mobs.value();
                if (!wanted || player.distanceToSqr(entity) > limit) continue;
                entity.setGlowingTag(true);
                visible.add(entity.getUUID());
            }
            for (UUID id : Set.copyOf(marked)) {
                if (visible.contains(id)) continue;
                Entity entity = client.level.getEntity(entityId(client, id));
                if (entity != null) entity.setGlowingTag(false);
                marked.remove(id);
            }
            marked.addAll(visible);
        }

        private static int entityId(Minecraft client, UUID id) {
            if (client.level == null) return -1;
            for (Entity entity : client.level.entitiesForRendering()) if (entity.getUUID().equals(id)) return entity.getId();
            return -1;
        }

        @Override
        protected void onDisable() {
            clear();
        }

        private void clear() {
            Minecraft client = Minecraft.getInstance();
            if (client.level != null) {
                for (Entity entity : client.level.entitiesForRendering()) {
                    if (marked.contains(entity.getUUID())) entity.setGlowingTag(false);
                }
            }
            marked.clear();
        }
    }

    static final class Zoom extends Module {
        private final Setting.Number fov = add(new Setting.Number("fov", "Zoomed FOV", 30, 10, 70, 5));
        private Integer previous;

        Zoom() {
            super("zoom", "Zoom", ModuleCategory.RENDER, "Lowers the field of view while the module is on.");
        }

        @Override
        protected void onEnable() {
            Minecraft client = Minecraft.getInstance();
            previous = client.options.fov().get();
            client.options.fov().set(Math.round((float) fov.value()));
        }

        @Override
        protected void onDisable() {
            if (previous == null) return;
            Minecraft.getInstance().options.fov().set(previous);
            previous = null;
        }
    }

    static final class NoHurtCam extends Module {
        NoHurtCam() {
            super("nohurtcam", "No Hurt Cam", ModuleCategory.RENDER, "Keeps the camera still when you take damage.");
        }
    }

    /** Lines from the crosshair to nearby entities; the world renderer draws them. */
    static final class Tracers extends Module {
        private final Setting.Number range = add(new Setting.Number("range", "Range", 64, 8, 160, 8));
        private final Setting.Toggle players = add(new Setting.Toggle("players", "Players", true));
        private final Setting.Toggle mobs = add(new Setting.Toggle("mobs", "Mobs", false));

        Tracers() {
            super("tracers", "Tracers", ModuleCategory.RENDER, "Draws a line from the crosshair to every entity in range.");
        }
    }

    /** Names and health over players' heads, drawn over the world by the HUD. */
    public static final class Nametags extends Module {
        private final Setting.Number range = add(new Setting.Number("range", "Range", 64, 8, 160, 8));
        private final Setting.Toggle health = add(new Setting.Toggle("health", "Health bar", true));

        Nametags() {
            super("nametags", "Nametags", ModuleCategory.RENDER, "Shows names and health over players, even through walls.");
        }

        public double range() {
            return range.value();
        }

        public boolean health() {
            return health.value();
        }
    }

    /** Boxes every chest, barrel, hopper and shulker box around you. */
    static final class StorageEsp extends Module {
        private final Setting.Number range = add(new Setting.Number("range", "Range", 24, 8, 32, 8));
        private List<BlockPos> found = List.of();
        private int cooldown;

        StorageEsp() {
            super("storageesp", "Storage ESP", ModuleCategory.RENDER, "Highlights nearby containers through walls.");
        }

        @Override
        public void tick(Minecraft client) {
            if (client.level == null || client.player == null) {
                found = List.of();
                return;
            }
            if (cooldown > 0) {
                cooldown--;
                return;
            }
            cooldown = 20;
            int radius = (int) range.value();
            BlockPos centre = client.player.blockPosition();
            List<BlockPos> next = new ArrayList<>();
            for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-radius, -radius, -radius),
                    centre.offset(radius, radius, radius))) {
                if (storage(client, pos)) next.add(pos.immutable());
            }
            found = List.copyOf(next);
        }

        private static boolean storage(Minecraft client, BlockPos pos) {
            var state = client.level.getBlockState(pos);
            return state.is(Blocks.CHEST) || state.is(Blocks.TRAPPED_CHEST) || state.is(Blocks.ENDER_CHEST)
                    || state.is(Blocks.BARREL) || state.is(Blocks.HOPPER) || state.is(BlockTags.SHULKER_BOXES);
        }

        @Override
        protected void onDisable() {
            found = List.of();
        }
    }
}
