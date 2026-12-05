package net.tacoplus.module;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.taco.client.event.EventPriority;
import net.taco.client.event.Stage;
import net.taco.client.event.impl.PacketSendEvent;
import net.taco.client.event.impl.TickEvent;
import net.taco.client.module.ClientModule;
import net.taco.client.module.setting.NumberSetting;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;

public final class BlinkModule extends ClientModule {
    private final NumberSetting maxTicks = this.addSetting("max-ticks", new NumberSetting("Auto Release Ticks", 0.0F, 0.0F, 400.0F).step(10.0F));
    private final List<Packet<?>> held = new ArrayList<>();
    private ClientPacketListener heldFor;
    private boolean flushing;
    private int ticks;

    public BlinkModule() {
        super("tacoplus-blink", "Blink", "Holds movement packets until disabled (0 = no auto release).", TacoPlusAddon.PLUS);
    }

    @Override
    protected void onEnable() {
        this.held.clear();
        this.heldFor = Plus.mc().getConnection();
        this.ticks = 0;
        this.on(PacketSendEvent.TYPE, Stage.PRE, EventPriority.LOWEST, this::onSend);
        this.on(TickEvent.TYPE, Stage.POST, EventPriority.NORMAL, e -> {
            if (Plus.mc().getConnection() != this.heldFor) {
                this.held.clear();
                this.requestDisable();
                return;
            }
            int max = this.maxTicks.getInt();
            if (max > 0 && ++this.ticks >= max) {
                this.requestDisable();
            }
        });
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Plus.mc();
        ClientPacketListener c = mc.getConnection();
        if (c != null && c == this.heldFor) {
            this.flushing = true;
            try {
                for (Packet<?> p : this.held) {
                    c.send(p);
                }
            } finally {
                this.flushing = false;
            }
        }
        this.held.clear();
        this.heldFor = null;
    }

    private void onSend(PacketSendEvent e) {
        if (this.flushing || !(e.packet instanceof ServerboundMovePlayerPacket)) {
            return;
        }
        this.held.add(e.packet);
        e.setCancelled(true);
    }

    public int held() {
        return this.held.size();
    }
}
