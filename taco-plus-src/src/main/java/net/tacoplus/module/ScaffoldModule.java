package net.tacoplus.module;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.taco.client.event.EventPriority;
import net.taco.client.event.Stage;
import net.taco.client.event.impl.TickEvent;
import net.taco.client.module.ClientModule;
import net.taco.client.module.setting.BooleanSetting;
import net.taco.client.module.setting.NumberSetting;
import net.taco.client.util.pvp.ServerRotation;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;

public final class ScaffoldModule extends ClientModule {
    private final BooleanSetting rotate = this.addSetting("rotate", new BooleanSetting("Rotate", true));
    private final BooleanSetting tower = this.addSetting("tower", new BooleanSetting("Tower", true));
    private final BooleanSetting swap = this.addSetting("swap-back", new BooleanSetting("Swap Back", true));
    private final BooleanSetting noGravity = this.addSetting("skip-falling", new BooleanSetting("Skip Sand/Gravel", true));
    private final NumberSetting extend = this.addSetting("extend", new NumberSetting("Extend", 0.0F, 0.0F, 4.0F).step(1.0F));
    private final NumberSetting perTick = this.addSetting("blocks-per-tick", new NumberSetting("Blocks / Tick", 1.0F, 1.0F, 4.0F).step(1.0F));

    public ScaffoldModule() {
        super("tacoplus-scaffold", "Scaffold", "Places blocks under you as you walk.", TacoPlusAddon.PLUS);
    }

    @Override
    protected void onEnable() {
        this.on(TickEvent.TYPE, Stage.PRE, EventPriority.HIGH, e -> this.tick());
    }

    private void tick() {
        if (!Plus.inGame()) {
            return;
        }
        Minecraft mc = Plus.mc();
        LocalPlayer p = mc.player;
        int slot = this.findBlockSlot();
        if (slot < 0) {
            return;
        }
        int placed = 0;
        Vec3 vel = p.getDeltaMovement();
        double len = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        int ext = this.extend.getInt();
        for (int i = 0; i <= ext && placed < this.perTick.getInt(); i++) {
            double ox = len > 1.0E-3 ? vel.x / len * i : 0.0;
            double oz = len > 1.0E-3 ? vel.z / len * i : 0.0;
            BlockPos target = BlockPos.containing(p.getX() + ox, p.getY() - 0.5, p.getZ() + oz);
            if (this.place(target, slot)) {
                placed++;
            }
        }
        if (placed > 0 && this.tower.get() && mc.options.keyJump.isDown() && len < 0.05 && !p.onGround()) {
            p.setDeltaMovement(vel.x, 0.42, vel.z);
        }
    }

    private boolean place(BlockPos target, int slot) {
        Minecraft mc = Plus.mc();
        LocalPlayer p = mc.player;
        BlockState here = mc.level.getBlockState(target);
        if (!here.canBeReplaced()) {
            return false;
        }
        for (Direction d : Direction.values()) {
            BlockPos neighbor = target.relative(d);
            BlockState ns = mc.level.getBlockState(neighbor);
            if (ns.canBeReplaced() || ns.getCollisionShape(mc.level, neighbor).isEmpty()) {
                continue;
            }
            Direction face = d.getOpposite();
            Vec3 hit = Vec3.atCenterOf(neighbor).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            if (p.getEyePosition().distanceToSqr(hit) > 20.25) {
                continue;
            }
            if (this.rotate.get()) {
                ServerRotation.request(Plus.lookAt(p.getEyePosition(), hit));
            }
            int prev = p.getInventory().getSelectedSlot();
            p.getInventory().setSelectedSlot(slot);
            InteractionResult r = mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, neighbor, false));
            if (r.consumesAction()) {
                p.swing(InteractionHand.MAIN_HAND);
            }
            if (this.swap.get()) {
                p.getInventory().setSelectedSlot(prev);
            }
            return r.consumesAction();
        }
        return false;
    }

    private int findBlockSlot() {
        LocalPlayer p = Plus.mc().player;
        int sel = p.getInventory().getSelectedSlot();
        if (this.usable(p.getInventory().getItem(sel))) {
            return sel;
        }
        for (int i = 0; i < 9; i++) {
            if (this.usable(p.getInventory().getItem(i))) {
                return i;
            }
        }
        return -1;
    }

    private boolean usable(ItemStack s) {
        if (s.isEmpty() || !(s.getItem() instanceof BlockItem bi)) {
            return false;
        }
        BlockState def = bi.getBlock().defaultBlockState();
        if (this.noGravity.get() && bi.getBlock() instanceof FallingBlock) {
            return false;
        }
        return def.isCollisionShapeFullBlock(Plus.mc().level, BlockPos.ZERO);
    }
}
