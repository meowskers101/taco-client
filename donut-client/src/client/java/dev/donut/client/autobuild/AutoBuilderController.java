package dev.donut.client.autobuild;

import dev.donut.client.baritone.BaritoneBuilder;
import dev.donut.client.baritone.BaritonePathing;
import dev.donut.client.freecam.FreecamController;
import dev.donut.client.mixin.BuilderClientLevelAccessor;
import dev.donut.client.mixin.BuilderLocalPlayerAccessor;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.Vec3;

/** Vanilla interactions, bounded walking and server-confirmed construction. All access is on the client thread. */
public final class AutoBuilderController {
    public enum Status { IDLE, READY, RUNNING, PAUSED, COMPLETED }
    private static final AutoBuilderController INSTANCE = new AutoBuilderController();
    private final BuilderNavigator navigator = new BuilderNavigator();
    private Schematic schematic;
    private PlacementTransform transform = new PlacementTransform(BlockPos.ZERO, 0, false);
    private boolean previewVisible;
    private Status status = Status.IDLE;
    private String reason = "Choose a schematic.";
    private ClientLevel session;
    private List<Target> targets = List.of();
    private Target[] byIndex = new Target[0];
    private final NavigableSet<Target> work = new TreeSet<>(Comparator.comparingInt((Target t)->t.pos.getY()).thenComparingInt(Target::index));
    private final Map<BlockPos, Integer> indices = new HashMap<>();
    private final BitSet correct = new BitSet();
    private final Map<BlockPos, Integer> failures = new HashMap<>();
    private final Set<BlockPos> deferred = new HashSet<>();
    private final Set<BlockPos> supportBlocks = new HashSet<>();
    /** Supports placed during this build, kept after cleanup so the finished result can report them. */
    private final Set<BlockPos> placedSupports = new HashSet<>();
    /** A cell Baritone walked to but could not get close enough to place from; the navigator settles it. */
    private BlockPos baritoneDone;
    /** Baritone's own builder owns the schematic; the controller only adds and removes temporary blocks. */
    private boolean baritoneBuild;
    /** Paused by the controller itself, which is not the same as Baritone having finished. */
    private boolean baritonePaused;
    private int baritoneIdle, baritoneGrace;
    /** Consecutive ticks Baritone's builder reported inactive; a single flicker is not the end of it. */
    private int baritoneMissing;
    private static final int BARITONE_MISSING_LIMIT = 40;
    /** Temporary climb state: 0 idle, 1 jump, 2 place, 3 confirm. */
    private int climbStage, climbWait, climbAttempts, climbCooldown;
    private BlockPos climbCell;
    private Item climbItem;
    /** Supports that are still standing and must be mined before the build counts as finished. */
    private final Set<BlockPos> cleanup = new LinkedHashSet<>();
    private BlockPos cleanupTarget;
    private int cleanupTicks, supportsLeft;
    private boolean mining;
    /** Breaks the client thinks are done, re-checked for a few ticks because the server can reject them. */
    private final Map<BlockPos,Integer> verifying = new HashMap<>();
    private final Map<BlockPos,Integer> breakAttempts = new HashMap<>();
    private final Map<BlockPos,Integer> unconfirmed = new HashMap<>();
    private ClientLevel predictionLevel;
    private Target current;
    private Prepared prepared;
    private Pending pending;
    private int tick, scanIndex, cooldown, noProgress, revalidateIndex, finalCheckIndex, originalSlot = -1;
    private boolean scanned;
    private String lastFailure = "";
    private boolean spectreExecution;
    private dev.donut.client.config.AutoBuilderSettings settings = new dev.donut.client.config.AutoBuilderSettings();
    private final dev.donut.client.spectrebuilder.CreativeBuilder creative = dev.donut.client.spectrebuilder.CreativeBuilder.INSTANCE;

    private record Target(BlockPos pos, BlockState state, int index, boolean support) { }
    private record Prepared(Target target, PlacementPlanner.Plan plan, int readyTick) { }
    private static final class Pending {
        final Target target;
        final BlockState before, predicted;
        final int sentTick, sequence;
        boolean acknowledged;
        BlockState observed;
        Pending(Target target, BlockState before, BlockState predicted, int sentTick, int sequence) {
            this.target=target; this.before=before; this.predicted=predicted; this.sentTick=sentTick; this.sequence=sequence;
        }
    }
    private AutoBuilderController() { }
    public static AutoBuilderController get() { return INSTANCE; }
    /** Share the live config so renderer-independent preferences apply without a restart. */
    public void useSettings(dev.donut.client.config.AutoBuilderSettings value) { if (value != null) settings = value; }
    public Schematic schematic() { return schematic; }
    public PlacementTransform transform() { return transform; }
    public boolean previewVisible() { return previewVisible; }
    public void setPreviewVisible(boolean value) { previewVisible = value && schematic != null; }
    public Status status() { return spectreExecution ? creative.running() ? creative.paused() ? Status.PAUSED : Status.RUNNING : creative.status().startsWith("Complete:") ? Status.COMPLETED : Status.READY : status; }
    public String reason() { return spectreExecution ? creative.status() : reason; }
    public boolean isRunning() { return status() == Status.RUNNING; }
    public int confirmedBlocks() { return spectreExecution ? creative.completed() : correct.cardinality(); }
    public double progress() { return spectreExecution ? creative.total() == 0 ? 0 : (double)creative.completed()/creative.total() : targets.isEmpty() ? 0 : (double)correct.cardinality()/targets.size(); }
    public int supportsPlaced() { return placedSupports.size(); }

