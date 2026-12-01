package dev.donut.client.modules.impl;

import dev.donut.client.modules.Module;
import dev.donut.client.modules.ModuleCategory;
import dev.donut.client.modules.ModuleManager;
import dev.donut.client.modules.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/** Movement modules: auto sprint, a capped speed boost, step height and no fall. */
public final class MovementModules {
    private MovementModules() { }

    public static void register(ModuleManager manager) {
        manager.register(new Sprint());
        manager.register(new Speed());
        manager.register(new Step());
        manager.register(new NoFall());
    }

    static final class Sprint extends Module {
        private final Setting.Toggle onlyForward = add(new Setting.Toggle("forward", "Forward only", false));

        Sprint() {
            super("sprint", "Auto Sprint", ModuleCategory.MOVEMENT, "Keeps you sprinting whenever you move.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || client.screen != null) return;
            boolean moving = onlyForward.value() ? client.options.keyUp.isDown()
                    : client.options.keyUp.isDown() || client.options.keyLeft.isDown() || client.options.keyRight.isDown();
            if (!moving || client.options.keyShift.isDown() || player.isUsingItem()) return;
            if (!player.isSprinting() && player.getFoodData().getFoodLevel() > 6) player.setSprinting(true);
        }
    }

    static final class Speed extends Module {
        private final Setting.Number multiplier = add(new Setting.Number("multiplier", "Speed", 1.2, 1, 2, 0.05));

        Speed() {
            super("speed", "Speed", ModuleCategory.MOVEMENT, "Raises your sprint speed up to a fixed ceiling.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || !player.onGround() || !player.isSprinting()) return;
            Vec3 motion = player.getDeltaMovement();
            double horizontal = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
            if (horizontal < 1.0e-4) return;
            // Scaling every tick compounds, so stop at the configured ceiling instead.
            double ceiling = 0.29 * multiplier.value();
            if (horizontal >= ceiling) return;
            double factor = Math.min(multiplier.value(), ceiling / horizontal);
            player.setDeltaMovement(motion.x * factor, motion.y, motion.z * factor);
        }
    }

    static final class Step extends Module {
        private final Setting.Number height = add(new Setting.Number("height", "Step height", 1.0, 0.5, 2.5, 0.1));
        private LocalPlayer applied;
        private double base = -1;

        Step() {
            super("step", "Step", ModuleCategory.MOVEMENT, "Lets you walk up taller blocks.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null) return;
            var attribute = player.getAttribute(Attributes.STEP_HEIGHT);
            if (attribute == null) return;
            if (player != applied) {
                restore();
                applied = player;
                base = attribute.getBaseValue();
            }
            attribute.setBaseValue(Math.max(base, height.value()));
        }

        @Override
        protected void onDisable() {
            restore();
        }

        private void restore() {
            if (applied == null || base < 0) return;
            var attribute = applied.getAttribute(Attributes.STEP_HEIGHT);
            if (attribute != null) attribute.setBaseValue(base);
            base = -1;
            applied = null;
        }
    }

    static final class NoFall extends Module {
        NoFall() {
            super("nofall", "No Fall", ModuleCategory.MOVEMENT, "Clears accumulated fall distance while descending.");
        }

        @Override
        public void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null || player.onGround()) return;
            if (player.getDeltaMovement().y < 0) player.fallDistance = 0.0f;
        }
    }
}
