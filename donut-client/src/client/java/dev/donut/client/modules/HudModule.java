package dev.donut.client.modules;

import java.util.List;
import net.minecraft.client.Minecraft;

/** A module that contributes plain text rows to the HUD column. */
public abstract class HudModule extends Module {
    public enum Anchor {
        TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT
    }

    private final Anchor anchor;

    protected HudModule(String id, String name, ModuleCategory category, String description, Anchor anchor) {
        super(id, name, category, description);
        this.anchor = anchor;
    }

    public final Anchor anchor() {
        return anchor;
    }

    @Override
    public final boolean hud() {
        return true;
    }

    /** One short row per line; an empty list draws nothing. */
    public abstract List<String> lines(Minecraft client);
}
