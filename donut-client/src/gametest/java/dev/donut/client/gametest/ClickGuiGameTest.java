package dev.donut.client.gametest;

import dev.donut.client.config.ClientConfig;
import dev.donut.client.gui.AnubisScreen;
import dev.donut.client.modules.Module;
import dev.donut.client.modules.ModuleManager;
import java.lang.reflect.Field;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/**
 * Renders the new click GUI and drives it through its own mouse and keyboard handlers:
 * a card expands, its switch toggles the module, the list scrolls, and search filters it.
 */
public final class ClickGuiGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        ClientConfig config = new ClientConfig();
        int scale = context.computeOnClient(client -> client.options.guiScale().get());
        context.getInput().resizeWindow(1280, 800);
        context.runOnClient(client -> {
            client.options.guiScale().set(1);
            client.resizeDisplay();
        });
        ModuleManager manager = ModuleManager.get();
        require(manager != null, "The module registry was not installed");
        Module killAura = manager.find("killaura");
        require(killAura != null, "Kill Aura missing from the registry");
        boolean before = killAura.isEnabled();
        try (var world = context.worldBuilder().create()) {
            context.setScreen(() -> new AnubisScreen(config, () -> { }));
            context.waitForScreen(AnubisScreen.class);
            context.waitTicks(10);
            context.takeScreenshot(TestScreenshotOptions.of("taco-gui-01-modules").withSize(1280, 800));

            Object screen = context.computeOnClient(client -> client.screen);
            double contentX = number(screen, "contentX");
            double contentY = number(screen, "contentY");
            double contentW = number(screen, "contentW");

            click(context, contentX + 40, contentY + 20, 0);
            require("killaura".equals(field(screen, "expanded")), "The first card did not expand its settings");
            require(killAura.settings().size() >= 3, "Kill Aura lost its settings");
            context.takeScreenshot(TestScreenshotOptions.of("taco-gui-02-settings").withSize(1280, 800));

            click(context, contentX + contentW - 38, contentY + 22, 0);
            require(killAura.isEnabled() != before, "The card switch did not toggle Kill Aura");

            context.runOnClient(client -> ((AnubisScreen) client.screen)
                    .mouseScrolled(number(client.screen, "originX") + contentX + 40,
                            number(client.screen, "originY") + contentY + 40, 0, -2));
            context.waitTicks(2);
            require(number(screen, "scrollTarget") >= 0, "The module list lost its scroll position");

            click(context, contentX + 40, 28, 0);
            context.runOnClient(client -> {
                for (int codepoint : "aura".codePoints().toArray())
                    require(client.screen.charTyped(new CharacterEvent(codepoint, 0)), "Search ignored typed text");
            });
            context.waitTicks(2);
            require("aura".equals(field(screen, "query")), "Search text was not recorded");
            context.takeScreenshot(TestScreenshotOptions.of("taco-gui-03-search").withSize(1280, 800));

            click(context, contentX + contentW - 38, contentY + 22, 0);
            require(killAura.isEnabled() == before, "Kill Aura did not return to its original state");
            context.setScreen(() -> null);
            context.waitTicks(3);
        } finally {
            context.runOnClient(client -> {
                client.options.guiScale().set(scale);
                client.resizeDisplay();
            });
            if (killAura.isEnabled() != before) manager.setEnabled(killAura, before);
        }
    }

    private static void click(ClientGameTestContext context, double localX, double localY, int button) {
        context.runOnClient(client -> {
            AnubisScreen screen = (AnubisScreen) client.screen;
            double x = number(screen, "originX") + localX;
            double y = number(screen, "originY") + number(screen, "originShift") + localY;
            var event = new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0));
            require(screen.mouseClicked(event, false), "The click GUI ignored a click at " + localX + ", " + localY);
            screen.mouseReleased(event);
        });
        context.waitTicks(2);
    }

    private static Object field(Object target, String name) {
        try {
            for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
                try {
                    Field found = type.getDeclaredField(name);
                    found.setAccessible(true);
                    return found.get(target);
                } catch (NoSuchFieldException ignored) {
                    // Look one level up.
                }
            }
            throw new AssertionError("No field " + name);
        } catch (IllegalAccessException error) {
            throw new AssertionError(error);
        }
    }

    private static double number(Object target, String name) {
        return ((Number) field(target, name)).doubleValue();
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
