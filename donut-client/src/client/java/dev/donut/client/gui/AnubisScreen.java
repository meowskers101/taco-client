package dev.donut.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.donut.client.config.ClientConfig;
import dev.donut.client.modules.Module;
import dev.donut.client.modules.ModuleCategory;
import dev.donut.client.modules.ModuleManager;
import dev.donut.client.modules.Setting;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.DoubleConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Taco Client's click GUI, laid out like Anubis: a category rail, a searchable module list with
 * switches and inline settings, drawn in a single dark window with an accent glow.
 */
public final class AnubisScreen extends Screen {
    private static final int TEXT = 0xFFF3F5F8, MUTED = 0xFF8A90A0, FAINT = 0xFF5B6172;
    private static final int SHELL = 0xF20B0C11, RAIL = 0xFF0F1016, CARD = 0xFF15161E, CARD_HOVER = 0xFF1B1D27;
    private static final int BORDER = 0x22FFFFFF, TRACK = 0xFF262A35, FIELD = 0xFF101218;
    private static final int ROW = 56, PAD = 14, TOGGLE_ROW = 30, SLIDER_ROW = 44;

    private final ClientConfig config;
    private final Runnable save;
    private int W = 860, H = 520;
    private float originX, originY, originShift;
    private float fontScale = 1;
    private double mouseX, mouseY;
    private double frameSeconds;
    private long lastFrame;
    private double open;
    private boolean closing;
    private ModuleCategory category = ModuleCategory.COMBAT;
    private String query = "";
    private boolean searchFocused;
    private double scroll, scrollTarget;
    private String expanded = "";
    private Module binding;
    private double contentX, contentY, contentW, contentH;
    private double contentHeight;
    private final List<Hit> hits = new ArrayList<>();
    private final Map<String, Double> animations = new HashMap<>();
    private Hit dragging;
    private InputConstants.Key openingKey;

    public AnubisScreen(ClientConfig config, Runnable save) {
        super(Component.literal("Taco Client"));
        this.config = config;
        this.save = save;
    }

    private int accent() {
        return 0xFF000000 | config.accentColor;
    }

