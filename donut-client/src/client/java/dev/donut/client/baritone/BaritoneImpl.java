package dev.donut.client.baritone;

import baritone.api.BaritoneAPI;
import baritone.api.pathing.goals.GoalNear;
import net.minecraft.core.BlockPos;

/** Only loaded once {@link BaritonePathing} has confirmed the mod is installed. */
final class BaritoneImpl {
    private BaritoneImpl() { }

    static void goTo(BlockPos pos, int range) {
        var baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
        var process = baritone.getCustomGoalProcess();
        if (process.getGoal() instanceof GoalNear near && near.getGoalPos().equals(pos)
                && baritone.getPathingBehavior().isPathing()) return;
        process.setGoalAndPath(new GoalNear(pos, range));
    }

    static boolean pathing() {
        return BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().isPathing();
    }

    static void cancel() {
        BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().cancelEverything();
    }
}
