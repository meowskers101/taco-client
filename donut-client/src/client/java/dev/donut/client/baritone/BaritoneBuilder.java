package dev.donut.client.baritone;

import java.util.HashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Optional bridge to Baritone's own builder. Baritone walks and places the whole schematic itself;
 * Taco Client only adds the temporary blocks it cannot build and takes them down afterwards.
 * Nothing here touches the Baritone API directly: the calls live in {@link BaritoneBuilderImpl}, which
 * is only loaded once the mod is known to be installed. Every call is guarded, so a missing or broken
 * Baritone falls back to the built-in placer instead of taking the build down with it.
 */
public final class BaritoneBuilder {
    private static Boolean present;
    /** Set once the API throws: Baritone is installed but its builder cannot be used this session. */
    private static boolean broken;
    /** True while this bridge handed Baritone a schematic, so cancelling it stays cheap and quiet. */
    private static boolean active;

    private BaritoneBuilder() { }

    public static boolean available() {
        if (broken) return false;
        if (present == null) present = FabricLoader.getInstance().isModLoaded("baritone");
        return present;
    }

    /** Hands the whole schematic to Baritone; false when it cannot take it. */
    public static boolean start(String name, Map<BlockPos, BlockState> desired) {
        if (!available() || desired.isEmpty()) return false;
        try {
            active = true;
            BaritoneBuilderImpl.start(name, new HashMap<>(desired));
            return true;
        } catch (Throwable t) {
            active = false;
            fail(t);
            return false;
        }
    }

    /** True while Baritone's builder still owns the schematic, paused or not. */
    public static boolean building() {
        if (!active || !available()) return false;
        try {
            return BaritoneBuilderImpl.building();
        } catch (Throwable t) {
            active = false;
            fail(t);
            return false;
        }
    }

    /** Baritone is paused while Taco Client places or removes a temporary block. */
    public static boolean paused() {
        if (!active || !available()) return false;
        try {
            return BaritoneBuilderImpl.paused();
        } catch (Throwable t) {
            fail(t);
            return false;
        }
    }

    public static void pause() {
        if (!active || !available()) return;
        try {
            BaritoneBuilderImpl.pause();
        } catch (Throwable t) {
            fail(t);
        }
    }

    public static void resume() {
        if (!active || !available()) return;
        try {
            BaritoneBuilderImpl.resume();
        } catch (Throwable t) {
            fail(t);
        }
    }

    /** Stops the builder this bridge started; a no-op when Baritone is absent or idle. */
    public static void cancel() {
        if (!active || !available()) return;
        active = false;
        try {
            BaritoneBuilderImpl.cancel();
        } catch (Throwable t) {
            fail(t);
        }
    }

    private static void fail(Throwable t) {
        broken = true;
        System.err.println("[Taco Client] Baritone's builder could not be used, building with Taco Client instead: " + t);
    }
}
