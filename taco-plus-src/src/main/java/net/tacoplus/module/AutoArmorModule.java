package net.tacoplus.module;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.Equippable;
import net.taco.client.event.EventPriority;
import net.taco.client.event.Stage;
import net.taco.client.event.impl.TickEvent;
import net.taco.client.module.ClientModule;
import net.taco.client.module.setting.BooleanSetting;
import net.taco.client.module.setting.NumberSetting;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;

public final class AutoArmorModule extends ClientModule {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private final NumberSetting delay = this.addSetting("delay", new NumberSetting("Delay Ticks", 2.0F, 0.0F, 20.0F).step(1.0F));
    private final BooleanSetting keepElytra = this.addSetting("keep-elytra", new BooleanSetting("Keep Elytra", true));
    private final BooleanSetting inventoryOnly = this.addSetting("inventory-only", new BooleanSetting("Only In Inventory", false));
    private int cooldown;

    public AutoArmorModule() {
        super("tacoplus-autoarmor", "AutoArmor", "Equips the best armor you carry.", TacoPlusAddon.PLUS);
    }

    @Override
    protected void onEnable() {
        this.cooldown = 0;
        this.on(TickEvent.TYPE, Stage.POST, EventPriority.NORMAL, e -> this.tick());
    }

    private void tick() {
        if (!Plus.inGame() || this.cooldown-- > 0) {
            return;
        }
        Minecraft mc = Plus.mc();
        LocalPlayer p = mc.player;
        if (mc.gui.screen() != null && !(mc.gui.screen() instanceof InventoryScreen)) {
            return;
        }
        if (this.inventoryOnly.get() && !(mc.gui.screen() instanceof InventoryScreen)) {
            return;
        }
        if (p.containerMenu != p.inventoryMenu || !p.containerMenu.getCarried().isEmpty()) {
            return;
        }
        for (int a = 0; a < 4; a++) {
            EquipmentSlot slot = SLOTS[a];
            ItemStack worn = p.getItemBySlot(slot);
            if (slot == EquipmentSlot.CHEST && this.keepElytra.get() && worn.is(Items.ELYTRA)) {
                continue;
            }
            if (EnchantmentHelper.has(worn, net.minecraft.world.item.enchantment.EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
                continue;
            }
            double wornScore = this.score(worn, slot);
            int bestInv = -1;
            double bestScore = wornScore;
            for (int i = 0; i < 36; i++) {
                ItemStack s = p.getInventory().getItem(i);
                double sc = this.score(s, slot);
                if (sc > bestScore + 1.0E-6) {
                    bestScore = sc;
                    bestInv = i;
                }
            }
            if (bestInv < 0) {
                continue;
            }
            int menuSlot = bestInv < 9 ? 36 + bestInv : bestInv;
            int armorMenuSlot = 5 + a;
            int id = p.inventoryMenu.containerId;
            if (worn.isEmpty()) {
                mc.gameMode.handleContainerInput(id, menuSlot, 0, ContainerInput.QUICK_MOVE, p);
            } else {
                mc.gameMode.handleContainerInput(id, menuSlot, 0, ContainerInput.PICKUP, p);
                mc.gameMode.handleContainerInput(id, armorMenuSlot, 0, ContainerInput.PICKUP, p);
                mc.gameMode.handleContainerInput(id, menuSlot, 0, ContainerInput.PICKUP, p);
            }
            this.cooldown = this.delay.getInt();
            return;
        }
    }

    private double score(ItemStack s, EquipmentSlot slot) {
        if (s.isEmpty()) {
            return 0.0;
        }
        Equippable eq = s.get(DataComponents.EQUIPPABLE);
        if (eq == null || eq.slot() != slot) {
            return 0.0;
        }
        double[] sum = new double[2];
        ItemAttributeModifiers mods = s.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        mods.forEach(slot, (attr, mod) -> {
            if (attr.is(Attributes.ARMOR)) {
                sum[0] += mod.amount();
            } else if (attr.is(Attributes.ARMOR_TOUGHNESS)) {
                sum[1] += mod.amount();
            }
        });
        if (sum[0] <= 0.0 && sum[1] <= 0.0) {
            return 0.0;
        }
        double score = sum[0] * 10.0 + sum[1] * 4.0 + this.protection(s) * 3.0;
        if (s.isDamageableItem()) {
            score += 1.0 - (double) s.getDamageValue() / Math.max(1, s.getMaxDamage());
        }
        return score;
    }

    private int protection(ItemStack s) {
        var lookup = Plus.mc().level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Holder<Enchantment> prot = lookup.getOrThrow(Enchantments.PROTECTION);
        return EnchantmentHelper.getItemEnchantmentLevel(prot, s);
    }
}
