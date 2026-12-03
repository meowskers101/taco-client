package dev.donut.client.modules.impl;

import dev.donut.client.modules.Module;
import dev.donut.client.modules.ModuleCategory;
import dev.donut.client.modules.ModuleManager;
import dev.donut.client.modules.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Combat features from the second batch: knockback taps, crits, maces, shields, pots, anchors, traps. */
public final class ExtraCombatModules {
    private static WTap wTap;
    private static Criticals criticals;
    private static SafeCrystal safeCrystalModule;

    private ExtraCombatModules() { }

    public static void register(ModuleManager manager) {
        manager.register(wTap = new WTap());
        manager.register(criticals = new Criticals());
        manager.register(new Mace());
        manager.register(new ShieldBreaker());
        manager.register(new AutoPot());
        manager.register(new AnchorAura());
        manager.register(new Traps());
        manager.register(safeCrystalModule = new SafeCrystal());
    }

    /** Read by the crystal aura so the safe placement is part of its normal cycle. */
    public static boolean safeCrystal() {
        return safeCrystalModule != null && safeCrystalModule.isEnabled();
    }

    public static int safeCrystalHeight() {
        return safeCrystalModule == null ? 1 : (int) Math.round(safeCrystalModule.height.value());
    }

    /** "Shield" puts the obsidian above us so we stand under it; "Feet" puts it under the target. */
    public static String safeCrystalMode() {
        return safeCrystalModule == null ? "Shield" : safeCrystalModule.mode.value();
    }

    public static boolean safeCrystalPunch() {
        return safeCrystalModule != null && safeCrystalModule.punch.value();
    }

    public static boolean safeCrystalDebug() {
        return safeCrystalModule != null && safeCrystalModule.debug.value();
    }

    private static String safeCrystalTrace = "";

    /** One line on the last Safe Crystal decision, for the debug readout and the tests. */
    public static void traceSafeCrystal(String message) { safeCrystalTrace = message; }

    public static String safeCrystalTrace() { return safeCrystalTrace; }

    /**
     * Runs just before an aura swings. It holds the hit while a critical is being set up, and
     * releases forward for a tick so the sprint knockback bonus applies again.
     */
    static boolean beforeHit(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return false;
        if (criticals != null && criticals.isEnabled()) {
            if (criticals.holding(player)) return false;
            // Drop the sprint on the swing itself; vanilla only crits a non-sprinting hit.
            if (!player.onGround() && player.fallDistance > 0 && player.isSprinting()) player.setSprinting(false);
        }
        if (wTap != null && wTap.isEnabled()) wTap.pulse(client);
        return true;
    }

    private static Player target(Minecraft client, LocalPlayer player, double range) {
        Entity entity = CombatActions.nearest(client, player, range, true);
        return entity instanceof Player found ? found : null;
    }

    private abstract static class CombatModule extends Module {
        CombatModule(String id, String name, String description) {
            super(id, name, ModuleCategory.COMBAT, description);
        }
    }

    /** Releases forward for a single tick before a hit, the way a player taps W for knockback. */
    static final class WTap extends CombatModule {
        private final Setting.Number charge =
                add(new Setting.Number("charge", "Swing charge", 0.9, 0.5, 1, 0.05));
        private boolean restoring;
        private boolean wasDown;
        private int restoreAt;

        WTap() {
            super("wtap", "W-Tap", "Drops forward for a tick before each hit so sprint knockback lands again.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            // The release has to survive the rest of the tick it was made in.
            if (restoring && (player == null || player.tickCount >= restoreAt)) {
                client.options.keyUp.setDown(wasDown);
                restoring = false;
            }
            Entity aimed = client.crosshairPickEntity;
            if (player == null || aimed == null || client.screen != null) return;
            if (!CombatActions.living(aimed) || !client.options.keyAttack.isDown()) return;
            if (player.getAttackStrengthScale(0.5f) < charge.value()) return;
            pulse(client);
        }

        void pulse(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || restoring || !player.isSprinting()) return;
            if (player.getAttackStrengthScale(0.5f) < charge.value()) return;
            wasDown = client.options.keyUp.isDown();
            client.options.keyUp.setDown(false);
            player.setSprinting(false);
            restoreAt = player.tickCount + 1;
            restoring = true;
        }
    }

