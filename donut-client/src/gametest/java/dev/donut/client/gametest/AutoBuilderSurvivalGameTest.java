package dev.donut.client.gametest;

import dev.donut.client.autobuild.AutoBuilderController;
import dev.donut.client.autobuild.PlacementTransform;
import dev.donut.client.autobuild.Schematic;
import dev.donut.client.config.AutoBuilderSettings;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Survival placement of a top slab that has nothing beside it at its own level. */
public final class AutoBuilderSurvivalGameTest implements FabricClientGameTest {
    private static final BlockPos ORIGIN = new BlockPos(0, 66, 0);

    @Override public void runTest(ClientGameTestContext context) {
        AutoBuilderController builder = AutoBuilderController.get();
        context.getInput().resizeWindow(1280, 800);
        try (var world = context.worldBuilder().create()) {
            var server = world.getServer();
            server.runCommand("gamemode survival @a");
            server.runCommand("time set noon");
            server.runCommand("fill -16 64 -8 16 64 16 minecraft:smooth_stone");
            server.runCommand("fill -16 65 -8 16 80 16 minecraft:air");
            server.runCommand("tp @a 0.5 65 4.5 180 15");
            server.runCommand("give @a minecraft:oak_slab 16");
            server.runCommand("give @a minecraft:dirt 64");
            server.runCommand("give @a minecraft:cobblestone 64");
            context.waitTicks(10);
            world.getClientWorld().waitForChunksRender();
            context.waitFor(mc -> mc.player != null && mc.player.onGround());

            // A top slab two blocks above the floor: nothing at its own level to click.
            List<Schematic.Block> cells = List.of(
                    new Schematic.Block(new BlockPos(0, 0, 0), Blocks.OAK_SLAB.defaultBlockState()
                            .setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP), null));
            var settings = new AutoBuilderSettings();
            settings.spectreCreative = false;
            settings.placeInAir = true;
            context.runOnClient(mc -> {
                builder.cancel();
                builder.useSettings(settings);
                builder.setSchematic(new Schematic("survival slab", cells, new BlockPos(1, 1, 1), 1, List.of()));
                builder.setTransform(new PlacementTransform(ORIGIN, 0, false));
                mc.setScreen(null);
            });
            context.waitTicks(4);
            context.runOnClient(mc -> {
                builder.start();
                require(builder.isRunning(), "Survival build did not start: " + builder.reason());
            });
            int ticks = 0;
            while (ticks < 1400 && context.computeOnClient(mc -> builder.isRunning())) {
                context.waitTick();
                ticks++;
            }
            int elapsed = ticks;
            context.runOnClient(mc -> require(builder.status() == AutoBuilderController.Status.COMPLETED,
                    "Survival slab did not complete in " + elapsed + " ticks: " + builder.reason()));
            System.out.println("SURVIVAL result=" + context.computeOnClient(mc -> builder.reason()));
            server.runOnServer(mc -> {
                var placed = mc.overworld().getBlockState(ORIGIN);
                require(placed.equals(cells.getFirst().state()),
                        "Wrong survival state at " + ORIGIN + ": expected " + cells.getFirst().state() + " got " + placed);
                // Temporary dirt or cobblestone support must be mined again, not left standing.
                for (BlockPos pos : BlockPos.betweenClosed(ORIGIN.offset(-6, -4, -6), ORIGIN.offset(6, 4, 6))) {
                    var state = mc.overworld().getBlockState(pos);
                    require(!state.is(Blocks.DIRT) && !state.is(Blocks.COBBLESTONE),
                            "Temporary support left standing at " + pos + ": " + state);
                }
            });
            System.out.println("AutoBuilder survival top slab passed in " + elapsed + " ticks");
        } finally {
            context.runOnClient(mc -> builder.cancel());
        }
    }

    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
