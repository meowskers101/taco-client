package net.tacoplus.module;

import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;
import net.taco.client.event.EventPriority;
import net.taco.client.event.Stage;
import net.taco.client.event.impl.PacketReceiveNettyEvent;
import net.taco.client.module.ClientModule;
import net.taco.client.module.setting.BooleanSetting;
import net.taco.client.module.setting.NumberSetting;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;

public final class VelocityModule extends ClientModule {
    private final NumberSetting horizontal = this.addSetting("horizontal", new NumberSetting("Horizontal %", 0.0F, 0.0F, 100.0F).step(5.0F));
    private final NumberSetting vertical = this.addSetting("vertical", new NumberSetting("Vertical %", 0.0F, 0.0F, 100.0F).step(5.0F));
    private final BooleanSetting explosions = this.addSetting("explosions", new BooleanSetting("Explosions", true));

    public VelocityModule() {
        super("tacoplus-velocity", "Velocity", "Scales the knockback you take.", TacoPlusAddon.PLUS);
    }

    @Override
    protected void onEnable() {
        this.on(PacketReceiveNettyEvent.TYPE, Stage.PRE, EventPriority.HIGH, this::onPacket);
    }

    private void onPacket(PacketReceiveNettyEvent e) {
        Minecraft mc = Plus.mc();
        LocalPlayer p = mc.player;
        if (p == null) {
            return;
        }
        double h = this.horizontal.get() / 100.0;
        double v = this.vertical.get() / 100.0;
        if (e.packet instanceof ClientboundSetEntityMotionPacket motion && motion.id() == p.getId()) {
            e.setCancelled(true);
            if (h == 0.0 && v == 0.0) {
                return;
            }
            Vec3 m = motion.movement();
            ClientboundSetEntityMotionPacket scaled = new ClientboundSetEntityMotionPacket(motion.id(), new Vec3(m.x * h, m.y * v, m.z * h));
            mc.execute(() -> {
                ClientPacketListener c = mc.getConnection();
                if (c != null) {
                    scaled.handle(c);
                }
            });
        } else if (this.explosions.get() && e.packet instanceof ClientboundExplodePacket ex && ex.playerKnockback().isPresent()) {
            e.setCancelled(true);
            Vec3 k = ex.playerKnockback().get();
            Optional<Vec3> kb = (h == 0.0 && v == 0.0) ? Optional.empty() : Optional.of(new Vec3(k.x * h, k.y * v, k.z * h));
            ClientboundExplodePacket scaled = new ClientboundExplodePacket(ex.center(), ex.radius(), ex.blockCount(), kb,
                ex.explosionParticle(), ex.explosionSound(), ex.blockParticles());
            mc.execute(() -> {
                ClientPacketListener c = mc.getConnection();
                if (c != null) {
                    scaled.handle(c);
                }
            });
        }
    }
}
