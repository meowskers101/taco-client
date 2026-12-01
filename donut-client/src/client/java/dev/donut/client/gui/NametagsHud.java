package dev.donut.client.gui;

import dev.donut.client.modules.impl.RenderModules;
import dev.donut.client.render.WorldProjection;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;

/** Player names with a health bar, projected over their heads and drawn over everything. */
public final class NametagsHud {
    private NametagsHud() { }

    public static void render(GuiGraphics graphics, DeltaTracker delta) {
        RenderModules.Nametags module = RenderModules.nametags();
        Minecraft client = Minecraft.getInstance();
        if (module == null || !module.isEnabled() || client.level == null || client.player == null
                || client.screen != null || client.options.hideGui) return;
        float partial = delta.getGameTimeDeltaPartialTick(false);
        double limit = module.range() * module.range();
        for (AbstractClientPlayer player : client.level.players()) {
            if (player == client.player || !player.isAlive()) continue;
            Vec3 head = player.getPosition(partial).add(0, player.getBbHeight() + 0.4, 0);
            if (client.player.distanceToSqr(head) > limit) continue;
            float[] point = WorldProjection.project(head, graphics.guiWidth(), graphics.guiHeight());
            if (point == null) continue;
            String name = player.getName().getString();
            int width = client.font.width(name);
            int x = Math.round(point[0] - width / 2f);
            int y = Math.round(point[1]);
            UiPaint.round(graphics, x - 4, y - 3, width + 8, module.health() ? 16 : 12, 3, 0x8C0A0B10);
            graphics.drawString(client.font, name, x, y, 0xFFF2F4F8, true);
            if (!module.health()) continue;
            float ratio = Math.clamp(player.getHealth() / player.getMaxHealth(), 0f, 1f);
            graphics.fill(x - 4, y + 9, x - 4 + width + 8, y + 10, 0x60000000);
            graphics.fill(x - 4, y + 9, x - 4 + Math.round((width + 8) * ratio), y + 10,
                    UiPaint.blend(0xFFFF5B5B, 0xFF5BE07A, ratio));
        }
    }
}
