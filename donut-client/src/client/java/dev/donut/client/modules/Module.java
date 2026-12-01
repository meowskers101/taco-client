package dev.donut.client.modules;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** One toggleable feature shown in the click GUI. */
public abstract class Module {
    private final String id;
    private final String name;
    private final ModuleCategory category;
    private final String description;
    private final List<Setting> settings = new ArrayList<>();
    private int key = -1;
    private boolean enabled;

    protected Module(String id, String name, ModuleCategory category, String description) {
        this.id = id;
        this.name = name;
        this.category = category;
        this.description = description;
    }

    protected final <T extends Setting> T add(T setting) {
        settings.add(setting);
        return setting;
    }

    public final String id() {
        return id;
    }

    public final String name() {
        return name;
    }

    public final ModuleCategory category() {
        return category;
    }

    public final String description() {
        return description;
    }

    public final List<Setting> settings() {
        return List.copyOf(settings);
    }

    public final Setting setting(String settingId) {
        for (Setting setting : settings) if (setting.id().equals(settingId)) return setting;
        return null;
    }

    public final int key() {
        return key;
    }

    public final void setKey(int key) {
        this.key = key < 0 ? -1 : key;
    }

    public final String keyName() {
        if (key < 0) return "None";
        if (key >= 1000) return "Mouse " + (key - 1000);
        return InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Modules that wrap an existing controller override both accessors instead. */
    public void setEnabled(boolean value) {
        if (value == isEnabled()) return;
        enabled = value;
        if (value) onEnable();
        else onDisable();
    }

    public final void toggle() {
        setEnabled(!isEnabled());
    }

    protected void onEnable() { }

    protected void onDisable() { }

    public void tick(Minecraft client) { }

    public boolean hud() {
        return false;
    }

    public void renderHud(GuiGraphics graphics, Minecraft client) { }

    /** State used the first time a module is ever registered. */
    public boolean defaultOn() {
        return false;
    }

    /** Wrappers around live controllers keep their own state and never restore on launch. */
    public boolean persistent() {
        return true;
    }
}