    /** Jumps for critical hits and stops the aura from swinging until the hit will crit. */
    static final class Criticals extends CombatModule {
        private final Setting.Toggle autoJump = add(new Setting.Toggle("jump", "Jump for me", true));
        private final Setting.Toggle hold = add(new Setting.Toggle("hold", "Hold aura hits", true));
        private final Setting.Number range = add(new Setting.Number("range", "Trigger range", 4, 1, 6, 0.5));
        private int cooldown;

        Criticals() {
            super("criticals", "Criticals", "Jumps before the hit and only swings when the fall will crit.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || client.screen != null) return;
            if (cooldown > 0) cooldown--;
            if (target(client, player, range.value()) == null) return;
            if (!autoJump.value() || !player.onGround() || cooldown > 0) return;
            CombatActions.jump(player);
            cooldown = 6;
        }

        /** Only the rising half of a jump is worth waiting out; the way down is the crit itself. */
        boolean holding(LocalPlayer player) {
            return hold.value() && !player.onGround() && !player.isInWater()
                    && !player.onClimbable() && player.fallDistance <= 0;
        }
    }

    /** Adds the mace's falling smash on top of a normal swing. */
    static final class Mace extends CombatModule {
        private final Setting.Number range = add(new Setting.Number("range", "Range", 3.6, 1, 6, 0.1));
        private final Setting.Number fall = add(new Setting.Number("fall", "Fall needed", 0.5, 0, 4, 0.1));
        private final Setting.Number cps = add(new Setting.Number("cps", "Clicks per second", 10, 1, 20, 1));
        private final Setting.Toggle hop = add(new Setting.Toggle("hop", "Jump when grounded", true));
        private long nextHit;
        private int jumpAt;

        Mace() {
            super("mace", "Mace", "Swings the mace only while falling, for the smash bonus.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || client.gameMode == null || client.screen != null) return;
            if (!player.getMainHandItem().is(Items.MACE)) return;
            Player target = target(client, player, range.value());
            if (target == null || !CombatActions.charged(player)) return;
            if (hop.value() && player.onGround() && client.player.tickCount >= jumpAt) {
                CombatActions.jump(player);
                jumpAt = player.tickCount + 6;
            }
            long now = System.currentTimeMillis();
            if (player.fallDistance < fall.value() || now < nextHit) return;
            if (!ExtraCombatModules.beforeHit(client)) return;
            CombatActions.swing(client, target);
            nextHit = now + Math.max(1, Math.round(1000.0 / cps.value()));
        }
    }

    /** Swings an axe at a target that is holding up a shield. */
    static final class ShieldBreaker extends CombatModule {
        private final Setting.Number range = add(new Setting.Number("range", "Range", 3.6, 1, 6, 0.1));
        private final Setting.Number cps = add(new Setting.Number("cps", "Clicks per second", 8, 1, 20, 1));
        private final Setting.Toggle swap = add(new Setting.Toggle("swap", "Switch to axe", true));
        private long nextHit;

        ShieldBreaker() {
            super("shieldbreaker", "Shield Breaker", "Puts an axe through the shield of anyone blocking in front of you.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || client.gameMode == null || client.screen != null) return;
            Player target = target(client, player, range.value());
            if (target == null || !target.isBlocking()) return;
            if (!player.getMainHandItem().is(ItemTags.AXES)
                    && (!swap.value() || !CombatActions.hold(client, stack -> stack.is(ItemTags.AXES)))) return;
            if (!CombatActions.charged(player)) return;
            long now = System.currentTimeMillis();
            if (now < nextHit) return;
            if (!ExtraCombatModules.beforeHit(client)) return;
            CombatActions.swing(client, target);
            nextHit = now + Math.max(1, Math.round(1000.0 / cps.value()));
        }
    }

    /** Throws the right splash potion at your feet when you need it. */
    static final class AutoPot extends CombatModule {
        private final Setting.Number health = add(new Setting.Number("health", "Heal below", 14, 2, 20, 1));
        private final Setting.Toggle healing = add(new Setting.Toggle("healing", "Healing potions", true));
        private final Setting.Toggle fire = add(new Setting.Toggle("fire", "Fire resistance", true));
        private final Setting.Toggle lookDown = add(new Setting.Toggle("look", "Aim at your feet", true));
        private final Setting.Number delay = add(new Setting.Number("delay", "Delay (ticks)", 20, 5, 60, 5));
        private int cooldown;
        private Float restorePitch;

