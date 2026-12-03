package dev.donut.client.gametest;

import dev.donut.client.combat.CrystalAuraController;
import dev.donut.client.config.ClientConfig;
import dev.donut.client.modules.Module;
import dev.donut.client.modules.ModuleManager;
import dev.donut.client.modules.Setting;
import dev.donut.client.modules.impl.ExtraCombatModules;
import java.util.LinkedHashSet;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Places the Safe Crystal shield block on flat ground. Nothing sits under the cell above the
 * player there, so the only way in is the side of the neighbouring block the fixture builds.
 *
 * <p>The run is muted before any world exists: the fixture detonates crystals a block from the
 * client, and a test must never make noise on the machine it runs on.
 */
public final class SafeCrystalGameTest implements FabricClientGameTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("Donut/SafeCrystalGameTest");
    private static final String OPPONENT = "Opponent";
    private static final AABB ARENA = new AABB(-12.0, 60.0, -12.0, 12.0, 90.0, 12.0);
    /** The cell the shield block has to fill: one above our feet, beside the opponent. */
    private static final BlockPos SHIELD_CELL = new BlockPos(2, 66, 2);
    /** The lone block the shield block can be clicked against, with nothing under the cell. */
    private static final BlockPos SIDE_ANCHOR = new BlockPos(2, 66, 1);

    @Override
    public void runTest(ClientGameTestContext context) {
        CrystalAuraController controller = CrystalAuraController.get();
        require(controller != null, "The production Crystal Aura controller was not installed");
        ClientConfig live = (ClientConfig) field(controller, "config");
        context.runOnClient(client -> client.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0));
        double volume = context.computeOnClient(
                client -> client.options.getSoundSourceOptionInstance(SoundSource.MASTER).get());
        require(volume == 0.0, "The master volume was not muted for the run: " + volume);
        context.getInput().resizeWindow(1280, 800);
        try (var world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
            settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
            settings.setAllowCommands(true);
        }).create()) {
            TestServerContext server = world.getServer();
            for (int attempt = 0; attempt < 200; attempt++) {
                if (server.computeOnServer(minecraft -> minecraft.overworld().getChunkSource().hasChunk(0, 0))) break;
                context.waitTicks(1);
            }
            server.runCommand("forceload add -12 -12 12 12");
            context.waitTicks(10);
            server.runCommand("time set noon");
            server.runCommand("fill -12 63 -12 12 64 12 minecraft:obsidian");
            for (int z = -12; z <= 12; z += 4) {
                server.runCommand("fill -12 65 " + z + " 12 100 " + (z + 3) + " minecraft:air");
            }
            // A lone sturdy block at head height: the shield cell above the floor has no support
            // underneath, so this face is the only click the placement can use.
            server.runCommand("setblock " + SIDE_ANCHOR.getX() + " " + SIDE_ANCHOR.getY() + " "
                    + SIDE_ANCHOR.getZ() + " minecraft:smooth_stone");
            require(server.computeOnServer(minecraft -> minecraft.overworld().getBlockState(SIDE_ANCHOR)
                    .is(Blocks.SMOOTH_STONE)), "The side anchor was not built");
            server.runCommand("tp @a 1.5 65 2.5 270 0");
            server.runCommand("give @a minecraft:end_crystal 64");
            server.runCommand("give @a minecraft:obsidian 32");
            server.runCommand("give @a minecraft:netherite_sword");
            context.waitTicks(10);
            world.getClientWorld().waitForChunksRender();
            context.waitFor(client -> client.player != null && client.player.onGround() && client.screen == null);

            server.runCommand("player " + OPPONENT + " spawn at 3.5 65 2.5 facing 0 0");
            context.waitFor(client -> client.level.players().stream().anyMatch(other -> other != client.player), 100);
            server.runCommand("gamemode survival " + OPPONENT);
            // A real fighter wears netherite; the self-damage check counts armour, and naked the
            // shield cell is (correctly) refused for costing more than it is worth.
            String self = context.computeOnClient(client -> client.player.getScoreboardName());
            for (String slot : new String[] { "head", "chest", "legs", "feet" }) {
                server.runCommand("item replace entity " + self + " armor." + slot + " with minecraft:netherite_"
                        + (slot.equals("head") ? "helmet" : slot.equals("chest") ? "chestplate"
                        : slot.equals("legs") ? "leggings" : "boots"));
            }
            context.waitTicks(5);
            require(server.computeOnServer(minecraft -> minecraft.getPlayerList().getPlayerByName(self) != null
                    && !minecraft.getPlayerList().getPlayerByName(self).getItemBySlot(
                    net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty()), "The client was not geared");

            context.runOnClient(client -> {
                ModuleManager manager = ModuleManager.get();
                if (manager == null) return;
                Module safe = manager.find("safecrystal");
                if (safe == null) return;
                if (safe.setting("mode") instanceof Setting.Choice mode) {
                    mode.setIndex(Math.max(0, mode.options().indexOf("Shield")));
                }
                if (safe.setting("debug") instanceof Setting.Toggle debug) debug.set(true);
                safe.setEnabled(true);
                live.crystalAura.enabled = true;
                live.crystalAura.range = 8;
                live.crystalAura.chase = true;
                live.crystalAura.melee = true;
                // Safe Mode stays on at its default self-damage cap: the shield has to work in a
                // real fight, not only with the damage gate switched off.
                live.crystalAura.safeMode = true;
                require(live.crystalAura.maxSelfDamage == 20.0, "The fixture expected the default cap");
                live.crystalAura.facePlace = false;
                live.crystalAura.placeObsidian = true;
                live.crystalAura.steadyAim = true;
                live.crystalAura.placeDelay = 0;
                live.crystalAura.breakDelay = 0;
            });

            LOGGER.info("Fixture: client at {} (y {}), height {}, mode {}, anchor {}, shield cell {}",
                    context.computeOnClient(client -> client.player.blockPosition().toShortString()),
                    context.computeOnClient(client -> client.player.getY()), ExtraCombatModules.safeCrystalHeight(),
                    ExtraCombatModules.safeCrystalMode(),
                    server.computeOnServer(minecraft -> {
                        var state = minecraft.overworld().getBlockState(SIDE_ANCHOR);
                        return state + " southSturdy=" + state.isFaceSturdy(minecraft.overworld(), SIDE_ANCHOR,
                                net.minecraft.core.Direction.SOUTH);
                    }),
                    server.computeOnServer(minecraft -> minecraft.overworld().getBlockState(SHIELD_CELL)));
            Set<String> traces = new LinkedHashSet<>();
            boolean shieldPlaced = false, crystalSeen = false;
            for (int tick = 0; tick < 120; tick++) {
                shieldPlaced |= shieldPlaced(server);
                crystalSeen |= !crystalIds(server).isEmpty();
                traces.add(context.computeOnClient(client -> ExtraCombatModules.safeCrystalTrace()));
                if (shieldPlaced && crystalSeen) break;
                context.waitTicks(1);
            }
            LOGGER.info("Shield run: obsidian={} crystal={} traces={}", shieldPlaced, crystalSeen, traces);
            boolean side = traces.stream().anyMatch(line -> line.startsWith("obsidian shield side"));
            boolean shield = traces.stream().anyMatch(line -> line.contains("shield"));
            require(shieldPlaced, "The shield obsidian never appeared one block above the player: " + traces);
            require(shield, "The debug line never reported the shield path: " + traces);
            require(side, "The shield block was not placed against a neighbouring side: " + traces);
            require(crystalSeen, "No crystal was placed on the shield block: " + traces);
            world.getClientWorld().waitForChunksRender();
            context.takeScreenshot(TestScreenshotOptions.of("safe-crystal-01-shield").withSize(1280, 800));
        } finally {
            context.runOnClient(client -> live.crystalAura.enabled = false);
        }
    }

    private static boolean shieldPlaced(TestServerContext server) {
        return server.computeOnServer(minecraft -> minecraft.overworld().getBlockState(SHIELD_CELL).is(Blocks.OBSIDIAN));
    }

    private static Set<Integer> crystalIds(TestServerContext server) {
        return server.computeOnServer(minecraft -> {
            Set<Integer> ids = new LinkedHashSet<>();
            for (EndCrystal crystal : minecraft.overworld().getEntitiesOfClass(EndCrystal.class, ARENA)) {
                ids.add(crystal.getId());
            }
            return ids;
        });
    }

    private static Object field(Object owner, String name) {
        try {
            var field = (owner instanceof Class<?> type ? type : owner.getClass()).getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner instanceof Class<?> ? null : owner);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
