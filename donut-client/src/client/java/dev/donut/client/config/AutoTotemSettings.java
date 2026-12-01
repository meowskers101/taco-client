package dev.donut.client.config;

/** Auto Totem: keeps a Totem of Undying in the offhand, ported from Taco Client 4.0. */
public final class AutoTotemSettings {
    public enum Mode { INVENTORY, HOTBAR }

    /** Combat modules always start off; nothing turns itself on when the game launches. */
    public transient boolean enabled;
    public boolean favorite;
    /** INVENTORY swaps silently through the inventory menu; HOTBAR swaps the held hotbar slot. */
    public Mode mode = Mode.INVENTORY;
    public int swapDelay = 1;
    public int switchBackDelay = 2;
    public int retryDelay = 4;

    public void sanitize() {
        if (mode == null) mode = Mode.INVENTORY;
        swapDelay = Math.clamp(swapDelay, 0, 10);
        switchBackDelay = Math.clamp(switchBackDelay, 0, 10);
        retryDelay = Math.clamp(retryDelay, 1, 20);
    }
}
