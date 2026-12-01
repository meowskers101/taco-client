package dev.donut.client.modules;

import com.mojang.blaze3d.platform.InputConstants;
import dev.donut.client.config.ClientConfig;
import dev.donut.client.config.ModuleState;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** Owns every module instance, their keybinds and their saved settings. */
public final class ModuleManager {
    private static ModuleManager instance;

    private final ClientConfig config;
    private final Runnable save;
    private final List<Module> modules = new ArrayList<>();
    private final Map<String, Module> byId = new LinkedHashMap<>();
    private final Set<Integer> heldKeys = new HashSet<>();

    private ModuleManager(ClientConfig config, Runnable save) {
        this.config = config;
        this.save = save;
    }

    public static ModuleManager install(ClientConfig config, Runnable save) {
        ModuleManager manager = new ModuleManager(config, save);
        Modules.registerAll(manager);
        manager.restore();
        instance = manager;
        return manager;
    }

    public static ModuleManager get() {
        return instance;
    }

    /** Whether a module is on, for mixins and renderers that run outside the tick loop. */
    public static boolean enabled(String id) {
        ModuleManager manager = instance;
        if (manager == null) return false;
        Module module = manager.find(id);
        return module != null && module.isEnabled();
    }

    public ClientConfig config() {
        return config;
    }

    public List<Module> modules() {
        return List.copyOf(modules);
    }

    public Module find(String id) {
        return byId.get(id);
    }

    public List<Module> in(ModuleCategory category) {
        List<Module> result = new ArrayList<>();
        for (Module module : modules) if (module.category() == category) result.add(module);
        return result;
    }

    public void register(Module module) {
        if (byId.containsKey(module.id())) return;
        modules.add(module);
        byId.put(module.id(), module);
    }

    public int enabledCount() {
        int count = 0;
        for (Module module : modules) if (module.isEnabled()) count++;
        return count;
    }

    private void restore() {
        for (Module module : modules) {
            ModuleState state = config.moduleStates.get(module.id());
            if (state == null) {
                if (module.defaultOn()) module.setEnabled(true);
                continue;
            }
            module.setKey(state.key);
            for (Setting setting : module.settings()) {
                double number = state.numbers.getOrDefault(setting.id(), Double.NaN);
                if (setting instanceof Setting.Number slider && Double.isFinite(number)) slider.set(number);
                Boolean flag = state.flags.get(setting.id());
                if (setting instanceof Setting.Toggle toggle && flag != null) toggle.set(flag);
                Integer choice = state.choices.get(setting.id());
                if (setting instanceof Setting.Choice picker && choice != null) picker.setIndex(choice);
            }
            if (module.persistent() && state.enabled != module.isEnabled()) module.setEnabled(state.enabled);
        }
    }

    /** Write one module's current switches and settings into the shared config. */
    public void persist(Module module) {
        ModuleState state = config.moduleStates.computeIfAbsent(module.id(), key -> new ModuleState());
        state.enabled = module.isEnabled();
        state.key = module.key();
        state.numbers.clear();
        state.flags.clear();
        state.choices.clear();
        for (Setting setting : module.settings()) {
            if (setting instanceof Setting.Number slider) state.numbers.put(setting.id(), slider.value());
            else if (setting instanceof Setting.Toggle toggle) state.flags.put(setting.id(), toggle.value());
            else if (setting instanceof Setting.Choice picker) state.choices.put(setting.id(), picker.index());
        }
        save.run();
    }

    public void setEnabled(Module module, boolean value) {
        module.setEnabled(value);
        persist(module);
    }

    public void tick(Minecraft client) {
        if (client.screen == null) {
            for (Module module : modules) {
                int key = module.key();
                if (key < 0) continue;
                boolean down = isHeld(client, key);
                if (down && heldKeys.add(key)) {
                    module.toggle();
                    persist(module);
                } else if (!down) {
                    heldKeys.remove(key);
                }
            }
        } else {
            heldKeys.clear();
        }
        for (Module module : modules) if (module.isEnabled()) module.tick(client);
    }

    /** Keep the key that closed the menu from toggling a module on the next tick. */
    public void suppressHeld(Minecraft client) {
        heldKeys.clear();
        for (Module module : modules) {
            int key = module.key();
            if (key >= 0 && isHeld(client, key)) heldKeys.add(key);
        }
    }

    private static boolean isHeld(Minecraft client, int key) {
        if (key >= 1000) return GLFW.glfwGetMouseButton(client.getWindow().handle(), key - 1000) == GLFW.GLFW_PRESS;
        return InputConstants.isKeyDown(client.getWindow(), key);
    }
}