        AutoPot() {
            super("autopot", "AutoPot", "Throws healing or fire resistance splash potions when you need them.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || client.gameMode == null || client.screen != null) return;
            if (restorePitch != null && !player.isUsingItem()) {
                player.setXRot(restorePitch);
                restorePitch = null;
            }
            if (player.isUsingItem()) return;
            if (cooldown > 0) {
                cooldown--;
                return;
            }
            Holder<MobEffect> wanted = null;
            if (healing.value() && player.getHealth() <= health.value()) wanted = MobEffects.INSTANT_HEALTH;
            else if (fire.value() && player.isOnFire() && !player.hasEffect(MobEffects.FIRE_RESISTANCE)) {
                wanted = MobEffects.FIRE_RESISTANCE;
            }
            if (wanted == null) return;
            Holder<MobEffect> effect = wanted;
            if (!CombatActions.hold(client, stack -> potion(stack, effect))) return;
            if (lookDown.value()) {
                restorePitch = player.getXRot();
                player.setXRot(80f);
            }
            client.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            cooldown = (int) delay.value();
        }

        private static boolean potion(ItemStack stack, Holder<MobEffect> effect) {
            if (!stack.is(Items.SPLASH_POTION)) return false;
            PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
            if (contents == null) return false;
            for (MobEffectInstance instance : contents.getAllEffects()) {
                if (instance.getEffect().value() == effect.value()) return true;
            }
            return false;
        }
    }

    /** Builds a respawn anchor beside the target, charges it, then sets it off from a safe distance. */
    static final class AnchorAura extends CombatModule {
        private final Setting.Number range = add(new Setting.Number("range", "Range", 5, 3, 8, 0.5));
        private final Setting.Number charges = add(new Setting.Number("charges", "Charges", 1, 1, 4, 1));
        private final Setting.Number safe = add(new Setting.Number("safe", "Safe distance", 6, 2, 12, 1));
        private final Setting.Toggle protect = add(new Setting.Toggle("protect", "Wait until safe", true));
        private final Setting.Number delay = add(new Setting.Number("delay", "Delay (ticks)", 4, 1, 20, 1));
        private int cooldown;

        AnchorAura() {
            super("anchoraura", "Anchor Aura", "Places, charges and detonates respawn anchors beside the target.");
        }

        @Override
        public void tick(Minecraft client) {
            if (cooldown > 0) {
                cooldown--;
                return;
            }
            LocalPlayer player = client.player;
            if (player == null || client.level == null || client.gameMode == null || client.screen != null) return;
            // Anchors only explode away from the nether; anywhere else they would just set spawn.
            if (client.level.dimension().equals(Level.NETHER)) return;
            Player target = target(client, player, range.value());
            if (target == null) return;
            BlockPos anchor = findAnchor(client, target);
            if (anchor == null) {
                place(client, player, target);
                return;
            }
            int charge = client.level.getBlockState(anchor).getValue(RespawnAnchorBlock.CHARGE);
            if (charge < Math.round(charges.value())) {
                if (!CombatActions.hold(client, stack -> stack.is(Items.GLOWSTONE))) return;
                if (clickAny(client, anchor)) cooldown = (int) delay.value();
                return;
            }
            if (protect.value() && player.getEyePosition().distanceTo(Vec3.atCenterOf(anchor)) < safe.value()) return;
            // Clicking with glowstone would only add another charge, so hold something else.
            if (!CombatActions.hold(client, stack -> !stack.is(Items.GLOWSTONE)
                    && !(stack.getItem() instanceof BlockItem))) return;
            if (clickAny(client, anchor)) cooldown = (int) delay.value() * 2;
        }

        private static BlockPos findAnchor(Minecraft client, Player target) {
            BlockPos feet = target.blockPosition();
            for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 1, 3))) {
                if (client.level.getBlockState(pos).is(Blocks.RESPAWN_ANCHOR)) return pos.immutable();
            }
            return null;
        }

