package net.tacoplus.module;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.taco.client.event.EventPriority;
import net.taco.client.event.Stage;
import net.taco.client.event.impl.TickEvent;
import net.taco.client.module.ClientModule;
import net.taco.client.module.setting.BooleanSetting;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;

public final class InvMoveModule extends ClientModule {
    private final BooleanSetting jump = this.addSetting("jump", new BooleanSetting("Jump", true));
    private final BooleanSetting sprint = this.addSetting("sprint", new BooleanSetting("Sprint", true));
    private boolean wasActive;

    public InvMoveModule() {
        super("tacoplus-invmove", "InvMove", "Walk while container screens are open.", TacoPlusAddon.PLUS);
    }

    @Override
    protected void onEnable() {
        this.on(TickEvent.TYPE, Stage.PRE, EventPriority.HIGH, e -> this.tick());
    }

    @Override
    protected void onDisable() {
        if (this.wasActive) {
            this.release();
        }
        this.wasActive = false;
    }

    private void tick() {
        Minecraft mc = Plus.mc();
        boolean active = mc.player != null && mc.gui.screen() instanceof AbstractContainerScreen<?> && !(mc.gui.screen() instanceof CreativeModeInventoryScreen);
        if (!active) {
            if (this.wasActive) {
                this.release();
                this.wasActive = false;
            }
            return;
        }
        this.wasActive = true;
        this.sync(mc, mc.options.keyUp);
        this.sync(mc, mc.options.keyDown);
        this.sync(mc, mc.options.keyLeft);
        this.sync(mc, mc.options.keyRight);
        if (this.jump.get()) {
            this.sync(mc, mc.options.keyJump);
        }
        if (this.sprint.get()) {
            this.sync(mc, mc.options.keySprint);
        }
    }

    private void sync(Minecraft mc, KeyMapping key) {
        InputConstants.Key k = InputConstants.getKey(key.saveString());
        if (k.getType() != InputConstants.Type.KEYSYM) {
            return;
        }
        key.setDown(InputConstants.isKeyDown(mc.getWindow(), k.getValue()));
    }

    private void release() {
        Minecraft mc = Plus.mc();
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);
    }
}
