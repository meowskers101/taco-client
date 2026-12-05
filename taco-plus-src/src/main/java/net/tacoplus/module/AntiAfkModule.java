package net.tacoplus.module;

import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.taco.client.event.EventPriority;
import net.taco.client.event.Stage;
import net.taco.client.event.impl.TickEvent;
import net.taco.client.module.ClientModule;
import net.taco.client.module.setting.BooleanSetting;
import net.taco.client.module.setting.NumberSetting;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;

public final class AntiAfkModule extends ClientModule {
    private final NumberSetting interval = this.addSetting("interval", new NumberSetting("Interval Seconds", 20.0F, 2.0F, 300.0F).step(1.0F));
    private final BooleanSetting jump = this.addSetting("jump", new BooleanSetting("Jump", true));
    private final BooleanSetting spin = this.addSetting("rotate", new BooleanSetting("Rotate", true));
    private final BooleanSetting swing = this.addSetting("swing", new BooleanSetting("Swing", true));
    private final BooleanSetting sneak = this.addSetting("sneak", new BooleanSetting("Sneak Tap", false));
    private int ticks;
    private int releaseIn;

    public AntiAfkModule() {
        super("tacoplus-antiafk", "AntiAFK", "Does small actions so you are not kicked for idling.", TacoPlusAddon.PLUS);
    }

    @Override
    protected void onEnable() {
        this.ticks = 0;
        this.releaseIn = 0;
        this.on(TickEvent.TYPE, Stage.PRE, EventPriority.NORMAL, e -> this.tick());
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Plus.mc();
        if (this.releaseIn > 0) {
            mc.options.keyJump.setDown(false);
            mc.options.keyShift.setDown(false);
        }
        this.releaseIn = 0;
    }

    private void tick() {
        if (!Plus.inGame()) {
            return;
        }
        Minecraft mc = Plus.mc();
        LocalPlayer p = mc.player;
        if (this.releaseIn > 0 && --this.releaseIn == 0) {
            mc.options.keyJump.setDown(false);
            mc.options.keyShift.setDown(false);
        }
        if (++this.ticks < this.interval.getInt() * 20) {
            return;
        }
        this.ticks = 0;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (this.jump.get()) {
            mc.options.keyJump.setDown(true);
            this.releaseIn = 2;
        }
        if (this.sneak.get()) {
            mc.options.keyShift.setDown(true);
            this.releaseIn = 4;
        }
        if (this.spin.get()) {
            p.setYRot(Plus.wrap(p.getYRot() + (float) r.nextDouble(-60.0, 60.0)));
        }
        if (this.swing.get()) {
            p.swing(InteractionHand.MAIN_HAND);
        }
    }
}
