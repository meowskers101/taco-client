package net.tacoplus;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.taco.client.util.pvp.Rotation;

public final class Plus {
    private Plus() {
    }

    public static Minecraft mc() {
        return Minecraft.getInstance();
    }

    public static boolean inGame() {
        Minecraft mc = mc();
        return mc.player != null && mc.level != null && mc.gameMode != null && mc.getConnection() != null;
    }

    public static Rotation lookAt(Vec3 from, Vec3 to) {
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double flat = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, flat));
        return new Rotation(wrap(yaw), Math.max(-90.0F, Math.min(90.0F, pitch)));
    }

    public static float wrap(float degrees) {
        float d = degrees % 360.0F;
        if (d >= 180.0F) {
            d -= 360.0F;
        }
        if (d < -180.0F) {
            d += 360.0F;
        }
        return d;
    }

    /** Hotbar slot (0-8) holding the fastest tool for the block, or -1 when the hand is as good as anything. */
    public static int bestToolSlot(BlockState state) {
        Inventory inv = mc().player.getInventory();
        int best = -1;
        float bestSpeed = 1.0F;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            float speed = stack.getDestroySpeed(state);
            if (speed > bestSpeed) {
                bestSpeed = speed;
                best = i;
            }
        }
        return best;
    }

    public static Direction closestFace(BlockPos pos, Vec3 eye) {
        Vec3 c = Vec3.atCenterOf(pos);
        Vec3 d = eye.subtract(c);
        return Direction.getApproximateNearest(d.x, d.y, d.z);
    }
}
