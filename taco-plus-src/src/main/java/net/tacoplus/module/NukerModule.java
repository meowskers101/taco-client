package net.tacoplus.module;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.taco.client.event.EventPriority;
import net.taco.client.event.Stage;
import net.taco.client.event.impl.TickEvent;
import net.taco.client.module.ClientModule;
import net.taco.client.module.setting.BooleanSetting;
import net.taco.client.module.setting.ModeSetting;
import net.taco.client.module.setting.NumberSetting;
import net.taco.client.module.setting.StringSetting;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;

public final class NukerModule extends ClientModule {
    private final ModeSetting mode = this.addSetting("mode", new ModeSetting("Mode", "All", "All", "Whitelist", "Flatten"));
    private final StringSetting list = this.addSetting("whitelist", new StringSetting("Blocks", "stone,deepslate,netherrack,dirt,grass_block"));
    private final NumberSetting range = this.addSetting("range", new NumberSetting("Range", 4.0F, 1.0F, 6.0F).step(0.5F));
    private final NumberSetting perTick = this.addSetting("instant-per-tick", new NumberSetting("Instant Breaks / Tick", 4.0F, 1.0F, 32.0F).step(1.0F));
    private final BooleanSetting autoTool = this.addSetting("auto-tool", new BooleanSetting("Auto Tool", true));
    private final BooleanSetting rotate = this.addSetting("rotate", new BooleanSetting("Rotate", false));

    private BlockPos current;
    private boolean started;
    private String parsedFrom;
    private final Set<String> allowed = new HashSet<>();

    public NukerModule() {
        super("tacoplus-nuker", "Nuker", "Breaks blocks around you.", TacoPlusAddon.PLUS);
    }

    @Override
    protected void onEnable() {
        this.current = null;
        this.started = false;
        this.on(TickEvent.TYPE, Stage.PRE, EventPriority.NORMAL, e -> this.tick());
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Plus.mc();
        if (this.started && mc.gameMode != null) {
            mc.gameMode.stopDestroyBlock();
        }
        this.started = false;
        this.current = null;
    }

    private void tick() {
        if (!Plus.inGame()) {
            return;
        }
        Minecraft mc = Plus.mc();
        LocalPlayer p = mc.player;
        Vec3 eye = p.getEyePosition();
        if (this.current != null && (!this.valid(this.current) || eye.distanceToSqr(Vec3.atCenterOf(this.current)) > this.range.get() * this.range.get())) {
            if (this.started) {
                mc.gameMode.stopDestroyBlock();
            }
            this.current = null;
            this.started = false;
        }
        if (this.current == null) {
            List<BlockPos> targets = this.collect(eye, p.blockPosition());
            if (targets.isEmpty()) {
                return;
            }
            if (p.getAbilities().instabuild) {
                int n = Math.min(this.perTick.getInt(), targets.size());
                for (int i = 0; i < n; i++) {
                    BlockPos pos = targets.get(i);
                    mc.gameMode.startDestroyBlock(pos, net.tacoplus.Plus.closestFace(pos, eye));
                }
                p.swing(InteractionHand.MAIN_HAND);
                return;
            }
            this.current = targets.get(0);
            this.started = false;
        }
        BlockState state = mc.level.getBlockState(this.current);
        if (this.autoTool.get()) {
            int slot = Plus.bestToolSlot(state);
            if (slot >= 0) {
                p.getInventory().setSelectedSlot(slot);
            }
        }
        if (this.rotate.get()) {
            var r = Plus.lookAt(eye, Vec3.atCenterOf(this.current));
            p.setYRot(r.yaw());
            p.setXRot(r.pitch());
        }
        var face = Plus.closestFace(this.current, eye);
        if (!this.started) {
            mc.gameMode.startDestroyBlock(this.current, face);
            this.started = true;
        } else {
            mc.gameMode.continueDestroyBlock(this.current, face);
        }
        p.swing(InteractionHand.MAIN_HAND);
    }

    private List<BlockPos> collect(Vec3 eye, BlockPos feet) {
        int r = (int) Math.ceil(this.range.get());
        double r2 = this.range.get() * this.range.get();
        List<BlockPos> out = new ArrayList<>();
        boolean flatten = this.mode.is("Flatten");
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-r, -r, -r), feet.offset(r, r, r))) {
            if (flatten && pos.getY() < feet.getY()) {
                continue;
            }
            if (eye.distanceToSqr(Vec3.atCenterOf(pos)) > r2 || !this.valid(pos)) {
                continue;
            }
            out.add(pos.immutable());
        }
        out.sort(Comparator.comparingDouble(b -> eye.distanceToSqr(Vec3.atCenterOf(b))));
        return out;
    }

    private boolean valid(BlockPos pos) {
        Minecraft mc = Plus.mc();
        BlockState s = mc.level.getBlockState(pos);
        if (s.isAir() || !s.getFluidState().isEmpty() && s.getCollisionShape(mc.level, pos).isEmpty()) {
            return false;
        }
        if (s.getDestroySpeed(mc.level, pos) < 0.0F) {
            return false;
        }
        if (this.mode.is("Whitelist")) {
            this.parse();
            String key = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
            return this.allowed.contains(key);
        }
        return true;
    }

    private void parse() {
        String v = this.list.get();
        if (v.equals(this.parsedFrom)) {
            return;
        }
        this.parsedFrom = v;
        this.allowed.clear();
        for (String part : v.split(",")) {
            String t = part.trim().toLowerCase(Locale.ROOT);
            if (t.startsWith("minecraft:")) {
                t = t.substring(10);
            }
            if (!t.isEmpty()) {
                this.allowed.add(t);
            }
        }
    }
}
