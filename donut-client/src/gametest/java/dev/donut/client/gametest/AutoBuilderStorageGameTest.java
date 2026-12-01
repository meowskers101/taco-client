package dev.donut.client.gametest;

import dev.donut.client.autobuild.AutoBuilderController;
import dev.donut.client.autobuild.PlacementTransform;
import dev.donut.client.autobuild.Schematic;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

/** A build with nothing in the inventory must pull its material out of a nearby chest. */
public final class AutoBuilderStorageGameTest implements FabricClientGameTest {
    private static final BlockPos ORIGIN = new BlockPos(0, 65, 0);
    private static final BlockPos CHEST = new BlockPos(3, 65, 2);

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
            server.runCommand("clear @a");
            server.runCommand("setblock " + CHEST.getX() + " " + CHEST.getY() + " " + CHEST.getZ() + " minecraft:chest");
            server.runCommand("item replace block " + CHEST.getX() + " " + CHEST.getY() + " " + CHEST.getZ()
                    + " container.0 with minecraft:stone 48");
            context.waitTicks(10);
            world.getClientWorld().waitForChunksRender();
            context.waitFor(mc -> mc.player != null && mc.player.onGround());

            List<Schematic.Block> cells = List.of(
                    new Schematic.Block(new BlockPos(0, 0, 0), Blocks.STONE.defaultBlockState(), null),
                    new Schematic.Block(new BlockPos(1, 0, 0), Blocks.STONE.defaultBlockState(), null));
            context.runOnClient(mc -> {
                builder.cancel();
                builder.setSchematic(new Schematic("storage fixture", cells, new BlockPos(2, 1, 1), 1, List.of()));
                builder.setTransform(new PlacementTransform(ORIGIN, 0, false));
                mc.setScreen(null);
            });
            context.waitTicks(4);
            context.runOnClient(mc -> {
                builder.startSpectre();
                require(builder.isRunning(), "Storage fixture did not start: " + builder.reason());
            });
            int ticks = 0;
            while (ticks < 800 && context.computeOnClient(mc -> builder.isRunning())) {
                context.waitTick();
                ticks++;
            }
            int elapsed = ticks;
            context.runOnClient(mc -> require(builder.status() == AutoBuilderController.Status.COMPLETED,
                    "Storage build did not complete in " + elapsed + " ticks: " + builder.reason()));
            server.runOnServer(mc -> {
                for (Schematic.Block cell : cells) {
                    BlockPos pos = ORIGIN.offset(cell.pos());
                    require(mc.overworld().getBlockState(pos).equals(cell.state()),
                            "Wrong state at " + pos + ": expected " + cell.state() + " got " + mc.overworld().getBlockState(pos));
                }
                var blockEntity = mc.overworld().getBlockEntity(CHEST);
                require(blockEntity instanceof net.minecraft.world.Container container && container.getItem(0).getCount() == 46,
                        "Chest should supply exactly the two blocks the build was short of, but holds: " + blockEntity);
            });
            System.out.println("AutoBuilder storage withdrawal passed in " + elapsed + " ticks");
        } finally {
            context.runOnClient(mc -> builder.cancel());
        }
    }

    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
