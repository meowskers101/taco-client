package net.tacoplus.module;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.taco.client.event.EventPriority;
import net.taco.client.event.Stage;
import net.taco.client.event.impl.TickEvent;
import net.taco.client.module.ClientModule;
import net.taco.client.module.setting.BooleanSetting;
import net.taco.client.module.setting.NumberSetting;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;

public final class ChestStealerModule extends ClientModule {
    private final NumberSetting delay = this.addSetting("delay", new NumberSetting("Delay Ticks", 1.0F, 0.0F, 10.0F).step(1.0F));
    private final NumberSetting perTick = this.addSetting("per-tick", new NumberSetting("Stacks / Click", 1.0F, 1.0F, 9.0F).step(1.0F));
    private final BooleanSetting autoClose = this.addSetting("auto-close", new BooleanSetting("Auto Close", true));
    private int wait;
    private AbstractContainerMenu menu;

    public ChestStealerModule() {
        super("tacoplus-cheststealer", "ChestStealer", "Takes everything out of opened containers.", TacoPlusAddon.PLUS);
    }

    @Override
    protected void onEnable() {
        this.on(TickEvent.TYPE, Stage.POST, EventPriority.NORMAL, e -> this.tick());
    }

    private void tick() {
        Minecraft mc = Plus.mc();
        if (!Plus.inGame() || !(mc.gui.screen() instanceof AbstractContainerScreen<?>)) {
            this.menu = null;
            return;
        }
        LocalPlayer p = mc.player;
        AbstractContainerMenu m = p.containerMenu;
        if (!(m instanceof ChestMenu || m instanceof ShulkerBoxMenu || m instanceof DispenserMenu || m instanceof HopperMenu)) {
            return;
        }
        if (m != this.menu) {
            this.menu = m;
            this.wait = this.delay.getInt() + 2;
        }
        if (this.wait-- > 0) {
            return;
        }
        Inventory inv = p.getInventory();
        int moved = 0;
        boolean any = false;
        for (Slot slot : m.slots) {
            if (slot.container == inv || !slot.hasItem()) {
                continue;
            }
            any = true;
            if (moved >= this.perTick.getInt()) {
                break;
            }
            if (inv.getFreeSlot() < 0 && !this.canMerge(inv, slot)) {
                continue;
            }
            mc.gameMode.handleContainerInput(m.containerId, slot.index, 0, ContainerInput.QUICK_MOVE, p);
            moved++;
        }
        this.wait = this.delay.getInt();
        if ((!any || moved == 0) && this.autoClose.get()) {
            p.closeContainer();
        }
    }

    private boolean canMerge(Inventory inv, Slot slot) {
        var stack = slot.getItem();
        for (int i = 0; i < 36; i++) {
            var s = inv.getItem(i);
            if (net.minecraft.world.item.ItemStack.isSameItemSameComponents(s, stack) && s.getCount() < s.getMaxStackSize()) {
                return true;
            }
        }
        return false;
    }
}
