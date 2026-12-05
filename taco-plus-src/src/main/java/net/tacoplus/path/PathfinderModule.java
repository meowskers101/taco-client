package net.tacoplus.path;

import imgui.ImDrawList;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.taco.client.chat.ModuleChat;
import net.taco.client.event.EventPriority;
import net.taco.client.event.Stage;
import net.taco.client.event.impl.ChatSendEvent;
import net.taco.client.event.impl.TickEvent;
import net.taco.client.gui.WorldLabel;
import net.taco.client.module.ClientModule;
import net.taco.client.module.HudOverlayProvider;
import net.taco.client.module.setting.BooleanSetting;
import net.taco.client.module.setting.NumberSetting;
import net.taco.client.util.pvp.Rotation;
import net.tacoplus.Plus;
import net.tacoplus.TacoPlusAddon;

/**
 * Built-in pathing. Chat commands (not sent to the server):
 *   #goto x y z | #goto x z | #mine <block> [count] | #stop | #path
 */
public final class PathfinderModule extends ClientModule implements HudOverlayProvider {
    private enum Phase { IDLE, SEARCHING, WALKING, MINING }

    private final NumberSetting maxFall = this.addSetting("max-fall", new NumberSetting("Max Fall", 3.0F, 1.0F, 20.0F).step(1.0F));
    private final NumberSetting maxNodes = this.addSetting("max-nodes", new NumberSetting("Max Nodes (k)", 200.0F, 20.0F, 1000.0F).step(10.0F));
    private final NumberSetting budget = this.addSetting("search-budget", new NumberSetting("Search ms / tick", 15.0F, 2.0F, 40.0F).step(1.0F));
    private final BooleanSetting sprint = this.addSetting("sprint", new BooleanSetting("Sprint", true));
    private final BooleanSetting water = this.addSetting("allow-water", new BooleanSetting("Walk Through Water", true));
    private final BooleanSetting render = this.addSetting("render-path", new BooleanSetting("Render Path", true));
    private final NumberSetting mineRadius = this.addSetting("mine-radius", new NumberSetting("Mine Scan Radius", 32.0F, 8.0F, 64.0F).step(4.0F));
    private final BooleanSetting collect = this.addSetting("collect-drops", new BooleanSetting("Collect Drops", true));

    private Phase phase = Phase.IDLE;
    private Goal goal;
    private PathFinder finder;
    private List<BlockPos> path = List.of();
    private boolean partial;
    private int index;
    private int stuckTicks;
    private int replans;
    private Vec3 lastProgressPos;
    private boolean driving;

    private Block mineBlock;
    private int mineWanted;
    private int mined;
    private BlockPos mineTarget;
    private int mineTicks;
    private boolean mineStarted;
    private BlockPos collectAfter;
    private final Set<BlockPos> blacklist = new HashSet<>();

    public PathfinderModule() {
        super("tacoplus-pathfinder", "Pathfinder", "Built-in pathing: #goto, #mine, #stop.", TacoPlusAddon.PLUS);
    }

    @Override
    public boolean enabledByDefault() {
        return true;
    }

    @Override
    protected void onEnable() {
        this.on(ChatSendEvent.TYPE, Stage.PRE, EventPriority.HIGH, this::onChat);
        this.on(TickEvent.TYPE, Stage.PRE, EventPriority.NORMAL, e -> this.tick());
    }

    @Override
    protected void onDisable() {
        this.stop(null);
    }

    private void say(String msg) {
        ModuleChat.send(this, msg);
    }

