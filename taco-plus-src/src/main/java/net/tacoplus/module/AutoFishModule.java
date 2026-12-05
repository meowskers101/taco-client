package net.tacoplus.module;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.Items;
import net.taco.client.event.EventPriority;
import net.taco.client.event.Stage;
import net.taco.client.event.impl.PacketReceiveNettyEvent;
import net.taco.client.event.impl.TickEvent;
import net.taco.client.module.ClientModule;
import net.taco.client.module.setting.BooleanSetting;
import net.taco.client.module.setting.NumberSetting;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;

public final class AutoFishModule extends ClientModule {
    private final NumberSetting recastDelay = this.addSetting("recast-delay", new NumberSetting("Recast Delay Ticks", 15.0F, 5.0F, 60.0F).step(1.0F));
    private final BooleanSetting autoCast = this.addSetting("auto-cast", new BooleanSetting("Auto Cast", true));
    private volatile boolean bite;
    private int recastIn = -1;
    private int idle;

    public AutoFishModule() {
        super("tacoplus-autofish", "AutoFish", "Reels in on a bite and recasts.", TacoPlusAddon.PLUS);
    }

    @Override
    protected void onEnable() {
        this.bite = false;
        this.recastIn = -1;
        this.on(PacketReceiveNettyEvent.TYPE, Stage.PRE, EventPriority.NORMAL, this::onPacket);
        this.on(TickEvent.TYPE, Stage.POST, EventPriority.NORMAL, e -> this.tick());
    }

    private void onPacket(PacketReceiveNettyEvent e) {
        if (!(e.packet instanceof ClientboundSoundPacket sound)) {
            return;
        }
        if (!sound.getSound().is(SoundEvents.FISHING_BOBBER_SPLASH.location())) {
            return;
        }
        LocalPlayer p = Plus.mc().player;
        FishingHook hook = p == null ? null : p.fishing;
        if (hook == null) {
            return;
        }
        double dx = hook.getX() - sound.getX();
        double dz = hook.getZ() - sound.getZ();
        if (dx * dx + dz * dz < 2.25) {
            this.bite = true;
        }
    }

    private void tick() {
        if (!Plus.inGame()) {
            return;
        }
        Minecraft mc = Plus.mc();
        LocalPlayer p = mc.player;
        InteractionHand hand = p.getMainHandItem().is(Items.FISHING_ROD) ? InteractionHand.MAIN_HAND
            : p.getOffhandItem().is(Items.FISHING_ROD) ? InteractionHand.OFF_HAND : null;
        if (hand == null || mc.gui.screen() != null) {
            this.bite = false;
            return;
        }
        if (this.bite) {
            this.bite = false;
            if (p.fishing != null) {
                mc.gameMode.useItem(p, hand);
                p.swing(hand);
                this.recastIn = this.recastDelay.getInt();
            }
            return;
        }
        if (this.recastIn > 0) {
            this.recastIn--;
            return;
        }
        if (this.recastIn == 0 || (this.autoCast.get() && p.fishing == null && ++this.idle > 40)) {
            this.recastIn = -1;
            this.idle = 0;
            if (p.fishing == null) {
                mc.gameMode.useItem(p, hand);
                p.swing(hand);
            }
        }
    }
}