        private void place(Minecraft client, LocalPlayer player, Player target) {
            if (!CombatActions.hold(client, stack -> stack.is(Items.RESPAWN_ANCHOR))) return;
            Vec3 eye = player.getEyePosition();
            BlockPos feet = target.blockPosition();
            BlockPos best = null;
            double bestScore = Double.MAX_VALUE;
            for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 1, 3))) {
                if (!client.level.isEmptyBlock(pos)) continue;
                BlockPos support = pos.below();
                if (!client.level.getBlockState(support).isFaceSturdy(client.level, support, Direction.UP)) continue;
                if (eye.distanceToSqr(Vec3.atCenterOf(support).add(0, 0.5, 0)) > 16) continue;
                double score = feet.distSqr(pos);
                if (score < bestScore) {
                    bestScore = score;
                    best = pos.immutable();
                }
            }
            if (best == null) return;
            if (CombatActions.click(client, best.below(), Direction.UP)) cooldown = (int) delay.value();
        }

        private static boolean clickAny(Minecraft client, BlockPos pos) {
            for (Direction face : new Direction[]{Direction.UP, Direction.NORTH, Direction.SOUTH,
                    Direction.EAST, Direction.WEST}) {
                if (CombatActions.click(client, pos, face)) return true;
            }
            return false;
        }
    }

    /**
     * Crystals from a base one block above our own feet, so we stand a block below the obsidian and
     * it shields the blast. When no such spot is there the aura places obsidian, punches, and
     * crystals on the next tick.
     */
    static final class SafeCrystal extends CombatModule {
        private final Setting.Choice mode = add(new Setting.Choice("mode", "Mode",
                java.util.List.of("Shield", "Feet"), "Shield"));
        // The same slider counts one way in Shield and the other way in Feet, so its label follows
        // the mode instead of promising blocks above the player while it moves the block below the
        // target.
        private final Setting.Number height = add(new Setting.Number("height",
                () -> "Feet".equals(mode.value()) ? "Blocks below target" : "Blocks above you", 1, 1, 2, 1));
        private final Setting.Toggle punch = add(new Setting.Toggle("punch", "Punch first", true));
        private final Setting.Toggle debug = add(new Setting.Toggle("debug", "Debug line", false));

        SafeCrystal() {
            super("safecrystal", "Safe Crystal", "Shield: crystals from a block above you. Feet: a block under the target.");
        }

        @Override
        protected void onEnable() {
            // The safe placement runs inside the crystal aura, so it has to be running.
            ModuleManager manager = ModuleManager.get();
            if (manager == null) return;
            Module aura = manager.find("crystalaura");
            if (aura != null) aura.setEnabled(true);
        }
    }

    /** Walls the target in with obsidian at their feet, and a second layer at head height. */
    static final class Traps extends CombatModule {
        private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        private final Setting.Number range = add(new Setting.Number("range", "Range", 5, 2, 7, 0.5));
        private final Setting.Number delay = add(new Setting.Number("delay", "Delay (ticks)", 2, 1, 10, 1));
        private final Setting.Toggle second = add(new Setting.Toggle("second", "Second layer", false));
        private int cooldown;

        Traps() {
            super("traps", "Traps", "Builds an obsidian box around the target to keep them in place.");
        }

        @Override
        public void tick(Minecraft client) {
            if (cooldown > 0) {
                cooldown--;
                return;
            }
            LocalPlayer player = client.player;
            if (player == null || client.level == null || client.gameMode == null || client.screen != null) return;
            Player target = target(client, player, range.value());
            if (target == null || !CombatActions.hold(client, stack -> stack.is(Blocks.OBSIDIAN.asItem()))) return;
            BlockPos feet = target.blockPosition();
            int layers = second.value() ? 1 : 0;
            for (int layer = 0; layer <= layers; layer++) {
                for (Direction side : SIDES) {
                    BlockPos place = feet.relative(side).above(layer);
                    if (!client.level.isEmptyBlock(place)) continue;
                    BlockPos support = place.below();
                    if (!client.level.getBlockState(support).isFaceSturdy(client.level, support, Direction.UP)) continue;
                    if (!CombatActions.click(client, support, Direction.UP)) continue;
                    cooldown = (int) delay.value();
                    return;
                }
            }
        }
    }
}
