package dev.donut.client.modules.impl;

import dev.donut.client.modules.Module;
import dev.donut.client.modules.ModuleCategory;
import dev.donut.client.modules.ModuleManager;
import dev.donut.client.modules.Setting;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Player helpers and a few extra HUD rows. */
public final class PlayerModules {
    private PlayerModules() { }

    public static void register(ModuleManager manager) {
        manager.register(new AutoRespawn());
        manager.register(new AutoTool());
        manager.register(new Clicks());
        manager.register(new Facing());
        manager.register(new Chunk());
    }

    static final class AutoRespawn extends Module {
        AutoRespawn() {
            super("autorespawn", "Auto Respawn", ModuleCategory.PLAYER, "Leaves the death screen as soon as it appears.");
        }

        @Override
        public void tick(Minecraft client) {
            if (client.screen instanceof DeathScreen && client.player != null) client.player.respawn();
        }
    }

    static final class AutoTool extends Module {
        private final Setting.Toggle hotbarOnly = add(new Setting.Toggle("hotbar", "Hotbar only", true));

        AutoTool() {
            super("autotool", "Auto Tool", ModuleCategory.PLAYER, "Swaps to the fastest tool for the block you look at.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || client.screen != null) return;
            HitResult hit = client.hitResult;
            if (!(hit instanceof BlockHitResult block)) return;
            if (client.level == null || player.isUsingItem()) return;
            BlockPos pos = block.getBlockPos();
            var state = client.level.getBlockState(pos);
            if (state.isAir()) return;
            var inventory = player.getInventory();
            int bestSlot = -1;
            float bestSpeed = 1.0f;
            int slots = hotbarOnly.value() ? 9 : inventory.getContainerSize();
            for (int slot = 0; slot < slots; slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (stack.isEmpty()) continue;
                float speed = stack.getDestroySpeed(state);
                if (speed > bestSpeed) {
                    bestSpeed = speed;
                    bestSlot = slot;
                }
            }
            if (bestSlot >= 0 && bestSlot < 9) inventory.setSelectedSlot(bestSlot);
        }
    }

    static final class Clicks extends HudModules.Line {
        private boolean down;

        Clicks() {
            super("cps", "CPS", "Left clicks per second.");
        }

        @Override
        public void tick(Minecraft client) {
            boolean now = client.options.keyAttack.isDown() && client.screen == null;
            if (now && !down) samples.addLast(System.currentTimeMillis());
            down = now;
            long cutoff = System.currentTimeMillis() - 1000;
            while (!samples.isEmpty() && samples.peekFirst() < cutoff) samples.removeFirst();
        }

        private final java.util.ArrayDeque<Long> samples = new java.util.ArrayDeque<>();

        @Override
        public List<String> lines(Minecraft client) {
            return List.of(samples.size() + " cps");
        }
    }

    static final class Facing extends HudModules.Line {
        Facing() {
            super("facing", "Facing", "The direction you are looking.");
        }

        @Override
        public List<String> lines(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null) return List.of();
            return List.of(player.getDirection().getName().toUpperCase(Locale.ROOT));
        }
    }

    static final class Chunk extends HudModules.Line {
        Chunk() {
            super("chunk", "Chunk", "The chunk you are standing in.");
        }

        @Override
        public List<String> lines(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null) return List.of();
            var chunk = player.chunkPosition();
            return List.of("Chunk " + chunk.x + ", " + chunk.z);
        }
    }
}