    @Override
    protected void init() {
        W = Math.max(300, Math.min(width - 20, 880));
        H = Math.max(260, Math.min(height - 20, 560));
        originX = (width - W) / 2f;
        originY = (height - H) / 2f;
        fontScale = (float) Math.clamp(height / 640f, .85, 1.15);
        hits.clear();
        dragging = null;
        net.minecraft.client.KeyMapping openKey = net.minecraft.client.KeyMapping.get("key.donut.open_gui");
        if (lastFrame == 0 && openKey != null) {
            InputConstants.Key key = InputConstants.getKey(openKey.saveString());
            if (key.getType() == InputConstants.Type.KEYSYM
                    && InputConstants.isKeyDown(minecraft.getWindow(), key.getValue())) openingKey = key;
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        long now = System.nanoTime();
        frameSeconds = lastFrame == 0 ? 1.0 / 60 : Math.min(.1, (now - lastFrame) / 1_000_000_000.0);
        lastFrame = now;
        open = closing ? Math.max(0, open - frameSeconds / .12) : Math.min(1, open + frameSeconds / .16);
        if (closing && open <= 0) {
            if (minecraft.screen == this) minecraft.setScreen(null);
            return;
        }
        double eased = 1 - Math.pow(1 - open, 3);
        originShift = (float) ((1 - eased) * 12);
        mouseX = mx - originX;
        mouseY = my - originY - originShift;
        hits.clear();
        scroll = ease(scroll, scrollTarget, 18);

        float previousScale = WorkspacePaint.pushScale(fontScale);
        g.pose().pushMatrix();
        try {
            g.fill(0, 0, width, height, 0xC0060709);
            g.pose().translate(originX, originY + originShift);
            double alpha = eased;
            double previousOpacity = UiPaint.pushOpacity(alpha);
            try {
                glow(g);
                shell(g);
                rail(g);
                header(g);
                content(g);
            } finally {
                UiPaint.popOpacity(previousOpacity);
            }
        } finally {
            g.pose().popMatrix();
            WorkspacePaint.popScale(previousScale);
        }
    }

    private void glow(GuiGraphics g) {
        int accent = accent();
        for (int ring = 6; ring >= 1; ring--) {
            int spread = ring * 7;
            UiPaint.round(g, -spread, -spread, W + spread * 2, H + spread * 2, 12 + spread, UiPaint.alpha(accent, .012));
        }
        UiPaint.shadow(g, 0, 0, W, H, 12, 0x70000000);
    }

    private void shell(GuiGraphics g) {
        UiPaint.round(g, 0, 0, W, H, 12, SHELL);
        UiPaint.outline(g, 0, 0, W, H, 12, BORDER);
        gradient(g, 1, 1, W - 2, 2, UiPaint.alpha(accent(), .85), UiPaint.alpha(accent(), .05));
        UiPaint.line(g, railWidth(), 12, railWidth(), H - 12, 0x14FFFFFF);
    }

    private int railWidth() {
        return Math.max(118, Math.min(168, W / 5));
    }

    private void rail(GuiGraphics g) {
        int railW = railWidth();
        UiPaint.round(g, 0, 0, railW, H, 12, RAIL);
        g.fill(railW - 12, 0, railW, H, RAIL);
        TacoIcon.draw(g, 16, 14, 18);
        WorkspacePaint.strong(g, font, "TACO", 40, 9, TEXT);
        WorkspacePaint.smallText(g, font, "CLIENT 3.0", 41, 26, FAINT);

        int y = 56;
        for (ModuleCategory value : ModuleCategory.values()) {
            int count = ModuleManager.get().in(value).size();
            boolean selected = value == category && query.isBlank();
            boolean hovered = inside(PAD - 4, y, railW - 20, 30);
            if (selected) {
                UiPaint.round(g, 8, y, railW - 16, 30, 8, UiPaint.alpha(accent(), .16));
                UiPaint.round(g, 8, y + 8, 3, 14, 1.5f, accent());
            } else if (hovered) {
                UiPaint.round(g, 8, y, railW - 16, 30, 8, 0x14FFFFFF);
            }
            UiPaint.round(g, 18, y + 12, 6, 6, 3, selected ? accent() : FAINT);
            WorkspacePaint.text(g, font, value.title(), 32, y + 11, selected ? TEXT : hovered ? TEXT : MUTED);
            WorkspacePaint.smallText(g, font, Integer.toString(count), railW - 22, y + 12, FAINT);
            addHit(8, y, railW - 16, 30, () -> {
                category = value;
                query = "";
                searchFocused = false;
                scroll = scrollTarget = 0;
            }, null, null);
            y += 32;
        }

        int buttonY = H - 62;
        boolean hovered = inside(10, buttonY, railW - 20, 24);
        UiPaint.round(g, 10, buttonY, railW - 20, 24, 7, hovered ? CARD_HOVER : CARD);
        UiPaint.outline(g, 10, buttonY, railW - 20, 24, 7, BORDER);
        WorkspacePaint.smallText(g, font, "Advanced tools", 22, buttonY + 8, hovered ? TEXT : MUTED);
        addHit(10, buttonY, railW - 20, 24, () -> minecraft.setScreen(new DonutScreen(config, save)), null, null);
        WorkspacePaint.smallText(g, font, ModuleManager.get().enabledCount() + " of " + ModuleManager.get().modules().size() + " on",
                16, H - 30, FAINT);
    }

    private void header(GuiGraphics g) {
        double x = contentX = railWidth() + PAD;
        double w = contentW = W - contentX - PAD;
        double fieldW = Math.min(250, Math.max(120, w * .42));
        UiPaint.round(g, (float) x, 16, (float) fieldW, 24, 8, searchFocused ? 0xFF161923 : FIELD);
        UiPaint.outline(g, (float) x, 16, (float) fieldW, 24, 8, searchFocused ? UiPaint.alpha(accent(), .65) : BORDER);
        UiPaint.search(g, (int) x + 10, 24, searchFocused ? accent() : FAINT);
        String text = query.isBlank() ? "Search modules" : query;
        WorkspacePaint.text(g, font, text, (int) x + 26, 23, query.isBlank() ? FAINT : TEXT);
        addHit((int) x, 16, (int) fieldW, 24, () -> searchFocused = true, null, null);

        String section = query.isBlank() ? category.title() : "Results";
        WorkspacePaint.text(g, font, section, (int) (x + fieldW + 14), 23, MUTED);
        String count = ModuleManager.get().enabledCount() + " enabled";
        WorkspacePaint.smallText(g, font, count, (float) (x + w - 34 - WorkspacePaint.smallWidth(font, count)), 24, MUTED);

        boolean closeHover = inside(W - 32, 18, 18, 18);
        UiPaint.round(g, W - 32, 18, 18, 18, 6, closeHover ? 0xFF2A1A1C : 0x00000000);
        UiPaint.line(g, W - 27, 23, W - 19, 31, closeHover ? 0xFFFFB4B4 : MUTED);
        UiPaint.line(g, W - 19, 23, W - 27, 31, closeHover ? 0xFFFFB4B4 : MUTED);
        addHit(W - 32, 18, 18, 18, this::onClose, null, null);

        contentY = 50;
        contentH = H - contentY - PAD;
        UiPaint.line(g, (float) x, (float) contentY - 8, (float) (x + w), (float) contentY - 8, 0x12FFFFFF);
    }

    private void content(GuiGraphics g) {
        List<Module> list = visible();
        double cursor = 0;
        for (Module module : list) cursor += rowHeight(module);
        contentHeight = cursor;
        scrollTarget = Math.clamp(scrollTarget, 0, Math.max(0, contentHeight - contentH));

        // enableScissor applies the current pose, so these stay in local window coordinates.
        int left = (int) Math.round(contentX);
        int top = (int) Math.round(contentY);
        int right = (int) Math.round(contentX + contentW);
        int bottom = (int) Math.round(contentY + contentH);
        g.enableScissor(left, top, right, bottom);
        try {
            if (list.isEmpty()) {
                WorkspacePaint.text(g, font, "No module matches \"" + query + "\"", (int) contentX + 6, (int) contentY + 8, FAINT);
            }
            double y = contentY - scroll;
            for (Module module : list) {
                int height = rowHeight(module);
                if (y + height > contentY - 40 && y < contentY + contentH + 20) card(g, module, y);
                y += height;
            }
        } finally {
            g.disableScissor();
        }
        if (contentHeight > contentH) {
            double trackH = contentH - 4;
            double thumbH = Math.max(24, trackH * contentH / contentHeight);
            double thumbY = contentY + 2 + (trackH - thumbH) * (scrollTarget / Math.max(1, contentHeight - contentH));
            UiPaint.round(g, (float) (contentX + contentW - 5), (float) thumbY, 3, (float) thumbH, 1.5f, UiPaint.alpha(accent(), .55));
        }
    }

    private void card(GuiGraphics g, Module module, double y) {
        int x = (int) contentX + 4;
        int w = (int) contentW - 12;
        boolean on = module.isEnabled();
        int cardHeight = ROW - 6;
        boolean hovered = inside(x, y, w, cardHeight);
        double tint = animate("card:" + module.id(), hovered ? 1 : 0);
        int fill = on ? UiPaint.blend(CARD, accent(), .12) : UiPaint.blend(CARD, CARD_HOVER, tint * .8);
        UiPaint.round(g, x, (float) y, w, cardHeight, 8, fill);
        UiPaint.outline(g, x, (float) y, w, cardHeight, 8, on ? UiPaint.alpha(accent(), .5) : BORDER);
        UiPaint.round(g, x + 12, (float) y + 22, 6, 6, 3, on ? accent() : FAINT);

        String name = module.name();
        WorkspacePaint.strong(g, font, name, x + 26, (int) y + 4, on ? TEXT : 0xFFD7DCE6);
        String key = module.key() < 0 ? "" : module.keyName();
        int chipW = key.isEmpty() ? 0 : WorkspacePaint.smallWidth(font, key) + 12;
        int limit = w - 26 - 76 - (chipW == 0 ? 0 : chipW + 8);
        WorkspacePaint.smallText(g, font, fit(module.description(), limit), (float) (x + 26), (float) y + 27, MUTED);
        if (!key.isEmpty()) {
            int chipX = x + w - 66 - chipW;
            UiPaint.round(g, chipX, (float) y + 17, chipW, 16, 5, 0x18FFFFFF);
            WorkspacePaint.smallText(g, font, key, (float) chipX + 6, (float) y + 21, MUTED);
            addContentHit(chipX, (int) y + 17, chipW, 16, () -> binding = module, null, null);
        }
        if (!module.settings().isEmpty()) {
            boolean open = expanded.equals(module.id());
            int cx = x + w - 58, cy = (int) y + 24;
            UiPaint.line(g, cx, cy - (open ? 2 : 0), cx + 3, cy + (open ? 1 : 3), FAINT);
            UiPaint.line(g, cx + 3, cy + (open ? 1 : 3), cx + 6, cy - (open ? 2 : 0), FAINT);
        }

        double knob = animate("switch:" + module.id(), on ? 1 : 0);
        UiPaint.round(g, x + w - 40, (float) y + 17, 30, 16, 8, UiPaint.blend(TRACK, accent(), knob));
        UiPaint.round(g, (float) (x + w - 38 + knob * 14), (float) y + 19, 12, 12, 6, 0xFFF7F8FA);

        // Row body: expand or collapse the inline settings; right-click flips the module.
        addContentHit(x, (int) y, w, cardHeight, () -> expanded = expanded.equals(module.id()) ? "" : module.id(),
                () -> ModuleManager.get().setEnabled(module, !module.isEnabled()), null);
        addContentHit(x + w - 42, (int) y + 12, 34, 26, () -> ModuleManager.get().setEnabled(module, !module.isEnabled()), null, null);

        if (expanded.equals(module.id())) settings(g, module, x, y + cardHeight, w);
    }

    private void settings(GuiGraphics g, Module module, int x, double top, int w) {
        UiPaint.round(g, x, (float) top + 2, w, settingsHeight(module) + 6, 8, 0x12FFFFFF);
        int y = (int) top + 18;
        if (module.settings().isEmpty()) {
            WorkspacePaint.smallText(g, font, "No settings for this module", (float) x + 20, (float) y + 2, FAINT);
            return;
        }
        for (Setting setting : module.settings()) {
            if (setting instanceof Setting.Toggle toggle) {
                WorkspacePaint.text(g, font, toggle.name(), x + 20, y, MUTED);
                double knob = animate("set:" + module.id() + ":" + setting.id(), toggle.value() ? 1 : 0);
                int sx = x + w - 42;
                UiPaint.round(g, sx, y - 2, 26, 14, 7, UiPaint.blend(TRACK, accent(), knob));
                UiPaint.round(g, (float) (sx + 2 + knob * 12), y, 10, 10, 5, 0xFFF7F8FA);
                addContentHit(sx - 6, y - 6, 38, 22, () -> {
                    toggle.flip();
                    ModuleManager.get().persist(module);
                }, null, null);
                y += TOGGLE_ROW;
            } else if (setting instanceof Setting.Number number) {
                String value = number.display();
                WorkspacePaint.text(g, font, number.name(), x + 20, y, MUTED);
                WorkspacePaint.smallText(g, font, value, (float) (x + w - 20 - WorkspacePaint.smallWidth(font, value)), (float) y + 1, TEXT);
                int sx = x + 20, sw = w - 60;
                int barY = y + 22;
                UiPaint.round(g, sx, barY, sw, 4, 2, TRACK);
                int filled = (int) Math.round(sw * number.fraction());
                UiPaint.round(g, sx, barY, Math.max(2, filled), 4, 2, accent());
                UiPaint.round(g, sx + filled - 3, barY - 3, 6, 10, 3, 0xFFF7F8FA);
                addContentHit(sx - 4, barY - 8, sw + 8, 20, null, null, fraction -> {
                    number.setFraction(fraction);
                    ModuleManager.get().persist(module);
                });
                y += SLIDER_ROW;
            } else if (setting instanceof Setting.Choice choice) {
                WorkspacePaint.text(g, font, choice.name(), x + 20, y, MUTED);
                String value = choice.display();
                int cw = WorkspacePaint.smallWidth(font, value) + 16;
                int cx = x + w - 20 - cw;
                UiPaint.round(g, cx, y - 2, cw, 18, 5, UiPaint.alpha(accent(), .18));
                WorkspacePaint.smallText(g, font, value, (float) cx + 8, (float) y + 2, TEXT);
                addContentHit(cx - 4, y - 6, cw + 8, 24, () -> {
                    choice.next();
                    ModuleManager.get().persist(module);
                }, null, null);
                y += TOGGLE_ROW;
            }
        }
    }

    private int settingsHeight(Module module) {
        int height = 18;
        if (module.settings().isEmpty()) return height + 18;
        for (Setting setting : module.settings()) height += setting instanceof Setting.Number ? SLIDER_ROW : TOGGLE_ROW;
        return height;
    }

    private int rowHeight(Module module) {
        return expanded.equals(module.id()) ? ROW + settingsHeight(module) + 6 : ROW;
    }

    private List<Module> visible() {
        ModuleManager manager = ModuleManager.get();
        if (query.isBlank()) return manager.in(category);
        String needle = query.toLowerCase(Locale.ROOT);
        List<Module> result = new ArrayList<>();
        for (Module module : manager.modules()) {
            if (module.name().toLowerCase(Locale.ROOT).contains(needle)
                    || module.description().toLowerCase(Locale.ROOT).contains(needle)
                    || module.category().title().toLowerCase(Locale.ROOT).contains(needle)) result.add(module);
        }
        return result;
    }

    private String fit(String text, int width) {
        if (WorkspacePaint.smallWidth(font, text) <= width) return text;
        String trimmed = text;
        while (!trimmed.isEmpty() && WorkspacePaint.smallWidth(font, trimmed + "...") > width)
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        return trimmed + "...";
    }

    private void gradient(GuiGraphics g, int x, int y, int w, int h, int top, int bottom) {
        int steps = Math.max(1, Math.min(h, 24));
        for (int i = 0; i < steps; i++) {
            int from = y + Math.round(h * i / (float) steps);
            int to = y + Math.round(h * (i + 1) / (float) steps);
            g.fill(x, from, x + w, Math.max(from + 1, to), UiPaint.blend(top, bottom, (i + .5f) / steps));
        }
    }

    private double ease(double current, double target, double speed) {
        double result = current + (target - current) * (1 - Math.exp(-speed * frameSeconds));
        return Math.abs(result - target) < .01 ? target : result;
    }

    private double animate(String id, double target) {
        double result = ease(animations.getOrDefault(id, target), target, 16);
        animations.put(id, result);
        return result;
    }

    private boolean inside(double x, double y, double w, double h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private void addHit(int x, int y, int w, int h, Runnable action, Runnable secondary, DoubleConsumer drag) {
        hits.add(new Hit(x, y, w, h, action, secondary, drag));
    }

    /** List rows stay clickable only inside the scrolling viewport, never under the header. */
    private void addContentHit(int x, int y, int w, int h, Runnable action, Runnable secondary, DoubleConsumer drag) {
        int top = Math.max(y, (int) contentY);
        int bottom = Math.min(y + h, (int) (contentY + contentH));
        if (top >= bottom) return;
        hits.add(new Hit(x, top, w, bottom - top, action, secondary, drag));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (closing) return true;
        double x = event.x() - originX, y = event.y() - originY - originShift;
        if (binding != null) {
            binding.setKey(1000 + event.button());
            ModuleManager.get().persist(binding);
            binding = null;
            return true;
        }
        for (int index = hits.size() - 1; index >= 0; index--) {
            Hit hit = hits.get(index);
            if (!hit.contains(x, y)) continue;
            if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && hit.secondary != null) hit.secondary.run();
            else if (hit.drag != null) {
                dragging = hit;
                hit.drag.accept(Math.clamp((x - hit.x) / hit.w, 0, 1));
            } else if (hit.action != null) hit.action.run();
            return true;
        }
        searchFocused = false;
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging == null) return false;
        draggable(event);
        return true;
    }

