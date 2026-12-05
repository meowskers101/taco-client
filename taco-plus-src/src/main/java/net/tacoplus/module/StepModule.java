package net.tacoplus.module;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.taco.client.event.EventPriority;
import net.taco.client.event.Stage;
import net.taco.client.event.impl.TickEvent;
import net.taco.client.module.ClientModule;
import net.taco.client.module.setting.NumberSetting;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;

public final class StepModule extends ClientModule {
    private static final double VANILLA = 0.6;
    private final NumberSetting height = this.addSetting("height", new NumberSetting("Height", 1.0F, 0.6F, 5.0F).step(0.5F));

    public StepModule() {
        super("tacoplus-step", "Step", "Walk up full blocks without jumping.", TacoPlusAddon.PLUS);
    }

    @Override
    protected void onEnable() {
        this.on(TickEvent.TYPE, Stage.PRE, EventPriority.NORMAL, e -> this.apply(this.height.get()));
    }

    @Override
    protected void onDisable() {
        this.apply(VANILLA);
    }

    private void apply(double value) {
        LocalPlayer p = Plus.mc().player;
        if (p == null) {
            return;
        }
        AttributeInstance inst = p.getAttribute(Attributes.STEP_HEIGHT);
        double target = p.isShiftKeyDown() ? VANILLA : value;
        if (inst != null && inst.getBaseValue() != target) {
            inst.setBaseValue(target);
        }
    }
}
