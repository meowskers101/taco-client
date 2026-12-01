package dev.donut.client.modules.impl;

import dev.donut.client.config.ClientConfig;
import dev.donut.client.fly.FlyController;
import dev.donut.client.freecam.FreecamController;
import dev.donut.client.modules.Module;
import dev.donut.client.modules.ModuleCategory;
import dev.donut.client.modules.ModuleManager;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** The features that already existed, exposed through the new module registry. */
public final class MiscModules {
    private MiscModules() { }

    public static void register(ModuleManager manager) {
        manager.register(wrap("freecam", "Freecam", ModuleCategory.RENDER,
                "Camera-only flight; the player stays where they are.",
                () -> FreecamController.enabled(), on -> {
                    FreecamController controller = FreecamController.getInstance();
                    if (controller != null) controller.setEnabled(on);
                }));
        manager.register(wrap("fullbright", "Fullbright", ModuleCategory.RENDER,
                "Removes darkness without touching saved brightness.",
                () -> config().fullbright.enabled, on -> config().fullbright.enabled = on));
        manager.register(wrap("fly", "Fly", ModuleCategory.MOVEMENT,
                "Vanilla flight controls on any connection.",
                () -> FlyController.enabled(), on -> {
                    FlyController controller = FlyController.getInstance();
                    if (controller != null) controller.setEnabled(on);
                }));
        manager.register(wrap("basefinder", "Base Finder", ModuleCategory.WORLD,
                "Packets and chunks that hint at an unloaded base.",
                () -> config().chunkFinder.enabled, on -> config().chunkFinder.enabled = on));
        manager.register(wrap("blockesp", "Block ESP", ModuleCategory.WORLD,
                "Predicts original ore positions from the world seed.",
                () -> config().blockEsp.enabled, on -> config().blockEsp.enabled = on));
        manager.register(wrap("amethyst", "Amethyst Scanner", ModuleCategory.WORLD,
                "Finds geode clusters around you.",
                () -> config().amethyst.enabled, on -> config().amethyst.enabled = on));
        manager.register(wrap("lightdebug", "Light Debug", ModuleCategory.MISC,
                "Shows where hostile spawns are possible.",
                () -> config().lightDebug.enabled, on -> config().lightDebug.enabled = on));
        manager.register(wrap("sounddetector", "Sound Detector", ModuleCategory.MISC,
                "Alerts on received sounds and their direction.",
                () -> config().soundDetector.enabled, on -> config().soundDetector.enabled = on));
        manager.register(wrap("staffdetector", "Staff Detector", ModuleCategory.MISC,
                "Watches for staff presence without guessing.",
                () -> config().staffDetector.enabled, on -> config().staffDetector.enabled = on));
        manager.register(wrap("namehider", "Name Hider", ModuleCategory.PLAYER,
                "Replaces other players' names in chat and on screen.",
                () -> config().nameHider.enabled, on -> config().nameHider.enabled = on));
        manager.register(wrap("hotbar", "Hotbar Blur", ModuleCategory.RENDER,
                "Frosted blur behind the hotbar.",
                () -> config().hotbar.enabled, on -> config().hotbar.enabled = on));
        manager.register(wrap("progressbar", "Progress Bar", ModuleCategory.HUD,
                "Countdown bars for the stages you track.",
                () -> config().progressBar.enabled, on -> config().progressBar.enabled = on));
        manager.register(wrap("performance", "Performance", ModuleCategory.MISC,
                "Gentler render distance and particle limits.",
                () -> config().perf.enabled, on -> config().perf.enabled = on));
        manager.register(wrap("crystalaura", "Crystal Aura", ModuleCategory.COMBAT,
                "Places, breaks and chases with end crystals on its own.",
                () -> config().crystalAura.enabled, on -> config().crystalAura.enabled = on));
        manager.register(wrap("autototem", "Auto Totem", ModuleCategory.COMBAT,
                "Keeps a totem in your offhand.",
                () -> config().autoTotem.enabled, on -> config().autoTotem.enabled = on));
    }

    private static ClientConfig config() {
        return ModuleManager.get().config();
    }

    private static Module wrap(String id, String name, ModuleCategory category, String description,
                               BooleanSupplier enabled, Consumer<Boolean> toggle) {
        return new Wrapper(id, name, category, description, enabled, toggle);
    }

    /** A module whose state lives on an existing controller instead of on itself. */
    private static final class Wrapper extends Module {
        private final BooleanSupplier enabled;
        private final Consumer<Boolean> toggle;

        Wrapper(String id, String name, ModuleCategory category, String description,
                BooleanSupplier enabled, Consumer<Boolean> toggle) {
            super(id, name, category, description);
            this.enabled = enabled;
            this.toggle = toggle;
        }

        @Override
        public boolean isEnabled() {
            return enabled.getAsBoolean();
        }

        @Override
        public void setEnabled(boolean value) {
            toggle.accept(value);
        }

        @Override
        public boolean persistent() {
            return false;
        }
    }
}
