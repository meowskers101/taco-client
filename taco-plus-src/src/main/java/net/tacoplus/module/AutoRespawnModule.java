package net.tacoplus.module;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.taco.client.event.EventPriority;
import net.taco.client.event.Stage;
import net.taco.client.event.impl.TickEvent;
import net.taco.client.module.ClientModule;
import net.taco.client.module.setting.NumberSetting;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;

public final class AutoRespawnModule extends ClientModule {
    private final NumberSetting delay = this.addSetting("delay", new NumberSetting("Delay Ticks", 5.0F, 0.0F, 100.0F).step(1.0F));
    private int ticks;

    public AutoRespawnModule() {
        super("tacoplus-autorespawn", "AutoRespawn", "Respawns as soon as you die.", TacoPlusAddon.PLUS);
    }

    @Override
    protected void onEnable() {
        this.on(TickEvent.TYPE, Stage.POST, EventPriority.NORMAL, e -> this.tick());
    }

    private void tick() {
        Minecraft mc = Plus.mc();
        if (mc.player == null || !(mc.gui.screen() instanceof DeathScreen)) {
            this.ticks = 0;
            return;
        }
        if (++this.ticks > this.delay.getInt()) {
            this.ticks = 0;
            mc.player.respawn();
            mc.gui.setScreen(null);
        }
    }
}
