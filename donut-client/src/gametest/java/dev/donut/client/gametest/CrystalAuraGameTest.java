package dev.donut.client.gametest;

import dev.donut.client.combat.CrystalAuraController;
import dev.donut.client.config.ClientConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fights a real Carpet fake player over an integrated server. The crystals have to be accepted by the
 * vanilla server, detonate, knock the opponent, keep the view on one angle, and a pearl has to close
 * the gap once the opponent stands out of crystal range so the cycle starts again.
 *
 * <p>Carpet's fake players cannot lose health (they are invulnerable below the ability flags), so the
 * evidence is the crystal cycle itself and the knockback the blast applies to the opponent.
 */
public final class CrystalAuraGameTest implements FabricClientGameTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("Donut/CrystalAuraGameTest");
    private static final String OPPONENT = "Opponent";
    /** The camera may sweep fast, but never faster than the controller's own per-tick cap. */
    private static final float YAW_STEP_LIMIT = 33.0f;
    private static final float PITCH_STEP_LIMIT = 25.0f;
    private static final AABB ARENA = new AABB(-25.0, 50.0, -45.0, 25.0, 90.0, 25.0);

    @Override
    public void runTest(ClientGameTestContext context) {
        CrystalAuraController controller = CrystalAuraController.get();
        require(controller != null, "The production Crystal Aura controller was not installed");
        ClientConfig live = (ClientConfig) field(controller, "config");
        context.getInput().resizeWindow(1280, 800);
        try (var world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
            settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
            settings.setAllowCommands(true);
        }).create()) {
            TestServerContext server = world.getServer();
            // Commands only reach a generated area, so wait for the spawn chunks before building.
            for (int attempt = 0; attempt < 200; attempt++) {
                if (server.computeOnServer(minecraft -> minecraft.overworld().getChunkSource().hasChunk(0, 0))) break;
                context.waitTicks(1);
            }
            server.runCommand("forceload add -25 -45 25 25");
            context.waitTicks(10);
            server.runCommand("time set noon");
            // Obsidian ground survives the blasts, and the wide floor keeps crystal knockback on it.
            server.runCommand("fill -24 63 -44 24 64 24 minecraft:obsidian");
            // The world is random, so clear everything above the floor: a clean arena every run.
            // fill is capped at 32768 blocks per command, hence the slices along z.
            for (int z = -44; z <= 24; z += 4) {
                server.runCommand("fill -24 65 " + z + " 24 120 " + (z + 3) + " minecraft:air");
            }
            // A stone pocket around the fight means the first crystal needs placed obsidian.
            server.runCommand("fill -6 64 -6 8 64 6 minecraft:smooth_stone");
            require(server.computeOnServer(minecraft -> minecraft.overworld()
                    .getBlockState(new BlockPos(0, 63, 0)).is(Blocks.OBSIDIAN)), "The arena floor was not built");
            server.runCommand("tp @a 1.5 65 2.5 180 0");
            server.runCommand("give @a minecraft:end_crystal 64");
            server.runCommand("give @a minecraft:obsidian 32");
            server.runCommand("give @a minecraft:ender_pearl 16");
            server.runCommand("give @a minecraft:netherite_sword");
            context.waitTicks(10);
            world.getClientWorld().waitForChunksRender();
            context.waitFor(client -> client.player != null && client.player.onGround() && client.screen == null);

            server.runCommand("player " + OPPONENT + " spawn at 2.5 65 0.5 facing 0 0");
            context.waitFor(client -> client.level.players().stream().anyMatch(other -> other != client.player), 100);
            server.runCommand("gamemode survival " + OPPONENT);
            context.waitTicks(5);
            require(server.computeOnServer(minecraft -> minecraft.getPlayerList().getPlayerByName(OPPONENT)
                    .gameMode() == GameType.SURVIVAL), "The fake opponent did not spawn");
            // The opponent fights with real gear, so the blast has to leave its kit intact.
            server.runCommand("item replace entity " + OPPONENT + " armor.head with minecraft:netherite_helmet");
            server.runCommand("item replace entity " + OPPONENT + " armor.chest with minecraft:netherite_chestplate");
            server.runCommand("item replace entity " + OPPONENT + " armor.legs with minecraft:netherite_leggings");
            server.runCommand("item replace entity " + OPPONENT + " armor.feet with minecraft:netherite_boots");
            server.runCommand("item replace entity " + OPPONENT + " weapon.offhand with minecraft:totem_of_undying");
            context.waitTicks(3);
            require(gear(server) == 5, "The opponent did not receive its gear");
            Vec3 opponentStart = opponent(server);

            context.runOnClient(client -> {
                live.crystalAura.enabled = true;
                live.crystalAura.range = 8;
                live.crystalAura.melee = true;
                live.crystalAura.safeMode = false;
                live.crystalAura.feetLevel = true;
                live.crystalAura.placeObsidian = true;
                live.crystalAura.steadyAim = true;
                live.crystalAura.chase = true;
                live.crystalAura.chaseRange = 32;
                live.crystalAura.pearl = false;
                live.crystalAura.placeDelay = 0;
                live.crystalAura.breakDelay = 0;
            });

            View previous = view(context);
            List<String> angles = new ArrayList<>();
            java.util.Set<Integer> seen = new java.util.HashSet<>();
            java.util.Set<String> steps = new java.util.HashSet<>();
            float maxYawStep = 0, maxPitchStep = 0, totalTurn = 0;
            int peak = 0, placed = 0, gearAfterFirstBlast = -1;
            boolean detonated = false, knocked = false;
            for (int tick = 0; tick < 100; tick++) {
                java.util.Set<Integer> ids = crystalIds(server);
                peak = Math.max(peak, ids.size());
                // Break and replacement share a tick now, so a vanished entity is the detonation.
                for (Integer id : ids) if (seen.add(id)) placed++;
                for (Integer id : seen) if (!ids.contains(id)) detonated = true;
                knocked |= opponent(server).distanceTo(opponentStart) > 1.0;
                if (detonated && gearAfterFirstBlast < 0) gearAfterFirstBlast = gear(server);
                // Blasts separate the two, so put the opponent back on the platform twice.
                if (tick == 40 || tick == 70) putOpponent(server, 2.5, 0.5);
                View current = view(context);
                float yawStep = Math.abs(Mth.wrapDegrees(current.yaw() - previous.yaw()));
                maxYawStep = Math.max(maxYawStep, yawStep);
                maxPitchStep = Math.max(maxPitchStep, Math.abs(current.pitch() - previous.pitch()));
                // A human turn is eased and uneven; a scripted one repeats the same step forever.
                if (yawStep > 0.3f) steps.add(String.format(Locale.ROOT, "%.1f", yawStep));
                previous = current;
                totalTurn += yawStep;
                String angle = angle(current);
                if (!angles.contains(angle)) angles.add(angle);
                if (tick % 20 == 0) LOGGER.info("probe {}: crystals={} peak={} detonated={} moved={} view={} angles={}",
                        tick, ids.size(), peak, detonated, knocked, angle, angles.size());

                context.waitTicks(1);
            }
            LOGGER.info("Crystal fight: {} crystals placed in 100 ticks, peak {}, detonated={}, opponent moved={} blocks, "
                            + "{} view angles, max turn yaw {} pitch {}, average turn {} degrees/tick", placed, peak, detonated,
                    String.format(Locale.ROOT, "%.2f", opponent(server).distanceTo(opponentStart)),
                    angles.size(), maxYawStep, maxPitchStep, totalTurn / 100.0f);
            require(placed >= 3, "Crystal Aura placed only " + placed + " crystals in 100 ticks");
            require(detonated, "The placed crystal was never broken, so nothing detonated");
            require(gearAfterFirstBlast == 5,
                    "The first blast damaged the opponent's kit: " + gearAfterFirstBlast + " of 5 slots left");
            LOGGER.info("Gear after {} blasts: {} of 5 slots left", placed, gear(server));
            require(knocked, "The blast never pushed the opponent, so the crystal was not next to them");
            require(maxYawStep <= YAW_STEP_LIMIT, "The view turned " + maxYawStep + " degrees of yaw in one tick");
            require(maxPitchStep <= PITCH_STEP_LIMIT, "The view turned " + maxPitchStep + " degrees of pitch in one tick");
            require(steps.size() >= 3, "The view turned with " + steps.size() + " uniform step size(s): " + steps);
            // Gliding, not whipping: the camera may walk over to a block, but never at speed. The
            // average rises with the actions per tick; the per-tick cap above is the hard guarantee.
            require(totalTurn / 100.0f <= 18.0f, "The view averaged " + (totalTurn / 100.0f) + " degrees of turn per tick");

            boolean placedObsidian = server.computeOnServer(minecraft -> {
                BlockPos center = BlockPos.containing(2.5, 65.0, 0.5);
                for (BlockPos pos : BlockPos.betweenClosed(center.offset(-3, 0, -3), center.offset(3, 0, 3))) {
                    if (minecraft.overworld().getBlockState(pos).is(Blocks.OBSIDIAN)) return true;
                }
                return false;
            });
            require(placedObsidian, "Crystal Aura never placed its own obsidian on the stone pocket");
            world.getClientWorld().waitForChunksRender();
            context.takeScreenshot(TestScreenshotOptions.of("crystal-aura-01-fight").withSize(1280, 800));

            // The fight builds its own obsidian in the air, which a thrown pearl can land on. The
            // movement checks need the plain floor, so the space above it is cleared again.
            clearArena(server);
            // Walk the opponent out of crystal range: one pearl has to close the gap, then crystals resume.
            server.runCommand("tp @a 1.5 65 2.5");
            putOpponent(server, 2.5, -13.5);
            settleOpponent(context, server, -13.5);
            context.waitTicks(6);
            world.getClientWorld().waitForChunksRender();
            context.runOnClient(client -> {
                live.crystalAura.chase = false;
                live.crystalAura.pearl = true;
                live.crystalAura.pearlRange = 32;
            });
            double before = context.computeOnClient(client -> client.player.getZ());
            boolean threw = false;
            for (int tick = 0; tick < 120; tick++) {
                boolean pearlSeen = context.computeOnClient(client -> !client.level
                        .getEntitiesOfClass(ThrownEnderpearl.class, client.player.getBoundingBox().inflate(6)).isEmpty());
                threw |= pearlSeen;
                context.waitTicks(1);
                if (context.computeOnClient(client -> client.player.getZ()) < before - 4.0) break;
            }
            require(threw, "No ender pearl was thrown at the target " + before + " blocks away");
            double after = context.computeOnClient(client -> client.player.getZ());
            require(after < before - 6.0, "The pearl chase did not close the distance: z " + before + " -> " + after);
            int pearlPeak = 0;
            java.util.Set<Integer> afterPearl = new java.util.HashSet<>();
            for (int tick = 0; tick < 120 && pearlPeak == 0; tick++) {
                java.util.Set<Integer> ids = crystalIds(server);
                afterPearl.addAll(ids);
                pearlPeak = afterPearl.size();
                context.waitTicks(1);
            }
            LOGGER.info("Pearl chase: z {} -> {}, crystals after the teleport {}", before, after, pearlPeak);
            require(pearlPeak > 0, "Crystals did not resume after the pearl chase");
            context.takeScreenshot(TestScreenshotOptions.of("crystal-aura-02-pearl-chase").withSize(1280, 800));

            // Out of range on foot: the chase has to path over the floor and close six blocks. The
            // opponent starts beyond crystal range, so its own blasts cannot move either of them yet.
            clearArena(server);
            server.runCommand("tp @a 1.5 65 2.5");
            putOpponent(server, 2.5, -20.5);
            settleOpponent(context, server, -20.5);
            context.waitTicks(4);
            world.getClientWorld().waitForChunksRender();
            context.runOnClient(client -> {
                live.crystalAura.pearl = false;
                live.crystalAura.chase = true;
                live.crystalAura.chaseRange = 24;
            });
            double walkFrom = distanceToOpponent(context);
            double walked = walkFrom;
            for (int tick = 0; tick < 120; tick++) {
                context.waitTicks(1);
                walked = distanceToOpponent(context);
                if (walked < walkFrom - 6.0) break;
            }
            LOGGER.info("Walk to target: {} -> {} blocks away in at most 120 ticks", walkFrom, walked);
            require(walked < walkFrom - 6.0,
                    "The walk did not path toward the target: " + walkFrom + " -> " + walked);
            context.takeScreenshot(TestScreenshotOptions.of("crystal-aura-03-walk-chase").withSize(1280, 800));

            // The module has to stop the moment the player dies, not keep working from the death spot.
            String self = context.computeOnClient(client -> client.player.getScoreboardName());
            server.runCommand("gamemode survival " + self);
            context.waitTicks(3);
            server.runCommand("kill " + self);
            context.waitTicks(10);
            require(context.computeOnClient(client -> client.player.isDeadOrDying() || client.player.getHealth() <= 0),
                    "The player did not die in the fixture");
            java.util.Set<Integer> deadBefore = crystalIds(server);
            View deadView = view(context);
            context.waitTicks(60);
            java.util.Set<Integer> fresh = crystalIds(server);
            fresh.removeAll(deadBefore);
            require(fresh.isEmpty(), "Crystal Aura kept placing crystals after the player died: " + fresh);
            float turned = Math.abs(Mth.wrapDegrees(view(context).yaw() - deadView.yaw()));
            require(turned < 0.01f, "The view kept turning after the player died: " + turned);
            LOGGER.info("Death stop: no new crystals and {} degrees of view change in 60 ticks", turned);
        } finally {
            context.runOnClient(client -> live.crystalAura.enabled = false);
        }
    }

    /**
     * Waits until the fake opponent really stands on the spot the next phase expects. A blast can
     * throw it far enough that a respawn is still landing, and a pearl aimed at that would be short.
     */
    private static void settleOpponent(ClientGameTestContext context, TestServerContext server, double z) {
        Vec3 spot = new Vec3(2.5, 65.0, z);
        for (int attempt = 0; attempt < 60; attempt++) {
            if (opponent(server).distanceTo(spot) < 1.5) return;
            context.waitTicks(1);
        }
    }

    /** Removes everything the fight built above the obsidian floor, in fill-sized slices. */
    private static void clearArena(TestServerContext server) {
        for (int z = -44; z <= 24; z += 8) {
            server.runCommand("fill -24 65 " + z + " 24 120 " + (z + 7) + " minecraft:air");
        }
    }

    /** Moves the fake opponent onto the platform, respawning it if a blast knocked it out of the world. */
    private static void putOpponent(TestServerContext server, double x, double z) {
        server.runCommand(String.format(Locale.ROOT, "tp %s %.2f 65 %.2f 0 0", OPPONENT, x, z));
        if (gear(server) == 0) {
            server.runCommand(String.format(Locale.ROOT, "player %s spawn at %.2f 65 %.2f facing 0 0", OPPONENT, x, z));
        }
    }

    private static int gear(TestServerContext server) {
        return server.computeOnServer(minecraft -> {
            var player = minecraft.getPlayerList().getPlayerByName(OPPONENT);
            if (player == null) return 0;
            int worn = 0;
            for (var slot : new net.minecraft.world.entity.EquipmentSlot[] {
                    net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST,
                    net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET,
                    net.minecraft.world.entity.EquipmentSlot.OFFHAND}) {
                if (!player.getItemBySlot(slot).isEmpty()) worn++;
            }
            return worn;
        });
    }

    private static java.util.Set<Integer> crystalIds(TestServerContext server) {
        return server.computeOnServer(minecraft -> {
            java.util.Set<Integer> ids = new java.util.HashSet<>();
            for (EndCrystal crystal : minecraft.overworld().getEntitiesOfClass(EndCrystal.class, ARENA)) {
                ids.add(crystal.getId());
            }
            return ids;
        });
    }

    private static double distanceToOpponent(ClientGameTestContext context) {
        return context.computeOnClient(client -> client.level.players().stream()
                .filter(other -> other != client.player)
                .mapToDouble(client.player::distanceTo)
                .min().orElse(-1.0));
    }

    private static Vec3 opponent(TestServerContext server) {
        return server.computeOnServer(minecraft -> {
            var player = minecraft.getPlayerList().getPlayerByName(OPPONENT);
            return player == null ? Vec3.ZERO : player.position();
        });
    }

    private record View(float yaw, float pitch) { }

    private static View view(ClientGameTestContext context) {
        return context.computeOnClient(client -> new View(client.player.getYRot(), client.player.getXRot()));
    }

    private static String angle(View view) {
        return Math.round(view.yaw() * 2) / 2.0 + "/" + Math.round(view.pitch() * 2) / 2.0;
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
