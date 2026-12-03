package dev.donut.client.combat;

import dev.donut.client.autobuild.AutoBuilderController;
import dev.donut.client.autobuild.BuilderPathfinder;
import dev.donut.client.config.ClientConfig;
import dev.donut.client.modules.impl.ExtraCombatModules;
import dev.donut.client.config.CrystalAuraSettings;
import dev.donut.client.freecam.FreecamController;
import dev.donut.client.spectrebuilder.BuilderPlacement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Crystal PvP, run the way the combat section of a full auto-PvP client runs it: it picks the target
 * by itself, walks or pearls over to it, hits it with the best weapon in the hotbar, then places and
 * detonates end crystals without being asked. Every candidate base is scored by the damage its blast
 * would really do to the target and to us, through armour and whatever is in the way, at the spot the
 * target is moving into; the best scoring base wins and the rest are dropped. Safe mode refuses a
 * crystal that would cost more than it deals or could be lethal without a totem. Nothing happens
 * while a menu is open, in Freecam, or while AutoBuilder owns the player.
 */
public final class CrystalAuraController {
    private static CrystalAuraController instance;
    /** A crystal's blast reaches twelve blocks; only the inner part does useful damage. */
    private static final double BLAST_REACH = 12.0;
    /** How far ahead a target's own motion is allowed to move the crystal's mark. */
    private static final double PREDICT_LIMIT = 1.5;
    /**
     * Bases that get the full ray-sampled damage model each tick. The cheap pass orders them by
     * distance, so the ones left out are the far side of the field, where the blast is weakest.
     */
    private static final int EXPENSIVE_BUDGET = 12;
    /** Look targets within six blocks keep the angle the view already holds (squared). */
    private static final double AIM_STICK = 36.0;
    /** Degrees a block must be off the view before the camera bothers gliding over to it. */
    private static final float AIM_GLIDE = 7.0f;
    /**
     * Degrees per tick the view may turn. Fast, but sliced by the frame delta, so the camera sweeps
     * smoothly at the frame rate instead of jumping once per tick.
     */
    private static final float AIM_YAW_STEP = 32.0f;
    private static final float AIM_PITCH_STEP = 24.0f;
    /** Vanilla ender pearl launch speed, gravity and drag, used to plan a throw. */
    private static final double PEARL_SPEED = 1.5;
    private static final double PEARL_GRAVITY = 0.03;
    private static final double PEARL_DRAG = 0.99;
    /** Ticks between two pearl throws; also covers the flight and the teleport. */
    private static final int PEARL_COOLDOWN = 30;
    /** Every face of a base, because a crystal sits above it whichever face is clicked. */
    private static final Direction[] ANY_FACE = { Direction.UP, Direction.NORTH, Direction.SOUTH,
            Direction.EAST, Direction.WEST, Direction.DOWN };
    /** A block only lands in the cell above a support when that support's top face is clicked. */
    private static final Direction[] TOP_FACE = { Direction.UP };
    /** Chance that a new base is skipped for a tick, the way a hand misses a beat. */
    private static final float HESITATION = 0.02f;
    /** Blocks from the target at which the walk stops, so their base is inside reach. */
    private static final double WALK_STOP = 2.8;
    /** Degrees per tick the walk may turn the view; a path never whips the camera. */
    private static final float WALK_TURN = 12.0f;

    private final ClientConfig config;
    /** Everything that makes the timing and the aim uneven, like a person on a mouse. */
    private final Random random = new Random();
    /** Walks to the target over the terrain with ordinary player input. */
    private final Walk walk = new Walk();
    private LocalPlayer player;
    private ClientLevel level;
    private long tick;
    private long nextPlace;
    private long nextBreak;
    private long nextMelee;
    private long nextObsidian;
    /** Last tick the Safe Crystal debug line was pushed to the action bar. */
    private long safeTraceAt;
    private long nextPearl;
    private BlockPos placedObsidian;
    private long placedObsidianAt;
    /** The base the view is committed to; it stays chosen until its click lands. */
    private BlockPos clickBase;
    private long clickBaseAt;
    /** Bases whose face could not be clicked from here, so the chooser stops returning to them. */
    private final Set<BlockPos> skippedBases = new HashSet<>();
    private long skippedAt;
    /** The point the view is parked on while Steady aim holds one angle. */
    private Vec3 aimAnchor;
    /** The angle the view is gliding toward, and the last tick a frame moved it. */
    private float aimTargetYaw;
    private float aimTargetPitch;
    private boolean aimHeld;
    private long aimFrameTick;
    private float lastPartial;
    /** The position last put on the wire, so a still player only sends the angle. */
    private Vec3 sentPos;
    /** Turn already spent this tick, so frames and the tick itself can never exceed the cap. */
    private float yawTurned;
    private float pitchTurned;
    /** Who we are currently reacting to, and when the reaction is allowed to start. */
    private int lastTargetId = -1;
    private long reactAt;
    /** This tick's turn allowance, wobbled a little so a fast sweep never repeats one step. */
    private float yawCap = AIM_YAW_STEP;
    private float pitchCap = AIM_PITCH_STEP;


    private CrystalAuraController(ClientConfig config) { this.config = config; }

    public static CrystalAuraController install(ClientConfig config) {
        instance = new CrystalAuraController(config);
        return instance;
    }

    public static CrystalAuraController get() { return instance; }

    /** Paths toward the target over the real terrain, the walk owning the view while it moves. */
    private void walkToward(Minecraft client, Player target) {
        // Clicks carry their own angle now, so the camera is free to look where the walking goes.
        aimHeld = false;
        walk.toward(client, target.position());
    }

    /**
     * Turns toward the walk's route out of the same tick budget the aim uses, so walking and aiming
     * together can never add up to a turn faster than the cap.
     */
    private void walkTurn(LocalPlayer player, float yaw) {
        float delta = Mth.wrapDegrees(yaw - player.getYRot());
        float step = Math.min(Math.abs(delta), Math.min(WALK_TURN, Math.max(0.0f, yawCap - yawTurned)));
        if (step < 1.0f) return;
        yawTurned += step;
        player.setYRot(player.getYRot() + Math.copySign(step, delta));
    }

