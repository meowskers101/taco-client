package dev.donut.client.baritone;

import baritone.api.BaritoneAPI;
import baritone.api.process.IBuilderProcess;
import baritone.api.schematic.ISchematic;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Only loaded once {@link BaritoneBuilder} has confirmed the mod is installed. */
final class BaritoneBuilderImpl {
    private BaritoneBuilderImpl() { }

    private static IBuilderProcess process() {
        return BaritoneAPI.getProvider().getPrimaryBaritone().getBuilderProcess();
    }

    static void start(String name, Map<BlockPos, BlockState> desired) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos pos : desired.keySet()) {
            minX = Math.min(minX, pos.getX()); maxX = Math.max(maxX, pos.getX());
            minY = Math.min(minY, pos.getY()); maxY = Math.max(maxY, pos.getY());
            minZ = Math.min(minZ, pos.getZ()); maxZ = Math.max(maxZ, pos.getZ());
        }
        BlockPos origin = new BlockPos(minX, minY, minZ);
        process().build(name, new Cells(origin, maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1, desired), origin);
    }

    static boolean building() { return process().isActive(); }

    static boolean paused() { return process().isPaused(); }

    static void pause() { process().pause(); }

    static void resume() { process().resume(); }

    static void cancel() { BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything(); }

    /** The schematic as Baritone sees it: desired block states relative to the region's minimum corner. */
    private static final class Cells implements ISchematic {
        private final BlockPos origin;
        private final int width, height, length;
        private final Map<BlockPos, BlockState> desired;

        Cells(BlockPos origin, int width, int height, int length, Map<BlockPos, BlockState> desired) {
            this.origin = origin; this.width = width; this.height = height; this.length = length; this.desired = desired;
        }

        @Override public int widthX() { return width; }
        @Override public int heightY() { return height; }
        @Override public int lengthZ() { return length; }

        @Override
        public BlockState desiredState(int x, int y, int z, BlockState current, List<BlockState> approxPlaceable) {
            BlockState wanted = desired.get(origin.offset(x, y, z));
            // Cells the schematic leaves empty are reported as already correct, so Baritone leaves them alone.
            return wanted == null ? current : wanted;
        }
    }
}
