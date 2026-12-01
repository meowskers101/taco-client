package dev.donut.client.modules.impl;

import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The few operations every combat module shares: pick a target, aim, swing, hold an item, click a block. */
final class CombatActions {
    private CombatActions() { }

    static Entity nearest(Minecraft client, LocalPlayer player, double range, boolean playersOnly) {
        if (client.level == null) return null;
        Entity best = null;
        double bestDistance = range * range;
        for (Entity entity : client.level.entitiesForRendering()) {
            if (entity == player || !living(entity) || entity.isSpectator()) continue;
            if (playersOnly && !(entity instanceof Player)) continue;
            if (!player.hasLineOfSight(entity) && player.distanceToSqr(entity) > 9) continue;
            double distance = player.distanceToSqr(entity);
            if (distance > bestDistance) continue;
            bestDistance = distance;
            best = entity;
        }
        return best;
    }

    static boolean living(Entity entity) {
        return entity instanceof LivingEntity living && living.isAlive();
    }

    static void face(LocalPlayer player, Entity target) {
        Vec3 eye = player.getEyePosition();
        Vec3 centre = target.getBoundingBox().getCenter();
        float[] angles = angles(eye, centre);
        player.setYRot(angles[0]);
        player.setXRot(angles[1]);
    }

    /** Yaw and pitch that put the eye at a point, in the game's own convention. */
    static float[] angles(Vec3 eye, Vec3 point) {
        double dx = point.x - eye.x;
        double dy = point.y - eye.y;
        double dz = point.z - eye.z;
        float yaw = (float) (Mth.atan2(dz, dx) * 180.0 / Math.PI) - 90f;
        float pitch = (float) (-(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * 180.0 / Math.PI));
        return new float[]{yaw, Mth.clamp(pitch, -90f, 90f)};
    }

    static boolean charged(LocalPlayer player) {
        return player.getAttackStrengthScale(0.5f) >= 0.92f;
    }

    static void swing(Minecraft client, Entity target) {
        client.gameMode.attack(client.player, target);
        client.player.swing(InteractionHand.MAIN_HAND);
    }

    /** A real jump: the same upward velocity vanilla gives the player. */
    static void jump(LocalPlayer player) {
        if (!player.onGround()) return;
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(motion.x, 0.42, motion.z);
    }

    /** Selects a matching hotbar item, pulling one up from the inventory when needed. */
    static boolean hold(Minecraft client, Predicate<ItemStack> match) {
        if (client.player == null || client.gameMode == null) return false;
        Inventory inventory = client.player.getInventory();
        int selected = inventory.getSelectedSlot();
        if (match.test(inventory.getItem(selected))) return true;
        for (int slot = 0; slot < 9; slot++) {
            if (!match.test(inventory.getItem(slot))) continue;
            inventory.setSelectedSlot(slot);
            return true;
        }
        for (int slot = 9; slot < 36; slot++) {
            if (!match.test(inventory.getItem(slot))) continue;
            client.gameMode.handleInventoryMouseClick(client.player.inventoryMenu.containerId, slot, selected,
                    ClickType.SWAP, client.player);
            return match.test(inventory.getItem(selected));
        }
        return false;
    }

    /** Aims at one face and clicks it, but only when that face is really on the ray. */
    static boolean click(Minecraft client, BlockPos pos, Direction face) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || client.level == null) return false;
        Vec3 eye = player.getEyePosition();
        Vec3 centre = faceCentre(pos, face);
        double reach = player.blockInteractionRange();
        if (eye.distanceToSqr(centre) > reach * reach) return false;
        float[] angles = angles(eye, centre);
        Vec3 end = eye.add(Vec3.directionFromRotation(angles[1], angles[0]).scale(reach + 0.25));
        HitResult clip = client.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, player));
        if (!(clip instanceof BlockHitResult hit) || !hit.getBlockPos().equals(pos)
                || hit.getDirection() != face) return false;
        player.setYRot(angles[0]);
        player.setXRot(angles[1]);
        InteractionResult result = client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        if (result.consumesAction()) player.swing(InteractionHand.MAIN_HAND);
        return result.consumesAction();
    }

    static Vec3 faceCentre(BlockPos pos, Direction face) {
        return Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
    }
}
