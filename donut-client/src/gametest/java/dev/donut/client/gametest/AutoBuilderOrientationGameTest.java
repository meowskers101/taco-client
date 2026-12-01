package dev.donut.client.gametest;

import dev.donut.client.autobuild.AutoBuilderController;
import dev.donut.client.autobuild.PlacementTransform;
import dev.donut.client.autobuild.Schematic;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Directional blocks must land with the schematic's facing, axis and half, on the ground and in the air. */
public final class AutoBuilderOrientationGameTest implements FabricClientGameTest {
    private static final BlockPos ORIGIN = new BlockPos(0, 65, 0);
    private static final BlockPos AIR_ORIGIN = new BlockPos(0, 74, 0);

    @Override public void runTest(ClientGameTestContext context) {
        AutoBuilderController builder = AutoBuilderController.get();
        context.getInput().resizeWindow(1280, 800);
        try (var world = context.worldBuilder().create()) {
            var server = world.getServer();
            server.runCommand("gamemode creative @a");
            server.runCommand("time set noon");
            server.runCommand("fill -16 64 -8 16 64 16 minecraft:smooth_stone");
            server.runCommand("fill -16 65 -8 16 80 16 minecraft:air");
            server.runCommand("tp @a 0.5 65 4.5 180 15");
            context.waitTicks(10);
            world.getClientWorld().waitForChunksRender();
            context.waitFor(mc -> mc.player != null && mc.player.onGround());

            // Each directional cell has a neighbour that can produce its orientation, so the ground
            // fixture tests direction rather than asking for a shape vanilla cannot build there.
            List<Schematic.Block> grounded = List.of(
                    new Schematic.Block(new BlockPos(0, 0, 0), Blocks.OAK_STAIRS.defaultBlockState()
                            .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST), null),
                    new Schematic.Block(new BlockPos(2, 0, 0), Blocks.STONE.defaultBlockState(), null),
                    new Schematic.Block(new BlockPos(3, 0, 0), Blocks.OAK_LOG.defaultBlockState()
                            .setValue(BlockStateProperties.AXIS, Direction.Axis.X), null),
                    new Schematic.Block(new BlockPos(4, 0, 0), Blocks.STONE.defaultBlockState(), null),
                    new Schematic.Block(new BlockPos(5, 0, 0), Blocks.OAK_SLAB.defaultBlockState()
                            .setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP), null),
                    // Only the floor neighbours these two, so their orientation needs a temporary support.
                    new Schematic.Block(new BlockPos(7, 0, 0), Blocks.OAK_LOG.defaultBlockState()
                            .setValue(BlockStateProperties.AXIS, Direction.Axis.X), null),
                    new Schematic.Block(new BlockPos(9, 0, 0), Blocks.OAK_SLAB.defaultBlockState()
                            .setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP), null));
            build(context, builder, server, grounded, ORIGIN, new BlockPos(10, 1, 1), "ground", 1200);

            // Nine blocks overhead: nothing here is reachable from the floor, so the build has to
            // support itself and still produce the exact top slab and horizontal log states.
            List<Schematic.Block> floating = List.of(
                    new Schematic.Block(new BlockPos(0, 0, 0), Blocks.STONE.defaultBlockState(), null),
                    new Schematic.Block(new BlockPos(1, 0, 0), Blocks.OAK_SLAB.defaultBlockState()
                            .setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP), null),
                    new Schematic.Block(new BlockPos(2, 0, 0), Blocks.OAK_LOG.defaultBlockState()
                            .setValue(BlockStateProperties.AXIS, Direction.Axis.X), null),
                    new Schematic.Block(new BlockPos(1, 1, 0), Blocks.OAK_STAIRS.defaultBlockState()
                            .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST), null));
            build(context, builder, server, floating, AIR_ORIGIN, new BlockPos(3, 2, 1), "floating", 1600);
        }
    }

    private static void build(ClientGameTestContext context, AutoBuilderController builder, TestServerContext server,
                              List<Schematic.Block> cells, BlockPos origin, BlockPos size, String label, int limit) {
        context.runOnClient(mc -> {
            builder.cancel();
            builder.setSchematic(new Schematic(label + " fixture", cells, size, 1, List.of()));
            builder.setTransform(new PlacementTransform(origin, 0, false));
            builder.getMaterials(mc);
            mc.setScreen(null);
        });
        context.waitTicks(4);
        float master = context.computeOnClient(mc -> mc.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER));
        context.runOnClient(mc -> {
            builder.startSpectre();
            require(builder.isRunning(), label + " fixture did not start: " + builder.reason());
        });
        boolean[] muted = {false};
        Set<BlockPos> supports = new LinkedHashSet<>();
        int ticks = 0;
        while (ticks < limit && context.computeOnClient(mc -> builder.isRunning())) {
            supports.addAll(context.computeOnClient(mc -> dev.donut.client.spectrebuilder.CreativeBuilder.INSTANCE.temporarySupports()));
            context.waitTick();
            if (context.computeOnClient(mc -> dev.donut.client.sound.SoundMute.muted())) muted[0] = true;
            ticks++;
        }
        require(muted[0], label + " build never silenced game audio");
        require(!dev.donut.client.sound.SoundMute.muted(), label + " build left sound muted");
        int elapsed = ticks;
        Set<BlockPos> used = Set.copyOf(supports);
        context.runOnClient(mc -> {
            require(builder.status() == AutoBuilderController.Status.COMPLETED,
                    label + " build did not complete in " + elapsed + " ticks: " + builder.reason());
            // A climb that gives up must release jump, or the player keeps hopping while blocks fail to place.
            require(!mc.options.keyJump.isDown(), label + " build left the jump key held down");
            // Audio settings must come through untouched: only playback is muted, never options.txt.
            require(Math.abs(mc.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER) - master) < 1e-4,
                    label + " build changed the saved master volume");
            builder.setSchematic(null);
        });
        server.runOnServer(mc -> {
            for (Schematic.Block cell : cells) {
                BlockPos pos = origin.offset(cell.pos());
                require(mc.overworld().getBlockState(pos).equals(cell.state()),
                        label + " wrong state at " + pos + ": expected " + cell.state()
                                + " got " + mc.overworld().getBlockState(pos));
            }
            for (BlockPos support : used) {
                require(mc.overworld().getBlockState(support).isAir(),
                        label + " temporary support left behind at " + support + ": " + mc.overworld().getBlockState(support));
            }
        });
        System.out.println("AutoBuilder " + label + " build passed: " + cells.size()
                + " exact states in " + elapsed + " ticks, " + used.size() + " supports removed");
    }

    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
