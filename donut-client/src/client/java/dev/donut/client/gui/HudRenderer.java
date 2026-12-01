package dev.donut.client.gui;

import dev.donut.client.config.ClientConfig;
import dev.donut.client.modules.HudModule;
import dev.donut.client.modules.Module;
import dev.donut.client.modules.ModuleManager;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Stacks every enabled HUD module into its anchored column. */
public final class HudRenderer {
    private static final int LINE = 10;

    private HudRenderer() { }

    public static void render(GuiGraphics g, ClientConfig config) {
        Minecraft client = Minecraft.getInstance();
        if (!config.showHud || client.player == null || client.screen != null || client.options.hideGui) return;
        ModuleManager manager = ModuleManager.get();
        if (manager == null) return;
        int accent = 0xFF000000 | config.accentColor;
        column(g, client, manager, HudModule.Anchor.TOP_LEFT, 8, 8, accent, false);
        column(g, client, manager, HudModule.Anchor.TOP_RIGHT, g.guiWidth() - 8, 8, accent, true);
        List<HudModule> bottom = collect(manager, HudModule.Anchor.BOTTOM_LEFT);
        int total = 0;
        for (HudModule module : bottom) total += height(module, client) + 2;
        column(g, client, manager, HudModule.Anchor.BOTTOM_LEFT, 8, g.guiHeight() - 8 - total, accent, false);
    }

    private static List<HudModule> collect(ModuleManager manager, HudModule.Anchor anchor) {
        List<HudModule> result = new ArrayList<>();
        for (Module module : manager.modules()) {
            if (module instanceof HudModule hud && hud.anchor() == anchor && module.isEnabled()) result.add(hud);
        }
        return result;
    }

    private static int height(HudModule module, Minecraft client) {
        return module.lines(client).size() * LINE + 6;
    }

    private static void column(GuiGraphics g, Minecraft client, ModuleManager manager, HudModule.Anchor anchor,
                               int edgeX, int startY, int accent, boolean rightAligned) {
        Font font = client.font;
        int y = startY;
        for (HudModule module : collect(manager, anchor)) {
            List<String> lines = module.lines(client);
            if (lines.isEmpty()) continue;
            int width = 0;
            for (String line : lines) width = Math.max(width, font.width(line));
            int boxW = width + 10, boxH = lines.size() * LINE + 6;
            int x = rightAligned ? edgeX - boxW : edgeX;
            UiPaint.round(g, x, y, boxW, boxH, 4, 0x70101014);
            UiPaint.round(g, x, y, 2, boxH, 1, accent);
            int lineY = y + 3;
            for (String line : lines) {
                g.drawString(font, line, x + 6, lineY, 0xFFF2F4F8, false);
                lineY += LINE;
            }
            y += boxH + 2;
        }
    }
}