    private void onChat(ChatSendEvent e) {
        String msg = e.message == null ? "" : e.message.trim();
        if (!msg.startsWith("#")) {
            return;
        }
        e.setCancelled(true);
        String[] a = msg.substring(1).trim().split("\\s+");
        String cmd = a[0].toLowerCase(Locale.ROOT);
        try {
            switch (cmd) {
                case "goto" -> {
                    if (a.length == 4) {
                        this.startGoto(Goal.block(new BlockPos(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]))));
                    } else if (a.length == 3) {
                        this.startGoto(Goal.xz(Integer.parseInt(a[1]), Integer.parseInt(a[2])));
                    } else {
                        this.say("usage: #goto x y z | #goto x z");
                    }
                }
                case "mine" -> {
                    if (a.length < 2) {
                        this.say("usage: #mine <block id> [count]");
                        return;
                    }
                    Identifier id = Identifier.parse(a[1].contains(":") ? a[1] : "minecraft:" + a[1]);
                    Optional<Block> block = BuiltInRegistries.BLOCK.getOptional(id);
                    if (block.isEmpty() || block.get() == Blocks.AIR) {
                        this.say("unknown block " + a[1]);
                        return;
                    }
                    this.startMine(block.get(), a.length > 2 ? Integer.parseInt(a[2]) : Integer.MAX_VALUE);
                }
                case "stop", "cancel" -> this.stop("stopped");
                case "path" -> this.say("phase " + this.phase + (this.goal != null ? ", goal " + this.goal.describe() : "")
                    + (this.path.isEmpty() ? "" : ", node " + this.index + "/" + this.path.size()));
                default -> this.say("commands: #goto x y z, #goto x z, #mine <block> [count], #stop, #path");
            }
        } catch (RuntimeException ex) {
            this.say("bad arguments: " + ex.getMessage());
        }
    }

    // ---------------------------------------------------------------- control

    private void startGoto(Goal g) {
        this.stop(null);
        this.goal = g;
        this.replans = 0;
        this.search();
        this.say("pathing to " + g.describe());
    }

    private void startMine(Block block, int count) {
        this.stop(null);
        this.mineBlock = block;
        this.mineWanted = count;
        this.mined = 0;
        this.blacklist.clear();
        this.say("mining " + BuiltInRegistries.BLOCK.getKey(block) + (count == Integer.MAX_VALUE ? "" : " x" + count));
        this.nextMineTarget();
    }

    private void stop(String msg) {
        this.releaseKeys();
        this.phase = Phase.IDLE;
        this.goal = null;
        this.finder = null;
        this.path = List.of();
        this.index = 0;
        this.mineBlock = null;
        this.mineTarget = null;
        this.collectAfter = null;
        Minecraft mc = Plus.mc();
        if (this.mineStarted && mc.gameMode != null) {
            mc.gameMode.stopDestroyBlock();
        }
        this.mineStarted = false;
        if (msg != null) {
            this.say(msg);
        }
    }

    private void search() {
        LocalPlayer p = Plus.mc().player;
        Level level = Plus.mc().level;
        if (p == null || level == null || this.goal == null) {
            return;
        }
        this.releaseKeys();
        this.finder = new PathFinder(level, p.blockPosition(), this.goal, this.maxFall.getInt(),
            this.maxNodes.getInt() * 1000, this.water.get());
        this.phase = Phase.SEARCHING;
    }

    // ---------------------------------------------------------------- tick

    private void tick() {
        if (!Plus.inGame()) {
            if (this.phase != Phase.IDLE) {
                this.stop(null);
            }
            return;
        }
        switch (this.phase) {
            case IDLE -> {
            }
            case SEARCHING -> this.tickSearch();
            case WALKING -> this.tickWalk();
            case MINING -> this.tickMine();
        }
    }

    private void tickSearch() {
        PathFinder.State s = this.finder.step(this.budget.getInt() * 1_000_000L);
        switch (s) {
            case SEARCHING -> {
            }
            case FAILED -> {
                if (this.mineBlock != null && this.mineTarget != null) {
                    this.blacklist.add(this.mineTarget);
                    this.nextMineTarget();
                } else {
                    this.stop("no path to " + this.goal.describe());
                }
            }
            case FOUND, PARTIAL -> {
                this.path = this.finder.result();
                this.partial = s == PathFinder.State.PARTIAL;
                this.finder = null;
                this.index = 1;
                this.stuckTicks = 0;
                this.lastProgressPos = Plus.mc().player.position();
                this.phase = Phase.WALKING;
                if (this.path.size() <= 1) {
                    this.arrived();
                }
            }
        }
    }

    private void tickWalk() {
        Minecraft mc = Plus.mc();
        LocalPlayer p = mc.player;
        if (this.index >= this.path.size()) {
            this.releaseKeys();
            if (this.partial) {
                if (++this.replans > 50) {
                    this.stop("gave up after 50 path segments");
                } else {
                    this.search();
                }
            } else {
                this.arrived();
            }
            return;
        }
        BlockPos node = this.path.get(this.index);
        Vec3 target = new Vec3(node.getX() + 0.5, node.getY(), node.getZ() + 0.5);
        double dx = target.x - p.getX();
        double dz = target.z - p.getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);
        double dy = node.getY() - p.getY();

        boolean reached = flat < 0.35 && Math.abs(dy) < 0.7 && (p.onGround() || p.isInWater() || dy < -0.5);
        if (!reached && flat < 0.6 && Math.abs(dy) < 0.7 && this.index + 1 < this.path.size()) {
            // cut the corner when the next node continues in a straight line
            BlockPos next = this.path.get(this.index + 1);
            reached = next.getY() == node.getY() && (p.onGround() || p.isInWater());
        }
        if (reached) {
            this.index++;
            this.stuckTicks = 0;
            this.lastProgressPos = p.position();
            return;
        }

        if (p.position().distanceToSqr(this.lastProgressPos) > 0.25) {
            this.lastProgressPos = p.position();
            this.stuckTicks = 0;
        } else if (++this.stuckTicks > 60) {
            this.stuckTicks = 0;
            if (++this.replans > 50) {
                this.stop("stuck");
            } else {
                this.search();
            }
            return;
        }
        if (flat > 4.0 || dy < -this.maxFall.get() - 2) {
            this.search();
            return;
        }

        float yaw = Plus.wrap((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0));
        p.setYRot(yaw);
        this.driving = true;
        mc.options.keyUp.setDown(true);
        boolean sprintOk = this.sprint.get() && flat > 0.8 && !p.isInWater();
        mc.options.keySprint.setDown(sprintOk);
        p.setSprinting(sprintOk && p.getFoodData().hasEnoughFood());
        boolean jump = (dy > 0.5 && flat < 1.6) || (p.horizontalCollision && p.onGround()) || (p.isInWater() && dy > -0.5);
        mc.options.keyJump.setDown(jump);
    }

    private void arrived() {
        this.releaseKeys();
        if (this.mineBlock != null) {
            if (this.collectAfter != null) {
                this.collectAfter = null;
                this.nextMineTarget();
                return;
            }
            this.phase = Phase.MINING;
            this.mineTicks = 0;
            this.mineStarted = false;
            return;
        }
        String where = this.goal != null ? this.goal.describe() : "goal";
        this.stop("arrived at " + where);
    }

    // ---------------------------------------------------------------- mining

    private void nextMineTarget() {
        if (this.mineBlock == null) {
            return;
        }
        if (this.mined >= this.mineWanted) {
            this.stop("mined " + this.mined + ", done");
            return;
        }
        LocalPlayer p = Plus.mc().player;
        Level level = Plus.mc().level;
        BlockPos origin = p.blockPosition();
        int r = this.mineRadius.getInt();
        int minY = Math.max(level.getMinY(), origin.getY() - r);
        int maxY = Math.min(level.getMaxY(), origin.getY() + r);
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = origin.getX() - r; x <= origin.getX() + r; x++) {
            for (int z = origin.getZ() - r; z <= origin.getZ() + r; z++) {
                if (!level.hasChunk(x >> 4, z >> 4)) {
                    continue;
                }
                for (int y = minY; y <= maxY; y++) {
                    m.set(x, y, z);
                    if (level.getBlockState(m).is(this.mineBlock)) {
                        double d = m.distSqr(origin);
                        if (d < bestD && !this.blacklist.contains(m)) {
                            bestD = d;
                            best = m.immutable();
                        }
                    }
                }
            }
        }
        if (best == null) {
            this.stop("no more " + BuiltInRegistries.BLOCK.getKey(this.mineBlock) + " within " + r + " blocks (mined " + this.mined + ")");
            return;
        }
        Block keep = this.mineBlock;
        this.mineTarget = best;
        this.goal = Goal.near(best, 4.0);
        this.mineBlock = keep;
        this.search();
    }

    private void tickMine() {
        Minecraft mc = Plus.mc();
        LocalPlayer p = mc.player;
        BlockPos pos = this.mineTarget;
        BlockState state = mc.level.getBlockState(pos);
        if (!state.is(this.mineBlock)) {
            if (this.mineStarted) {
                this.mined++;
            }
            this.mineStarted = false;
            if (this.collect.get() && this.isStandableFeet(mc.level, pos)) {
                this.collectAfter = pos;
                this.goal = Goal.block(pos);
                this.search();
            } else {
                this.nextMineTarget();
            }
            return;
        }
        Vec3 eye = p.getEyePosition();
        if (eye.distanceToSqr(Vec3.atCenterOf(pos)) > 25.0) {
            this.goal = Goal.near(pos, 4.0);
            this.search();
            return;
        }
        if (++this.mineTicks > 400) {
            this.blacklist.add(pos);
            mc.gameMode.stopDestroyBlock();
            this.mineStarted = false;
            this.nextMineTarget();
            return;
        }
        Rotation r = Plus.lookAt(eye, Vec3.atCenterOf(pos));
        p.setYRot(r.yaw());
        p.setXRot(r.pitch());
        int tool = Plus.bestToolSlot(state);
        if (tool >= 0) {
            p.getInventory().setSelectedSlot(tool);
        }
        Direction face = Plus.closestFace(pos, eye);
        if (!this.mineStarted) {
            mc.gameMode.startDestroyBlock(pos, face);
            this.mineStarted = true;
        } else {
            mc.gameMode.continueDestroyBlock(pos, face);
        }
        p.swing(InteractionHand.MAIN_HAND);
    }

    private boolean isStandableFeet(Level level, BlockPos pos) {
        PathFinder probe = new PathFinder(level, pos, Goal.block(pos), 1, 1, true);
        return probe.passable(pos.getX(), pos.getY(), pos.getZ()) && probe.passable(pos.getX(), pos.getY() + 1, pos.getZ())
            && probe.standable(pos.getX(), pos.getY(), pos.getZ());
    }

    // ---------------------------------------------------------------- misc

    private void releaseKeys() {
        if (!this.driving) {
            return;
        }
        this.driving = false;
        Minecraft mc = Plus.mc();
        mc.options.keyUp.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);
    }

    public boolean isPathing() {
        return this.phase != Phase.IDLE;
    }

    @Override
    public boolean isHudOverlayEnabled() {
        return this.isEnabled() && this.render.get() && this.phase == Phase.WALKING && !this.path.isEmpty();
    }

    @Override
    public void renderHudOverlay(ImDrawList dl, float w, float h) {
        Minecraft mc = Plus.mc();
        List<BlockPos> snapshot = this.path;
        int from = Math.max(0, this.index - 1);
        float[] prev = null;
        List<float[]> pts = new ArrayList<>();
        for (int i = from; i < snapshot.size() && i < from + 256; i++) {
            BlockPos b = snapshot.get(i);
            pts.add(WorldLabel.project(mc, new Vec3(b.getX() + 0.5, b.getY() + 0.1, b.getZ() + 0.5), w, h));
        }
        for (float[] pt : pts) {
            if (prev != null && pt != null) {
                dl.addLine(prev[0], prev[1], pt[0], pt[1], 0xFFFFD000, 2.5F);
            }
            prev = pt;
        }
        if (!snapshot.isEmpty()) {
            BlockPos end = snapshot.get(snapshot.size() - 1);
            float[] e = WorldLabel.project(mc, new Vec3(end.getX() + 0.5, end.getY() + 0.5, end.getZ() + 0.5), w, h);
            if (e != null) {
                dl.addCircleFilled(e[0], e[1], 5.0F, this.partial ? 0xFF00A5FF : 0xFF40FF40);
            }
        }
    }

    static boolean isPlayer(Player p) {
        return p == Plus.mc().player;
    }
}