    public void tick(Minecraft client) {
        CrystalAuraSettings settings = config.crystalAura;
        if (client.player != player || client.level != level) {
            player = client.player;
            level = client.level;
            reset();
        }
        if (!settings.enabled) { reset(); return; }
        // Death cancels everything at once: no crystal is placed or broken on a dead player.
        if (isDead(client)) { reset(); return; }
        if (!canAct(client)) { walk.release(); return; }
        tick++;
        yawTurned = 0.0f;
        pitchTurned = 0.0f;
        // The debug line reports the last safe decision: which path ran, and why the shield failed.
        if (ExtraCombatModules.safeCrystal() && ExtraCombatModules.safeCrystalDebug()
                && tick - safeTraceAt >= 20) {
            String line = ExtraCombatModules.safeCrystalTrace();
            if (!line.isEmpty()) {
                safeTraceAt = tick;
                client.player.displayClientMessage(Component.literal("SafeCrystal: " + line), true);
            }
        }
        // The allowance itself varies from tick to tick, the way a hand never turns the same amount.
        yawCap = AIM_YAW_STEP * (0.88f + random.nextFloat() * 0.12f);
        pitchCap = AIM_PITCH_STEP * (0.88f + random.nextFloat() * 0.12f);
        // Frames normally move the aim; if nothing is being drawn it still has to get there.
        if (aimHeld && aimFrameTick < tick - 1) advanceAim(client, 1.0f);
        // A target outside crystal range is walked or pearled down instead of being left alone.
        int search = Math.max(settings.range, Math.max(settings.chase ? settings.chaseRange : 0,
                settings.pearl ? settings.pearlRange : 0));
        Player target = nearestTarget(client, search);
        if (target == null) { walk.release(); return; }
        double distance = Math.sqrt(client.player.distanceToSqr(target));
        if (distance > settings.range) {
            if (settings.pearl) pearlChase(client, target);
            if (settings.chase) walkToward(client, target); else walk.release();
            return;
        }
        // Close the last couple of blocks so their base, not only their body, comes into reach.
        // Safe Crystal's punch only lands from arm's length, so it closes in even with chase off.
        boolean needPunch = ExtraCombatModules.safeCrystal() && ExtraCombatModules.safeCrystalPunch();
        if ((settings.chase || needPunch) && distance > WALK_STOP) walkToward(client, target);
        else walk.release();
        // A human takes a moment to notice a new opponent before reacting to them.
        if (target.getId() != lastTargetId) {
            lastTargetId = target.getId();
            reactAt = tick + random.nextInt(2);
        }
        if (tick < reactAt) return;
        // Hit the opponent before spending ticks on crystals: a charged swing always goes first.
        // Safe Crystal forces the punch before its fallback crystal.
        if (settings.melee || (ExtraCombatModules.safeCrystal() && ExtraCombatModules.safeCrystalPunch())) {
            melee(client, target);
        }
        // Breaking is where the damage comes from, so every crystal in reach goes every tick, and
        // each swing carries its own angle instead of waiting for the camera.
        if (tick >= nextBreak) breakCrystals(client, target, settings);
        if (tick < nextPlace) return;
        // Obsidian we just placed needs the server to confirm it, but that wait no longer blocks
        // crystals on the other bases.
        if (placedObsidian != null && tick >= placedObsidianAt) {
            BlockPos pending = placedObsidian;
            placedObsidian = null;
            if (isBase(client.level.getBlockState(pending))
                    && placeOn(client, pending, Items.END_CRYSTAL, ANY_FACE, pending.above(), target, settings)) {
                trace("crystal on placed obsidian " + where(pending));
                nextPlace = tick + delay(settings.placeDelay);
                return;
            }
        }
        // One aim at a time. The committed base owns the tick until its click lands: choosing a
        // second target while the view was still gliding kept the camera swinging between two faces,
        // so neither click ever fired.
        if (clickBase != null && !placeable(client, clickBase)) clickBase = null;
        if (clickBase != null && tick - clickBaseAt > 5) {
            // The view never found a face it could click from here, so this block is not a base from
            // this spot: drop it and look elsewhere instead of retrying it forever.
            skippedBases.add(clickBase);
            skippedAt = tick;
            clickBase = null;
        }
        if (tick - skippedAt > 60) skippedBases.clear();
        if (clickBase == null) {
            // Placements keep the odd missed beat, but only while a new base is being chosen.
            if (random.nextFloat() < HESITATION) return;
            double floor = damageFloor(settings, target);
            Bases bases = findBases(client, target, settings, floor);
            if (bases.bases().isEmpty() && !skippedBases.isEmpty()) {
                // Everything nearby is skipped: try the whole area again rather than stand still.
                skippedBases.clear();
                bases = findBases(client, target, settings, floor);
            }
            if (bases.bases().isEmpty()) {
                // Nothing clears the damage floor from here, so the target still gets the best crystal
                // that is safe for us instead of the aura standing there doing nothing.
                bases = findBases(client, target, settings, 0.0);
            }
            if (!bases.bases().isEmpty()) { clickBase = bases.bases().get(0); clickBaseAt = tick; }
        }
        if (clickBase != null) {
            if (placeOn(client, clickBase, Items.END_CRYSTAL, ANY_FACE, clickBase.above(), target, settings)) {
                trace("crystal on base " + where(clickBase));
                clickBase = null;
                nextPlace = tick + delay(settings.placeDelay);
            }
            return;
        }
        if (settings.placeObsidian && tick >= nextObsidian) {
            SpotOutcome outcome = findObsidianSpot(client, target, settings);
            Spot spot = outcome.spot();
            if (spot != null && placeOn(client, spot.click(), Items.OBSIDIAN, new Direction[]{spot.face()},
                    spot.cell(), target, settings)) {
                placedObsidian = spot.cell();
                trace("obsidian " + spot.how() + " " + where(spot.cell()));
                // Safe Crystal wants the crystal on the next tick, not after the usual beat.
                placedObsidianAt = tick + (ExtraCombatModules.safeCrystal() ? 1 : 2);
                nextObsidian = tick + 1;
            } else {
                nextObsidian = tick + 2;
                if (ExtraCombatModules.safeCrystal()) trace(outcome.failure());
            }
        }
    }

    public void disconnect() {
        player = null;
        level = null;
        reset();
    }

    private void reset() {
        tick = 0;
        nextPlace = 0;
        nextBreak = 0;
        nextMelee = 0;
        nextObsidian = 0;
        placedObsidian = null;
        placedObsidianAt = 0;
        clickBase = null;
        clickBaseAt = 0;
        skippedBases.clear();
        skippedAt = 0;
        yawCap = AIM_YAW_STEP;
        pitchCap = AIM_PITCH_STEP;
        nextPearl = 0;
        aimAnchor = null;
        aimHeld = false;
        aimFrameTick = 0;
        lastPartial = 0.0f;
        sentPos = null;
        lastTargetId = -1;
        reactAt = 0;
        walk.release();
    }