    public void setSchematic(Schematic value) {
        cancel(); schematic = value; rebuildTargets(); previewVisible = value != null;
        status = value == null ? Status.IDLE : Status.READY;
        reason = value == null ? "Choose a schematic." : "Position the preview, then Start.";
    }
    public void setTransform(PlacementTransform value) {
        if (transform.equals(value)) return;
        cancel(); transform = Objects.requireNonNull(value); rebuildTargets();
        status = schematic == null ? Status.IDLE : Status.READY; reason = "Position updated.";
    }
    private void rebuildTargets() {
        indices.clear(); correct.clear(); failures.clear(); deferred.clear(); supportBlocks.clear(); placedSupports.clear(); scanIndex=0; scanned=false; baritoneDone=null;
        cleanup.clear(); verifying.clear(); breakAttempts.clear(); cleanupTarget=null; cleanupTicks=0; supportsLeft=0; mining=false;
        work.clear(); revalidateIndex=0; finalCheckIndex=0;
        if (schematic == null) { targets=List.of(); byIndex=new Target[0]; return; }
        List<Target> values = new ArrayList<>(schematic.blocks().size());
        for (Schematic.Block block : schematic.blocks()) {
            BlockPos pos = transform.apply(block.pos());
            int index=values.size(); values.add(new Target(pos,transform.apply(block.state()),index,false)); indices.put(pos,index);
        }
        // Low structural blocks become supports for later floors, attachments and redstone.
        values.sort(Comparator.comparingInt((Target t) -> t.pos.getY())
                .thenComparingInt(t -> MaterialTracker.isSecondary(t.state) ? 2 : t.state.getBlock() instanceof FallingBlock ? 1 : 0));
        targets=List.copyOf(values); byIndex=new Target[values.size()];
        for (Target target:values) byIndex[target.index]=target;
        work.addAll(values);
    }
    public void start() {
        if (creative.running()) creative.stop();
        spectreExecution=false;
        Minecraft client=Minecraft.getInstance();
        if (schematic == null || targets.isEmpty()) { reason="Load a schematic containing blocks."; return; }
        if (!canRun(client)) return;
        if (predictionLevel!=client.level) { unconfirmed.clear(); predictionLevel=client.level; }
        correct.clear(); failures.clear(); deferred.clear(); scanIndex=0; scanned=false;
        work.clear(); work.addAll(targets); revalidateIndex=0; finalCheckIndex=0;
        session=client.level; tick=0; noProgress=0; lastFailure=""; current=null; pending=null; prepared=null;
        originalSlot=client.player.getInventory().getSelectedSlot(); status=Status.RUNNING; previewVisible=true;
        reason="Checking loaded blocks...";
        startBaritoneBuild(client);
    }
    /** Spectre's grounded Creative executor, fed the same transformed cells as the native preview. */
    public void startSpectre() {
        cancel();
        dev.donut.client.spectrebuilder.BuilderPlacement.stop();
        Minecraft client=Minecraft.getInstance();
        if (schematic == null || targets.isEmpty()) { reason="Load a schematic containing blocks."; return; }
        if (!canRun(client)) return;
        try {
            List<dev.donut.client.spectrebuilder.Schematic.Block> blocks=new ArrayList<>();
            for (Target target:targets) blocks.add(new dev.donut.client.spectrebuilder.Schematic.Block(
                    new dev.donut.client.spectrebuilder.Schematic.Pos(target.pos.getX(),target.pos.getY(),target.pos.getZ()),
                    dev.donut.client.spectrebuilder.BuilderBridge.stateText(target.state)));
            creative.setPlaceInAir(settings.placeInAir);
            creative.setScaffoldTower(settings.scaffoldTower);
            creative.setWithdrawFromStorage(settings.withdrawFromStorage);
            creative.setMuteWhileBuilding(settings.muteWhileBuilding);
            creative.start(List.copyOf(blocks),new dev.donut.client.spectrebuilder.Schematic.Pos(0,0,0),0);
            spectreExecution=true; previewVisible=true;
        } catch (IllegalArgumentException | IllegalStateException e) { reason=e.getMessage(); }
    }
    public void pause() { if (spectreExecution) { if (creative.running()&&!creative.paused()) creative.pause(); } else pauseWith("Paused by you."); }
    private void pauseWith(String message) {
        if (status != Status.RUNNING && status != Status.PAUSED) { reason=message; return; }
        status=Status.PAUSED; reason=message; prepared=null; navigator.release(); restoreSlot();
        BaritonePathing.cancel(); AuctionHouse.cancel(); BaritoneBuilder.cancel(); baritoneBuild=false;
        Minecraft.getInstance().options.keyJump.setDown(false);
    }
    public void resume() {
        if (spectreExecution) { if (creative.running()&&creative.paused()) creative.pause(); else startSpectre(); return; }
        if (status != Status.PAUSED) { start(); return; }
        Minecraft client=Minecraft.getInstance();
        if (!canRun(client)) return;
        if (session != client.level) { start(); return; }
        failures.clear(); deferred.clear(); lastFailure=""; noProgress=0; current=null; prepared=null; navigator.reset();
        work.clear(); for (Target target:targets) if (!correct.get(target.index)) work.add(target);
        originalSlot=client.player.getInventory().getSelectedSlot(); status=Status.RUNNING; reason="Resuming...";
        startBaritoneBuild(client);
    }
    private boolean canRun(Minecraft client) {
        if (client.level == null || client.player == null || client.gameMode == null) { reason="Join a world before starting."; return false; }
        if (FreecamController.enabled()) { reason="Disable Freecam before resuming AutoBuilder."; return false; }
        if (client.gameMode.isSpectator()) { reason="Spectator mode cannot place blocks."; return false; }
        if (client.player.isPassenger()) { reason="Leave the vehicle before starting AutoBuilder."; return false; }
        if (client.screen != null) { reason="Close the open menu before resuming."; return false; }
        return true;
    }
    public void cancel() {
        if (creative.running()) creative.stop();
        spectreExecution=false;
        BaritonePathing.cancel(); AuctionHouse.cancel(); BaritoneBuilder.cancel(); baritoneBuild=false;
        Minecraft.getInstance().options.keyJump.setDown(false);
        navigator.reset(); restoreSlot(); current=null; prepared=null; pending=null; session=null;
        failures.clear(); deferred.clear(); cooldown=0;
        Minecraft.getInstance().options.keyAttack.setDown(false);
        cleanup.clear(); verifying.clear(); breakAttempts.clear(); cleanupTarget=null; cleanupTicks=0; supportsLeft=0; mining=false;
        status=schematic == null ? Status.IDLE : Status.READY; reason="Build cancelled.";
    }
    public void disconnect() {
        dev.donut.client.spectrebuilder.BuilderPlacement.stop();
        BaritonePathing.cancel(); AuctionHouse.cancel(); BaritoneBuilder.cancel(); baritoneBuild=false;
        Minecraft.getInstance().options.keyJump.setDown(false);
        if (creative.running()) creative.stop();
        spectreExecution=false;
        if (isRunning() || status==Status.PAUSED) { pauseWith("Disconnected. Rejoin, check the position, then Resume."); }
        navigator.reset(); restoreSlot(); session=null; pending=null; prepared=null; current=null; correct.clear(); scanIndex=0; scanned=false;
        Minecraft.getInstance().options.keyAttack.setDown(false);
        cleanup.clear(); verifying.clear(); breakAttempts.clear(); cleanupTarget=null; cleanupTicks=0; supportsLeft=0; mining=false;
        unconfirmed.clear(); predictionLevel=null;
        previewVisible=false;
    }
    private void restoreSlot() {
        var player=Minecraft.getInstance().player;
        if (player != null && originalSlot >= 0) player.getInventory().setSelectedSlot(originalSlot);
        originalSlot=-1;
    }

