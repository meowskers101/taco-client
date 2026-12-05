package net.tacoplus.module;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.taco.client.event.EventPriority;
import net.taco.client.event.Stage;
import net.taco.client.event.impl.TickEvent;
import net.taco.client.module.ClientModule;
import net.taco.client.module.setting.BooleanSetting;
import net.taco.client.module.setting.NumberSetting;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;

public final class AutoLogModule extends ClientModule {
    private final NumberSetting health = this.addSetting("health", new NumberSetting("Health", 6.0F, 1.0F, 19.0F).step(1.0F));
    private final BooleanSetting noTotem = this.addSetting("only-without-totem", new BooleanSetting("Only Without Totem", true));
    private final NumberSetting playerRange = this.addSetting("player-range", new NumberSetting("Player In Range (0 = off)", 0.0F, 0.0F, 128.0F).step(4.0F));

    public AutoLogModule() {
        super("tacoplus-autolog", "AutoLog", "Disconnects on low health or when a player comes close. Disables itself after.", TacoPlusAddon.PLUS);
    }

    @Override
    protected void onEnable() {
        this.on(TickEvent.TYPE, Stage.POST, EventPriority.HIGHEST, e -> this.tick());
    }

    private void tick() {
        if (!Plus.inGame()) {
            return;
        }
        Minecraft mc = Plus.mc();
        LocalPlayer p = mc.player;
        String reason = null;
        boolean hasTotem = p.getOffhandItem().is(Items.TOTEM_OF_UNDYING) || p.getMainHandItem().is(Items.TOTEM_OF_UNDYING);
        if (p.getHealth() + p.getAbsorptionAmount() <= this.health.get() && !(this.noTotem.get() && hasTotem) && !p.isCreative()) {
            reason = "health " + Math.round(p.getHealth());
        }
        double r = this.playerRange.get();
        if (reason == null && r > 0.0) {
            for (Player other : mc.level.players()) {
                if (other != p && other.distanceToSqr(p) <= r * r) {
                    reason = other.getName().getString() + " in range";
                    break;
                }
            }
        }
        if (reason != null) {
            this.requestDisable();
            mc.getConnection().getConnection().disconnect(Component.literal("[AutoLog] " + reason));
        }
    }
}
