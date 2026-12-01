package dev.donut.client.modules.impl;

import dev.donut.client.modules.Module;
import dev.donut.client.modules.ModuleCategory;
import dev.donut.client.modules.ModuleManager;
import dev.donut.client.modules.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Attacks and aim helpers ported from the KuroPlus and Anubis combat sections. */
public final class CombatModules {
    private CombatModules() { }

    public static void register(ModuleManager manager) {
        manager.register(new KillAura());
        manager.register(new AimAssist());
        manager.register(new TriggerBot());
        manager.register(new AutoClicker());
        manager.register(new Velocity());
        manager.register(new Reach());
        ExtraCombatModules.register(manager);
    }

    private abstract static class CombatModule extends Module {
        CombatModule(String id, String name, String description) {
            super(id, name, ModuleCategory.COMBAT, description);
        }
    }

    static final class KillAura extends CombatModule {
        private final Setting.Number range = add(new Setting.Number("range", "Range", 3.6, 1, 6, 0.1));
        private final Setting.Number cps = add(new Setting.Number("cps", "Clicks per second", 10, 1, 20, 1));
        private final Setting.Toggle players = add(new Setting.Toggle("players", "Players only", true));
        private final Setting.Toggle rotate = add(new Setting.Toggle("rotate", "Face target", true));
        private long nextHit;

        KillAura() {
            super("killaura", "Kill Aura", "Attacks the closest fighter in range at your chosen speed.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || client.gameMode == null) return;
            Entity target = CombatActions.nearest(client, player, range.value(), players.value());
            if (target == null) return;
            if (rotate.value()) CombatActions.face(player, target);
            long now = System.currentTimeMillis();
            if (now < nextHit || !CombatActions.charged(player)) return;
            if (!ExtraCombatModules.beforeHit(client)) return;
            CombatActions.swing(client, target);
            nextHit = now + Math.max(1, Math.round(1000.0 / cps.value()));
        }
    }

    static final class AimAssist extends CombatModule {
        private final Setting.Number range = add(new Setting.Number("range", "Range", 4.5, 1, 8, 0.1));
        private final Setting.Number speed = add(new Setting.Number("speed", "Turn speed", 9, 1, 30, 1));
        private final Setting.Toggle players = add(new Setting.Toggle("players", "Players only", true));

        AimAssist() {
            super("aimassist", "Aim Assist", "Glides the camera onto the closest target without attacking.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || client.screen != null) return;
            Entity target = CombatActions.nearest(client, player, range.value(), players.value());
            if (target == null) return;
            float[] angles = CombatActions.angles(player.getEyePosition(), target.getBoundingBox().getCenter());
            float step = (float) speed.value();
            float yawDelta = Mth.wrapDegrees(angles[0] - player.getYRot());
            player.setYRot(player.getYRot() + Mth.clamp(yawDelta, -step, step));
            player.setXRot(Mth.clamp(player.getXRot()
                    + Mth.clamp(angles[1] - player.getXRot(), -step, step), -90f, 90f));
        }
    }

    static final class TriggerBot extends CombatModule {
        private final Setting.Number cps = add(new Setting.Number("cps", "Clicks per second", 9, 1, 20, 1));
        private long nextHit;

        TriggerBot() {
            super("triggerbot", "Trigger Bot", "Attacks whatever the crosshair is already resting on.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            Entity target = client.crosshairPickEntity;
            if (player == null || client.gameMode == null || target == null || !CombatActions.living(target)) return;
            long now = System.currentTimeMillis();
            if (now < nextHit || !CombatActions.charged(player)) return;
            if (!ExtraCombatModules.beforeHit(client)) return;
            CombatActions.swing(client, target);
            nextHit = now + Math.max(1, Math.round(1000.0 / cps.value()));
        }
    }

    static final class AutoClicker extends CombatModule {
        private final Setting.Number cps = add(new Setting.Number("cps", "Clicks per second", 12, 1, 20, 1));
        private long nextHit;

        AutoClicker() {
            super("autoclicker", "Auto Clicker", "Repeats left clicks while you hold the attack key.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || client.gameMode == null || !client.options.keyAttack.isDown()) return;
            Entity target = client.crosshairPickEntity;
            long now = System.currentTimeMillis();
            if (now < nextHit) return;
            boolean hit = target != null && CombatActions.living(target);
            if (hit && !ExtraCombatModules.beforeHit(client)) return;
            if (hit) client.gameMode.attack(player, target);
            player.swing(InteractionHand.MAIN_HAND);
            nextHit = now + Math.max(1, Math.round(1000.0 / cps.value()));
        }
    }

    static final class Velocity extends CombatModule {
        private final Setting.Number horizontal = add(new Setting.Number("horizontal", "Keep horizontal", 0, 0, 100, 5));
        private final Setting.Number vertical = add(new Setting.Number("vertical", "Keep vertical", 100, 0, 100, 5));

        Velocity() {
            super("velocity", "Velocity", "Cuts incoming knockback to a share you choose.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || player.hurtTime <= 0) return;
            Vec3 motion = player.getDeltaMovement();
            player.setDeltaMovement(motion.x * horizontal.value() / 100.0, motion.y * vertical.value() / 100.0,
                    motion.z * horizontal.value() / 100.0);
        }
    }

    static final class Reach extends CombatModule {
        private final Setting.Number blocks = add(new Setting.Number("blocks", "Extra blocks", 0.5, 0, 3, 0.5));
        private LocalPlayer applied;
        private double entityBase;
        private double blockBase;
        private boolean captured;

        Reach() {
            super("reach", "Reach", "Extends the client's interaction range attribute.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null) return;
            if (player != applied) {
                restore();
                applied = player;
                var entityRange = player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE);
                var blockRange = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
                if (entityRange != null) entityBase = entityRange.getBaseValue();
                if (blockRange != null) blockBase = blockRange.getBaseValue();
                captured = true;
                apply(player);
            }
        }

        @Override
        protected void onEnable() {
            applied = null;
        }

        @Override
        protected void onDisable() {
            restore();
        }

        private void apply(LocalPlayer player) {
            var entityRange = player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE);
            var blockRange = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
            if (entityRange != null) entityRange.setBaseValue(entityBase + blocks.value());
            if (blockRange != null) blockRange.setBaseValue(blockBase + blocks.value());
        }

        private void restore() {
            if (applied == null || !captured) return;
            var entityRange = applied.getAttribute(Attributes.ENTITY_INTERACTION_RANGE);
            var blockRange = applied.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
            if (entityRange != null) entityRange.setBaseValue(entityBase);
            if (blockRange != null) blockRange.setBaseValue(blockBase);
            captured = false;
            applied = null;
        }
    }
}