    public void tick(Minecraft client) {
        if (spectreExecution || status != Status.RUNNING) return;
        tick++;
        for (var key:List.of(client.options.keyAttack,client.options.keyUse,client.options.keyDrop,client.options.keySwapOffhand)) {
            key.setDown(false); while (key.consumeClick()) { }
        }
        if (client.level == null || client.player == null || client.gameMode == null || client.level != session) { disconnect(); return; }
        if (FreecamController.enabled()) { pauseWith("Freecam is active. Disable it, then Resume."); return; }
        if (client.screen != null || client.isPaused()) {
            // An auction search opens its own container. That screen is the purchase in progress, not a
            // menu the player opened, so it is handled here instead of pausing the build.
            if (AuctionHouse.busy() && !client.isPaused()) { AuctionHouse.tick(client); reason=AuctionHouse.status(); return; }
            pauseWith("An open menu paused construction. Close it, then Resume."); return;
        }
        if (!client.player.isAlive() || client.player.isRemoved()) { pauseWith("Player unavailable. Resume after respawning."); return; }
        if (client.player.isPassenger()) { pauseWith("Leave the vehicle, then Resume."); return; }
        if (client.player.isUsingItem()) { pauseWith("Finish using the held item, then Resume."); return; }
        AuctionHouse.tick(client);
        // A search, a listing purchase or a resting buy order owns the player: there is nothing to place
        // and the build must not walk away from the auction while the purchase is in flight.
        if (AuctionHouse.busy()) { standStill(client,false); reason=AuctionHouse.status(); return; }
        if (baritoneBuild) { tickBaritoneBuild(client); return; }
        if (!cleanup.isEmpty() || !verifying.isEmpty()) { removeSupports(client); return; }
        if (scanned) revalidate(client,256);
        if (pending != null) {
            standStill(client,false);
            if (pending.acknowledged || tick-pending.sentTick > 60) finishPending(client);
            return;
        }
        if (prepared != null) {
            standStill(client,shouldSneak(client,prepared.target,prepared.plan));
            aim(client,prepared.plan);
            if (tick>=prepared.readyTick) sendPrepared(client);
            return;
        }
        if (cooldown>0) { cooldown--; return; }
        if (!scanned) {
            int end=Math.min(targets.size(),scanIndex+2048);
            for (;scanIndex<end;scanIndex++) {
                Target target=targets.get(scanIndex);
                if (client.level.isOutsideBuildHeight(target.pos)) { pauseWith("Outside world build height at " + coordinates(target.pos) + ". Reposition the schematic."); return; }
                if (!client.level.getWorldBorder().isWithinBounds(target.pos)) { pauseWith("Outside the world border at " + coordinates(target.pos) + ". Reposition the schematic."); return; }
                if (!unconfirmed.containsKey(target.pos) && MaterialTracker.isLoaded(client.level,target.pos)
                        && MaterialTracker.matches(target.state,client.level.getBlockState(target.pos))) markCorrect(target);
            }
            if (scanIndex<targets.size()) return;
            scanned=true;
        }
        if (correct.cardinality()==targets.size()) {
            navigator.release(); reason="Verifying the completed structure...";
            int end=Math.min(targets.size(),finalCheckIndex+2048);
            for (;finalCheckIndex<end;finalCheckIndex++) {
                Target target=targets.get(finalCheckIndex);
                if (unconfirmed.containsKey(target.pos) || !MaterialTracker.isLoaded(client.level,target.pos)
                        || !MaterialTracker.matches(target.state,client.level.getBlockState(target.pos))) {
                    correct.clear(target.index); work.add(target); finalCheckIndex=0; return;
                }
            }
            if (finalCheckIndex==targets.size()) complete();
            return;
        }
        finalCheckIndex=0;
        if (current == null) current=chooseTarget(client);
        if (current == null) {
            pauseWith(lastFailure.isEmpty() ? "No placeable blocks remain. Check unloaded areas, supports and occupied positions." : lastFailure);
            return;
        }
        if (client.level.isOutsideBuildHeight(current.pos)) { pauseWith("Outside world build height at " + coordinates(current.pos) + ". Reposition the schematic."); return; }
        if (!client.level.getWorldBorder().isWithinBounds(current.pos)) { pauseWith("Outside the world border at " + coordinates(current.pos) + ". Reposition the schematic."); return; }
        if (!MaterialTracker.isLoaded(client.level,current.pos)) { defer("Area is unloaded at " + coordinates(current.pos) + ". Move closer, then Resume."); return; }
        if (unconfirmed.containsKey(current.pos)) { pauseWith("Still waiting for server confirmation at " + coordinates(current.pos) + ". Resume after the connection recovers."); return; }
        BlockState actual=client.level.getBlockState(current.pos);
        if (MaterialTracker.matches(current.state,actual)) { markCorrect(current); current=null; return; }
        if (MaterialTracker.isSecondary(current.state)) { defer("Paired block is missing at " + coordinates(current.pos) + ". Check its door, bed or plant base."); return; }
        String manual=manualStateReason(current.state,actual);
        if (manual!=null) { defer(manual + " at " + coordinates(current.pos) + ". Complete it manually, then Resume."); return; }
        if (!PlacementPlanner.canAdd(current.state,actual) && !PlacementPlanner.needsConfiguration(current.state,actual)) {
            defer("Occupied or incorrect block at " + coordinates(current.pos) + ". Correct it manually, then Resume."); return;
        }
        var requirement=MaterialTracker.requirement(current.state);
        if (requirement.item()==Items.AIR || !(requirement.item() instanceof BlockItem)) {
            defer("This block requires manual placement: " + current.state.getBlock().getName().getString() + " at " + coordinates(current.pos)); return;
        }
        boolean survivable=current.state.canSurvive(client.level,current.pos);
        if (!survivable || !hasNeighborSupport(client,current.pos)) {
            // A top slab or top stair only comes out of a face at its own level, so a support beside
            // the cell is worth more than a column underneath it: the column would force a bottom half.
            Target support=lateralSupport(client,current);
            if (support==null) support=necessarySupport(client,current);
            if (support!=null) { current=support; return; }
            // A support belonging to the schematic may still be awaiting construction. With air
            // placement on, a free-standing cell is still attempted against any remaining face;
            // only blocks that genuinely need support keep waiting for one.
            if (!settings.placeInAir || !survivable) {
                defer("Missing support at " + coordinates(current.pos) + ". Provide solid supports or access, then Resume."); return;
            }
        }
        boolean configuring=PlacementPlanner.needsConfiguration(current.state,actual);
        int slot=configuring ? client.player.getInventory().getSelectedSlot() : findSlot(client,requirement.item());
        if (slot<0) {
            if (settings.donutSmpMode) {
                // The auction reports its own failure (empty search, nothing under the cap) so the pause
                // says what happened rather than repeating the generic missing-material message.
                String auction=AuctionHouse.status();
                if (AuctionHouse.request(client,requirement.item(),requirement.count(),settings)) {
                    noProgress=0; cooldown=20; reason=AuctionHouse.status(); return;
                }
                if (!auction.isBlank()) { pauseWith(auction); return; }
            }
            pauseWith("Missing " + requirement.item().getName().getString() + ". Add materials, then Resume."); return;
        }
        if (slot>=9) {
            int selected=client.player.getInventory().getSelectedSlot();
            client.gameMode.handleInventoryMouseClick(client.player.inventoryMenu.containerId,slot,selected,ClickType.SWAP,client.player);
            cooldown=2; reason="Moving material into the hotbar..."; return;
        }
        client.player.getInventory().setSelectedSlot(slot);
        var plan=PlacementPlanner.plan(client,current.pos,current.state,client.player.getMainHandItem());
        if (plan != null) {
            standStill(client,shouldSneak(client,current,plan));
            aim(client,plan);
            // Record the support when we send the placement, not only when the server confirms it:
            // a missed confirmation would otherwise leave the block standing with nobody tracking it.
            if (current.support) recordSupport(current.pos);
            prepared=new Prepared(current,plan,tick+2);
            reason=(current.support ? "Placing a temporary support" : plan.configure() ? "Setting block state" : "Placing block") + " at " + coordinates(current.pos);
            noProgress=0; return;
        }
        Target lateral=lateralSupport(client,current);
        if (lateral!=null) { current=lateral; return; }
        Target access=accessSupport(client,current);
        if (access!=null) { current=access; return; }
        // Baritone walks every step, including the short hops up a temporary support column: it covers
        // ground far faster than the built-in navigator, and placing still belongs to the builder, so
        // temporary blocks keep going down and keep coming back up afterwards.
        if (baritoneDone != null && !baritoneDone.equals(current.pos)) baritoneDone=null;
        if (settings.useBaritone && BaritonePathing.available() && !current.pos.equals(baritoneDone)) {
            BaritonePathing.goTo(current.pos,2);
            reason="Baritone walking to " + coordinates(current.pos);
            if (BaritonePathing.pathing()) { noProgress=Math.min(noProgress,200); return; }
            // Baritone stopped short of a usable placement face. The precise navigator settles this one
            // cell so Baritone and the navigator cannot keep trading the same target back and forth.
            baritoneDone=current.pos.immutable();
            noProgress++;
        }
        BaritonePathing.cancel();
        BuilderNavigator.Result movement=navigator.moveTo(client,current.pos);
        if (movement==BuilderNavigator.Result.ARRIVED) { navigator.rejectCurrent(client); noProgress++; }
        else if (movement==BuilderNavigator.Result.NO_PATH) { defer("No walking route to " + coordinates(current.pos) + ". Provide a path or stairs, then Resume."); return; }
        else if (movement==BuilderNavigator.Result.STUCK) { noProgress+=30; }
        else noProgress++;
        reason="Walking to " + coordinates(current.pos) + " / " + navigator.routeLength() + " steps";
        if (noProgress>300) defer("Cannot reach a valid placement face or orientation at " + coordinates(current.pos) + ". Provide access, then Resume.");
    }
    /**
     * Holds the player still for aiming and placing. Baritone is stopped first: it drives rotation and
     * movement itself, and a walking player can neither face a specific block face nor stay in reach.
     * The next out-of-reach target hands the walk straight back to Baritone.
     */
    private void standStill(Minecraft client,boolean sneak) {
        // Baritone's builder is paused rather than cancelled: cancelling would end the build process.
        if (baritoneBuild) { BaritoneBuilder.pause(); baritonePaused=true; } else BaritonePathing.cancel();
        navigator.hold(client,sneak);
    }
    /** Hands the schematic to Baritone's builder; the built-in placer stays as the fallback. */
    private void startBaritoneBuild(Minecraft client) {
        baritoneBuild=false; baritoneIdle=0; baritoneMissing=0; baritonePaused=false; climbStage=0; climbCell=null;
        if (!settings.baritoneBuilds || !BaritoneBuilder.available() || targets.isEmpty()) return;
        int stocked=stockHotbar(client);
        Map<BlockPos,BlockState> desired=new HashMap<>();
        for (Target target:targets) desired.put(target.pos,target.state);
        if (!BaritoneBuilder.start(schematic == null ? "taco-build" : schematic.name(),desired)) return;
        baritoneBuild=true; baritoneGrace=tick+80;
        reason=(stocked>0?"Moved " + stocked + " stack(s) into the hotbar. ":"")
                + "Baritone is building. Taco Client adds the temporary blocks.";
    }
    /**
     * Baritone only places from the hotbar. Move the materials the schematic still needs up into the
     * free hotbar slots before it takes over, so it does not stall on a stack it cannot reach and hand
     * the whole build back early. Whatever does not fit stays in the inventory for the built-in placer.
     *
     * @return how many stacks were moved
     */
    private int stockHotbar(Minecraft client) {
        Set<Item> wanted=new LinkedHashSet<>();
        for (Target target:targets) {
            if (correct.get(target.index)) continue;
            var requirement=MaterialTracker.requirement(target.state);
            if (requirement.count()>0 && requirement.item() instanceof BlockItem) wanted.add(requirement.item());
        }
        int moved=0;
        for (Item item:List.copyOf(wanted)) {
            int source=findSlot(client,item);
            if (source<9) continue;
            int destination=hotbarRoom(client,wanted);
            if (destination<0) break;
            client.gameMode.handleInventoryMouseClick(client.player.inventoryMenu.containerId,source,destination,ClickType.SWAP,client.player);
            moved++;
        }
        return moved;
    }
    /** An empty hotbar slot, else one holding something this schematic does not need. */
    private static int hotbarRoom(Minecraft client,Set<Item> wanted) {
        for (int slot=0;slot<9;slot++) if (client.player.getInventory().getItem(slot).isEmpty()) return slot;
        for (int slot=0;slot<9;slot++) if (!wanted.contains(client.player.getInventory().getItem(slot).getItem())) return slot;
        return -1;
    }
    /**
     * Baritone walks and places on its own. The only thing it cannot do is raise itself onto a column,
     * so a build that stops making progress with its next layer above the player gets temporary steps.
     */
    private void tickBaritoneBuild(Minecraft client) {
        if (!BaritoneBuilder.building()) {
            // Baritone becomes the active process on its next tick, stays inactive while we hold it, and
            // reports inactive for a frame between path segments. Only a run of inactive ticks counts as
            // the builder having stopped, so one flicker cannot end the session and hand the build back.
            if (baritonePaused || tick<baritoneGrace) { baritoneMissing=0; reason="Waiting for Baritone to take the schematic..."; return; }
            if (++baritoneMissing<BARITONE_MISSING_LIMIT) { reason="Waiting for Baritone to take the schematic..."; return; }
            finishBaritoneBuild(client); return;
        }
        baritoneMissing=0;
        if (tick%5==0) {
            int before=correct.cardinality();
            revalidate(client,256);
            if (correct.cardinality()>before) baritoneIdle=0; else baritoneIdle++;
        }
        if (climbStage!=0) { scaffoldUp(client,nextUnbuilt()); return; }
        if (baritoneIdle>120) {
            Target next=nextUnbuilt();
            baritoneIdle=0;
            if (next!=null && next.pos.getY()>client.player.getY()+1.6
                    && client.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(next.pos))<576) {
                scaffoldUp(client,next);
                return;
            }
        }
        if (baritonePaused) { BaritoneBuilder.resume(); baritonePaused=false; }
        reason="Baritone building: " + correct.cardinality() + " of " + targets.size() + " blocks settled.";
    }
    /** Puts temporary blocks under the player, one jump at a time, until the next layer is in reach. */
    private void scaffoldUp(Minecraft client,Target next) {
        if (next==null) { endClimb(0); return; }
        if (tick<climbCooldown) return;
        BaritoneBuilder.pause(); baritonePaused=true;
        if (climbStage==0) {
            if (!client.player.onGround()) return;
            if (next.pos.getY()<=client.player.getY()+1.6 || client.player.getY()>next.pos.getY()+1.6) { endClimb(0); return; }
            Item material=null;
            for (Item candidate:List.of(Items.DIRT,Items.COBBLESTONE,Items.STONE,Items.NETHERRACK))
                if (findSlot(client,candidate)>=0) { material=candidate; break; }
            if (!(material instanceof BlockItem)) { reason="No dirt or cobblestone for a temporary climb."; endClimb(200); return; }
            climbItem=material;
            int slot=findSlot(client,material);
            if (slot>=9) {
                client.gameMode.handleInventoryMouseClick(client.player.inventoryMenu.containerId,slot,
                        client.player.getInventory().getSelectedSlot(),ClickType.SWAP,client.player);
                climbCooldown=tick+2;
                return;
            }
            client.player.getInventory().setSelectedSlot(slot);
            climbCell=client.player.blockPosition().immutable();
            if (!client.level.getBlockState(climbCell).canBeReplaced()) { endClimb(40); return; }
            climbStage=1; climbAttempts=0;
            return;
        }
        if (climbStage==1) { client.options.keyJump.setDown(true); climbStage=2; return; }
        if (climbStage==2) {
            client.options.keyJump.setDown(false);
            // The block goes into the cell the player is leaving, so the jump must clear it first.
            if (client.player.getY()-climbCell.getY()<.5) return;
            BlockState state=((BlockItem)climbItem).getBlock().defaultBlockState();
            var plan=PlacementPlanner.plan(client,climbCell,state,client.player.getMainHandItem());
            if (plan==null) { endClimb(60); return; }
            aim(client,plan);
            client.gameMode.useItemOn(client.player,InteractionHand.MAIN_HAND,plan.hit());
            client.player.swing(InteractionHand.MAIN_HAND);
            climbStage=3; climbWait=tick+5;
            return;
        }
        if (climbStage==3) {
            if (tick<climbWait) return;
            if (!client.level.getBlockState(climbCell).canBeReplaced()) {
                recordSupport(climbCell); climbCell=null; climbStage=0; climbCooldown=tick+8;
                reason="Climbed a temporary block. Removing it when the build finishes.";
            } else if (++climbAttempts>=3) endClimb(200);
            else climbStage=1;
        }
    }
    private void endClimb(int cooldown) {
        climbStage=0; climbCell=null; climbCooldown=tick+cooldown;
        Minecraft.getInstance().options.keyJump.setDown(false);
        if (baritoneBuild) { BaritoneBuilder.resume(); baritonePaused=false; }
    }
    /** Baritone stopped: keep whatever it built and finish the rest with the built-in placer. */
    private void finishBaritoneBuild(Minecraft client) {
        baritoneBuild=false;
        BaritoneBuilder.cancel();
        endClimb(0); baritonePaused=false;
        for (Target target:targets) {
            if (!MaterialTracker.isLoaded(client.level,target.pos)) continue;
            if (MaterialTracker.matches(target.state,client.level.getBlockState(target.pos))) {
                correct.set(target.index); work.remove(target);
            }
        }
        work.clear();
        for (Target target:targets) if (!correct.get(target.index)) work.add(target);
        current=null; prepared=null; pending=null; noProgress=0; cooldown=0; navigator.reset();
        if (work.isEmpty()) { complete(); return; }
        reason="Baritone stopped with " + work.size() + " block(s) left. Finishing them with Taco Client.";
    }
    private Target nextUnbuilt() {
        for (Target target:targets) if (!correct.get(target.index) && !deferred.contains(target.pos)) return target;
        return null;
    }
    private Target chooseTarget(Minecraft client) {
        Target best=null; double bestScore=Double.POSITIVE_INFINITY;
        if (work.isEmpty()) return null;
        int minimumY=work.first().pos.getY(), examined=0;
        for (Target target:work) {
            if (++examined>256 || target.pos.getY()>minimumY+1) break;
            double score=client.player.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(target.pos))
                    + (target.pos.getY()-minimumY)*64 + (MaterialTracker.isSecondary(target.state)?512:0);
            if (score<bestScore) { bestScore=score; best=target; }
        }
        return best;
    }
    private void revalidate(Minecraft client,int budget) {
        for (int checked=0;checked<Math.min(budget,targets.size());checked++) {
            if (revalidateIndex>=targets.size()) revalidateIndex=0;
            Target target=targets.get(revalidateIndex++);
            if (unconfirmed.containsKey(target.pos) || (pending!=null && pending.target.pos.equals(target.pos))) continue;
            boolean matches=MaterialTracker.isLoaded(client.level,target.pos) && MaterialTracker.matches(target.state,client.level.getBlockState(target.pos));
            if (matches) markCorrect(target);
            else if (correct.get(target.index)) { correct.clear(target.index); if (!deferred.contains(target.pos)) work.add(target); }
        }
    }
    private void sendPrepared(Minecraft client) {
        Prepared action=prepared; prepared=null;
        if (!action.target.equals(current)) return;
        // Recompute after walking/input has settled; entities and the world may have moved.
        var plan=PlacementPlanner.plan(client,current.pos,current.state,client.player.getMainHandItem());
        if (plan==null) { navigator.rejectCurrent(client); return; }
        boolean sneak=shouldSneak(client,current,plan);
        standStill(client,sneak);
        aim(client,plan);
        var sent=(BuilderLocalPlayerAccessor)client.player;
        // Let vanilla send rotation/input once per client tick before the interaction. An extra
        // movement packet here duplicates LocalPlayer.sendPosition and violates strict packet ordering.
        if (Math.abs(net.minecraft.util.Mth.wrapDegrees(sent.donut$lastSentYaw()-plan.yaw()))>.001f
                || Math.abs(sent.donut$lastSentPitch()-plan.pitch())>.001f
                || sent.donut$lastSentInput()==null || sent.donut$lastSentInput().shift()!=sneak) {
            prepared=new Prepared(current,plan,tick+1);
            reason="Aligning for placement at " + coordinates(current.pos);
            return;
        }
        BlockState before=client.level.getBlockState(current.pos);
        var result=client.gameMode.useItemOn(client.player,InteractionHand.MAIN_HAND,plan.hit());
        int sequence=((BuilderClientLevelAccessor)client.level).donut$predictionHandler().currentSequence();
        unconfirmed.put(current.pos,sequence);
        BlockPos secondary=secondaryPosition(current);
        if (secondary!=null) unconfirmed.put(secondary,sequence);
        pending=new Pending(current,before,plan.prediction(),tick,sequence);
        if (result.consumesAction()) client.player.swing(InteractionHand.MAIN_HAND);
        reason="Waiting for the server at " + coordinates(current.pos);
    }
    private static void aim(Minecraft client,PlacementPlanner.Plan plan) {
        client.player.setYRot(plan.yaw()); client.player.setXRot(plan.pitch());
    }
    public void serverBlockUpdate(BlockPos pos,BlockState state) {
        unconfirmed.remove(pos);
        if (session==null) return;
        Integer index=indices.get(pos);
        if (index!=null) {
            // Index refers to the original list, not its sorted order.
            BlockState desired=transform.apply(schematic.blocks().get(index).state());
            if (MaterialTracker.matches(desired,state)) { markCorrect(byIndex[index]); deferred.remove(pos); }
            else { correct.clear(index); if (!deferred.contains(pos)) work.add(byIndex[index]); finalCheckIndex=0; }
        }
        if (pending!=null && pending.target.pos.equals(pos)) pending.observed=state;
    }
    public void serverAcknowledged(int sequence) {
        unconfirmed.entrySet().removeIf(entry->entry.getValue()<=sequence);
        if (pending!=null && sequence>=pending.sequence) pending.acknowledged=true;
    }
    public void positionCorrected() { if (isRunning()) { navigator.replan(); prepared=null; reason="Server corrected the position. Replanning..."; } }
    private void finishPending(Minecraft client) {
        Pending action=pending;
        if (!action.acknowledged && action.observed==null) {
            pauseWith("No server confirmation at " + coordinates(action.target.pos) + ". Check the connection, then Resume.");
            return;
        }
        pending=null;
        BlockState actual=action.observed==null ? client.level.getBlockState(action.target.pos) : action.observed;
        boolean changed=action.acknowledged && !actual.equals(action.before);
        if (action.observed!=null && !action.observed.equals(action.before)) changed=true;
        if (MaterialTracker.matches(action.target.state,actual) && changed) {
            markCorrect(action.target); failures.remove(action.target.pos);
            for (BlockPos pos:deferred) { Integer index=indices.get(pos); if (index!=null && !correct.get(index)) work.add(byIndex[index]); }
            deferred.clear(); current=null; noProgress=0; cooldown=2;
        } else if (changed && actual.getBlock()==action.target.state.getBlock()
                && (PlacementPlanner.canAdd(action.target.state,actual) || PlacementPlanner.needsConfiguration(action.target.state,actual))) {
            // Double slabs, stackable decorations and configurable redstone require further interactions.
            failures.remove(action.target.pos); cooldown=2;
        } else {
            int attempts=failures.merge(action.target.pos,1,Integer::sum); navigator.rejectCurrent(client); cooldown=4;
            reason="Server rejected placement at " + coordinates(action.target.pos) + " (" + attempts + "/3). Replanning...";
            if (attempts>=3) pauseWith("Server rejected or changed the requested state at " + coordinates(action.target.pos)
                    + ". Check build permissions, supports and state compatibility, then Resume.");
        }
    }
    /** Counts each temporary support once, whether it is still standing or already cleaned up. */
    private void recordSupport(BlockPos pos) {
        if (supportBlocks.add(pos)) placedSupports.add(pos);
    }
    private void markCorrect(Target target) {
        if (target.support) recordSupport(target.pos);
        else { correct.set(target.index); work.remove(target); }
    }
    private void defer(String message) {
        lastFailure=message;
        if (current.support) { pauseWith(message); current=null; return; }
        deferred.add(current.pos); work.remove(current); current=null; noProgress=0; navigator.reset();
    }
    private void complete() {
        BaritonePathing.cancel();
        if (!supportBlocks.isEmpty()) {
            cleanup.addAll(supportBlocks); supportBlocks.clear();
            navigator.reset(); current=null; prepared=null; pending=null; cleanupTarget=null; cleanupTicks=0; supportsLeft=0;
            reason="Removing " + cleanup.size() + " temporary support(s)...";
            return;
        }
        status=Status.COMPLETED; navigator.reset(); restoreSlot(); current=null;
        reason="Complete: " + correct.cardinality() + " blocks confirmed."
                + (supportsLeft==0?"":" " + supportsLeft + " temporary support(s) could not be removed.");
        if (schematic.blocks().stream().anyMatch(block->block.blockEntity()!=null)) reason += " Stored block-entity data needs server support.";
    }
    /**
     * Survival cleanup: walk back over the temporary supports and mine them, mirroring what the creative
     * engine does through the integrated server. Supports it cannot reach or break are reported, not hidden.
     */
    private void removeSupports(Minecraft client) {
        // A rejected server break reappears locally, so a support only counts as gone once it stays air.
        for (var entry:new ArrayList<>(verifying.entrySet())) {
            if (entry.getValue()>0) { verifying.put(entry.getKey(),entry.getValue()-1); continue; }
            verifying.remove(entry.getKey());
            if (client.level.getBlockState(entry.getKey()).isAir()) continue;
            int attempts=breakAttempts.merge(entry.getKey(),1,Integer::sum);
            if (attempts>=3) { supportsLeft++; continue; }
            cleanup.add(entry.getKey());
        }
        cleanup.removeIf(pos->client.level.getBlockState(pos).isAir());
        if (cleanupTarget != null && client.level.getBlockState(cleanupTarget).isAir()) {
            cleanup.remove(cleanupTarget); cleanupTarget=null; mining=false; client.gameMode.stopDestroyBlock();
        }
        if (cleanup.isEmpty() && verifying.isEmpty()) { complete(); return; }
        if (cleanup.isEmpty()) { reason="Checking temporary supports were removed..."; return; }
        if (cleanupTarget == null) {
            cleanupTarget=closestSupport(client); cleanupTicks=0;
            if (cleanupTarget == null) { complete(); return; }
        }
        BlockPos target=cleanupTarget;
        double reach=client.player.blockInteractionRange();
        if (client.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(target))>reach*reach) {
            navigator.hold(client,false);
            var movement=navigator.moveTo(client,target);
            reason="Walking to a temporary support at " + coordinates(target) + " / " + navigator.routeLength() + " steps";
            if (movement==BuilderNavigator.Result.NO_PATH || ++cleanupTicks>240) giveUpOn(target);
            return;
        }
        navigator.release();
        Vec3 delta=Vec3.atCenterOf(target).subtract(client.player.getEyePosition());
        client.player.setYRot((float)Math.toDegrees(Math.atan2(-delta.x,delta.z)));
        client.player.setXRot((float)Math.toDegrees(Math.atan2(-delta.y,Math.hypot(delta.x,delta.z))));
        // continueDestroyBlock returns true while the client is merely busy (item-switch delay), so
        // only the block actually turning into air counts as removed. One break runs over many ticks.
        if (!mining) { client.gameMode.startDestroyBlock(target,Direction.UP); mining=true; }
        client.gameMode.continueDestroyBlock(target,Direction.UP);
        client.player.swing(InteractionHand.MAIN_HAND);
        reason="Mining a temporary support at " + coordinates(target);
        if (client.level.getBlockState(target).isAir()) {
            client.gameMode.stopDestroyBlock(); mining=false;
            cleanup.remove(target); cleanupTarget=null; cleanupTicks=0; cooldown=2;
            verifying.put(target,12);
            reason="Removed a temporary support at " + coordinates(target);
            if (cleanup.isEmpty() && verifying.isEmpty()) complete();
            return;
        }
        if (++cleanupTicks>600) giveUpOn(target);
    }
    private void giveUpOn(BlockPos target) {
        var client=Minecraft.getInstance();
        if (client.gameMode != null) client.gameMode.stopDestroyBlock();
        cleanup.remove(target); cleanupTarget=null; cleanupTicks=0; mining=false; supportsLeft++;
        if (cleanup.isEmpty()) complete();
    }
    private BlockPos closestSupport(Minecraft client) {
        var unloaded=new ArrayList<BlockPos>();
        BlockPos best=null; double nearest=Double.POSITIVE_INFINITY;
        for (BlockPos pos:cleanup) {
            if (!MaterialTracker.isLoaded(client.level,pos)) { unloaded.add(pos); continue; }
            double distance=client.player.distanceToSqr(Vec3.atCenterOf(pos));
            if (distance<nearest) { nearest=distance; best=pos; }
        }
        supportsLeft+=unloaded.size(); cleanup.removeAll(unloaded);
        return best;
    }
    private static String coordinates(BlockPos pos) { return pos.getX()+", "+pos.getY()+", "+pos.getZ(); }
    private static int findSlot(Minecraft client,Item item) {
        for (int i=0;i<36;i++) if (client.player.getInventory().getItem(i).is(item)) return i;
        return -1;
    }
    private static BlockPos secondaryPosition(Target target) {
        if ((target.state.getBlock() instanceof DoorBlock || target.state.getBlock() instanceof DoublePlantBlock)
                && target.state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)==DoubleBlockHalf.LOWER)
            return target.pos.above();
        if (target.state.getBlock() instanceof BedBlock && target.state.getValue(BedBlock.PART)==BedPart.FOOT)
            return target.pos.relative(target.state.getValue(BedBlock.FACING));
        return null;
    }
    private static boolean shouldSneak(Minecraft client,Target target,PlacementPlanner.Plan plan) {
        // Sneaking prevents opening a support container, but also prevents slab/stack-item merging.
        return !plan.configure() && client.level.getBlockState(target.pos).getBlock()!=target.state.getBlock();
    }
    private static String manualStateReason(BlockState desired,BlockState actual) {
        if (desired.hasProperty(BlockStateProperties.WATERLOGGED) && desired.getValue(BlockStateProperties.WATERLOGGED)
                && (desired.getBlock()!=actual.getBlock() || !actual.getValue(BlockStateProperties.WATERLOGGED)))
            return "Waterlogged blocks require water placement";
        for (var property:desired.getProperties()) {
            if ((property.getName().equals("age") || property.getName().equals("stage"))
                    && desired.getValue(property) instanceof Integer age && age>0)
                return "This grown block state requires growth or server support";
        }
        if (desired.getBlock() instanceof CandleBlock && desired.getValue(BlockStateProperties.LIT))
            return "Lit candles require ignition";
        if (desired.getBlock() instanceof LeavesBlock && !desired.getValue(BlockStateProperties.PERSISTENT))
            return "Natural leaf persistence requires server state support";
        return null;
    }
    private static boolean hasNeighborSupport(Minecraft client,BlockPos pos) {
        BlockState actual=client.level.getBlockState(pos);
        if (!actual.isAir()) return true;
        for (Direction direction:Direction.values()) {
            BlockPos neighbor=pos.relative(direction);
            if (!MaterialTracker.isLoaded(client.level,neighbor)) continue;
            var state=client.level.getBlockState(neighbor);
            if (!state.canBeReplaced() && !state.getCollisionShape(client.level,neighbor).isEmpty()) return true;
        }
        return false;
    }
    private Target necessarySupport(Minecraft client,Target target) {
        BlockPos below=target.pos.below();
        if (indices.containsKey(below)) return null;
        Item material=null;
        for (Item candidate:List.of(Items.DIRT,Items.COBBLESTONE,Items.STONE,Items.NETHERRACK)) if (findSlot(client,candidate)>=0) { material=candidate; break; }
        if (!(material instanceof BlockItem item)) return null;
        // Build a short support column from its existing foundation, never overwrite a schematic cell.
        BlockPos base=below;
        for (int depth=0;depth<12;depth++,base=base.below()) {
            if (!MaterialTracker.isLoaded(client.level,base) || indices.containsKey(base) || !client.level.getBlockState(base).canBeReplaced()) return null;
            BlockPos foundation=base.below();
            if (!MaterialTracker.isLoaded(client.level,foundation)) return null;
            if (client.level.getBlockState(foundation).isCollisionShapeFullBlock(client.level,foundation))
                return new Target(base,item.getBlock().defaultBlockState(),-1,true);
        }
        return null;
    }
    private Target lateralSupport(Minecraft client,Target target) {
        boolean topSlab=target.state.getBlock() instanceof SlabBlock && target.state.getValue(SlabBlock.TYPE)==SlabType.TOP;
        boolean topStair=target.state.getBlock() instanceof StairBlock && target.state.getValue(StairBlock.HALF)==Half.TOP;
        if (target.support || (!topSlab && !topStair)) return null;
        List<Direction> directions=new ArrayList<>();
        if (topStair) {
            Direction facing=target.state.getValue(StairBlock.FACING);
            // A support behind the desired look direction exposes a face with the required stair yaw.
            // The opposite face would force the wrong direction, so it never blocks a suitable new support.
            directions.add(facing); directions.add(facing.getClockWise()); directions.add(facing.getCounterClockWise());
        } else {
            for (Direction direction:Direction.Plane.HORIZONTAL) directions.add(direction);
            // The face of a support beyond the target is visible from the player's current side.
            directions.sort(Comparator.comparingDouble((Direction direction)->
                    -client.player.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(target.pos.relative(direction)))));
        }
        for (Direction direction:directions) {
            BlockPos neighbor=target.pos.relative(direction);
            if (!MaterialTracker.isLoaded(client.level,neighbor)) continue;
            var state=client.level.getBlockState(neighbor);
            var shape=state.getCollisionShape(client.level,neighbor);
            if (!state.canBeReplaced() && !shape.isEmpty() && shape.bounds().maxY>.65) return null;
        }
        Item material=null;
        for (Item candidate:List.of(Items.DIRT,Items.COBBLESTONE,Items.STONE,Items.NETHERRACK))
            if (findSlot(client,candidate)>=0) { material=candidate; break; }
        if (!(material instanceof BlockItem item)) return null;
        Target column=null; double columnDistance=Double.POSITIVE_INFINITY;
        for (Direction direction:directions) {
            BlockPos neighbor=target.pos.relative(direction);
            if (indices.containsKey(neighbor) || !MaterialTracker.isLoaded(client.level,neighbor)
                    || client.level.getBlockState(neighbor).canBeReplaced()==false) continue;
            BlockPos foundation=neighbor.below();
            if (!MaterialTracker.isLoaded(client.level,foundation)) continue;
            if (client.level.getBlockState(foundation).isCollisionShapeFullBlock(client.level,foundation))
                return new Target(neighbor,item.getBlock().defaultBlockState(),-1,true);
            // No floor beside the cell: stack the same material up to the target's level first.
            if (client.level.getBlockState(foundation).canBeReplaced() && !indices.containsKey(foundation)) {
                double candidate=client.player.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(foundation));
                if (candidate<columnDistance) { columnDistance=candidate; column=new Target(foundation,item.getBlock().defaultBlockState(),-1,true); }
            }
        }
        return column;
    }
    private Target accessSupport(Minecraft client,Target target) {
        if (target.support || target.pos.getY()-client.player.getY()<1.6) return null;
        Item material=null;
        for (Item candidate:List.of(Items.DIRT,Items.COBBLESTONE,Items.STONE,Items.NETHERRACK))
            if (findSlot(client,candidate)>=0) { material=candidate; break; }
        if (!(material instanceof BlockItem item)) return null;
        Target nearest=null; double distance=Double.POSITIVE_INFINITY;
        // A single adjacent step permits walking onto a two-block support column.
        // Taller access routes remain bounded and must use existing stairs or scaffold terraces.
        for (Direction direction:Direction.Plane.HORIZONTAL) {
            BlockPos step=target.pos.below(2).relative(direction);
            if (MaterialTracker.isLoaded(client.level,step)
                    && client.level.getBlockState(step).isCollisionShapeFullBlock(client.level,step)) return null;
        }
        for (Direction direction:Direction.Plane.HORIZONTAL) {
            BlockPos step=target.pos.below(2).relative(direction);
            if (indices.containsKey(step) || !MaterialTracker.isLoaded(client.level,step)
                    || !client.level.getBlockState(step).canBeReplaced()
                    || !client.level.getBlockState(step.below()).isCollisionShapeFullBlock(client.level,step.below())) continue;
            double candidate=client.player.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(step));
            if (candidate<distance) { distance=candidate; nearest=new Target(step,item.getBlock().defaultBlockState(),-1,true); }
        }
        return nearest;
    }

    /** Creative inventory packets preserve occupied slots and respect each item's stack limit. */
    public void getMaterials(Minecraft client) {
        if (schematic==null || client.player==null || client.level==null || client.gameMode==null) return;
        if (!client.player.getAbilities().instabuild || !client.gameMode.getPlayerMode().isCreative()) { reason="Get Materials requires Creative access."; return; }
        if (client.player.containerMenu!=client.player.inventoryMenu) { reason="Close the container before getting materials."; return; }
        MaterialTracker.Snapshot snapshot=MaterialTracker.snapshot(client,schematic,transform);
        int added=0, omitted=0;
        for (MaterialTracker.Row row:snapshot.rows()) {
            if (row.item()==Items.AIR) continue;
            int need=Math.max(0,row.remaining()-row.hotbar()-row.inventory());
            for (int slot=0;slot<36 && need>0;slot++) {
                ItemStack existing=client.player.getInventory().getItem(slot);
                if (!existing.isEmpty() && !existing.is(row.item())) continue;
                int room=row.item().getDefaultInstance().getMaxStackSize()-(existing.isEmpty()?0:existing.getCount());
                if (room<=0) continue;
                int count=Math.min(room,need); ItemStack stack=existing.isEmpty()?new ItemStack(row.item(),count):existing.copyWithCount(existing.getCount()+count);
                client.player.getInventory().setItem(slot,stack);
                client.gameMode.handleCreativeModeItemAdd(stack,slot<9?slot+36:slot);
                need-=count; added+=count;
            }
            omitted+=need;
        }
        reason="Added " + added + " items." + (omitted>0?" Inventory full: " + omitted + " items still missing.":"");
    }
}
