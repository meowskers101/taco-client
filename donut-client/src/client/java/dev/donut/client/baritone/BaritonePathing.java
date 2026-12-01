package dev.donut.client.baritone;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;

/**
 * Optional bridge to Baritone. Nothing here references the Baritone API directly: the calls live in
 * {@link BaritoneImpl}, which is only touched once the mod is known to be installed, so the builder
 * runs identically with or without it. Baritone ships nested inside Taco Client, and every call is
 * guarded so a Baritone that fails to initialise degrades to the built-in navigator instead of
 * taking the builder down with it.
 */
public final class BaritonePathing {
    private static Boolean present;
    /** Set once the API throws: Baritone is installed but unusable in this session. */
    private static boolean broken;
    /** True while this bridge owns a Baritone path, so cancelling it stays cheap and quiet. */
    private static boolean active;

    private BaritonePathing() { }

    public static boolean available() {
        if (broken) return false;
        if (present == null) present = FabricLoader.getInstance().isModLoaded("baritone");
        return present;
    }

    /** Walks to within {@code range} blocks of the cell; repeating the same goal while pathing is ignored. */
    public static void goTo(BlockPos pos, int range) {
        if (!available()) return;
        try {
            active = true;
            BaritoneImpl.goTo(pos, range);
        } catch (Throwable t) {
            active = false;
            fail(t);
        }
    }

    public static boolean pathing() {
        if (!available()) return false;
        try {
            return BaritoneImpl.pathing();
        } catch (Throwable t) {
            fail(t);
            return false;
        }
    }

    /** Stops a path this bridge started; a no-op when Baritone is absent or idle. */
    public static void cancel() {
        if (!active || !available()) return;
        active = false;
        try {
            BaritoneImpl.cancel();
        } catch (Throwable t) {
            fail(t);
        }
    }

    private static void fail(Throwable t) {
        broken = true;
        System.err.println("[Taco Client] Baritone could not be used, falling back to the built-in navigator: " + t);
    }
}