    /**
     * Out of crystal range: throw one ender pearl on the arc that lands closest to the target, so
     * the crystal cycle can start again from there. A throw is skipped when the best arc does not
     * actually gain ground, would leave our own level, or when no pearl is in the inventory.
     */
    private void pearlChase(Minecraft client, Player target) {
        aimAnchor = null;
        if (tick < nextPearl || !client.player.onGround()) return;
        if (client.player.isUsingItem() || client.player.isPassenger()) return;
        Vec3 eye = client.player.getEyePosition();
        double current = Math.hypot(target.getX() - eye.x, target.getZ() - eye.z);
        float yaw = yawTo(eye, target.position());
        float bestYaw = yaw, bestPitch = 0;
        double best = Double.POSITIVE_INFINITY;
        for (float pitch = 10.0f; pitch >= -60.0f; pitch -= 4.0f) {
            Vec3 landing = tracePearl(client, eye, yaw, pitch);
            if (landing == null) continue;
            if (Math.abs(landing.y - client.player.getY()) > 8.0) continue;
            if (Math.hypot(landing.x - eye.x, landing.z - eye.z) < 3.0) continue;
            double distance = Math.hypot(landing.x - target.getX(), landing.z - target.getZ());
            if (distance < best) { best = distance; bestYaw = yaw; bestPitch = pitch; }
        }
        if (best > current - 3.0) return;
        if (!holdItem(client, Items.ENDER_PEARL)) { nextPearl = tick + 10; return; }
        // A pearl flies where the view points, so this one throw is aimed exactly: the angle goes
        // out first and the throw follows it, with a small human error in the aim.
        setAngle(client, bestYaw + (random.nextFloat() - 0.5f) * 3.0f,
                bestPitch + (random.nextFloat() - 0.5f) * 2.0f);
        syncMovement(client, client.player.getYRot(), client.player.getXRot());
        client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND);
        client.player.swing(InteractionHand.MAIN_HAND);
        nextPearl = tick + PEARL_COOLDOWN;
    }

    /** Where a pearl thrown from here with this view would land, or null when it misses. */
    private Vec3 tracePearl(Minecraft client, Vec3 from, float yaw, float pitch) {
        double yawRad = Math.toRadians(yaw), pitchRad = Math.toRadians(pitch);
        double vx = -Math.sin(yawRad) * Math.cos(pitchRad) * PEARL_SPEED;
        double vy = -Math.sin(pitchRad) * PEARL_SPEED;
        double vz = Math.cos(yawRad) * Math.cos(pitchRad) * PEARL_SPEED;
        double x = from.x, y = from.y, z = from.z;
        for (int step = 0; step < 100; step++) {
            x += vx;
            y += vy;
            z += vz;
            if (y < client.level.getMinY()) return null;
            BlockPos pos = BlockPos.containing(x, y, z);
            if (!client.level.getBlockState(pos).getCollisionShape(client.level, pos).isEmpty()) {
                return new Vec3(x, y, z);
            }
            vx *= PEARL_DRAG;
            vy = (vy - PEARL_GRAVITY) * PEARL_DRAG;
            vz *= PEARL_DRAG;
        }
        return null;
    }

    /** The same conditions the rest of the client uses before touching the world. */
    private static boolean canAct(Minecraft client) {
        return client.player != null && client.level != null && client.gameMode != null
                && client.screen == null && !client.isPaused() && client.getConnection() != null
                && !client.player.isRemoved() && client.player.isAlive()
                && !client.player.isPassenger() && !client.player.isUsingItem()
                && !FreecamController.enabled()
                && !AutoBuilderController.get().isRunning()
                && !BuilderPlacement.placing();
    }

    /** Dead is dead: nothing is placed, broken or thrown once the player is dying. */
    private static boolean isDead(Minecraft client) {
        return client.player == null || client.player.isDeadOrDying() || client.player.getHealth() <= 0.0f;
    }

    private Player nearestTarget(Minecraft client, int range) {
        Player best = null;
        double nearest = (double) range * range;
        for (Player candidate : client.level.players()) {
            if (candidate == client.player || candidate.isSpectator() || !candidate.isAlive()) continue;
            double distance = client.player.distanceToSqr(candidate);
            if (distance > nearest) continue;
            nearest = distance;
            best = candidate;
        }
        return best;
    }

    /** One charged swing at the target, with a weapon in hand instead of the crystal stack. */
    private void melee(Minecraft client, Player target) {
        if (tick < nextMelee) return;
        double reach = client.player.entityInteractionRange();
        if (client.player.distanceToSqr(target) > reach * reach) return;
        if (client.player.getAttackStrengthScale(0.5f) < 0.9f + random.nextFloat() * 0.08f) return;
        if (!isWeapon(client.player.getMainHandItem())) {
            // A punch with an empty hand still lands; only swap when a weapon is actually carried.
            int weapon = weaponSlot(client);
            if (weapon >= 0) client.player.getInventory().setSelectedSlot(weapon);
        }
        strike(client, target);
        nextMelee = tick + 1;
        if (ExtraCombatModules.safeCrystal()) trace("punch " + target.getName().getString());
    }

    /**
     * Breaks every crystal in our reach that would hurt the target, closest to them first. Each
     * swing carries the angle to the crystal, so the camera never has to be on it and no tick is
     * spent turning: everything in reach is hit on the tick it is seen.
     */
    private void breakCrystals(Minecraft client, Player target, CrystalAuraSettings settings) {
        AABB search = new AABB(target.position().add(-6, -4, -6), target.position().add(6, 4, 6));
        List<EndCrystal> crystals = new ArrayList<>();
        for (EndCrystal crystal : client.level.getEntitiesOfClass(EndCrystal.class, search)) {
            if (!crystal.isAlive()) continue;
            if (!client.player.isWithinEntityInteractionRange(crystal, client.player.entityInteractionRange())) continue;
            Vec3 center = crystal.getBoundingBox().getCenter();
            double hit = targetDamage(target, center, settings);
            if (hit < 1.0) continue;
            if (!acceptable(client, reducedDamage(client.player, center), hit, settings)) continue;
            crystals.add(crystal);
        }
        if (crystals.isEmpty()) return;
        crystals.sort(Comparator.comparingDouble(crystal -> crystal.distanceToSqr(target)));
        for (EndCrystal crystal : crystals) strike(client, crystal);
        nextBreak = tick + delay(settings.breakDelay);
    }

    /**
     * One swing with its own angle on the wire, so the server accepts it from any camera position.
     * Vanilla never required the view for an attack; a strict server does, and this satisfies both
     * without spending a tick turning the camera onto the entity.
     */
    private void strike(Minecraft client, Entity entity) {
        float[] angles = anglesTo(client.player.getEyePosition(), entity.getBoundingBox().getCenter());
        syncMovement(client, angles[0], angles[1]);
        client.gameMode.attack(client.player, entity);
        client.player.swing(InteractionHand.MAIN_HAND);
    }

    /**
     * The obsidian or bedrock cell nearest the target that still has a free crystal cell above it.
     * The area around ourselves is searched too: after a blast knocks us back, everything near the
     * target can be out of reach while the block under our feet is a perfectly good base.
     */
    private Bases findBases(Minecraft client, Player target, CrystalAuraSettings settings,
                            double floor) {
        if (ExtraCombatModules.safeCrystal()) {
            if (!shieldMode()) {
                // Feet mode: the base sits one block under the target, crystal at their feet.
                int level = target.blockPosition().getY() - ExtraCombatModules.safeCrystalHeight();
                return basesAt(client, target, settings, floor, level);
            }
            // Shield mode: the obsidian goes one block above our own feet, so we stand under it and
            // it shields the blast; the crystal on top sits level with the target.
            int level = client.player.blockPosition().getY() + ExtraCombatModules.safeCrystalHeight();
            Bases shield = basesAt(client, target, settings, floor, level);
            trace(shield.bases().isEmpty()
                    ? "shield base failed: " + shield.failure()
                    : "shield base y=" + level + " " + where(shield.bases().get(0)));
            return shield;
        }
        return basesAt(client, target, settings, floor, Integer.MIN_VALUE);
    }

    private Bases basesAt(Minecraft client, Player target, CrystalAuraSettings settings,
                          double floor, int level) {
        BlockPos own = client.player.blockPosition();
        Vec3 eye = client.player.getEyePosition();
        double reach = clickReach(client.player);
        List<Score> found = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        boolean safeLevel = level != Integer.MIN_VALUE;
        int span = safeLevel ? 2 : 4;
        // The safe base belongs to the opponent, never to our own column.
        BlockPos[] centers = safeLevel ? new BlockPos[] { target.blockPosition() }
                : new BlockPos[] { target.blockPosition(), own };
        int wrongBlock = 0, blockedAbove = 0, outOfReach = 0;
        for (BlockPos center : centers) {
            BlockPos from = safeLevel ? new BlockPos(center.getX() - span, level, center.getZ() - span)
                    : center.offset(-4, -2, -4);
            BlockPos to = safeLevel ? new BlockPos(center.getX() + span, level, center.getZ() + span)
                    : center.offset(4, 2, 4);
            for (BlockPos base : BlockPos.betweenClosed(from, to)) {
                if (!seen.add(base.asLong())) continue;
                if (safeLevel && base.getX() == own.getX() && base.getZ() == own.getZ()) continue;
                if (skippedBases.contains(base)) continue;
                if (!isBase(client.level.getBlockState(base))) { wrongBlock++; continue; }
                if (!client.level.isEmptyBlock(base.above())) { blockedAbove++; continue; }
                // A crystal is two blocks wide, so it also fills the cell above the block next door.
                // At the safe level that cell holds the target's own legs, which may stay there.
                if (!safeLevel && blockedCell(client, base.above())) { blockedAbove++; continue; }
                // Only a base with a face close enough to really click is worth committing the view
                // to; a block at the edge of reach can never land a hit and stalls the whole cycle.
                if (faceDistance(eye, base) > reach) { outOfReach++; continue; }
                Vec3 crystalCenter = crystalCenter(base);
                // Cheap first pass: the blast the base would deal with nothing in the way, which is
                // the same ranking as distance. Only the best of these are worth ray sampling.
                double score = -upperDamage(target, crystalCenter);
                // Prefer a base the view already points at: a turn costs ticks a click could use.
                score += Math.abs(Mth.wrapDegrees(yawTo(eye, crystalCenter) - client.player.getYRot())) * 0.05;
                // Stay on our own level: a crystal at our feet is faster and harder to walk out of.
                if (settings.feetLevel) score += Math.abs(base.getY() + 1 - own.getY()) * 0.4;
                found.add(new Score(base.immutable(), score));
            }
        }
        if (found.isEmpty()) {
            return new Bases(List.of(), whyBase(safeLevel, level, wrongBlock, blockedAbove, outOfReach));
        }
        found.sort(Comparator.comparingDouble(Score::score));
        // Second pass, on the best few: what the blast would really do to them and to us, through
        // armour and whatever stands between, at the spot they are moving into.
        List<Score> ranked = new ArrayList<>();
        int weak = 0, unsafe = 0;
        for (int index = 0; index < found.size() && index < EXPENSIVE_BUDGET; index++) {
            Score candidate = found.get(index);
            Vec3 crystalCenter = crystalCenter(candidate.pos());
            double hit = targetDamage(target, crystalCenter, settings);
            // A crystal the target barely feels is not worth the click, even when the floor is dropped.
            if (hit < 1.0 || hit < floor) { weak++; continue; }
            if (!acceptable(client, reducedDamage(client.player, crystalCenter), hit, settings)) {
                unsafe++;
                continue;
            }
            ranked.add(new Score(candidate.pos(), -hit));
        }
        if (ranked.isEmpty()) {
            return new Bases(List.of(), "no base cleared damage/safety (" + weak + " weak, " + unsafe + " unsafe)");
        }
        ranked.sort(Comparator.comparingDouble(Score::score));
        return new Bases(ranked.stream().map(Score::pos).toList(), "");
    }

    /** Plain words for an empty base sweep, so the debug line can say what was in the way. */
    private static String whyBase(boolean safeLevel, int level, int wrongBlock, int blockedAbove, int outOfReach) {
        StringBuilder why = new StringBuilder();
        if (wrongBlock > 0) why.append(wrongBlock).append(" cell(s) not obsidian ");
        if (blockedAbove > 0) why.append(blockedAbove).append(" with the crystal cell blocked ");
        if (outOfReach > 0) why.append(outOfReach).append(" out of reach ");
        if (why.isEmpty()) return safeLevel ? "nothing at y=" + level : "no base nearby";
        return why.toString().trim();
    }

    /** The blast a crystal would deal to a body with nothing in the way: an upper bound. */
    private static double upperDamage(Entity entity, Vec3 center) {
        double distance = entity.position().distanceTo(center);
        if (distance >= BLAST_REACH) return 0.0;
        double impact = 1.0 - distance / BLAST_REACH;
        return (impact * impact + impact) / 2.0 * 84.0 + 1.0;
    }

    private record Score(BlockPos pos, double score) { }

    /** The bases that cleared the checks this tick, or why none did. */
    private record Bases(List<BlockPos> bases, String failure) { }

    /** Our own obsidian cell, the block and face that accepts the click, and how it sits. */
    private record Spot(BlockPos cell, BlockPos click, Direction face, String how) { }

    /** A spot, or why no spot was found. */
    private record SpotOutcome(Spot spot, String failure) { }

    private static boolean shieldMode() {
        return !"Feet".equals(ExtraCombatModules.safeCrystalMode());
    }

    private static void trace(String message) {
        ExtraCombatModules.traceSafeCrystal(message);
    }

    private static String where(BlockPos pos) {
        return "(" + pos.getX() + "," + pos.getY() + "," + pos.getZ() + ")";
    }

    /** A free cell with a solid block under it, near the target or near us, for our own obsidian. */
    private SpotOutcome findObsidianSpot(Minecraft client, Player target, CrystalAuraSettings settings) {
        if (ExtraCombatModules.safeCrystal()) {
            if (!shieldMode()) {
                int level = target.blockPosition().getY() - ExtraCombatModules.safeCrystalHeight();
                SpotOutcome feet = obsidianAt(client, target, settings, level, false, true, false, "feet");
                if (feet.spot() != null) return feet;
                return obsidianAt(client, target, settings, Integer.MIN_VALUE, true, true, false, "fallback");
            }
            // The shield cell sits one block above our feet, so we end up below the obsidian.
            int level = client.player.blockPosition().getY() + ExtraCombatModules.safeCrystalHeight();
            SpotOutcome shield = obsidianAt(client, target, settings, level, true, true, true, "shield");
            if (shield.spot() != null) return shield;
            // Nothing to build the shield on: a normal spot by the target, never one above us.
            SpotOutcome fallback = obsidianAt(client, target, settings, Integer.MIN_VALUE, true, true, false, "fallback");
            return fallback.spot() != null
                    ? new SpotOutcome(fallback.spot(), "shield failed (" + shield.failure() + ")")
                    : new SpotOutcome(null, "shield failed (" + shield.failure() + "); " + fallback.failure());
        }
        return obsidianAt(client, target, settings, Integer.MIN_VALUE, false, true, false, "normal");
    }

    private SpotOutcome obsidianAt(Minecraft client, Player target, CrystalAuraSettings settings, int level,
                                   boolean targetOnly, boolean wall, boolean shielded, String label) {
        BlockPos own = client.player.blockPosition();
        Vec3 eye = client.player.getEyePosition();
        double reach = clickReach(client.player);
        Spot best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        Set<Long> seen = new HashSet<>();
        boolean safeLevel = level != Integer.MIN_VALUE;
        boolean narrow = safeLevel || targetOnly;
        int span = safeLevel ? 2 : 4;
        BlockPos[] centers = narrow ? new BlockPos[] { target.blockPosition() }
                : new BlockPos[] { target.blockPosition(), own };
        int occupied = 0, unsupported = 0, outOfReach = 0, unsafe = 0;
        // The cheapest blast we refused, so the debug line can say what the safety check weighed.
        double cheapestSelf = Double.MAX_VALUE;
        for (BlockPos center : centers) {
            BlockPos from = safeLevel ? new BlockPos(center.getX() - span, level, center.getZ() - span)
                    : center.offset(-4, -1, -4);
            BlockPos to = safeLevel ? new BlockPos(center.getX() + span, level, center.getZ() + span)
                    : center.offset(4, 1, 4);
            for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
                if (!seen.add(pos.asLong())) continue;
                if (narrow && pos.getX() == own.getX() && pos.getZ() == own.getZ()) continue;
                BlockState state = client.level.getBlockState(pos);
                if (!state.canBeReplaced() || !state.getFluidState().isEmpty()) continue;
                if (!client.level.isEmptyBlock(pos.above())) continue;
                if (!client.level.getEntities((Entity) null, new AABB(pos)).isEmpty()) { occupied++; continue; }
                // A top face first: the click every server expects. With nothing underneath, a
                // neighbouring block's side takes the same placement, which is how the shield goes
                // in above the player on flat ground.
                BlockPos support = pos.below();
                BlockPos clickAt;
                Direction face;
                if (client.level.getBlockState(support).isFaceSturdy(client.level, support, Direction.UP)) {
                    clickAt = support;
                    face = Direction.UP;
                } else {
                    face = wall ? sideFace(client, pos) : null;
                    if (face == null) { unsupported++; continue; }
                    clickAt = pos.relative(face.getOpposite());
                }
                if (faceDistance(eye, clickAt) > reach) { outOfReach++; continue; }
                Vec3 crystalCenter = crystalCenter(pos);
                double hit = targetDamage(target, crystalCenter, settings);
                double self = reducedDamage(client.player, crystalCenter);
                if (shielded) {
                    // A shield cell exists to make its crystal safe, so it is not refused for what
                    // that crystal would cost before the block is down: the obsidian is the shield.
                    // The crystal itself is checked again once it sits on the placed block.
                    if (hit < 1.0) { unsafe++; cheapestSelf = Math.min(cheapestSelf, self); continue; }
                } else if (hit < 1.0 || !acceptable(client, self, hit, settings)) {
                    unsafe++;
                    cheapestSelf = Math.min(cheapestSelf, self);
                    continue;
                }
                double score = -hit;
                score += Math.abs(Mth.wrapDegrees(yawTo(eye, crystalCenter) - client.player.getYRot())) * 0.05;
                if (settings.feetLevel) score += Math.abs(pos.getY() + 1 - own.getY()) * 0.4;
                if (score < bestScore) {
                    bestScore = score;
                    best = new Spot(pos.immutable(), clickAt.immutable(), face,
                            label + (face == Direction.UP ? " top" : " side " + face.getName()));
                }
            }
        }
        if (best != null) return new SpotOutcome(best, "");
        StringBuilder why = new StringBuilder();
        if (occupied > 0) why.append(occupied).append(" cell(s) occupied ");
        if (unsupported > 0) why.append(unsupported).append(" without support or a side ");
        if (outOfReach > 0) why.append(outOfReach).append(" out of reach ");
        if (unsafe > 0) {
            why.append(unsafe).append(" unsafe");
            if (cheapestSelf < Double.MAX_VALUE) why.append(" (cheapest self ").append(Math.round(cheapestSelf)).append(")");
            why.append(' ');
        }
        return new SpotOutcome(null, why.isEmpty() ? "no free cell at y=" + level : why.toString().trim());
    }

    /** A neighbouring block whose side would accept our block, or null when none does. */
    private static Direction sideFace(Minecraft client, BlockPos pos) {
        for (Direction side : new Direction[] { Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST }) {
            BlockPos support = pos.relative(side.getOpposite());
            BlockState state = client.level.getBlockState(support);
            if (state.isFaceSturdy(client.level, support, side)) return side;
        }
        return null;
    }

    /**
     * Holds the item, puts the view on a face that is really in sight, and clicks that face. A
     * server judges an interaction against the angle and the slot it already has, and a strict
     * anticheat compares the click with the ray that angle makes, so the angle is put on the wire
     * first and the hit comes from that same ray instead of an invented point.
     */
    private boolean placeOn(Minecraft client, BlockPos clickAt, Item item, Direction[] faces, BlockPos cell,
                            Player target, CrystalAuraSettings settings) {
        // Only a crystal carries a blast, and only a crystal has to clear the safety gate here. An
        // obsidian block on its own is harmless; pricing the crystal before its shield is down is
        // what refused every shield spot, because the block that makes the spot safe was not there
        // yet. The crystal placed on top of it is checked again, with the shield in the world.
        if (item == Items.END_CRYSTAL) {
            Vec3 center = crystalCenter(cell.below());
            if (!acceptable(client, reducedDamage(client.player, center), targetDamage(target, center, settings),
                    settings)) return false;
        }
        if (!holdItem(client, item)) return false;
        Direction face = aimAtFace(client, clickAt, faces);
        return face != null && click(client, clickAt, face, settings);
    }

    private boolean click(Minecraft client, BlockPos pos, Direction face, CrystalAuraSettings settings) {
        Vec3 eye = client.player.getEyePosition();
        float[] angles = anglesTo(eye, faceCentre(pos, face));
        Vec3 end = eye.add(lookVector(angles[0], angles[1]).scale(clickReach(client.player) + 0.25));
        HitResult clip = client.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, client.player));
        if (!(clip instanceof BlockHitResult hit) || !hit.getBlockPos().equals(pos)
                || hit.getDirection() != face) return false;
        // The exact angle goes out with the click, so the server judges it against the face that is
        // really in sight. The camera follows for the player's eyes, at its own pace: a placement no
        // longer costs the ticks the view needs to get there.
        syncMovement(client, angles[0], angles[1]);
        // The click itself is already on the wire, so the camera only follows when the block is far
        // enough off the view to be worth moving for. Close blocks leave it where the player put it.
        float turn = Math.abs(Mth.wrapDegrees(angles[0] - client.player.getYRot()));
        float tilt = Math.abs(angles[1] - client.player.getXRot());
        if (!settings.steadyAim) setAngle(client, angles[0], angles[1]);
        else if (turn > AIM_GLIDE || tilt > AIM_GLIDE) aimToward(client, angles[0], angles[1]);
        InteractionResult result = client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, hit);
        if (result.consumesAction()) client.player.swing(InteractionHand.MAIN_HAND);
        return result.consumesAction();
    }

    /** A hair inside the real reach: the server judges the click against a position a tick old. */
    private static double clickReach(LocalPlayer player) {
        return Math.max(2.0, player.blockInteractionRange() - 0.2);
    }

    /**
     * Puts the current angle, and the position once it has moved since the last send, on the wire
     * before an interaction. Vanilla only sends a rotation at the end of the tick, so without this
     * the server would judge the click against the previous angle and a position of its own.
     */
    private void syncMovement(Minecraft client, float yaw, float pitch) {
        LocalPlayer player = client.player;
        Vec3 pos = player.position();
        if (sentPos != null && sentPos.distanceToSqr(pos) < 1.0E-4) {
            client.getConnection().send(new ServerboundMovePlayerPacket.Rot(
                    yaw, pitch, player.onGround(), player.horizontalCollision));
            return;
        }
        sentPos = pos;
        client.getConnection().send(new ServerboundMovePlayerPacket.PosRot(pos.x, pos.y, pos.z,
                yaw, pitch, player.onGround(), player.horizontalCollision));
    }

    /**
     * The first face of the block that is inside reach and really in sight. The click puts that very
     * angle on the wire, so the camera does not have to be there first and a placement costs no aim
     * ticks at all.
     */
    private Direction aimAtFace(Minecraft client, BlockPos pos, Direction[] faces) {
        Vec3 eye = client.player.getEyePosition();
        double reach = clickReach(client.player);
        for (Direction face : faces) {
            Vec3 point = faceCentre(pos, face);
            if (eye.distanceToSqr(point) > reach * reach) continue;
            if (!inSight(client, eye, point, pos, face)) continue;
            return face;
        }
        return null;
    }

    /** Line of sight to that face, independent of where the view happens to point. */
    private static boolean inSight(Minecraft client, Vec3 eye, Vec3 point, BlockPos pos, Direction face) {
        Vec3 inside = point.subtract(Vec3.atLowerCornerOf(face.getUnitVec3i()).scale(0.002));
        HitResult hit = client.level.clip(new ClipContext(eye, inside, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, client.player));
        return hit instanceof BlockHitResult block && block.getBlockPos().equals(pos)
                && block.getDirection() == face;
    }

    private static Vec3 faceCentre(BlockPos pos, Direction face) {
        return new Vec3(pos.getX() + 0.5 + face.getStepX() * 0.5,
                pos.getY() + 0.5 + face.getStepY() * 0.5,
                pos.getZ() + 0.5 + face.getStepZ() * 0.5);
    }

    /** Yaw and pitch that point from the eyes at a point, the way vanilla turns a player. */
    private static float[] anglesTo(Vec3 eye, Vec3 point) {
        double dx = point.x - eye.x, dy = point.y - eye.y, dz = point.z - eye.z;
        return new float[] { (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0),
                (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))) };
    }

    /** The unit vector a player with this yaw and pitch looks along, as the server computes it. */
    private static Vec3 lookVector(float yaw, float pitch) {
        double yawRad = Math.toRadians(yaw), pitchRad = Math.toRadians(pitch);
        return new Vec3(-Math.sin(yawRad) * Math.cos(pitchRad), -Math.sin(pitchRad),
                Math.cos(yawRad) * Math.cos(pitchRad));
    }

    /**
     * Safe mode, guarded the way a damage aura guards itself: a totem in the offhand covers a
     * crystal at our own feet, and without one the blast may never take more than the limit, may
     * never be lethal, and has to beat what it costs us by the margin.
     */
    private static boolean acceptable(Minecraft client, double self, double hit,
                                      CrystalAuraSettings settings) {
        if (!settings.safeMode) return true;
        if (client.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) return true;
        if (self > settings.maxSelfDamage) return false;
        double health = client.player.getHealth() + client.player.getAbsorptionAmount();
        if (health < settings.minHealth) return false;
        if (self + 1.0 >= health) return false;
        return hit - self >= settings.selfMargin;
    }

    /** The damage a base has to clear: a low target is worth hitting even with weak crystals. */
    private static double damageFloor(CrystalAuraSettings settings, Player target) {
        if (settings.facePlace && target.getHealth() <= settings.facePlaceHp) return 1.0;
        return settings.minTargetDamage;
    }

    /** What a crystal at that point would do to the target, moving the way they are moving. */
    private static double targetDamage(Player target, Vec3 center, CrystalAuraSettings settings) {
        if (!settings.predict || settings.predictTicks <= 0) return reducedDamage(target, center);
        Vec3 offset = target.getDeltaMovement().scale(settings.predictTicks);
        // A launch throws the motion far out in a single tick; only the body has to be met.
        if (offset.length() > PREDICT_LIMIT) offset = offset.normalize().scale(PREDICT_LIMIT);
        return reducedDamage(target, center, offset);
    }

    /**
     * Vanilla's explosion falloff, scaled by how much of the body the blast can actually see: the
     * same shape the game uses, so a base behind a wall scores low instead of looking free damage.
     */
    private static double damageTo(Entity entity, Vec3 center) {
        return damageTo(entity, center, Vec3.ZERO);
    }

    private static double damageTo(Entity entity, Vec3 center, Vec3 offset) {
        double distance = entity.position().add(offset).distanceTo(center);
        if (distance >= BLAST_REACH) return 0.0;
        AABB box = entity.getBoundingBox().move(offset);
        double impact = (1.0 - distance / BLAST_REACH) * seenPercent(center, box);
        return (impact * impact + impact) / 2.0 * 84.0 + 1.0;
    }

    /**
     * The share of the blast that reaches the body, sampled the way vanilla samples it: a grid of
     * rays out from the centre to the hitbox, counting the ones no block is in the way of. The grid
     * is coarser than the game's, which keeps a whole field of bases cheap to score.
     */
    private static double seenPercent(Vec3 center, AABB box) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) return 0.0;
        double xStep = 1.0 / (box.getXsize() * 1.5 + 1.0);
        double yStep = 1.0 / (box.getYsize() * 1.5 + 1.0);
        double zStep = 1.0 / (box.getZsize() * 1.5 + 1.0);
        int clear = 0;
        int total = 0;
        for (double x = 0.0; x <= 1.0; x += xStep) {
            for (double y = 0.0; y <= 1.0; y += yStep) {
                for (double z = 0.0; z <= 1.0; z += zStep) {
                    Vec3 sample = new Vec3(Mth.lerp(x, box.minX, box.maxX), Mth.lerp(y, box.minY, box.maxY),
                            Mth.lerp(z, box.minZ, box.maxZ));
                    total++;
                    HitResult ray = client.level.clip(new ClipContext(center, sample,
                            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, client.player));
                    if (ray.getType() == HitResult.Type.MISS) clear++;
                }
            }
        }
        return total == 0 ? 0.0 : (double) clear / total;
    }

    /** What the blast does after armour and resistance, the way the game applies both. */
    private static double reducedDamage(Player victim, Vec3 center) {
        return reducedDamage(victim, center, Vec3.ZERO);
    }

    private static double reducedDamage(Player victim, Vec3 center, Vec3 offset) {
        double damage = damageTo(victim, center, offset);
        if (damage <= 0.0) return 0.0;
        double armour = victim.getArmorValue();
        double toughness = victim.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        double absorb = Mth.clamp(armour - damage / (2.0 + toughness / 4.0), armour * 0.2, 20.0);
        damage *= 1.0 - absorb / 25.0;
        var resistance = victim.getEffect(MobEffects.RESISTANCE);
        if (resistance != null) {
            double level = resistance.getAmplifier() + 1.0;
            damage *= Math.max(0.0, (25.0 - 5.0 * level) / 25.0);
        }
        return damage;
    }

    /** Whether anything already occupies a crystal cell, which makes a placement there impossible. */
    private static boolean blockedCell(Minecraft client, BlockPos above) {
        AABB cell = new AABB(above.getX(), above.getY(), above.getZ(),
                above.getX() + 1, above.getY() + 1, above.getZ() + 1);
        return !client.level.getEntities((Entity) null, cell).isEmpty();
    }

    /** Puts an item in the hotbar, swapping it up from the inventory when needed. */
    private boolean holdItem(Minecraft client, Item item) {
        Inventory inventory = client.player.getInventory();
        int selected = inventory.getSelectedSlot();
        if (inventory.getItem(selected).is(item)) return true;
        for (int slot = 0; slot < 9; slot++) {
            if (!inventory.getItem(slot).is(item)) continue;
            inventory.setSelectedSlot(slot);
            return true;
        }
        for (int slot = 9; slot < 36; slot++) {
            if (!inventory.getItem(slot).is(item)) continue;
            client.gameMode.handleInventoryMouseClick(client.player.inventoryMenu.containerId, slot, selected,
                    ClickType.SWAP, client.player);
            return inventory.getItem(selected).is(item);
        }
        return false;
    }

    private static boolean isWeapon(ItemStack stack) {
        return stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES);
    }

    private static int weaponSlot(Minecraft client) {
        Inventory inventory = client.player.getInventory();
        int best = -1;
        double damage = 0;
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!isWeapon(stack)) continue;
            double value = stack.getMaxDamage() - stack.getDamageValue();
            if (best < 0 || value > damage) { best = slot; damage = value; }
        }
        return best;
    }

    /** A base we can still put a crystal on, from where we are standing. */
    private boolean placeable(Minecraft client, BlockPos base) {
        // A safe base sits beside the target, so their body may be in the crystal cell.
        boolean held = !ExtraCombatModules.safeCrystal() && blockedCell(client, base.above());
        return isBase(client.level.getBlockState(base)) && client.level.isEmptyBlock(base.above())
                && !held
                && faceDistance(client.player.getEyePosition(), base) <= clickReach(client.player);
    }

    /** Distance from the eyes to the nearest face centre of a block: what a click can really reach. */
    private static double faceDistance(Vec3 eye, BlockPos pos) {
        double nearest = Double.POSITIVE_INFINITY;
        for (Direction face : ANY_FACE) {
            nearest = Math.min(nearest, eye.distanceToSqr(faceCentre(pos, face)));
        }
        return Math.sqrt(nearest);
    }

    private static boolean isBase(BlockState state) {
        return state.is(Blocks.OBSIDIAN) || state.is(Blocks.BEDROCK);
    }

    private static Vec3 crystalCenter(BlockPos base) {
        return new Vec3(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
    }

    private static int delay(int ticks) {
        return Math.max(0, ticks);
    }

    /**
     * Places and breaks never depend on where the view points, so the camera is parked on one angle
     * and kept there: a target close to that angle keeps it, and a new one is reached in small steps
     * instead of a snap. Turning it off puts the view hard onto each target again.
     */
    private void aimAt(Minecraft client, Vec3 point, CrystalAuraSettings settings) {
        if (!settings.steadyAim) {
            snapAt(client, point);
            return;
        }
        if (aimAnchor == null || aimAnchor.distanceToSqr(point) > AIM_STICK) {
            // A human does not lock onto the exact centre of the block, but the offset stays small
            // enough that a click on that block is still lined up without a correction turn.
            aimAnchor = point.add((random.nextFloat() - 0.5f) * 0.15f,
                    (random.nextFloat() - 0.5f) * 0.1f, (random.nextFloat() - 0.5f) * 0.15f);
        }
        float[] angles = anglesTo(client.player.getEyePosition(), aimAnchor);
        float turn = Mth.wrapDegrees(angles[0] - client.player.getYRot());
        float tilt = angles[1] - client.player.getXRot();
        if (!aimHeld && Math.abs(turn) < 1.0f && Math.abs(tilt) < 1.0f) {
            // Arrived: a hand never holds a crosshair perfectly still.
            if (random.nextFloat() < 0.15f) {
                client.player.setYRot(client.player.getYRot() + (random.nextFloat() - 0.5f) * 0.25f);
                client.player.setXRot(Mth.clamp(
                        client.player.getXRot() + (random.nextFloat() - 0.5f) * 0.15f, -90.0f, 90.0f));
            }
            return;
        }
        aimToward(client, angles[0], angles[1]);
    }

    /** The angle the view is heading for; the frames carry it there one slice at a time. */
    private void aimToward(Minecraft client, float yaw, float pitch) {
        aimTargetYaw = yaw;
        aimTargetPitch = Mth.clamp(pitch, -90.0f, 90.0f);
        aimHeld = true;
    }

    /**
     * One slice of the turn, sized by how much of a tick the frame covers, so the camera sweeps
     * smoothly at the frame rate instead of stepping once every tick.
     */
    private void advanceAim(Minecraft client, float delta) {
        if (!aimHeld) return;
        float turn = Mth.wrapDegrees(aimTargetYaw - client.player.getYRot());
        float tilt = aimTargetPitch - client.player.getXRot();
        if (Math.abs(turn) < 0.05f && Math.abs(tilt) < 0.05f) {
            aimHeld = false;
            return;
        }
        // Whatever split the frames and the tick take, the whole tick never turns more than its cap.
        float yawStep = Math.min(Math.abs(turn),
                Math.min(yawCap * delta, Math.max(0.0f, yawCap - yawTurned)));
        float pitchStep = Math.min(Math.abs(tilt),
                Math.min(pitchCap * delta, Math.max(0.0f, pitchCap - pitchTurned)));
        yawTurned += yawStep;
        pitchTurned += pitchStep;
        client.player.setYRot(client.player.getYRot() + Math.copySign(yawStep, turn));
        client.player.setXRot(Mth.clamp(client.player.getXRot() + Math.copySign(pitchStep, tilt),
                -90.0f, 90.0f));
    }

    /** Per-frame camera movement, so the turn is as smooth as the frame rate allows. */
    public void frame(Minecraft client) {
        if (player == null || client.player != player || !aimHeld) return;
        if (!config.crystalAura.enabled || client.isPaused()) return;
        aimFrameTick = tick;
        // How much of a tick this frame covers, so every frame adds its own slice and a whole tick
        // still adds up to exactly one tick's worth of turn.
        float partial = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float delta = partial - lastPartial;
        if (delta < 0.0f) delta += 1.0f;
        lastPartial = partial;
        advanceAim(client, Math.clamp(delta, 0.0f, 1.0f));
    }

    private static float yawTo(Vec3 from, Vec3 to) {
        return (float) (Math.toDegrees(Math.atan2(to.z - from.z, to.x - from.x)) - 90.0);
    }

    private void snapAt(Minecraft client, Vec3 point) {
        float[] angles = anglesTo(client.player.getEyePosition(), point);
        setAngle(client, angles[0], angles[1]);
    }

    /** Puts the view straight onto an angle, for the few things that cannot wait for a frame. */
    private void setAngle(Minecraft client, float yaw, float pitch) {
        client.player.setYRot(yaw);
        client.player.setXRot(Mth.clamp(pitch, -90.0f, 90.0f));
        aimHeld = false;
    }

    /**
     * Client-side walking: a bounded A* route over the level's own blocks, driven through the vanilla
     * input so the server only ever sees ordinary player movement. The route is replanned when it is
     * used up, when the target has moved, or when the same spot stops making progress; without a
     * route the straight line at the target is walked instead, jumping over whatever is in the way.
     */
    private final class Walk extends ClientInput {
        private LocalPlayer owner;
        private ClientInput saved;
        private boolean forward, jump, sneak, sprint;
        private List<BuilderPathfinder.Cell> route = List.of();
        private int index;
        private Vec3 goal;
        private long plannedAt;
        private Vec3 lastPosition;
        private int stalled;

        @Override public void tick() {
            keyPresses = new Input(forward, false, false, false, jump, sneak, sprint);
            moveVector = forward ? new Vec2(0.0f, 1.0f) : Vec2.ZERO;
        }

        @Override public void makeJump() { if (forward) super.makeJump(); }

        void toward(Minecraft client, Vec3 destination) {
            LocalPlayer player = client.player;
            if (player == null || client.level == null) { release(); return; }
            if (owner != player) {
                release();
                owner = player;
                saved = player.input;
                player.input = this;
            }
            if (goal == null || goal.distanceToSqr(destination) > 2.25
                    || client.level.getGameTime() - plannedAt > 40) {
                plan(client, destination);
            }
            BuilderPathfinder.Cell feet = cell(player.blockPosition());
            if (route.isEmpty() && settled(feet, destination)) {
                forward = false; jump = false; sprint = false;
                tick();
                return;
            }
            Vec3 step = destination;
            if (index < route.size()) {
                BuilderPathfinder.Cell cell = route.get(index);
                if (player.position().distanceToSqr(cell.x() + 0.5, cell.y(), cell.z() + 0.5) < 0.25
                        && index + 1 < route.size()) {
                    cell = route.get(++index);
                }
                step = new Vec3(cell.x() + 0.5, cell.y(), cell.z() + 0.5);
            }
            Vec3 delta = step.subtract(player.position());
            walkTurn(player, (float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
            forward = true;
            jump = player.onGround() && (step.y > player.getY() + 0.3 || player.horizontalCollision);
            sprint = delta.horizontalDistanceSqr() > 4.0;
            tick();
            if (lastPosition != null && player.position().distanceToSqr(lastPosition) < 0.0025) stalled++;
            else stalled = 0;
            lastPosition = player.position();
            if (stalled > 20) { route = List.of(); index = 0; stalled = 0; plannedAt = -1000L; }
        }

        private void plan(Minecraft client, Vec3 destination) {
            goal = destination;
            plannedAt = client.level.getGameTime();
            index = 0;
            stalled = 0;
            lastPosition = client.player.position();
            route = BuilderPathfinder.find(cell(client.player.blockPosition()),
                    cell(BlockPos.containing(destination)), new Terrain(client.level, client.player),
                    at -> settled(at, destination), 2500, 20);
        }

        void release() {
            if (owner != null && owner.input == this && saved != null) owner.input = saved;
            owner = null;
            saved = null;
            forward = false;
            jump = false;
            sneak = false;
            sprint = false;
            route = List.of();
            index = 0;
            goal = null;
            plannedAt = 0;
            lastPosition = null;
            stalled = 0;
        }

        private static boolean settled(BuilderPathfinder.Cell at, Vec3 destination) {
            return Math.abs(at.x() + 0.5 - destination.x) <= 2.0
                    && Math.abs(at.z() + 0.5 - destination.z) <= 2.0
                    && Math.abs(at.y() - destination.y) <= 1.5;
        }

        private static BuilderPathfinder.Cell cell(BlockPos pos) {
            return new BuilderPathfinder.Cell(pos.getX(), pos.getY(), pos.getZ());
        }

        /** Ground the player can stand on: solid underfoot, clear above, and nothing that burns. */
        private record Terrain(ClientLevel level, LocalPlayer player) implements BuilderPathfinder.Terrain {
            @Override public boolean standable(BuilderPathfinder.Cell at) {
                BlockPos pos = new BlockPos(at.x(), at.y(), at.z());
                if (!loaded(pos)) return false;
                BlockState ground = level.getBlockState(pos.below());
                if (ground.is(Blocks.MAGMA_BLOCK) || ground.is(Blocks.CACTUS) || ground.is(Blocks.POWDER_SNOW)
                        || ground.is(Blocks.CAMPFIRE) || ground.is(Blocks.SOUL_CAMPFIRE)
                        || !ground.isCollisionShapeFullBlock(level, pos.below())) return false;
                return headroom(at);
            }

            @Override public boolean headroom(BuilderPathfinder.Cell at) {
                BlockPos pos = new BlockPos(at.x(), at.y(), at.z());
                if (!loaded(pos) || !level.getFluidState(pos).isEmpty()
                        || !level.getFluidState(pos.above()).isEmpty()) return false;
                BlockState state = level.getBlockState(pos);
                if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE) || state.is(Blocks.SWEET_BERRY_BUSH)) {
                    return false;
                }
                return level.noCollision(player, new AABB(at.x() + 0.2, at.y() + 0.01, at.z() + 0.2,
                        at.x() + 0.8, at.y() + 1.8, at.z() + 0.8));
            }

            private boolean loaded(BlockPos pos) {
                return level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4,
                        net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) != null;
            }
        }
    }
}