    private void draggable(MouseButtonEvent event) {
        double x = event.x() - originX;
        dragging.drag.accept(Math.clamp((x - dragging.x) / dragging.w, 0, 1));
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null) {
            dragging = null;
            save.run();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        double localX = x - originX, localY = y - originY - originShift;
        if (localX >= contentX && localX <= contentX + contentW && localY >= contentY && localY <= contentY + contentH) {
            scrollTarget = Math.clamp(scrollTarget - vertical * 28, 0, Math.max(0, contentHeight - contentH));
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (closing) return true;
        InputConstants.Key pressed = InputConstants.getKey(event);
        if (binding != null) {
            if (event.key() != GLFW.GLFW_KEY_ESCAPE) binding.setKey(event.key());
            ModuleManager.get().persist(binding);
            binding = null;
            return true;
        }
        if (pressed.equals(openingKey)) return true;
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            if (searchFocused || !query.isEmpty()) {
                searchFocused = false;
                query = "";
                return true;
            }
            onClose();
            return true;
        }
        if (searchFocused) {
            if (event.key() == GLFW.GLFW_KEY_BACKSPACE) {
                if (!query.isEmpty()) query = query.substring(0, query.offsetByCodePoints(query.length(), -1));
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                searchFocused = false;
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (binding != null || closing) return true;
        if (searchFocused && event.isAllowedChatCharacter() && query.length() < 40) {
            query += event.codepointAsString();
            scroll = scrollTarget = 0;
            return true;
        }
        return false;
    }

    @Override
    public void onClose() {
        closing = true;
        binding = null;
        searchFocused = false;
    }

    @Override
    public void removed() {
        ModuleManager manager = ModuleManager.get();
        if (manager != null) manager.suppressHeld(minecraft);
        binding = null;
        save.run();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private record Hit(int x, int y, int w, int h, Runnable action, Runnable secondary, DoubleConsumer drag) {
        boolean contains(double mx, double my) {
            return mx >= x && my >= y && mx < x + w && my < y + h;
        }
    }
}
