package dev.donut.client.config;

import java.util.LinkedHashMap;
import java.util.Map;

/** Saved state for a click-GUI module: its switch, keybind and settings. */
public final class ModuleState {
    public boolean enabled;
    public int key = -1;
    public Map<String, Double> numbers = new LinkedHashMap<>();
    public Map<String, Boolean> flags = new LinkedHashMap<>();
    public Map<String, Integer> choices = new LinkedHashMap<>();

    public void sanitize() {
        if (numbers == null) numbers = new LinkedHashMap<>();
        if (flags == null) flags = new LinkedHashMap<>();
        if (choices == null) choices = new LinkedHashMap<>();
        if (key < -1) key = -1;
    }
}
