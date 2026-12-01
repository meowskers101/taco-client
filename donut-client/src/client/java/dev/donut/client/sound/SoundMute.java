package dev.donut.client.sound;

/**
 * Silences playback while the builder runs. Deliberately not implemented through the master volume
 * option: that writes to options.txt, so a build interrupted by a crash or a quit would leave the
 * player's saved volume at zero.
 */
public final class SoundMute {
    private static volatile boolean muted;

    private SoundMute() { }

    public static boolean muted() { return muted; }

    public static void set(boolean value) { muted = value; }
}
