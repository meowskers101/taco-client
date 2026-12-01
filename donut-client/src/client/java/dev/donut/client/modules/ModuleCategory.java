package dev.donut.client.modules;

/** Click-GUI rail sections, in display order. */
public enum ModuleCategory {
    COMBAT("Combat"),
    MOVEMENT("Movement"),
    PLAYER("Player"),
    RENDER("Render"),
    HUD("Hud"),
    WORLD("World"),
    MISC("Misc");

    private final String title;

    ModuleCategory(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }
}
