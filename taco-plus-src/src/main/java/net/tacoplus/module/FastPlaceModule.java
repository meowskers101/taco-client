package net.tacoplus.module;

import net.taco.client.event.EventPriority;
import net.taco.client.event.Stage;
import net.taco.client.event.impl.TickEvent;
import net.taco.client.module.ClientModule;
import net.taco.client.module.setting.NumberSetting;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;
import net.tacoplus.mixin.MinecraftAccessor;

public final class FastPlaceModule extends ClientModule {
    private final NumberSetting delay = this.addSetting("delay", new NumberSetting("Delay Ticks", 0.0F, 0.0F, 4.0F).step(1.0F));

    public FastPlaceModule() {
        super("tacoplus-fastplace", "FastPlace", "Removes the right-click delay.", TacoPlusAddon.PLUS);
    }

    @Override
    protected void onEnable() {
        this.on(TickEvent.TYPE, Stage.POST, EventPriority.NORMAL, e -> {
            MinecraftAccessor acc = (MinecraftAccessor) Plus.mc();
            if (acc.tacoplus$getRightClickDelay() > this.delay.getInt()) {
                acc.tacoplus$setRightClickDelay(this.delay.getInt());
            }
        });
    }
}
