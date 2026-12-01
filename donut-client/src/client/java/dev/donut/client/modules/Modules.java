package dev.donut.client.modules;

import dev.donut.client.modules.impl.CombatModules;
import dev.donut.client.modules.impl.HudModules;
import dev.donut.client.modules.impl.MiscModules;
import dev.donut.client.modules.impl.MovementModules;
import dev.donut.client.modules.impl.PlayerModules;
import dev.donut.client.modules.impl.RenderModules;

/** Single registration point; adding a feature means adding it in its category file. */
public final class Modules {
    private Modules() { }

    public static void registerAll(ModuleManager manager) {
        CombatModules.register(manager);
        MovementModules.register(manager);
        RenderModules.register(manager);
        PlayerModules.register(manager);
        HudModules.register(manager);
        MiscModules.register(manager);
    }
}
