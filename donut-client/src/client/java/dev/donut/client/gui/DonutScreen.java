// Workspace presentation adapted from Spectre 26.2 by 4ldenz (GPL-3.0-only).
// Original Donut module integration retains its existing attribution.
package dev.donut.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.donut.client.config.ClientConfig;
import dev.donut.client.config.ProgressBarSettings;
import dev.donut.client.input.ModuleKeybinds;
import dev.donut.client.autobuild.AutoBuilderController;
import dev.donut.client.fly.FlyController;
import dev.donut.client.perf.PerformanceController;
import dev.donut.client.progress.CountdownDuration;
import dev.donut.client.progress.ProgressTimers;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import static dev.donut.client.gui.UiPaint.*;
import static dev.donut.client.gui.WorkspacePaint.text;
import static dev.donut.client.gui.WorkspacePaint.strong;
import static dev.donut.client.gui.WorkspacePaint.smallText;
import static dev.donut.client.gui.WorkspacePaint.right;

/** Taco Client's desktop workspace: top bar, tabs, floating category panels and settings. */
public final class DonutScreen extends Screen {
    private int W = 1320, H = 830;
    private static final int TEXT = 0xFFF1ECE4, MUTED = 0xFFA9A29A, DIM = 0xFF7C766E;
    private static final int PANEL = 0xFF121010, CARD = 0xFF171412;
    private static final int BORDER = 0xFF302A25, FIELD = 0xFF0D0B0A, BRAND = 0xFFFF8C1A;
    private static final int LIME = 0xFFFF8C1A, SAGE = 0xFFD8D2C6;
    private static final int CONTROL = 0xFF1E1A17, CONTROL_HOVER = 0xFF2C2621;
    private static final int CONTROL_TEXT = 0xFFF1ECE4, CONTROL_MUTED = 0xFFA9A29A;
    private static final int TOP_BAR = 64, TAB_BAR = 34, ROW = 26, PANEL_HEADER = 30;
    private int CX = 14, CW = 300, TOP = 134, BOTTOM = 792;
    private static final int CARD_HEADER = 78;
    private int bodyX, bodyW;
    private int panelX = 14, panelY = 104, panelW = 300, panelHeight;
    private final Map<Integer, int[]> panelOffsets = new HashMap<>();
    private final java.util.Set<Integer> foldedPanels = new java.util.HashSet<>();
    private int draggingPanel = -1;
    private double grabOffsetX, grabOffsetY;
    private int detailX, detailW, detailTop, detailBottom, detailContentHeight;
    private double detailScroll, detailScrollTarget, detailProgress;
    private int selectedModule = -1, previewModule = -1, hoveredModule = -1;
    private float fontScale = 1;
    private int lastCategory = 5;
    private double tabIndicator;
    private double layoutUiScale = -1;
    private int appearanceSurface;
    private static final int[] PALETTE = {0xFF8C1A, 0xFFB347, 0xFFD166, 0xF6BE5C, 0xE2543A,
            0x9CC45A, 0x6FA83C, 0x5BB3A8, 0x6C9BE0, 0xB98BE8, 0xCBB49A, 0xFFFFFF};

    private final ClientConfig config;
    private final Runnable save;
    private final ClickGuiParticles particles = new ClickGuiParticles();
    private final List<Hit> hits = new ArrayList<>();
    private final Map<String, Double> animations = new HashMap<>();
    private double screenProgress, contentProgress, modalProgress;
    private boolean closing;
    private InputConstants.Key openingKey;
    private float scale = 1;
    private float originX, originY;
    private double mouseX, mouseY;
    private int tab = 5;
    private double scroll;
    private double scrollTarget;
    private long lastFrame;
    private double frameSeconds;
    private int contentHeight;
    private String query = "";
    private boolean searchFocused;
    private boolean enabledOnly;
    private boolean dirty;
    private String basesFoundDraft;
    private boolean replaceBasesFound;
    private int editingTimer = -1;
    private String timerDurationDraft;
    private boolean replaceTimerDuration;
    private int timerError = -1;
    private Hit dragging;
    private String keyboardFocus;
    private ColorEditor colorEditor;
    private boolean scannerMethodMenu;
    private int modeX, modeY, modeW;
    private boolean collectingClip;
    private boolean contentInteractive = true;
    private int clipLeft, clipRight, clipTop, clipBottom;
    private int binding = -1;
    private int hoveredBinding = -1;
    private InputConstants.Key capturedKey;
    // Row coordinates and IDs are scoped to the card currently being rendered.
    private int rowX, rowW;
    private String rowPrefix = "";
    private int settingsCursor;
    private String soundStatus = "Capture received activity. Range does not request distant sounds.";

    public DonutScreen(ClientConfig config, Runnable save) {
        super(Component.literal("Taco Client"));
        this.config = config;
        this.save = save;
    }

    @Override
    protected void init() {
        // Spectre lays out in framebuffer pixels, independently of Minecraft's GUI scale.
        float guiScale = (float) minecraft.getWindow().getGuiScale();
        float displayW = width * guiScale, displayH = height * guiScale;
        float fit = Math.min(1, Math.min(displayW / 960f, displayH / 620f));
        float canvasW = displayW / fit, canvasH = displayH / fit;
        layoutUiScale = config.clickGuiStyle.scale;
        fontScale = (float) (Math.round(Math.clamp(canvasH / 1080f * layoutUiScale, .6, 3.5) * 20) / 20.0);
        float workspaceScale = Math.min(fontScale, Math.min(canvasW / 1000f, canvasH / 620f));
        // Above the reference's 1080p size, enlarge geometry with the type so
        // labels, fixed-height tiles and the header keep their original proportions.
        float zoom = Math.max(1, fontScale);
        W = Math.round(Math.min(canvasW - 32, 1320 * workspaceScale) / zoom);
        H = Math.round(Math.min(canvasH - 32, 830 * workspaceScale) / zoom);
        scale = fit * zoom / guiScale;
        fontScale /= zoom;
        originX = (width - W * scale) / 2f;
        originY = (height - H * scale) / 2f;
        detailW = settingsWidth();
        detailX = W - detailW - 14;
        bodyX = 14;
        bodyW = detailX - bodyX - 12;
        CX = 14;
        CW = panelW;
        // Tabs end at 98; panels float below them down to the status bar.
        TOP = 134;
        BOTTOM = H - 38;
        detailTop = 138;
        detailBottom = H - 46;
        panelX = 14;
        panelY = 104;
        dragging = null;
        draggingPanel = -1;
        hits.clear();
        KeyMapping open = KeyMapping.get("key.donut.open_gui");
        if (lastFrame == 0 && open != null) {
            InputConstants.Key key = InputConstants.getKey(open.saveString());
            if (key.getType() == InputConstants.Type.KEYSYM
                    && InputConstants.isKeyDown(minecraft.getWindow(), key.getValue())) openingKey = key;
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        if (layoutUiScale != config.clickGuiStyle.scale && dragging == null && draggingPanel < 0) init();
        if (tab != 2 && tab != 6) {
            detailW = settingsWidth();
            detailX = W - detailW - 14;
        }
        long now = System.nanoTime();
        frameSeconds = lastFrame == 0 ? 1.0 / 60 : Math.min(.1, (now - lastFrame) / 1_000_000_000.0);
        lastFrame = now;
        screenProgress = advance(screenProgress, !closing, closing ? .16 : .24);
        contentProgress = advance(contentProgress, true, .28);
        detailProgress = advance(detailProgress, true, .18);
        modalProgress = advance(modalProgress, colorEditor != null, .18);
        if (closing && screenProgress == 0) return;
        scroll = ease(scroll, scrollTarget, 18);
        detailScroll = ease(detailScroll, detailScrollTarget, 18);
        float open = (float) easeOut(screenProgress);
        originY = (height - H * scale) / 2f + 12 * (1 - open) * scale;
        mouseX = (mx - originX) / scale;
        mouseY = (my - originY) / scale;
        hoveredBinding = -1;
        hoveredModule = -1;
        hits.clear();
        double previousOpacity = pushOpacity(open);
        float previousFontScale = WorkspacePaint.pushScale(fontScale);
        g.pose().pushMatrix();
        try {
            g.fill(0, 0, width, height, withOpacity(alpha(0, config.clickGuiStyle.backgroundDim)));
            if (config.clickGuiParticles) particles.render(g, width, height, originX, originY,
                    W * scale, H * scale, 0xE2543A, frameSeconds * config.clickGuiStyle.animationSpeed);
            g.pose().translate(originX, originY);
            g.pose().scale(scale, scale);
            drawTopBar(g);
            drawTabs(g);
            if (tab == 2) drawAppearance(g);
            else if (tab == 6) drawHudWorkspace(g);
            else {
                drawOverview(g);
                if (colorEditor == null && dragging == null && binding < 0 && hoveredModule >= 0
                        && hoveredModule != previewModule) {
                    previewModule = hoveredModule;
                    detailProgress = 0;
                    detailScroll = detailScrollTarget = 0;
                }
                drawDetails(g);
            }
            drawFooter(g);
            if ((scannerMethodMenu) && colorEditor == null) drawModeMenu(g);
            if (colorEditor != null) {
                double modalOpacity = pushOpacity(easeOut(modalProgress));
                try { drawColorEditor(g); }
                finally { popOpacity(modalOpacity); }
            }
            if (keyboardFocus != null) {
                hits.stream().filter(h -> h.id.equals(keyboardFocus)).findFirst().ifPresent(h ->
                        outline(g, h.x - 1, h.y - 1, h.w + 2, h.h + 2, 5, alpha(config.accentColor, .85)));
            }
        } finally {
            g.pose().popMatrix();
            WorkspacePaint.popScale(previousFontScale);
            popOpacity(previousOpacity);
        }
    }

    // The reference's top bar: brand tile, live counts, centred search and the close hint.
    private void drawTopBar(GuiGraphics g) {
        round(g, 0, 0, W, TOP_BAR, 0, alpha(config.clickGuiStyle.tabBarColor, .97));
        round(g, 0, 0, W, 2, 0, BRAND);
        line(g, 0, TOP_BAR - 1, W, TOP_BAR - 1, BORDER);
        // The taco sits straight on the bar: no plate, no tile, no picture background.
        TacoIcon.draw(g, 14, 19, 32);
        WorkspacePaint.title(g, font, "Taco Client", 56, 3, TEXT);
        int total = 0, on = 0, favorites = 0;
        for (int index = ModuleKeybinds.FIRST_MODULE; index < ModuleKeybinds.MODULE_LIMIT; index++) {
            total++;
            if (enabled(index)) on++;
            if (favorite(index)) favorites++;
        }
        smallText(g, font, total + " modules  \u00b7  " + on + " on  \u00b7  " + favorites + " favorites",
                56, 34, MUTED);
        int sw = s(360), sx = (W - sw) / 2, sy = 19, sh = 26;
        round(g, sx, sy, sw, sh, 6, alpha(0xFFFFFF, .05));
        outline(g, sx, sy, sw, sh, 6, searchFocused ? alpha(BRAND, .75) : BORDER);
        if (query.isEmpty()) round(g, sx + s(10), sy + s(10), s(6), s(6), 1, BRAND);
        String shown = query.isEmpty() && !searchFocused ? "search modules"
                : query + (searchFocused && System.currentTimeMillis() % 1000 < 500 ? "|" : "");
        while (WorkspacePaint.width(font, shown) > sw - s(84) && !shown.isEmpty()) shown = removeFirstCharacter(shown);
        text(g, font, shown, sx + s(24), sy + s(6), query.isEmpty() ? DIM : TEXT);
        right(g, font, "Ctrl+F", sx + sw - s(10), sy + s(6), DIM);
        hit("search", sx, sy, sw, sh, () -> searchFocused = true);
        right(g, font, "Taco Client 3.0", W - 14, 6, MUTED);
        KeyMapping open = KeyMapping.get("key.donut.open_gui");
        String close = (open == null || open.isUnbound() ? "Right Shift" : keyName(open)) + " / Esc closes";
        smallText(g, font, close, W - 14 - WorkspacePaint.smallWidth(font, close), 30, DIM);
        hit("close", W - 18 - WorkspacePaint.smallWidth(font, close), 26,
                WorkspacePaint.smallWidth(font, close) + 8, 24, this::onClose);
        // The brand doubles as the way back to the module view for keyboard and test drivers.
        hit("workspaceModules", 10, 8, 140, 48, () -> switchTab(lastCategory));
    }

    private int settingsWidth() { return Math.round(Math.min(320, Math.max(250, W * .26f))); }

    private void drawTabs(GuiGraphics g) {
        String[] labels = {"All modules", "Visual", "Blatant", "Streaming", "Favorites", "HUD", "Appearance"};
        int[] destinations = {5, 0, 3, 4, 1, 6, 2};
        int x = 12, y = TOP_BAR + 4, h = 26;
        for (int i = 0; i < labels.length; i++) {
            int target = destinations[i];
            String label = labels[i];
            int w = WorkspacePaint.width(font, label) + s(20);
            boolean chosen = tab == target;
            double hover = animate("category" + target, chosen || inside(x, y, w, h) ? 1 : 0);
            if (chosen) round(g, x, y, w, h, 5, BRAND);
            else if (hover > .05) round(g, x, y, w, h, 5, alpha(0xFFFFFF, .06 * hover));
            text(g, font, label, x + s(10), y + s(3), chosen ? 0xFF1A1208 : hover > .5 ? TEXT : MUTED);
            hit("tab" + target, x, y, w, h, () -> switchTab(target));
            x += w + s(4);
        }
        line(g, 0, TOP_BAR + TAB_BAR, W, TOP_BAR + TAB_BAR, alpha(0xFFFFFF, .07));
    }

    private void switchTab(int target) {
        if (tab == target && query.isEmpty()) return;
        commitBasesFound();
        if (!commitTimerDuration()) cancelTimerDuration();
        tab = target;
        query = "";
        if (target != 2 && target != 6) lastCategory = target;
        contentProgress = 0;
        scroll = scrollTarget = 0;
        detailScroll = detailScrollTarget = 0;
        searchFocused = false;
        keyboardFocus = null;
        dragging = null;
        draggingPanel = -1;
    }

    private String categoryTitle() {
        return switch (tab) { case 0 -> "Visual"; case 1 -> "Favorites"; case 3 -> "Blatant";
            case 4 -> "Streaming"; default -> "All modules"; };
    }

    private String moduleCategory(int index) {
        return index == 3 || index == 6 || index == 16 || index == 17 ? "Blatant" : index >= 7 && index <= 9 ? "Streaming" : "Visual";
    }

    /** Category membership, independent of the search box and the Enabled-only filter. */
    private boolean inCategory(int index) {
        if (tab == 1) return true;
        if (tab == 0) return index != 3 && index != 6 && index != 16 && index != 17 && !(index >= 7 && index <= 9);
        if (tab == 3) return index == 3 || index == 6 || index == 16 || index == 17;
        if (tab == 4) return index >= 7 && index <= 9;
        return true;
    }

    private void disableAllModules() {
        config.staffDetector.enabled = false;
        config.blockEsp.enabled = false;
        config.crystalAura.enabled = false;
        config.autoTotem.enabled = false;
        config.soundDetector.enabled = false;
        config.lightDebug.enabled = false;
        config.amethyst.enabled = false;
        config.hotbar.enabled = false;
        config.nameHider.enabled = false;
        config.progressBar.enabled = false;
        config.fullbright.enabled = false;
        config.chunkFinder.enabled = false;
        config.freecam.enabled = false;
        FlyController controller = FlyController.getInstance();
        if (controller != null) controller.setEnabled(false);
        AutoBuilderController.get().pause();
    }

    private String mascotModule() {
        int index = selectedModule >= 0 ? selectedModule : previewModule;
        return switch (index) {
            case 2 -> "freecam";
            case 3 -> "builder"; case 4 -> "sus-chunk-finder"; case 5 -> "fullbright";
            case 6 -> "fly"; case 7 -> "hud"; case 8 -> "name-protect"; case 9 -> "no-inv-leak";
            case 16 -> "crystal-aura";
            case 17 -> "crystal-aura";
            default -> "idle";
        };
    }

    // A floating, draggable category panel exactly like the reference's module window.
    private void drawOverview(GuiGraphics g) {
        int[] offset = panelOffsets.computeIfAbsent(tab, key -> new int[2]);
        int x = panelX + offset[0], y = panelY + offset[1], w = panelW;
        int count = 0, active = 0, total = 0;
        for (int index = ModuleKeybinds.FIRST_MODULE; index < ModuleKeybinds.MODULE_LIMIT; index++) {
            if (!inCategory(index)) continue;
            if (tab == 1 && !favorite(index)) continue;
            total++;
            if (enabled(index)) active++;
            if (matches(index)) count++;
        }
        boolean folded = foldedPanels.contains(tab);
        panelHeight = PANEL_HEADER + (folded ? 0 : count == 0 ? s(46) : count * ROW + 6);
        int h = panelHeight;
        surface(g, x, y, w, h, corner(6), alpha(config.clickGuiStyle.cardsColor, Math.max(.85, config.clickGuiStyle.cardsOpacity)), 0.9f);
        outline(g, x, y, w, h, corner(6), BORDER);
        round(g, x, y, w, PANEL_HEADER, corner(6), alpha(0xFFFFFF, .035));
        line(g, x + 1, y + PANEL_HEADER, x + w - 1, y + PANEL_HEADER, BORDER);
        text(g, font, categoryTitle(), x + s(10), y + s(7), TEXT);
        right(g, font, active + " / " + total, x + w - s(28), y + s(7), MUTED);
        text(g, font, folded ? "+" : "-", x + w - s(15), y + s(7), MUTED);
        hit("fold" + tab, x + w - s(24), y, s(24), PANEL_HEADER, () -> {
            if (!foldedPanels.remove(tab)) foldedPanels.add(tab);
        });
        TOP = y + PANEL_HEADER + 2;
        contentHeight = h;
        if (!folded) {
            beginRegion(g, x + 1, y + PANEL_HEADER, w - 2, h - PANEL_HEADER);
            int ordinal = 0;
            for (int index = ModuleKeybinds.FIRST_MODULE; index < ModuleKeybinds.MODULE_LIMIT; index++) {
                if (!matches(index)) continue;
                double phase = easeOut(Math.clamp((easeOut(contentProgress) - Math.min(ordinal, 8) * .025) / .8, 0, 1));
                int rowY = y + PANEL_HEADER + 3 + ordinal * ROW;
                double opacity = pushOpacity(phase);
                try { moduleRow(g, index, x + 1, rowY, w - 2); }
                finally { popOpacity(opacity); }
                ordinal++;
            }
            endRegion(g);
        }
        BOTTOM = Math.min(H - 38, y + h);
        if (count == 0) {
            text(g, font, "No modules found", x + s(10), y + PANEL_HEADER + s(8), CONTROL_MUTED);
            text(g, font, enabledOnly ? "Try disabling Enabled only." : "Try another name.",
                    x + s(10), y + PANEL_HEADER + s(26), DIM);
        }
    }

    private void moduleRow(GuiGraphics g, int index, int x, int y, int w) {
        boolean hovered = colorEditor == null && inside(x, y, w, ROW) && mouseY >= TOP && mouseY < BOTTOM;
        if (hovered) hoveredModule = index;
        double hover = animate("tile" + index, hovered || selectedModule == index ? 1 : 0);
        if (selectedModule == index) {
            round(g, x, y, w, ROW, 4, alpha(LIME, .12));
            round(g, x, y + s(4), s(2), ROW - s(8), 1, LIME);
        } else if (hover > .05) {
            round(g, x, y, w, ROW, 4, alpha(0xFFFFFF, .04 * hover));
        }
        text(g, font, ellipsize(name(index), w - s(64)), x + s(9), y + s(4), TEXT);
        double position = animate("tileEnabled" + index, enabled(index) ? 1 : 0);
        int toggleX = x + w - s(38), toggleY = y + s(6);
        round(g, toggleX, toggleY, s(30), s(14), s(7), blend(0xFF3A332C, SAGE, position));
        round(g, toggleX + s(2) + (float) (position * s(16)), toggleY + s(2), s(10), s(10), s(5),
                blend(0xFF8C8478, 0xFF1A1613, position));
        hit("enable" + index, x + w - s(42), y, s(36), ROW, () -> toggleEnabled(index));
        hit("module" + index, x, y, w - s(46), ROW, () -> selectModule(index), () -> selectModule(index));
        line(g, x + s(9), y + ROW - 1, x + w - s(9), y + ROW - 1, alpha(0xFFFFFF, .05));
    }

    private void selectModule(int index) {
        commitBasesFound();
        if (!commitTimerDuration()) cancelTimerDuration();
        if (selectedModule != index || previewModule != index) {
            detailProgress = 0;
            detailScroll = detailScrollTarget = 0;
        }
        selectedModule = previewModule = index;
        dragging = null;
        keyboardFocus = null;
    }

    // The reference's Settings card: header, filter hints, empty state or live module settings.
    private void drawDetails(GuiGraphics g) {
        // The card keeps the workspace height: a short or dragged module panel must not shrink it.
        int x = detailX, y = panelY, w = detailW, h = Math.max(PANEL_HEADER + s(60), H - 38 - y);
        surface(g, x, y, w, h, corner(6), alpha(config.clickGuiStyle.panelsColor, Math.max(.85, config.clickGuiStyle.panelsOpacity)), 0.94f);
        outline(g, x, y, w, h, corner(6), BORDER);
        round(g, x, y, w, PANEL_HEADER, corner(6), alpha(0xFFFFFF, .035));
        line(g, x + 1, y + PANEL_HEADER, x + w - 1, y + PANEL_HEADER, BORDER);
        text(g, font, "Settings", x + s(10), y + s(7), TEXT);
        text(g, font, "-", x + w - s(20), y + s(7), MUTED);
        int top = y + PANEL_HEADER + s(8);
        rowX = x + s(12);
        rowW = w - s(24);
        rowPrefix = "";
        if (previewModule < 0) {
            smallText(g, font, "filter settings", rowX, top + s(6), DIM);
            smallText(g, font, "enter .jumps | esc clears", rowX, top + s(24), DIM);
            settingsCursor = top + s(44);
            settingToggle(g, "enabledOnly", "Enabled only", 0, () -> enabledOnly, () -> {
                enabledOnly = !enabledOnly;
                contentProgress = 0;
            });
            text(g, font, "Nothing selected", rowX, top + s(104), TEXT);
            WorkspacePaint.wrapped(g, font, "Click a module row to edit it here.", rowX, top + s(128), w - s(24), CONTROL_MUTED);
            button(g, "resetAllModules", "Reset all modules", rowX, top + s(164), w - s(24), s(30),
                    () -> change(this::disableAllModules));
            detailTop = top;
            detailBottom = y + h - s(10);
            return;
        }
        int index = previewModule;
        smallText(g, font, moduleCategory(index) + "  /  " + (enabled(index) ? "on" : "off"),
                x + s(12), top + s(4), enabled(index) ? SAGE : CONTROL_MUTED);
        line(g, x + s(12), top + s(26), x + w - s(12), top + s(26), BORDER);
        double opacity = pushOpacity(Math.max(.03, easeOut(detailProgress)));
        try {
            int rise = (int) ((1 - easeOut(detailProgress)) * 6);
            WorkspacePaint.title(g, font, ellipsize(name(index), w - s(24)), x + s(12), top + s(30) + rise, TEXT);
            int descriptionH = WorkspacePaint.wrapped(g, font, description(index), x + s(12), top + s(58), w - s(24), CONTROL_MUTED);
            detailTop = top + s(72) + descriptionH;
            detailBottom = y + h - s(10);
            if (index != selectedModule) {
                button(g, "configureModule", "Configure module", x + s(12), detailTop, w - s(24), s(30), () -> selectModule(index));
                return;
            }
            clampDetailScroll();
            beginRegion(g, x + 1, detailTop, w - 2, detailBottom - detailTop);
            rowX = x + s(12);
            rowW = w - s(24);
            rowPrefix = "m" + index + ".";
            settingsCursor = detailTop + s(6) - (int) detailScroll;
            button(g, "detailEnable", index == 3 ? "Open AutoBuilder" : enabled(index) ? "Disable module" : "Enable module",
                    rowX, settingsCursor, rowW, s(30), () -> toggleEnabled(index));
            settingsCursor += s(46);
            drawModuleSettings(g, index);
            section(g, "Keybind", 0);
            keybindButton(g, index, rowX, settingsCursor, rowW, s(30));
            settingsCursor += s(46);
            section(g, "Configuration", 0);
            settingToggle(g, "favorite", "Favorite", 0, () -> favorite(index), () -> toggleFavorite(index));
            // Preserve the existing binding/favorite control identities for keyboard navigation.
            Hit favoriteHit = hits.isEmpty() ? null : hits.getLast();
            if (favoriteHit != null && favoriteHit.id.equals(rowPrefix + "favorite")) {
                hits.set(hits.size() - 1, new Hit("favorite" + index, favoriteHit.x, favoriteHit.y,
                        favoriteHit.w, favoriteHit.h, favoriteHit.action, null, null, false, null));
            }
            detailContentHeight = settingsCursor + s(20) - detailTop + (int) detailScroll;
            endRegion(g);
            clampDetailScroll();
            drawDetailScrollbar(g);
        } finally { popOpacity(opacity); }
    }

    private int s(float size) { return Math.round(size * fontScale); }

    private float corner(float size) { return (float) (size * config.clickGuiStyle.rounding / 10); }

    private boolean matches(int index) {
        if (enabledOnly && !enabled(index)) return false;
        if ((tab == 0 && (index == 3 || index == 6 || index == 16 || index == 17 || index >= 7 && index <= 9))
                || (tab == 3 && index != 3 && index != 6 && index != 16 && index != 17) || (tab == 4 && (index < 7 || index > 9))) return false;
        if (tab == 1 && !favorite(index)) return false;
        String words = switch (index) {
            case 2 -> "freecam free camera fly perspective spectator";
            case 4 -> "base finder basefinder chunk finder chunkfinder geode amethyst activity kelp cave vines bamboo cocoa bee nest";
            case 5 -> "fullbright full bright brightness gamma night dark lighting";
            case 6 -> "fly flight vanilla singleplayer single player multiplayer multi player lan server movement creative";
            case 7 -> "progress bar progressbar streaming stream overlay hud hexagon milestone overworld grass nether netherrack end portal";
            case 8 -> "name hider namehider hide username account privacy streamer streaming sidebar scoreboard";
            case 9 -> "hotbar hot bar blur items inventory privacy streamer streaming hud";
            case 11 -> "light debug detector artificial underground denoise lighting";
            case 10 -> "amethyst scanner bypass geode anti-xray palette light anbs crystals";
            case 12 -> "sound detector sounddetector audio player activity alarm warning chest piston machine machinery";
            case 13 -> "blockesp block esp ore ores seed predictor prediction deepslate emerald coal rare";
            case 14 -> "staff detector staffdetector moderator admin spectator invisible vanish presence roster";
            case 15 -> "performance fps boost optimizer optimize sodium culling particles render distance lag stutter frame";
            case 16 -> "crystal aura end crystal pvp obsidian bedrock detonate explode combat";
            case 17 -> "auto totem totem of undying offhand survival revive";
            default -> "autobuilder auto builder schematic litematic building materials navigation";
        };
        return words.contains(query.toLowerCase(Locale.ROOT).trim());
    }

    private void drawModuleSettings(GuiGraphics g, int index) {
        if (index == 16) drawCrystalAuraSettings(g);
        else if (index == 17) drawAutoTotemSettings(g);
        else if (index == 15) drawPerfSettings(g);
        else if (index == 14) drawStaffDetectorSettings(g);
        else if (index == 13) drawBlockEspSettings(g);
        else if (index == 12) drawSoundDetectorSettings(g);
        else if (index == 11) drawLightDebugSettings(g);
        else if (index == 10) drawAmethystSettings(g);
        else if (index == 9) drawHotbarSettings(g, 0);
        else if (index == 8) drawNameHiderSettings(g, 0);
        else if (index == 7) drawProgressBarSettings(g, 0);
        else if (index == 6) drawFlySettings(g, 0);
        else if (index == 5) drawFullbrightSettings(g, 0);
        else if (index == 4) drawChunkFinderSettings(g, 0);
        else if (index == 3) drawAutoBuilderSettings(g, 0);
        else if (index == 2) drawFreecamSettings(g, 0);
    }

    private void help(GuiGraphics g, String value) {
        settingsCursor += s(6);
        settingsCursor += WorkspacePaint.wrapped(g, font, value, rowX, settingsCursor, rowW, CONTROL_MUTED) + s(12);
    }

    private void clampDetailScroll() {
        int max = Math.max(0, detailContentHeight - (detailBottom - detailTop));
        detailScroll = Math.clamp(detailScroll, 0, max);
        detailScrollTarget = Math.clamp(detailScrollTarget, 0, max);
    }

    private void beginRegion(GuiGraphics g, int x, int y, int w, int h) {
        g.enableScissor(x, y, x + w, y + Math.max(0, h));
        collectingClip = true;
        clipLeft = x;
        clipRight = x + w;
        clipTop = y;
        clipBottom = y + Math.max(0, h);
    }

    private void endRegion(GuiGraphics g) {
        collectingClip = false;
        g.disableScissor();
    }

    private void drawDetailScrollbar(GuiGraphics g) {
        scrollbar(g, "detailScrollbar", detailX + detailW - 8, detailTop, detailBottom - detailTop,
                detailContentHeight, detailScroll, value -> detailScroll = detailScrollTarget = value);
    }

    private void scrollbar(GuiGraphics g, String id, int x, int y, int viewHeight, int total, double position, DoubleConsumer move) {
        int max = Math.max(0, total - viewHeight);
        if (max <= 0 || viewHeight <= 0) return;
        int thumbHeight = Math.max(s(22), viewHeight * viewHeight / total);
        int thumbY = y + (int) (position / max * (viewHeight - thumbHeight));
        round(g, x, thumbY, Math.max(2, s(3)), thumbHeight, s(2), 0x50FFFFFF);
        dragHit(id, x - 3, y, 8, viewHeight,
                value -> move.accept(Math.clamp(value, 0, 1) * max), true);
    }

    private void drawModeMenu(GuiGraphics g) {
        hits.clear();
        int rowH = s(32), h = rowH * 3;
        int y = Math.clamp(modeY, 82, H - 42 - h);
        shadow(g, modeX, y, modeW, h, s(7), 0x80000000);
        surface(g, modeX, y, modeW, h, s(7), CONTROL, 0.9f);
        outline(g, modeX, y, modeW, h, s(7), 0x30FFFFFF);
        if (scannerMethodMenu) {
            var methods = selectedModule == 10 ? dev.donut.client.config.AmethystSettings.METHODS : dev.donut.client.config.ChunkFinderSettings.METHODS;
            for (int i = 0; i < methods.size(); i++) {
                String method = methods.get(i);
                int top = y + i * rowH;
                if (inside(modeX, top, modeW, rowH)) round(g, modeX, top, modeW, rowH, s(5), CONTROL_HOVER);
                text(g, font, method, modeX + s(10), top + s(8), CONTROL_TEXT);
                hit("m" + selectedModule + ".method" + i, modeX, top, modeW, rowH,
                        () -> { change(() -> { if (selectedModule == 10) config.amethyst.method = method; else config.chunkFinder.method = method; }); scannerMethodMenu = false; });
            }
            return;
        }
    }

    private void button(GuiGraphics g, String id, String label, int x, int y, int w, int h, Runnable action) {
        double hover = animate("button" + id, inside(x, y, w, h) ? 1 : 0);
        surface(g, x, y, w, h, s(8), blend(CONTROL, CONTROL_HOVER, hover), 0.8f);
        if (hover > .02) outline(g, x, y, w, h, s(8), alpha(BRAND, .30 * hover));
        round(g, x + s(1), y + s(7), s(2), h - s(14), s(1), alpha(config.accentColor, .45 + hover * .5));
        String shown = ellipsize(label, w - s(18));
        text(g, font, shown, x + (w - WorkspacePaint.width(font, shown)) / 2, y + (h - s(16)) / 2, CONTROL_TEXT);
        hit(id, x, y, w, h, action);
    }

    private void drawHudWorkspace(GuiGraphics g) {
        detailW = settingsWidth();
        detailX = W - detailW - 14;
        int y0 = panelY, previewW = detailX - 26, pad = s(14), h = BOTTOM - y0;
        surface(g, 14, y0, previewW, h, corner(6), alpha(config.clickGuiStyle.cardsColor, .92), 0.9f);
        outline(g, 14, y0, previewW, h, corner(6), BORDER);
        round(g, 14, y0, previewW, PANEL_HEADER, corner(6), alpha(0xFFFFFF, .035));
        line(g, 15, y0 + PANEL_HEADER, 13 + previewW, y0 + PANEL_HEADER, BORDER);
        text(g, font, "HUD elements", 14 + s(10), y0 + s(7), TEXT);
        surface(g, detailX, y0, detailW, h, corner(6), alpha(config.clickGuiStyle.panelsColor, .94), 0.94f);
        outline(g, detailX, y0, detailW, h, corner(6), BORDER);
        round(g, detailX, y0, detailW, PANEL_HEADER, corner(6), alpha(0xFFFFFF, .035));
        line(g, detailX + 1, y0 + PANEL_HEADER, detailX + detailW - 1, y0 + PANEL_HEADER, BORDER);
        text(g, font, "HUD settings", detailX + s(10), y0 + s(7), TEXT);
        int cardW = previewW - pad * 2, y = y0 + PANEL_HEADER + s(12);
        int[] modules = {7, 9};
        for (int module : modules) {
            surface(g, 14 + pad, y, cardW, s(78), corner(5), alpha(0xFFFFFF, .035), 0.84f);
            outline(g, 14 + pad, y, cardW, s(78), corner(5), BORDER);
            round(g, 14 + pad + s(6), y + s(14), s(2), s(50), 1, alpha(LIME, .8));
            text(g, font, name(module), 14 + pad * 2, y + s(14), CONTROL_TEXT);
            smallText(g, font, ellipsize(description(module), cardW - pad * 2), 14 + pad * 2, y + s(42), CONTROL_MUTED);
            hit("hudModule" + module, 14 + pad, y, cardW, s(78), () -> { switchTab(4); selectModule(module); });
            y += s(88);
        }
        detailTop = y0 + PANEL_HEADER + s(8);
        detailBottom = y0 + h - pad;
        clampDetailScroll();
        beginRegion(g, detailX + pad, detailTop, detailW - pad * 2, detailBottom - detailTop);
        rowX = detailX + pad;
        rowW = detailW - pad * 2;
        rowPrefix = "";
        settingsCursor = detailTop - (int) detailScroll;
        section(g, "General settings", 0);
        settingToggle(g, "hud", "Array list", 0, () -> config.showHud, () -> config.showHud = !config.showHud);
        section(g, "Progress bar", 0);
        settingToggle(g, "hudProgress", "Show progress bar", 0, () -> config.progressBar.enabled, () -> config.progressBar.enabled = !config.progressBar.enabled);
        button(g, "hudMoveOverlay", "Edit position & size", rowX, settingsCursor, rowW, s(34), () -> {
            flush(); minecraft.setScreen(new ProgressBarEditorScreen(this, config, save));
        });
        settingsCursor += s(48);
        help(g, "Drag the progress overlay in the editor to choose its position.");
        detailContentHeight = settingsCursor + s(20) - detailTop + (int) detailScroll;
        endRegion(g);
        drawDetailScrollbar(g);
    }

    private void surface(GuiGraphics g, float x, float y, float w, float h, float radius, int tint, float frost) {
        if (config.clickGuiStyle.liquidGlass) GlassPanel.draw(g, x, y, w, h, radius, withOpacity(tint), frost);
        else UiPaint.round(g, x, y, w, h, radius, tint);
    }

    private int chromeBorder() { return config.clickGuiStyle.liquidGlass ? 0x26FFFFFF : BORDER; }

    private double easeOut(double value) { return 1 - Math.pow(1 - Math.clamp(value, 0, 1), 3); }

    private String description(int index) {
        return switch (index) {
            case 2 -> "Explore freely with a detached camera";
            case 3 -> "Preview schematics and automate building";
            case 4 -> "Inspect objects, growth formations and light clues";
            case 5 -> "Keep dark places bright and clear";
            case 7 -> "Three manual milestones for your stream";
            case 8 -> "Hide your username in the sidebar scoreboard";
            case 9 -> "Adjust hotbar blur to obscure items";
            case 10 -> "Find amethyst from palette and lighting clues";
            case 11 -> "Highlight underground artificial light";
            case 12 -> "Warn about nearby interactions, players and machinery";
            case 13 -> "Predict deepslate emerald and coal from your world seed";
            case 14 -> "Observe known staff and possible hidden presence";
            case 15 -> "Trim frame cost with adaptive distances and culling";
            default -> "Move through your world with vanilla flight";
        };
    }

    private void moduleIcon(GuiGraphics g, int index, int x, int y, int tint) {
        if (index == 14) {
            outline(g, x, y + 4, 18, 10, 5, tint);
            outline(g, x + 7, y + 7, 4, 4, 2, tint);
        } else if (index == 12) {
            outline(g,x,y+6,5,7,1,tint);
            line(g,x+5,y+6,x+10,y+2,tint);line(g,x+10,y+2,x+10,y+17,tint);line(g,x+10,y+17,x+5,y+13,tint);
            line(g,x+13,y+5,x+17,y+8,tint);line(g,x+17,y+8,x+13,y+13,tint);
        } else if (index == 2) camera(g, x, y, tint);
        else if (index == 3 || index == 4 || index == 13) cube(g, x, y, 12, tint, .85, .14);
        else if (index == 5) {
            outline(g, x + 4, y + 4, 9, 9, 4, tint);
            line(g, x + 8, y, x + 8, y + 2, tint);
            line(g, x + 8, y + 15, x + 8, y + 17, tint);
            line(g, x, y + 8, x + 2, y + 8, tint);
            line(g, x + 15, y + 8, x + 17, y + 8, tint);
        } else if (index == 9) {
            outline(g, x - 1, y + 5, 19, 10, 2, tint);
            for (int slot = 0; slot < 3; slot++) {
                round(g, x + 2 + slot * 5, y + 8, 3, 4, 1, tint);
            }
            line(g, x + 1, y + 17, x + 16, y + 1, tint);
        } else if (index == 8) {
            outline(g, x, y + 4, 17, 10, 5, tint);
            outline(g, x + 6, y + 7, 5, 5, 2, tint);
            line(g, x + 1, y + 17, x + 16, y + 1, tint);
        } else if (index == 7) {
            line(g, x + 8, y, x + 16, y + 4, tint);
            line(g, x + 16, y + 4, x + 16, y + 13, tint);
            line(g, x + 16, y + 13, x + 8, y + 17, tint);
            line(g, x + 8, y + 17, x, y + 13, tint);
            line(g, x, y + 13, x, y + 4, tint);
            line(g, x, y + 4, x + 8, y, tint);
        } else {
            line(g, x + 1, y + 14, x + 8, y + 3, tint);
            line(g, x + 8, y + 3, x + 16, y + 14, tint);
            line(g, x + 8, y + 3, x + 8, y + 17, tint);
        }
    }

    private boolean enabled(int index) { return index == 17 ? config.autoTotem.enabled : index == 16 ? config.crystalAura.enabled : index == 15 ? config.perf.enabled : index == 14 ? config.staffDetector.enabled : index == 13 ? config.blockEsp.enabled : index == 12 ? config.soundDetector.enabled : index == 11 ? config.lightDebug.enabled : index == 10 ? config.amethyst.enabled : index == 9 ? config.hotbar.enabled : index == 8 ? config.nameHider.enabled : index == 7 ? config.progressBar.enabled : index == 6 ? FlyController.enabled() : index == 5 ? config.fullbright.enabled : index == 4 ? config.chunkFinder.enabled : index == 3 ? AutoBuilderController.get().isRunning() : index == 2 ? config.freecam.enabled : false; }
    private boolean favorite(int index) { return index == 17 ? config.autoTotem.favorite : index == 16 ? config.crystalAura.favorite : index == 15 ? config.perf.favorite : index == 14 ? config.staffDetector.favorite : index == 13 ? config.blockEsp.favorite : index == 12 ? config.soundDetector.favorite : index == 11 ? config.lightDebug.favorite : index == 10 ? config.amethyst.favorite : index == 9 ? config.hotbar.favorite : index == 8 ? config.nameHider.favorite : index == 7 ? config.progressBar.favorite : index == 6 ? config.fly.favorite : index == 5 ? config.fullbright.favorite : index == 4 ? config.chunkFinder.favorite : index == 3 ? config.autoBuilder.favorite : index == 2 ? config.freecam.favorite : false; }
    private void toggleFavorite(int index) {
        if (index == 17) config.autoTotem.favorite = !config.autoTotem.favorite;
        else if (index == 16) config.crystalAura.favorite = !config.crystalAura.favorite;
        else if (index == 15) config.perf.favorite = !config.perf.favorite;
        else if (index == 14) config.staffDetector.favorite = !config.staffDetector.favorite;
        else if (index == 13) config.blockEsp.favorite = !config.blockEsp.favorite;
        else if (index == 12) config.soundDetector.favorite = !config.soundDetector.favorite;
        else if (index == 11) config.lightDebug.favorite = !config.lightDebug.favorite;
        else if (index == 10) config.amethyst.favorite = !config.amethyst.favorite;
        else if (index == 9) config.hotbar.favorite = !config.hotbar.favorite;
        else if (index == 8) config.nameHider.favorite = !config.nameHider.favorite;
        else if (index == 7) config.progressBar.favorite = !config.progressBar.favorite;
        else if (index == 6) config.fly.favorite = !config.fly.favorite;
        else if (index == 5) config.fullbright.favorite = !config.fullbright.favorite;
        else if (index == 4) config.chunkFinder.favorite = !config.chunkFinder.favorite;
        else if (index == 3) config.autoBuilder.favorite = !config.autoBuilder.favorite;
        else if (index == 2) config.freecam.favorite = !config.freecam.favorite;
        if (tab == 1) contentProgress = 0;
    }
    private void toggleEnabled(int index) {
        if (index == 17) {
            change(() -> config.autoTotem.enabled = !config.autoTotem.enabled);
        } else if (index == 16) {
            change(() -> config.crystalAura.enabled = !config.crystalAura.enabled);
        } else if (index == 15) {
            PerformanceController controller = PerformanceController.get();
            if (controller != null) controller.setEnabled(!config.perf.enabled);
            else config.perf.enabled = !config.perf.enabled;
            flush();
        } else if (index == 14) {
            change(() -> config.staffDetector.enabled = !config.staffDetector.enabled);
        } else if (index == 13) {
            change(() -> config.blockEsp.enabled = !config.blockEsp.enabled);
        } else if (index == 12) {
            change(() -> config.soundDetector.enabled = !config.soundDetector.enabled);
        } else if (index == 11) {
            change(() -> config.lightDebug.enabled = !config.lightDebug.enabled);
        } else if (index == 10) {
            change(() -> config.amethyst.enabled = !config.amethyst.enabled);
        } else if (index == 9) {
            change(() -> config.hotbar.enabled = !config.hotbar.enabled);
        } else if (index == 8) {
            change(() -> config.nameHider.enabled = !config.nameHider.enabled);
        } else if (index == 7) {
            change(() -> config.progressBar.enabled = !config.progressBar.enabled);
        } else if (index == 6) {
            FlyController controller = FlyController.getInstance();
            if (controller != null) controller.setEnabled(!FlyController.enabled());
        } else if (index == 5) {
            change(() -> config.fullbright.enabled = !config.fullbright.enabled);
        } else if (index == 4) {
            change(() -> config.chunkFinder.enabled = !config.chunkFinder.enabled);
        } else if (index == 3) {
            if (AutoBuilderController.get().isRunning()) AutoBuilderController.get().pause();
            flush();
            minecraft.setScreen(new AutoBuilderScreen(this, config, save));
        } else if (index == 2) {
            if (config.freecam.enabled || canUseFreecam()) config.freecam.enabled = !config.freecam.enabled;
        }
    }
    private String name(int index) {
        return switch (index) { case 2 -> "Freecam"; case 4 -> "Base Finder"; case 5 -> "Fullbright"; case 6 -> "Fly"; case 7 -> "Progress Bar"; case 8 -> "Name Hider"; case 9 -> "Hotbar"; case 10 -> "Amethyst Scanner"; case 11 -> "Light Debug"; case 12 -> "Sound Detector"; case 13 -> "BlockESP"; case 14 -> "Staff Detector"; case 15 -> "Performance"; case 16 -> "Crystal Aura"; case 17 -> "Auto Totem"; default -> "AutoBuilder"; };
    }

    private void drawCrystalAuraSettings(GuiGraphics g) {
        var value = config.crystalAura;
        section(g, "Crystal Aura", 0);
        help(g, value.enabled
                ? "Running: hits the nearest player, then places and detonates end crystals beside them."
                : "Off. Turn it on to hit, place and detonate crystals automatically.");
        slider(g, "crystalRange", "Target range", 0, () -> value.range,
                next -> value.range = (int) next, 2, 10, 1, " blocks");
        settingToggle(g, "crystalMelee", "Hit target first", 0,
                () -> value.melee, () -> value.melee = !value.melee);
        help(g, "One charged swing with the best sword or axe in your hotbar before the crystals start.");
        settingToggle(g, "crystalSteady", "Steady aim", 0,
                () -> value.steadyAim, () -> value.steadyAim = !value.steadyAim);
        help(g, "Camera only: clicks always go out at the exact face angle. On, the view glides over to the block at the frame rate; off, it snaps there.");
        section(g, "Placement", 0);
        settingToggle(g, "crystalFeet", "Crystal on your block", 0,
                () -> value.feetLevel, () -> value.feetLevel = !value.feetLevel);
        help(g, "Prefers a base on your own feet level, closest to you, so the crystal lands on the block you stand on or right beside it.");
        settingToggle(g, "crystalObsidian", "Place obsidian", 0,
                () -> value.placeObsidian, () -> value.placeObsidian = !value.placeObsidian);
        help(g, "Reuses obsidian or bedrock already in reach and places obsidian from your inventory when there is none.");
        slider(g, "crystalPlace", "Place delay", 0, () -> value.placeDelay,
                next -> value.placeDelay = (int) next, 0, 20, 1, " ticks");
        slider(g, "crystalBreak", "Break delay", 0, () -> value.breakDelay,
                next -> value.breakDelay = (int) next, 0, 20, 1, " ticks");
        help(g, "Zero places and breaks as fast as the server accepts it.");
        section(g, "Damage", 0);
        slider(g, "crystalMinDamage", "Min target damage", 0, () -> value.minTargetDamage,
                next -> value.minTargetDamage = next, 0, 20, 1, " hp");
        slider(g, "crystalMaxSelfDamage", "Max self damage", 0, () -> value.maxSelfDamage,
                next -> value.maxSelfDamage = next, 0, 20, 1, " hp");
        slider(g, "crystalSelfMargin", "Self margin", 0, () -> value.selfMargin,
                next -> value.selfMargin = next, 0, 10, 1, " hp");
        help(g, "Every base is scored by the damage its blast would really do through armour, and the best one is used. A crystal that would hurt you more than the limit, could kill you, or does not beat what it costs you is skipped.");
        settingToggle(g, "crystalPredict", "Predict movement", 0,
                () -> value.predict, () -> value.predict = !value.predict);
        slider(g, "crystalPredictTicks", "Predict ticks", 0, () -> value.predictTicks,
                next -> value.predictTicks = (int) next, 0, 4, 1, " ticks");
        settingToggle(g, "crystalFacePlace", "Face place", 0,
                () -> value.facePlace, () -> value.facePlace = !value.facePlace);
        slider(g, "crystalFaceHp", "Face place below", 0, () -> value.facePlaceHp,
                next -> value.facePlaceHp = (int) next, 1, 20, 1, " hp");
        help(g, "The target is scored where they will be a few ticks from now, so the crystal meets them. Face place keeps weak crystals going on a low target instead of waiting for a perfect one.");
        section(g, "Closing distance", 0);
        settingToggle(g, "crystalChase", "Walk to target", 0,
                () -> value.chase, () -> value.chase = !value.chase);
        help(g, "Paths over the ground to the target when it is out of reach, stepping and jumping around what is in the way, and stops just inside crystal range.");
        slider(g, "crystalChaseRange", "Walk range", 0, () -> value.chaseRange,
                next -> value.chaseRange = (int) next, 4, 48, 2, " blocks");
        settingToggle(g, "crystalPearl", "Ender pearl chase", 0,
                () -> value.pearl, () -> value.pearl = !value.pearl);
        help(g, "When the target is outside crystal range, plans the pearl arc that lands closest to them and throws one, then keeps placing crystals from there. Skipped when the throw would not gain ground.");
        slider(g, "crystalPearlRange", "Pearl range", 0, () -> value.pearlRange,
                next -> value.pearlRange = (int) next, 10, 64, 2, " blocks");
        section(g, "Safety", 0);
        settingToggle(g, "crystalSafe", "Safe crystal mode", 0,
                () -> value.safeMode, () -> value.safeMode = !value.safeMode);
        slider(g, "crystalMinHealth", "Totem below health", 0, () -> value.minHealth,
                next -> value.minHealth = (int) next, 0, 20, 1, " hp");
        help(g, "Safe mode never detonates a crystal that would cost more than it deals, would be lethal, or would fire while below this health without a totem in your offhand.");
        help(g, "Needs end crystals in your inventory: they are moved into the hotbar for you. It pauses while a menu is open, in Freecam, or while AutoBuilder is running.");
    }

    private void drawAutoTotemSettings(GuiGraphics g) {
        var value = config.autoTotem;
        section(g, "Auto Totem", 0);
        help(g, value.enabled ? "Running: a Totem of Undying goes to your offhand the moment it is needed."
                : "Off. Turn it on to keep a totem in your offhand.");
        button(g, "m17.mode", "Swap method: " + (value.mode == dev.donut.client.config.AutoTotemSettings.Mode.HOTBAR
                        ? "Hotbar" : "Silent inventory"),
                rowX, settingsCursor, rowW, s(32), () -> change(() -> value.mode =
                        value.mode == dev.donut.client.config.AutoTotemSettings.Mode.HOTBAR
                                ? dev.donut.client.config.AutoTotemSettings.Mode.INVENTORY
                                : dev.donut.client.config.AutoTotemSettings.Mode.HOTBAR));
        settingsCursor += s(42);
        help(g, "Silent inventory swaps through the inventory menu without opening a screen. Hotbar selects the totem slot and swaps it with the offhand.");
        slider(g, "totemSwap", "Swap delay", 0, () -> value.swapDelay,
                next -> value.swapDelay = (int) next, 0, 10, 1, " ticks");
        slider(g, "totemReturn", "Return delay", 0, () -> value.switchBackDelay,
                next -> value.switchBackDelay = (int) next, 0, 10, 1, " ticks");
        slider(g, "totemRetry", "Retry delay", 0, () -> value.retryDelay,
                next -> value.retryDelay = (int) next, 1, 20, 1, " ticks");
        help(g, "Only works with a closed menu; Freecam and AutoBuilder pause it.");
    }

    private void drawPerfSettings(GuiGraphics g) {
        var value = config.perf;
        section(g, "Adaptive frame budget", 0);
        settingToggle(g, "adaptiveRange", "Adaptive render distance", 0,
                () -> value.adaptiveRenderDistance, () -> value.adaptiveRenderDistance = !value.adaptiveRenderDistance);
        slider(g, "targetFps", "Target FPS", 0, () -> value.targetFps,
                next -> value.targetFps = (int) next, 30, 480, 10, "");
        slider(g, "minRange", "Minimum distance", 0, () -> value.minRenderDistance,
                next -> value.minRenderDistance = (int) next, 2, 16, 1, " chunks");
        slider(g, "maxRange", "Maximum distance", 0, () -> value.maxRenderDistance,
                next -> value.maxRenderDistance = (int) next, 4, 32, 1, " chunks");
        help(g, "Off by default: every step re-culls the loaded view, which looks like chunks reloading. When enabled it moves one chunk at a time, at most every five seconds, and never climbs above your own video setting.");
        section(g, "Culling", 0);
        settingToggle(g, "entityCulling", "Entity distance culling", 0, () -> value.entityCulling,
                () -> value.entityCulling = !value.entityCulling);
        slider(g, "entityDistance", "Entity distance", 0, () -> value.entityDistance,
                next -> value.entityDistance = (int) next, 16, 256, 8, " blocks");
        settingToggle(g, "particleBurst", "Particle burst limiter", 0, () -> value.particleCulling,
                () -> value.particleCulling = !value.particleCulling);
        slider(g, "particleBudget", "Particle budget", 0, () -> value.particleBudget,
                next -> value.particleBudget = (int) next, 100, 4000, 100, "");
        help(g, "Stops queueing new particles once a tick's burst passes the budget, so rain and farms stop eating frames.");
        section(g, "Expensive effects", 0);
        settingToggle(g, "perfClouds", "Hide clouds", 0, () -> value.disableClouds,
                () -> value.disableClouds = !value.disableClouds);
        settingToggle(g, "perfShadows", "Hide entity shadows", 0, () -> value.disableEntityShadows,
                () -> value.disableEntityShadows = !value.disableEntityShadows);
        settingToggle(g, "perfAo", "Disable ambient occlusion", 0, () -> value.disableAmbientOcclusion,
                () -> value.disableAmbientOcclusion = !value.disableAmbientOcclusion);
        help(g, "Every video option here is written back from your own settings when the module is turned off.");
        section(g, "Status", 0);
        PerformanceController controller = PerformanceController.get();
        help(g, controller == null ? "Waiting for the game to finish loading." : controller.status());
        help(g, "Taco trims work the vanilla client already does. A Sodium-style chunk renderer replacement still wins more on terrain.");
    }

    private void drawHotbarSettings(GuiGraphics g, int ignored) {
        section(g, "Hotbar privacy", 0);
        settingToggle(g, "hideHeldItems", "Hide held items", 0,
                () -> config.hotbar.hideHeldItems, () -> config.hotbar.hideHeldItems = !config.hotbar.hideHeldItems);
        help(g, "Show empty hands in first person and on your local avatar. Item use stays normal.");
        help(g, "Local display only. Other players still see your real equipment.");
        slider(g, "blurAmount", "Blur amount", 0, () -> config.hotbar.blurPercent,
                value -> config.hotbar.blurPercent = (int) Math.round(value), 0, dev.donut.client.config.HotbarSettings.MAX_BLUR_PERCENT, 1, "%");
        help(g, "Choose 0% for a clear hotbar or 140% for the strongest blur.");
        help(g, "Blurs item names, hotbar items, counts and the offhand slot.");
    }

    private void drawNameHiderSettings(GuiGraphics g, int ignored) {
        section(g, "Sidebar privacy", 0);
        settingToggle(g, "blurScoreboard", "Blur entire scoreboard", 0,
                () -> config.nameHider.blurScoreboard, () -> config.nameHider.blurScoreboard = !config.nameHider.blurScoreboard);
        help(g, config.nameHider.blurScoreboard ? "Blurs the whole sidebar, including every name, title and score."
                : "Hides your username in sidebar titles, rows and scores.");
        help(g, "Disable the module to restore the original scoreboard.");
    }

    private void drawProgressBarSettings(GuiGraphics g, int ignored) {
        section(g, "Overlay style", 0);
        slider(g, "overlayScale", "Overlay size", 0, () -> config.progressBar.scale,
                value -> config.progressBar.scale = value,
                ProgressBarSettings.MIN_SCALE, ProgressBarSettings.MAX_SCALE, .05, "%");
        settingToggle(g, "shinyOutline", "Shiny outline", 0, () -> config.progressBar.shinyOutline,
                () -> config.progressBar.shinyOutline = !config.progressBar.shinyOutline);
        help(g, "Animated frame on; empty background off.");
        section(g, "Base counter", 0);
        basesFoundRow(g, 0);
        section(g, "Countdowns", 0);
        for (int stage = 0; stage < 3; stage++) timerRow(g, stage, 0);
        help(g, timerError >= 0 ? "Use HH:MM:SS, from 00:00:01 to 99:59:59."
                : "Set HH:MM:SS, for example 01:00:00 for one hour.");
        section(g, "Manual progress", 0);
        String[] labels = {"Overworld", "Nether", "End"};
        for (int i = 0; i < 3; i++) {
            int stage = i + 1;
            settingToggle(g, "stage" + stage, stage + "  " + labels[i], 0,
                    () -> config.progressBar.completedStages >= stage,
                    () -> config.progressBar.completedStages = config.progressBar.completedStages >= stage ? stage - 1 : stage);
        }
        help(g, "Select a milestone; select a marked one to undo it.");
        button(g, "m7.moveOverlay", "Move overlay", rowX, settingsCursor, rowW, s(32), () -> {
            flush();
            minecraft.setScreen(new ProgressBarEditorScreen(this, config, save));
        });
        settingsCursor += s(42);
        button(g, "m7.resetProgress", "Reset progress", rowX, settingsCursor, rowW, s(32),
                () -> change(() -> config.progressBar.completedStages = 0));
        settingsCursor += s(42);
    }

    private void timerRow(GuiGraphics g, int stage, int ignored) {
        String[] names = {"Overworld", "Nether", "End"};
        boolean running = ProgressTimers.isRunning(config, stage);
        long remaining = ProgressTimers.remainingMillis(config, stage);
        int y = settingsCursor;
        text(g, font, names[stage], rowX, y, CONTROL_TEXT);
        right(g, font, ProgressTimers.formattedTime(config, stage), rowX + rowW, y,
                remaining == 0 ? 0xFFFF818A : CONTROL_MUTED);
        y += s(24);
        int x = rowX, durationW = Math.min(s(116), rowW * 38 / 100);
        int gap = s(8), actionW = (rowW - durationW - gap * 2) / 2;
        boolean focused = editingTimer == stage;
        surface(g, x, y, durationW, s(30), s(7), CONTROL, 0.78f);
        outline(g, x, y, durationW, s(30), s(7), alpha(timerError == stage ? 0xFF818A : config.accentColor, focused ? .8 : .15));
        if (focused && replaceTimerDuration) round(g, x + s(6), y + s(4), durationW - s(12), s(21), s(3), alpha(config.accentColor, .25));
        String value = focused ? timerDurationDraft : CountdownDuration.format(config.progressBar.timers[stage].durationSeconds);
        if (focused && !replaceTimerDuration && System.currentTimeMillis() % 1000 < 500) value += "|";
        text(g, font, value, x + s(8), y + s(7), CONTROL_TEXT);
        hit("m7.timerDuration" + stage, x, y, durationW, s(30), () -> {
            editingTimer = stage;
            timerDurationDraft = CountdownDuration.format(config.progressBar.timers[stage].durationSeconds);
            replaceTimerDuration = true;
            timerError = -1;
            keyboardFocus = "m7.timerDuration" + stage;
        });
        String action = running ? "Pause" : remaining == 0 ? "Restart"
                : remaining < config.progressBar.timers[stage].durationSeconds * 1000L ? "Resume" : "Start";
        button(g, "m7.timerStart" + stage, action, x + durationW + gap, y, actionW, s(30), () -> change(() -> {
            if (ProgressTimers.isRunning(config, stage)) ProgressTimers.pause(config, stage);
            else ProgressTimers.start(config, stage);
        }));
        button(g, "m7.timerReset" + stage, "Reset", x + durationW + actionW + gap * 2, y, actionW, s(30),
                () -> change(() -> ProgressTimers.reset(config, stage)));
        settingsCursor += s(74);
    }

    private boolean commitTimerDuration() {
        if (editingTimer < 0) return true;
        var duration = CountdownDuration.parse(timerDurationDraft);
        if (duration.isEmpty()) { timerError = editingTimer; return false; }
        int stage = editingTimer, seconds = duration.getAsInt();
        cancelTimerDuration();
        timerError = -1;
        if (config.progressBar.timers[stage].durationSeconds != seconds) {
            change(() -> ProgressTimers.setDurationSeconds(config, stage, seconds));
        }
        return true;
    }

    private void cancelTimerDuration() {
        editingTimer = -1;
        timerDurationDraft = null;
        replaceTimerDuration = false;
    }

    private void basesFoundRow(GuiGraphics g, int ignored) {
        int y = settingsCursor;
        text(g, font, "Bases found", rowX, y, CONTROL_TEXT);
        y += s(24);
        int side = s(30), gap = s(8), valueX = rowX + side + gap, valueW = rowW - 2 * (side + gap);
        for (int direction : new int[] {-1, 1}) {
            int x = direction < 0 ? rowX : rowX + rowW - side;
            button(g, "m7.basesFound" + (direction < 0 ? "Minus" : "Plus"), direction < 0 ? "-" : "+",
                    x, y, side, side, () -> change(() -> config.progressBar.basesFound = Math.clamp(
                            config.progressBar.basesFound + direction, 0, ProgressBarSettings.MAX_BASES_FOUND)));
        }
        boolean focused = basesFoundDraft != null;
        surface(g, valueX, y, valueW, side, s(7), CONTROL, 0.78f);
        if (focused) outline(g, valueX, y, valueW, side, s(7), alpha(config.accentColor, .85));
        String shown = focused ? basesFoundDraft : Integer.toString(config.progressBar.basesFound);
        if (focused && replaceBasesFound) round(g, valueX + s(6), y + s(4), valueW - s(12), s(21), s(3), alpha(config.accentColor, .25));
        shown = ellipsize(shown, valueW - s(22));
        if (focused && !replaceBasesFound && System.currentTimeMillis() % 1000 < 500) shown += "|";
        text(g, font, shown, valueX + s(10), y + s(7), CONTROL_TEXT);
        hit("m7.basesFound", valueX, y, valueW, side, () -> {
            basesFoundDraft = Integer.toString(config.progressBar.basesFound);
            replaceBasesFound = true;
            keyboardFocus = "m7.basesFound";
        });
        settingsCursor += s(70);
    }

    private int enteredBasesFound() {
        if (basesFoundDraft == null || basesFoundDraft.isEmpty()) return 0;
        return (int) Math.clamp(Long.parseLong(basesFoundDraft), 0, ProgressBarSettings.MAX_BASES_FOUND);
    }

    private void commitBasesFound() {
        if (basesFoundDraft == null) return;
        int next = enteredBasesFound();
        basesFoundDraft = null;
        replaceBasesFound = false;
        if (config.progressBar.basesFound != next) change(() -> config.progressBar.basesFound = next);
    }

    private void drawFlySettings(GuiGraphics g, int ignored) {
        section(g, "Vanilla flight", 0);
        help(g, "Vanilla flight");
        section(g, "Your controls", 0);
        controlHint(g, "Move", keyName(minecraft.options.keyUp) + " / " + keyName(minecraft.options.keyLeft)
                + " / " + keyName(minecraft.options.keyDown) + " / " + keyName(minecraft.options.keyRight), 0);
        controlHint(g, "Up / down", keyName(minecraft.options.keyJump) + " / " + keyName(minecraft.options.keyShift), 0);
        controlHint(g, "Sprint", keyName(minecraft.options.keySprint), 0);
        help(g, "Server rules may restrict flight.");
    }

    private void drawFullbrightSettings(GuiGraphics g, int ignored) {
        section(g, "Brightness", 0);
        controlHint(g, "Gamma", "1000", 0);
    }

    private void soundButton(GuiGraphics g, String id, String label, Runnable action) {
        button(g,"m12."+id,label,rowX,settingsCursor,rowW,s(32),action);
        settingsCursor+=s(40);
    }

    private void drawSoundDetectorSettings(GuiGraphics g) {
        var value=config.soundDetector;
        section(g,"Detection",0);
        soundButton(g,"preset","Preset: "+value.preset,()->change(()->{
            var presets=dev.donut.client.config.SoundDetectorSettings.PRESETS;
            value.applyPreset(presets.get((presets.indexOf(value.preset)+1)%presets.size()));
        }));
        slider(g,"range","Received-event range",0,()->value.range,next->value.range=next,0,512,1," blocks");
        help(g,"Filters received events only. Villager sounds are normally nearby; block events can reach farther.");
        slider(g,"threshold","Warning threshold",0,()->value.warningThreshold,next->{value.warningThreshold=(int)next;value.criticalThreshold=Math.max(value.criticalThreshold,value.warningThreshold);},1,100,1," points");
        if(value.warningThreshold<100)slider(g,"critical","Critical threshold",0,()->value.criticalThreshold,next->value.criticalThreshold=(int)next,value.warningThreshold,100,1," points");
        else help(g,"Critical threshold: 100 points.");
        settingToggle(g,"playersOnly","Require identified player",0,()->value.playersOnly,()->value.playersOnly=!value.playersOnly);
        settingToggle(g,"self","Filter own actions",0,()->value.suppressSelf,()->value.suppressSelf=!value.suppressSelf);
        settingToggle(g,"probableSelf","Filter probable own actions",0,()->value.suppressProbableSelf,()->value.suppressProbableSelf=!value.suppressProbableSelf);
        settingToggle(g,"nonPlayers","Filter known mobs",0,()->value.ignoreNonPlayers,()->value.ignoreNonPlayers=!value.ignoreNonPlayers);
        settingToggle(g,"clientDerived","Include client-derived sounds",0,()->value.includeClientDerived,()->value.includeClientDerived=!value.includeClientDerived);
        help(g,"An unknown sound never receives a player name based on proximity.");
        section(g,"Sources",0);
        for(String category:dev.donut.client.config.SoundDetectorSettings.CATEGORIES)
            settingToggle(g,"source."+category,SoundSettingsScreen.label(category),0,()->value.categoryEnabled(category),()->value.categories.put(category,!value.categoryEnabled(category)));
        section(g,"Warning delivery",0);
        settingToggle(g,"popup","Warning cards",0,()->value.popup,()->value.popup=!value.popup);
        settingToggle(g,"chime","Local warning chime",0,()->value.chime,()->value.chime=!value.chime);
        settingToggle(g,"chat","Chat notices",0,()->value.chat,()->value.chat=!value.chat);
        settingToggle(g,"markers","World markers",0,()->value.worldMarkers,()->value.worldMarkers=!value.worldMarkers);
        slider(g,"duration","Card duration",0,()->value.durationSeconds,next->value.durationSeconds=next,1,60,1," sec");
        slider(g,"maxCards","Visible cards",0,()->value.maxCards,next->value.maxCards=(int)next,1,5,1,"");
        slider(g,"cooldown","Source cooldown",0,()->value.cooldownSeconds,next->value.cooldownSeconds=next,.1,60,.1," sec");
        settingToggle(g,"menus","Show while in menus",0,()->value.showInMenus,()->value.showInMenus=!value.showInMenus);
        settingToggle(g,"respectHud","Respect global HUD toggle",0,()->value.respectHud,()->value.respectHud=!value.respectHud);
        section(g,"Preview and appearance",0);
        soundButton(g,"previewWarning","Preview warning / move alert",()->{flush();minecraft.setScreen(new SoundAlertEditorScreen(this,config,save,false));});
        soundButton(g,"previewCritical","Preview critical alert",()->{flush();minecraft.setScreen(new SoundAlertEditorScreen(this,config,save,true));});
        slider(g,"scale","Card scale",0,()->value.scale,next->value.scale=next,.5,2,.05,"%");
        slider(g,"opacity","Background opacity",0,()->value.opacity,next->value.opacity=next,.05,1,.01,"%");
        colorRow(g,"Warning accent",0,()->value.warningColor,next->value.warningColor=next);
        colorRow(g,"Critical accent",0,()->value.criticalColor,next->value.criticalColor=next);
        colorRow(g,"Card top",0,()->value.topColor,next->value.topColor=next);
        colorRow(g,"Card bottom",0,()->value.bottomColor,next->value.bottomColor=next);
        slider(g,"volume","Chime volume",0,()->value.volume,next->value.volume=next,0,1,.01,"%");
        soundButton(g,"allSettings","All appearance, audio and behavior controls",()->{flush();minecraft.setScreen(new SoundSettingsScreen(this,config,save));});
        section(g,"Rules, history and profiles",0);
        soundButton(g,"rules","Custom rules / expected areas",()->{flush();minecraft.setScreen(new SoundRulesScreen(this,config,save));});
        soundButton(g,"history","Activity history and evidence",()->{flush();minecraft.setScreen(new SoundHistoryScreen(this,config));});
        soundButton(g,"mute","Mute notifications for 60 seconds",()->{var controller=dev.donut.client.sound.SoundDetectorController.get();if(controller!=null){controller.mute(60);soundStatus="Notifications muted for 60 seconds. Observation continues.";}});
        soundButton(g,"saveProfile","Save current server profile",()->{var controller=dev.donut.client.sound.SoundDetectorController.get();if(controller!=null){controller.saveProfile();save.run();soundStatus="Saved current server preferences.";}});
        soundButton(g,"loadProfile","Load current server profile",()->{var controller=dev.donut.client.sound.SoundDetectorController.get();if(controller!=null){boolean loaded=controller.loadProfile();save.run();soundStatus=loaded?"Loaded this server's saved preferences.":"No saved preferences for this server.";}});
        section(g,"Diagnostics",0);
        soundButton(g,"exportCatalog","Export full block / sound coverage",()->{var controller=dev.donut.client.sound.SoundDetectorController.get();if(controller!=null)try{soundStatus="Exported "+controller.exportCatalog().getFileName();}catch(Exception e){soundStatus="Export failed: "+e.getMessage();}});
        soundButton(g,"advanced","Advanced preferences / import / export",()->{flush();minecraft.setScreen(new SoundSettingsJsonScreen(this,config,save));});
        help(g,soundStatus);
    }

    private void drawStaffDetectorSettings(GuiGraphics g) {
        var value = config.staffDetector;
        section(g, "Staff identity", 0);
        button(g, "m14.roster", "Staff list / evidence", rowX, settingsCursor, rowW, s(34), () -> {
            flush(); minecraft.setScreen(new StaffRosterScreen(this, config, save));
        });
        settingsCursor += s(44);
        help(g, "Add usernames or UUIDs for the current server. Usernames bind to UUIDs when observed.");
        section(g, "Observations", 0);
        settingToggle(g, "spectatorAlerts", "Spectator alerts", 0, () -> value.spectatorAlerts, () -> value.spectatorAlerts = !value.spectatorAlerts);
        settingToggle(g, "invisibilityAlerts", "Invisible nearby alerts", 0, () -> value.invisibilityAlerts, () -> value.invisibilityAlerts = !value.invisibilityAlerts);
        slider(g, "nearbyRange", "Nearby range", 0, () -> value.nearbyRange, next -> value.nearbyRange = (int) next, 8, 256, 1, " blocks");
        settingToggle(g, "completionChecks", "Check /msg completions", 0, () -> value.completionChecks, () -> value.completionChecks = !value.completionChecks);
        help(g, "Sends completion requests only. Repeated tab discrepancies suggest possible hidden presence. Suggestions can be filtered or stale.");
        if (value.completionChecks) {
            slider(g, "completionIntervalSeconds", "Check interval", 0, () -> value.completionIntervalSeconds, next -> value.completionIntervalSeconds = (int) next, 6, 120, 1, "s");
            slider(g, "requiredSamples", "Matching samples", 0, () -> value.requiredSamples, next -> value.requiredSamples = (int) next, 2, 10, 1, "");
        }
        settingToggle(g, "rosterAlerts", "Roster removal alerts", 0, () -> value.rosterAlerts, () -> value.rosterAlerts = !value.rosterAlerts);
        help(g, "Removal hints wait 8 seconds. Logouts, transfers and vanish remain indistinguishable.");
        section(g, "Display", 0);
        settingToggle(g, "showHud", "Presence HUD", 0, () -> value.showHud, () -> value.showHud = !value.showHud);
        settingToggle(g, "chatAlerts", "Chat alerts", 0, () -> value.chatAlerts, () -> value.chatAlerts = !value.chatAlerts);
        slider(g, "maxHudRows", "HUD staff rows", 0, () -> value.maxHudRows, next -> value.maxHudRows = (int) next, 1, 8, 1, "");
        slider(g, "evidenceSeconds", "Hint lifetime", 0, () -> value.evidenceSeconds, next -> value.evidenceSeconds = (int) next, 10, 180, 1, "s");
        slider(g, "alertCooldownSeconds", "Alert cooldown", 0, () -> value.alertCooldownSeconds, next -> value.alertCooldownSeconds = (int) next, 10, 300, 1, "s");
        var controller = dev.donut.client.staff.StaffDetectorController.get();
        help(g, controller != null && controller.uses(config) ? controller.status() : "Hidden presence is unknown. No signal proves someone is watching you.");
    }

    private void drawBlockEspSettings(GuiGraphics g) {
        var value = config.blockEsp;
        section(g, "World seed", 0);
        button(g, "m13.seed", "Edit world seed", rowX, settingsCursor, rowW, s(34), () -> {
            flush(); minecraft.setScreen(new BlockEspSeedScreen(this, config, save));
        });
        settingsCursor += s(44);
        help(g, value.seed + " | Vanilla Java 1.21.11");
        section(g, "Targets", 0);
        settingToggle(g, "emerald", "Deepslate emerald", 0, () -> value.emerald, () -> value.emerald = !value.emerald);
        colorRow(g, "Emerald color", 0, () -> value.emeraldColor, next -> value.emeraldColor = next);
        settingToggle(g, "coal", "Deepslate coal", 0, () -> value.coal, () -> value.coal = !value.coal);
        colorRow(g, "Coal color", 0, () -> value.coalColor, next -> value.coalColor = next);
        section(g, "Display", 0);
        slider(g, "radius", "Prediction radius", 0, () -> value.radius, next -> value.radius = (int) next, 1, 8, 1, " chunks");
        slider(g, "opacity", "Opacity", 0, () -> value.opacity, next -> value.opacity = (int) next, 0, 255, 1, "");
        settingToggle(g, "tracers", "Tracers", 0, () -> value.tracers, () -> value.tracers = !value.tracers);
        settingToggle(g, "showHud", "Coordinates / distance HUD", 0, () -> value.showHud, () -> value.showHud = !value.showHud);
        section(g, "Predictions", 0);
        var controller = dev.donut.client.blockesp.BlockEspController.get();
        help(g, controller == null ? "Enable BlockESP in a world to predict ores." : controller.status());
        button(g, "m13.rescan", "Rescan predictions", rowX, settingsCursor, rowW, s(34), () -> {
            var current = dev.donut.client.blockesp.BlockEspController.get();
            if (current != null) current.rescan();
        });
        settingsCursor += s(44);
        help(g, "Predicts original ore positions in the Overworld. Match the version that generated the chunks. Ores may already be mined; larger radii take longer.");
    }

    private void drawLightDebugSettings(GuiGraphics g) {
        var value = config.lightDebug;
        section(g, "Underground light", 0);
        slider(g,"radius","Render radius",0,()->value.radius,next->value.radius=(int)next,1,16,1," chunks");
        slider(g,"minLight","Minimum light",0,()->value.minLight,next->value.minLight=(int)next,1,15,1,"");
        settingToggle(g,"denoise","Denoise",0,()->value.denoise,()->value.denoise=!value.denoise);
        colorRow(g,"Highlight color",0,()->value.color&0xFFFFFF,next->value.color=(value.color&0xFF000000)|(next&0xFFFFFF));
        slider(g,"opacity","Opacity",0,()->(value.color>>>24),next->value.color=((int)next<<24)|(value.color&0xFFFFFF),0,255,1,"");
        help(g,"Spectre Light Debug: block light below Y 0, brighter than skylight. Denoise removes weak isolated light fields.");
    }

    private void drawAmethystSettings(GuiGraphics g) {
        var value = config.amethyst;
        section(g, "Amethyst detection", 0);
        int y = settingsCursor, x = rowX + s(88), w = rowW - s(88);
        text(g,font,"Method",rowX,y+s(10),CONTROL_TEXT);
        button(g,"m10.method",value.method+"  v",x,y,w,s(34),()->{
            scannerMethodMenu=!scannerMethodMenu;
            modeX=x; modeY=y+s(38); modeW=w;
        });
        settingsCursor+=s(44);
        if(value.method.equals("ANBS+ Scan")) slider(g,"minCells","Min Cells",0,()->value.minCells,
                next->value.minCells=(int)next,1,100,1,"");
        settingToggle(g,"tracer","Tracer",0,()->value.tracer,()->value.tracer=!value.tracer);
        help(g,value.method.equals("Bypass") ? "Uses received chunk palettes to mark possible hidden geodes."
                : value.method.equals("Light") ? "Looks for hidden-bud lighting beside amethyst blocks."
                : "Finds the ANBS+ block-light signature in loaded chunks.");
    }

    private void drawChunkFinderSettings(GuiGraphics g, int ignored) {
        var s = config.chunkFinder;
        section(g, "Detection", 0);
        int y = settingsCursor, x = rowX + s(88), w = rowW - s(88);
        text(g, font, "Method", rowX, y + s(10), CONTROL_TEXT);
        button(g, "m4.method", s.method + "  v", x, y, w, s(34), () -> {
            scannerMethodMenu = !scannerMethodMenu;

            modeX = x; modeY = y + s(38); modeW = w;
        });
        settingsCursor += s(44);
        if (!s.method.equals("Activity clues")) {
            slider(g, "simulationDistance", "Simulation distance", 0, () -> s.simulationDistance,
                    value -> s.simulationDistance = (int) value, 2, 16, 1, " chunks");
            slider(g, "sensitivity", "Sensitivity", 0, () -> s.sensitivity,
                    value -> s.sensitivity = (int) value, 1, 20, 1, "");
            help(g, "Minimum clue points. Lower values are more sensitive.");
        } else {
            slider(g, "clueThreshold", "Bee clue points", 0, () -> s.clueThreshold,
                    value -> s.clueThreshold = (int) value, 1, 8, 1, "");
        }
        slider(g, "objectRange", "Object / inspect range", 0, () -> s.objectRange,
                value -> s.objectRange = (int) value, 16, 256, 16, " blocks");
        settingToggle(g, "inspectPanel", "Look-to-inspect panel", 0, () -> s.inspectPanel,
                () -> s.inspectPanel = !s.inspectPanel);
        section(g, "Discovery panel", 0);
        colorRow(g,"Panel top color",0,()->s.panelTopColor,value->s.panelTopColor=value);
        colorRow(g,"Panel bottom color",0,()->s.panelBottomColor,value->s.panelBottomColor=value);
        slider(g,"panelOpacity","Panel opacity",0,()->s.panelOpacity,value->s.panelOpacity=value,.2,1,.05,"%");
        section(g,"Object outlines",0);
        slider(g, "alpha", "Outline opacity", 0, () -> s.alpha,
                value -> s.alpha = (int) value, 0, 255, 1, "");
        section(g, "Growth and geodes", 0);
        settingToggle(g, "smartAdjustment", "Include short / immature growth", 0, () -> !s.smartAdjustment,
                () -> s.smartAdjustment = !s.smartAdjustment);
        slider(g, "kelpLength", "Minimum kelp length", 0, () -> s.kelpLength,
                value -> s.kelpLength = (int) value, 2, 64, 1, "");
        slider(g, "vineLength", "Minimum vine length", 0, () -> s.vineLength,
                value -> s.vineLength = (int) value, 2, 64, 1, "");
        slider(g, "caveVineLength", "Minimum cave vine length", 0, () -> s.caveVineLength,
                value -> s.caveVineLength = (int) value, 2, 64, 1, "");
        slider(g, "bambooLength", "Minimum bamboo height", 0, () -> s.bambooLength,
                value -> s.bambooLength = (int) value, 2, 32, 1, "");
        slider(g, "matureClusters", "Minimum mature crystals", 0, () -> s.matureClusters,
                value -> s.matureClusters = (int) value, 2, 128, 1, "");
        slider(g, "maturePercent", "Minimum mature crystal %", 0, () -> s.maturePercent,
                value -> s.maturePercent = (int) value, 10, 100, 5, "%");
        section(g, "Clue filters", 0);
        settingToggle(g, "kelp", "Kelp", 0, () -> s.kelp, () -> s.kelp = !s.kelp);
        settingToggle(g, "caveVines", "Cave vines", 0, () -> s.caveVines, () -> s.caveVines = !s.caveVines);
        settingToggle(g, "vines", "Vines", 0, () -> s.vines, () -> s.vines = !s.vines);
        settingToggle(g, "amethyst", "Amethyst", 0, () -> s.amethyst, () -> s.amethyst = !s.amethyst);
        settingToggle(g, "bamboo", "Bamboo", 0, () -> s.bamboo, () -> s.bamboo = !s.bamboo);
        settingToggle(g, "cocoa", "Cocoa", 0, () -> s.cocoa, () -> s.cocoa = !s.cocoa);
        settingToggle(g, "beeNest", "Bee nests / hives", 0, () -> s.beeNest, () -> s.beeNest = !s.beeNest);
        section(g, "Objects and colors", 0);
        for (var category : dev.donut.client.chunkfinder.SuspectObjects.Category.values()) {
            settingToggle(g, "objects-" + category.id(), category.label, 0, () -> s.categoryEnabled(category),
                    () -> s.objects.put(category.id(), !s.categoryEnabled(category)));
            colorRow(g, category.label + " color", 0, () -> s.categoryColor(category),
                    value -> s.objectColors.put(category.id(), value & 0xFFFFFF));
        }
        help(g, "Loaded objects and natural growth are clues, not proof of a base.");
    }

    private void drawAutoBuilderSettings(GuiGraphics g, int ignored) {
        section(g, "Schematics", 0);
        help(g, ".litematic + .schem previews and automatic building");
        help(g, "Select a file, position it, then choose Start.");
        button(g, "openAutoBuilder", "Open AutoBuilder", rowX, settingsCursor, rowW, s(34), () -> toggleEnabled(3));
        settingsCursor += s(44);
        settingToggle(g,"spectreCreative","Spectre Creative engine",0,()->config.autoBuilder.spectreCreative,()->config.autoBuilder.spectreCreative=!config.autoBuilder.spectreCreative);
        settingToggle(g, "placeInAir", "Place blocks in air", 0, () -> config.autoBuilder.placeInAir,
                () -> config.autoBuilder.placeInAir = !config.autoBuilder.placeInAir);
        help(g, "Keeps building cells with nothing under or beside them. Survival still tries scaffolding first, then places against any remaining face; Spectre Creative props unreachable cells with temporary blocks, then fills whatever stays out of reach.");
        settingToggle(g, "scaffoldTower", "Temporary blocks (climb & support)", 0, () -> config.autoBuilder.scaffoldTower,
                () -> config.autoBuilder.scaffoldTower = !config.autoBuilder.scaffoldTower);
        help(g, "When the next layer is out of reach, the builder pillars up under itself on dirt or cobblestone, builds the layer around it, then climbs again. The temporary blocks are removed when the build finishes or is cancelled.");
        help(g, "Torches, plants and other blocks that require support still wait for one, because they would break the moment they were placed.");
        settingToggle(g, "withdrawFromStorage", "Take mats from nearby chests", 0, () -> config.autoBuilder.withdrawFromStorage,
                () -> config.autoBuilder.withdrawFromStorage = !config.autoBuilder.withdrawFromStorage);
        help(g, "Takes just the shortfall the schematic needs, and only from containers around the build itself.");
        settingToggle(g, "useBaritone", "Use Baritone for walking", 0, () -> config.autoBuilder.useBaritone,
                () -> config.autoBuilder.useBaritone = !config.autoBuilder.useBaritone);
        help(g, "Baritone does all the walking in survival - long hauls and the short hops up temporary blocks alike - while Taco Client still places every block itself, temporary supports included. Taco Client bundles Baritone; all credit for it goes to leijurv, Brady and the Baritone contributors (LGPL-3.0).");
        settingToggle(g, "baritoneBuilds", "Let Baritone build the schematic", 0, () -> config.autoBuilder.baritoneBuilds,
                () -> config.autoBuilder.baritoneBuilds = !config.autoBuilder.baritoneBuilds);
        help(g, "Hands the whole schematic to Baritone's builder: it walks and places every block itself. Taco Client only adds the temporary blocks it cannot build - climbing towards a layer that is out of reach - then removes them when the build is done.");
        settingToggle(g, "donutSmpMode", "DonutSMP auction mode", 0, () -> config.autoBuilder.donutSmpMode,
                () -> config.autoBuilder.donutSmpMode = !config.autoBuilder.donutSmpMode);
        help(g, "Buys missing materials from the auction house instead of stopping. Edit auctionMaxPrice and auctionCommand in donut.json to set a price cap or a different search command.");
        settingToggle(g, "donutSmpOrders", "Place buy orders over top order", 0, () -> config.autoBuilder.donutSmpOrders,
                () -> config.autoBuilder.donutSmpOrders = !config.autoBuilder.donutSmpOrders);
        help(g, "Instead of buying a listing, the builder bids a little above the highest existing order and waits for a seller to fill it. Edit auctionOrderMarkup (percent over that order), auctionOrderQuantity and auctionOrderCommand in donut.json when the server spells orders differently.");
        settingToggle(g, "muteWhileBuilding", "Mute game audio while building", 0, () -> config.autoBuilder.muteWhileBuilding,
                () -> config.autoBuilder.muteWhileBuilding = !config.autoBuilder.muteWhileBuilding);
        help(g, "Silences placement, jump and block-break sounds during a build, then restores your master volume.");
        help(g, "Spectre Creative is single-player only. Turn it off to use the existing Survival and multiplayer engine.");
        help(g, "Includes material and shulker plans, saved placements, world ghosts and walking navigation.");
    }
    private boolean canUseFreecam() { return minecraft.level != null && minecraft.player != null; }

    private void freecamToggle(GuiGraphics g, String id, int x, int y) {
        if (!config.freecam.enabled && !canUseFreecam()) {
            round(g, x, y, 23, 12, 6, BORDER);
            round(g, x + 2, y + 2, 8, 8, 4, DIM);
            return;
        }
        toggle(g, id, x, y, config.freecam.enabled, () -> toggleEnabled(2));
    }


    private void drawFreecamSettings(GuiGraphics g, int ignored) {
        var value = config.freecam;
        section(g, "Movement", 0);
        slider(g, "freecamSpeed", "Camera speed", 0, () -> value.speed, v -> value.speed = v, .1, 5, .1, " blocks/tick");
        slider(g, "freecamBoost", "Sprint boost", 0, () -> value.boostMultiplier, v -> value.boostMultiplier = v, 1, 10, .1, "x");
        section(g, "Your controls", 0);
        controlHint(g, "Move", keyName(minecraft.options.keyUp) + " / " + keyName(minecraft.options.keyLeft)
                + " / " + keyName(minecraft.options.keyDown) + " / " + keyName(minecraft.options.keyRight), 0);
        controlHint(g, "Up / down", keyName(minecraft.options.keyJump) + " / " + keyName(minecraft.options.keyShift), 0);
        controlHint(g, "Speed boost", keyName(minecraft.options.keySprint), 0);
        help(g, canUseFreecam() ? "Close this menu to fly. Disable to return." : "Join a world to enable Freecam.");
    }

    private String keyName(KeyMapping key) { return key.getTranslatedKeyMessage().getString(); }

    private void keybindButton(GuiGraphics g, int index, int x, int y, int w, int h) {
        KeyMapping mapping = ModuleKeybinds.mapping(index);
        if (mapping == null) return;
        boolean capturing = binding == index;
        w = Math.min(w, s(180));
        boolean hovered = inside(x, y, w, h) && (!collectingClip || mouseY >= clipTop && mouseY < clipBottom);
        if (hovered) hoveredBinding = index;
        boolean conflict = !conflicts(index).isEmpty();
        surface(g, x, y, w, h, s(7), capturing ? alpha(config.accentColor, .55) : hovered ? CONTROL_HOVER : CONTROL, 0.78f);
        String value = capturing ? "Press a key..." : (conflict ? "! " : "") + (mapping.isUnbound() ? "None" : keyName(mapping));
        text(g, font, ellipsize(value, w - s(16)), x + s(8), y + s(7), capturing ? CONTROL_TEXT : conflict ? 0xFFFFC66B : CONTROL_TEXT);
        hit("keybind" + index, x, y, w, h, () -> {
            binding = index;
            dragging = null;
            searchFocused = false;
            keyboardFocus = null;
        });
    }

    private String conflicts(int index) {
        KeyMapping mapping = ModuleKeybinds.mapping(index);
        if (mapping == null || mapping.isUnbound()) return "";
        List<String> names = new ArrayList<>();
        for (KeyMapping other : minecraft.options.keyMappings) {
            if (other != mapping && mapping.same(other)) names.add(Component.translatable(other.getName()).getString());
        }
        return String.join(", ", names);
    }

    private void drawFooter(GuiGraphics g) {
        round(g, 0, H - 30, W, 30, 0, alpha(config.clickGuiStyle.tabBarColor, .95f));
        line(g, 0, H - 30, W, H - 30, alpha(0xFFFFFF, .07));
        String message = binding >= 0 ? "Press a key. Delete clears. ESC cancels." : "";
        if (hoveredBinding >= 0 && binding < 0) {
            String conflict = conflicts(hoveredBinding);
            message = conflict.isEmpty() ? "Click to assign a key or mouse button." : "Also used by: " + conflict;
        }
        String hints = message.isEmpty()
                ? "click a row for its settings   \u00b7   arrows switch tabs   \u00b7   Ctrl+F search   \u00b7   drag headers to move"
                : message;
        smallText(g, font, ellipsize(hints, (int) ((W - 220) / .85f)), 14, H - 22, DIM);
        String accent = "accent " + hex(config.accentColor);
        smallText(g, font, accent, W - 14 - WorkspacePaint.smallWidth(font, accent), H - 22, DIM);
    }

    private String ellipsize(String value, int maxWidth) {
        if (WorkspacePaint.width(font, value) <= maxWidth) return value;
        while (!value.isEmpty() && WorkspacePaint.width(font, value + "...") > maxWidth) value = removeLastCharacter(value);
        return value + "...";
    }

    private void controlHint(GuiGraphics g, String label, String keys, int ignored) {
        int y = settingsCursor;
        text(g, font, label, rowX, y + s(10), CONTROL_TEXT);
        int labelW = WorkspacePaint.width(font, label);
        right(g, font, ellipsize(keys, Math.max(s(60), rowW - labelW - s(16))), rowX + rowW, y + s(10), CONTROL_MUTED);
        settingsCursor += s(38);
    }

    private void clampScroll() {
        int maxScroll = Math.max(0, contentHeight - (BOTTOM - TOP));
        scroll = Math.clamp(scroll, 0, maxScroll);
        scrollTarget = Math.clamp(scrollTarget, 0, maxScroll);
    }

    private void beginContent(GuiGraphics g) {
        beginRegion(g, CX, TOP, CW, BOTTOM - TOP);
    }

    private Clip pushClip(GuiGraphics g, int x, int y, int w, int h) {
        Clip previous = new Clip(clipLeft, clipRight, clipTop, clipBottom);
        clipLeft = Math.max(clipLeft, x);
        clipRight = Math.min(clipRight, x + w);
        clipTop = Math.max(clipTop, y);
        clipBottom = Math.min(clipBottom, y + h);
        g.enableScissor(x, y, x + w, y + Math.max(0, h));
        return previous;
    }

    private void popClip(GuiGraphics g, Clip previous) {
        g.disableScissor();
        clipLeft = previous.left;
        clipRight = previous.right;
        clipTop = previous.top;
        clipBottom = previous.bottom;
    }

    private void endContent(GuiGraphics g) {
        endRegion(g);
        scrollbar(g, "scrollbar", CX + CW + 1, TOP, BOTTOM - TOP, contentHeight, scroll,
                value -> scroll = scrollTarget = value);
    }

    private void section(GuiGraphics g, String title, int ignored) {
        settingsCursor += s(18);
        round(g, rowX, settingsCursor, s(3), s(12), s(2), alpha(config.accentColor, .8));
        smallText(g, font, title, rowX + s(10), settingsCursor, CONTROL_MUTED);
        settingsCursor += s(19);
    }

    private void group(GuiGraphics g, String id, String title, int ignored, boolean open, Runnable action) {
        int y = settingsCursor;
        smallText(g, font, title, rowX, y + s(16), CONTROL_MUTED);
        text(g, font, open ? "-" : "+", rowX + rowW - s(14), y + s(12), CONTROL_MUTED);
        hit(rowPrefix + id, rowX, y, rowW, s(40), action);
        settingsCursor += s(40);
    }



    private void slider(GuiGraphics g, String id, String label, int ignored, DoubleSupplier getter,
                        DoubleConsumer setter, double min, double max, double step, String unit) {
        int y = settingsCursor;
        double value = getter.getAsDouble();
        String display = unit.equals("%") ? Math.round(value * (step < 1 ? 100 : 1)) + "%"
                : step >= 1 ? Math.round(value) + unit : String.format(Locale.ROOT, "%.1f%s", value, unit);
        int pillW = WorkspacePaint.smallWidth(font, display) + s(16), pillH = s(21);
        text(g, font, ellipsize(label, rowW - pillW - s(8)), rowX, y + s(10), CONTROL_TEXT);
        surface(g, rowX + rowW - pillW, y + s(7), pillW, pillH, pillH / 2f, CONTROL, 0.78f);
        smallText(g, font, display, rowX + rowW - pillW + s(8), y + s(11), CONTROL_MUTED);
        int trackX = rowX + s(7), trackW = rowW - s(14), trackY = y + s(45);
        double t = Math.clamp((value - min) / (max - min), 0, 1);
        boolean hovered = inside(rowX, y + s(36), rowW, s(18));
        float r = (hovered ? 8 : 6.5f) * fontScale;
        float knobX = trackX + (float) (trackW * t);
        round(g, trackX, trackY - s(2), trackW, s(4), s(2), alpha(0xFFFFFF, .10));
        round(g, trackX, trackY - s(2), Math.max(s(4), (int) (trackW * t)), s(4), s(2), alpha(config.accentColor, 1));
        if (hovered) round(g, knobX - r - s(4), trackY - r - s(4), 2 * (r + s(4)), 2 * (r + s(4)), r + s(4), alpha(config.accentColor, .25));
        round(g, knobX - r, trackY - r, r * 2, r * 2, r, 0xFFFFF4E6);
        dragHit(rowPrefix + id, trackX, y + s(36), trackW, s(18), position -> {
            double next = Math.round((min + Math.clamp(position, 0, 1) * (max - min)) / step) * step;
            setter.accept(Math.clamp(next, min, max)); dirty = true;
        }, false, direction -> { setter.accept(Math.clamp(getter.getAsDouble() + direction * step, min, max)); dirty = true; flush(); });
        settingsCursor += s(64);
    }

    private void settingToggle(GuiGraphics g, String id, String label, int ignored, BooleanSupplier value, Runnable action) {
        int y = settingsCursor, x = rowX + rowW - s(40);
        double hover = animate("settingHover" + rowPrefix + id, inside(rowX, y, rowW, s(46)) ? 1 : 0);
        round(g, rowX - s(6), y, rowW + s(12), s(46), s(6), alpha(0xFFFFFF, .05 * hover));
        text(g, font, ellipsize(label, rowW - s(52)), rowX, y + s(15), CONTROL_TEXT);
        double on = animate("settingToggle" + rowPrefix + id, value.getAsBoolean() ? 1 : 0);
        surface(g, x, y + s(12), s(40), s(22), s(11), blend(0xFF4B3628, config.accentColor, on), 0.62f);
        float knobX = x + s(11) + (float) on * s(18), knobY = y + s(23), r = 8.5f * fontScale;
        round(g, knobX - r, knobY - r + fontScale, r * 2, r * 2, r, 0x30000000);
        round(g, knobX - r, knobY - r, r * 2, r * 2, r, 0xFFFFF4E6);
        hit(rowPrefix + id, rowX, y, rowW, s(46), () -> change(action));
        line(g, rowX, y + s(46) - 1, rowX + rowW, y + s(46) - 1, alpha(0xFFFFFF, .06));
        settingsCursor += s(46);
    }

    private void toggle(GuiGraphics g, String id, int x, int y, boolean on, Runnable action) {
        double position = animate("toggle" + id, on ? 1 : 0);
        round(g, x, y, 23, 12, 6, blend(0xFF4B3628, config.accentColor, position));
        round(g, x + 2 + (float) (11 * position), y + 2, 8, 8, 4, blend(DIM, 0xFFFFF4E6, position));
        hit(id, x - 3, y - 4, 29, 20, action);
    }

    private void colorRow(GuiGraphics g, String label, int ignored, IntSupplier getter, IntConsumer setter) {
        int y = settingsCursor, x = rowX + rowW - s(44);
        text(g, font, ellipsize(label, rowW - s(60)), rowX, y + s(15), CONTROL_TEXT);
        round(g, x, y + s(11), s(44), s(24), s(7), alpha(getter.getAsInt(), 1));
        outline(g, x, y + s(11), s(44), s(24), s(7), alpha(0xFFFFFF, inside(x, y, s(44), s(46)) ? .4 : .15));
        hit(rowPrefix + "color" + label, x, y + s(11), s(44), s(24),
                () -> { colorEditor = new ColorEditor(label, getter, setter); modalProgress = 0; keyboardFocus = null; scannerMethodMenu = false; });
        settingsCursor += s(46);
    }

    private void drawAppearance(GuiGraphics g) {
        var style = config.clickGuiStyle;
        detailW = settingsWidth();
        detailX = W - detailW - 14;
        int y0 = panelY, previewW = detailX - 26, panelH = BOTTOM - y0, pad = s(14);
        surface(g, 14, y0, previewW, panelH, corner(6), alpha(config.clickGuiStyle.cardsColor, .92), 0.9f);
        outline(g, 14, y0, previewW, panelH, corner(6), BORDER);
        round(g, 14, y0, previewW, PANEL_HEADER, corner(6), alpha(0xFFFFFF, .035));
        line(g, 15, y0 + PANEL_HEADER, 13 + previewW, y0 + PANEL_HEADER, BORDER);
        text(g, font, "LIVE PREVIEW", 14 + pad, y0 + s(7), MUTED);
        surface(g, detailX, y0, detailW, panelH, corner(6), alpha(config.clickGuiStyle.panelsColor, .94), 0.94f);
        outline(g, detailX, y0, detailW, panelH, corner(6), BORDER);
        round(g, detailX, y0, detailW, PANEL_HEADER, corner(6), alpha(0xFFFFFF, .035));
        line(g, detailX + 1, y0 + PANEL_HEADER, detailX + detailW - 1, y0 + PANEL_HEADER, BORDER);
        text(g, font, "Appearance", detailX + pad, y0 + s(7), TEXT);
        String[] surfaces = {"Global", "Panels", "Cards", "Tab bar"};
        int segmentY = y0 + PANEL_HEADER + s(12), segmentW = (detailW - pad * 2) / 4;
        for (int i = 0; i < surfaces.length; i++) {
            int item = i, sx = detailX + pad + segmentW * i;
            surface(g, sx, segmentY, segmentW - s(2), s(26), corner(5), appearanceSurface == i ? alpha(config.accentColor, .85) : CONTROL, 0.8f);
            smallText(g, font, surfaces[i], sx + (segmentW - WorkspacePaint.smallWidth(font, surfaces[i])) / 2f, segmentY + s(6),
                    appearanceSurface == i ? 0xFF1A1208 : CONTROL_MUTED);
            hit("surface" + i, sx, segmentY, segmentW, s(26), () -> { appearanceSurface = item; detailScroll = detailScrollTarget = 0; });
        }
        int sampleW = Math.min(s(430), previewW - s(48)), sampleH = s(appearanceSurface == 3 ? 110 : 230);
        int sampleX = 14 + (previewW - sampleW) / 2, sampleY = y0 + PANEL_HEADER + s(28);
        int sampleColor = appearanceSurface == 1 ? style.panelsColor : appearanceSurface == 3 ? style.tabBarColor : style.cardsColor;
        double sampleOpacity = appearanceSurface == 1 ? style.panelsOpacity : appearanceSurface == 3 ? style.tabBarOpacity : style.cardsOpacity;
        shadow(g, sampleX, sampleY, sampleW, sampleH, s((float) style.rounding), 0x70000000);
        surface(g, sampleX, sampleY, sampleW, sampleH, s((float) style.rounding), alpha(sampleColor, sampleOpacity), 0.92f);
        outline(g, sampleX, sampleY, sampleW, sampleH, s((float) style.rounding), BORDER);
        text(g, font, appearanceSurface == 3 ? "All modules    Visual    HUD" : "Module rows", sampleX + s(16), sampleY + s(14), TEXT);
        if (appearanceSurface != 3) {
            smallText(g, font, "A live preview of your theme", sampleX + s(16), sampleY + s(40), CONTROL_MUTED);
            round(g, sampleX + s(12), sampleY + s(66), sampleW - s(24), s(26), corner(4), alpha(config.accentColor, .12));
            text(g, font, "Selected module", sampleX + s(20), sampleY + s(70), TEXT);
            text(g, font, "Inactive module", sampleX + s(20), sampleY + s(104), CONTROL_MUTED);
            round(g, sampleX + s(16), sampleY + sampleH - s(34), sampleW - s(32), s(3), s(2), alpha(0xFFFFFF, .10));
            round(g, sampleX + s(16), sampleY + sampleH - s(34), (sampleW - s(32)) * .6f, s(3), s(2), alpha(config.accentColor, 1));
            round(g, sampleX + s(16) + (sampleW - s(32)) * .6f - s(4), sampleY + sampleH - s(38), s(9), s(9), s(4), CONTROL_TEXT);
        }
        detailTop = segmentY + s(38);
        detailBottom = y0 + panelH - pad;
        clampDetailScroll();
        beginRegion(g, detailX + pad - 2, detailTop, detailW - pad * 2 + 4, detailBottom - detailTop);
        rowX = detailX + pad;
        rowW = detailW - pad * 2;
        rowPrefix = "";
        settingsCursor = detailTop - (int) detailScroll;
        if (appearanceSurface == 0) {
            section(g, "Presets", 0);
            int[] accents = {0xFF8C1A, 0xFFB347, 0xFFD166, 0x9CC45A, 0x5BB3A8, 0xE2543A};
            int stride = Math.min(s(40), rowW / accents.length);
            for (int i = 0; i < accents.length; i++) {
                int accent = accents[i], px = rowX + i * stride;
                round(g, px + s(3), settingsCursor + s(3), s(22), s(22), s(11), alpha(accent, 1));
                if (config.accentColor == accent) outline(g, px, settingsCursor, s(28), s(28), s(14), CONTROL_TEXT);
                hit("preset" + i, px, settingsCursor, s(28), s(28), () -> change(() -> config.accentColor = accent));
            }
            settingsCursor += s(38);
            section(g, "Colors", 0);
            colorRow(g, "Accent color", 0, () -> config.accentColor, value -> config.accentColor = value);
            section(g, "Layout", 0);
            slider(g, "rounding", "Corner radius", 0, () -> style.rounding, value -> style.rounding = value, 0, 16, 1, "");
            slider(g, "backgroundDim", "Background dim", 0, () -> style.backgroundDim, value -> style.backgroundDim = value, 0, .8, .05, "%");
            section(g, "Interface", 0);
            settingToggle(g, "liquidGlass", "Frosted liquid glass", 0,
                    () -> style.liquidGlass, () -> style.liquidGlass = !style.liquidGlass);
            slider(g, "uiScale", "UI scale", 0, () -> style.scale, value -> style.scale = value, .75, 1.5, .05, "%");
            slider(g, "animationSpeed", "Animation speed", 0, () -> style.animationSpeed, value -> style.animationSpeed = value, 0, 2, .1, "x");
            settingToggle(g, "particles", "Ambient particles", 0, () -> config.clickGuiParticles, () -> config.clickGuiParticles = !config.clickGuiParticles);
        } else {
            section(g, surfaces[appearanceSurface], 0);
            colorRow(g, "Color", 0, () -> appearanceSurface == 1 ? style.panelsColor : appearanceSurface == 2 ? style.cardsColor : style.tabBarColor,
                    value -> { if (appearanceSurface == 1) style.panelsColor = value; else if (appearanceSurface == 2) style.cardsColor = value; else style.tabBarColor = value; });
            slider(g, "surfaceOpacity", "Opacity", 0,
                    () -> appearanceSurface == 1 ? style.panelsOpacity : appearanceSurface == 2 ? style.cardsOpacity : style.tabBarOpacity,
                    value -> { if (appearanceSurface == 1) style.panelsOpacity = value; else if (appearanceSurface == 2) style.cardsOpacity = value; else style.tabBarOpacity = value; }, .2, 1, .05, "%");
        }
        detailContentHeight = settingsCursor + s(20) - detailTop + (int) detailScroll;
        endRegion(g);
        clampDetailScroll();
        drawDetailScrollbar(g);
    }

    private void drawColorEditor(GuiGraphics g) {
        // Modal hit testing replaces the underlying settings' controls.
        hits.clear();
        round(g, 0, 0, W, H, corner(16), 0xB00B0705);
        int w = 318, h = 252, x = (W - w) / 2, y = (H - h) / 2;
        shadow(g, x, y, w, h, 14, 0x70000000);
        surface(g, x, y, w, h, 14, alpha(PANEL, 1f), 1f);
        outline(g, x, y, w, h, 14, chromeBorder());
        strong(g, font, colorEditor.title, x + 18, y + 17, TEXT);
        text(g, font, "Choose a color", x + 18, y + 35, MUTED);
        round(g, x + w - 53, y + 16, 33, 33, 8, alpha(colorEditor.getter.getAsInt(), 1));
        for (int i = 0; i < PALETTE.length; i++) {
            int px = x + 18 + i * 24;
            int color = PALETTE[i];
            round(g, px, y + 61, 18, 18, 5, alpha(color, 1));
            if (colorEditor.getter.getAsInt() == color) outline(g, px - 2, y + 59, 22, 22, 6, TEXT);
            hit("swatch" + i, px - 2, y + 59, 22, 22, () -> { colorEditor.set(color); flush(); });
        }
        colorChannel(g, "Red", 16, 0xFFF17886, x, y + 99);
        colorChannel(g, "Green", 8, 0xFF84DCB3, x, y + 133);
        colorChannel(g, "Blue", 0, 0xFF81AEFF, x, y + 167);
        surface(g, x + 18, y + 210, 141, 27, 6, colorEditor.hexFocused ? BORDER : CARD, 0.8f);
        String value = "#" + colorEditor.hex + (colorEditor.hexFocused && System.currentTimeMillis() % 1000 < 500 ? "|" : "");
        text(g, font, value, x + 29, y + 220, colorEditor.hex.length() == 6 ? TEXT : 0xFFFFC66B);
        hit("hex", x + 18, y + 210, 141, 27, () -> { colorEditor.hexFocused = true; colorEditor.replaceHex = true; });
        surface(g, x + w - 111, y + 210, 93, 27, 6, alpha(config.accentColor, 1), 0.62f);
        int accent = config.accentColor;
        int ink = config.clickGuiStyle.liquidGlass ? TEXT :
                ((accent >> 16 & 255) * .2126 + (accent >> 8 & 255) * .7152 + (accent & 255) * .0722) > 150 ? PANEL : TEXT;
        text(g, font, "Done", x + w - 80, y + 220, ink);
        hit("colorDone", x + w - 111, y + 210, 93, 27, this::closeColor);
    }

    private void colorChannel(GuiGraphics g, String label, int shift, int tint, int x, int y) {
        int value = (colorEditor.getter.getAsInt() >> shift) & 255;
        text(g, font, label, x + 18, y, tint);
        right(g, font, Integer.toString(value), x + 298, y, MUTED);
        int sx = x + 76, sw = 181;
        round(g, sx, y + 3, sw, 4, 2, BORDER);
        round(g, sx, y + 3, Math.max(4, (int) (sw * value / 255.0)), 4, 2, tint);
        round(g, sx + (int) (sw * value / 255.0) - 4, y, 9, 10, 4, TEXT);
        dragHit("rgb" + shift, sx, y - 5, sw, 20, t -> {
            int channel = (int) Math.round(Math.clamp(t, 0, 1) * 255);
            int next = (colorEditor.getter.getAsInt() & ~(255 << shift)) | channel << shift;
            colorEditor.set(next);
        }, false, direction -> {
            int channel = Math.clamp(((colorEditor.getter.getAsInt() >> shift) & 255) + direction, 0, 255);
            colorEditor.set((colorEditor.getter.getAsInt() & ~(255 << shift)) | channel << shift);
            flush();
        });
    }

    private void closeColor() { colorEditor = null; dragging = null; keyboardFocus = null; flush(); }
    private String hex(int color) { return String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF); }

    private double ease(double current, double target, double speed) {
        if (config.clickGuiStyle.animationSpeed == 0) return target;
        double result = current + (target - current) * (1 - Math.exp(-speed * frameSeconds * config.clickGuiStyle.animationSpeed));
        return Math.abs(result - target) < .001 ? target : result;
    }

    private double advance(double value, boolean showing, double duration) {
        if (config.clickGuiStyle.animationSpeed == 0) return showing ? 1 : 0;
        return Math.clamp(value + (showing ? 1 : -1) * frameSeconds * config.clickGuiStyle.animationSpeed / duration, 0, 1);
    }

    private static double smooth(double value) { return value * value * (3 - 2 * value); }

    private double animate(String id, double target) {
        double result = ease(animations.getOrDefault(id, target), target, 16);
        animations.put(id, result);
        return result;
    }

    private boolean inside(int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private void hit(String id, int x, int y, int w, int h, Runnable action) {
        hit(id, x, y, w, h, action, null);
    }

    private void hit(String id, int x, int y, int w, int h, Runnable action, Runnable secondary) {
        if (!contentInteractive || closing) return;
        int top = collectingClip ? Math.max(y, clipTop) : y;
        int bottom = collectingClip ? Math.min(y + h, clipBottom) : y + h;
        int left = collectingClip ? Math.max(x, clipLeft) : x;
        int right = collectingClip ? Math.min(x + w, clipRight) : x + w;
        if (top >= bottom || left >= right) return;
        hits.add(new Hit(id, left, top, right - left, bottom - top, action, secondary, null, false, null));
    }

    private void dragHit(String id, int x, int y, int w, int h, DoubleConsumer action, boolean vertical) {
        dragHit(id, x, y, w, h, action, vertical, null);
    }

    private void dragHit(String id, int x, int y, int w, int h, DoubleConsumer action, boolean vertical, IntConsumer nudge) {
        if (!contentInteractive || closing) return;
        int top = collectingClip ? Math.max(y, clipTop) : y;
        int bottom = collectingClip ? Math.min(y + h, clipBottom) : y + h;
        int left = collectingClip ? Math.max(x, clipLeft) : x;
        int right = collectingClip ? Math.min(x + w, clipRight) : x + w;
        if (top >= bottom || left >= right) return;
        hits.add(new Hit(id, left, top, right - left, bottom - top, null, null, action, vertical, nudge));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (closing) return true;
        if (binding >= 0) {
            ModuleKeybinds.setKey(minecraft, binding, InputConstants.Type.MOUSE.getOrCreate(event.button()));
            binding = -1;
            return true;
        }
        boolean rightClick = event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
        if (event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT && !rightClick) return false;
        commitBasesFound();
        if (!commitTimerDuration()) cancelTimerDuration();
        double x = (event.x() - originX) / scale, y = (event.y() - originY) / scale;
        keyboardFocus = null;
        searchFocused = false;
        if (colorEditor != null) colorEditor.hexFocused = false;
        // Header presses move the floating category panel instead of clicking through to it.
        if (!rightClick && colorEditor == null && tab != 2 && tab != 6 && !foldedPanels.contains(tab)) {
            int[] offset = panelOffsets.computeIfAbsent(tab, key -> new int[2]);
            int px = panelX + offset[0], py = panelY + offset[1];
            if (x >= px && x < px + panelW - s(26) && y >= py && y < py + PANEL_HEADER) {
                draggingPanel = tab;
                grabOffsetX = x - px;
                grabOffsetY = y - py;
                scannerMethodMenu = false;
                return true;
            }
        }
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (!h.contains(x, y)) continue;
            if (rightClick) {
                // A module tile also supports right-click selection.
                if (h.secondary == null) continue;
                h.secondary.run();
            } else if (h.drag != null) { dragging = h; h.move(x, y); }
            else h.action.run();
            return true;
        }

        scannerMethodMenu = false;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (closing) return true;
        double mx = (event.x() - originX) / scale, my = (event.y() - originY) / scale;
        if (draggingPanel >= 0) {
            int[] offset = panelOffsets.computeIfAbsent(draggingPanel, key -> new int[2]);
            int maxX = Math.max(0, detailX - panelW - 10);
            int maxY = Math.max(0, BOTTOM - 40 - (panelY + panelHeight));
            offset[0] = (int) Math.clamp(mx - panelX - grabOffsetX, 0, maxX);
            offset[1] = (int) Math.clamp(my - panelY - grabOffsetY, 0, maxY);
            return true;
        }
        if (dragging == null) return false;
        dragging.move(mx, my);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null) { dragging = null; flush(); return true; }
        if (draggingPanel >= 0) { draggingPanel = -1; flush(); return true; }
        return false;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (closing || colorEditor != null || scannerMethodMenu || binding >= 0) return true;
        double localX = (x - originX) / scale, localY = (y - originY) / scale;
        if (localX >= detailX && localX <= detailX + detailW && localY >= detailTop && localY <= detailBottom) {
            commitBasesFound();
            if (!commitTimerDuration()) cancelTimerDuration();
            detailScrollTarget = Math.clamp(detailScrollTarget - vertical * s(40), 0,
                    Math.max(0, detailContentHeight - (detailBottom - detailTop)));
            keyboardFocus = null;
            return true;
        }
        if (tab != 2 && tab != 6 && localX >= CX && localX <= CX + CW && localY >= TOP && localY <= BOTTOM) {
            commitBasesFound();
            if (!commitTimerDuration()) cancelTimerDuration();
            scrollTarget = Math.clamp(scrollTarget - vertical * 31, 0, Math.max(0, contentHeight - (BOTTOM - TOP)));
            keyboardFocus = null;
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (closing) return true;
        // A held capture/cancel key must not repeat into ordinary GUI navigation.
        InputConstants.Key pressed = InputConstants.getKey(event);
        if (pressed.equals(openingKey)) return true;
        if (pressed.equals(capturedKey)) return true;
        if (binding >= 0) {
            capturedKey = pressed;
            if (event.key() != GLFW.GLFW_KEY_ESCAPE) {
                InputConstants.Key key = event.key() == GLFW.GLFW_KEY_DELETE || event.key() == GLFW.GLFW_KEY_BACKSPACE
                        ? InputConstants.UNKNOWN : pressed;
                ModuleKeybinds.setKey(minecraft, binding, key);
            }
            binding = -1;
            return true;
        }
        if (editingTimer >= 0) {
            if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
                capturedKey = pressed;
                cancelTimerDuration();
                timerError = -1;
                keyboardFocus = null;
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                if (commitTimerDuration()) keyboardFocus = null;
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_TAB) {
                if (!commitTimerDuration()) return true;
            } else {
                if (event.key() == GLFW.GLFW_KEY_A && event.hasControlDown()) replaceTimerDuration = true;
                else if (event.key() == GLFW.GLFW_KEY_V && event.hasControlDown()) {
                    String pasted = minecraft.keyboardHandler.getClipboard().trim();
                    if (pasted.matches("[0-9:]{1,8}")) {
                        String next = (replaceTimerDuration ? "" : timerDurationDraft) + pasted;
                        if (next.length() <= 8) { timerDurationDraft = next; replaceTimerDuration = false; timerError = -1; }
                    } else timerError = editingTimer;
                } else if (event.key() == GLFW.GLFW_KEY_BACKSPACE || event.key() == GLFW.GLFW_KEY_DELETE) {
                    timerDurationDraft = replaceTimerDuration ? "" : removeLastCharacter(timerDurationDraft);
                    replaceTimerDuration = false;
                    timerError = -1;
                }
                return true;
            }
        }
        if (basesFoundDraft != null) {
            if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
                capturedKey = pressed;
                basesFoundDraft = null;
                replaceBasesFound = false;
                keyboardFocus = null;
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                commitBasesFound();
                keyboardFocus = null;
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_TAB) commitBasesFound();
            else {
                if (event.key() == GLFW.GLFW_KEY_A && event.hasControlDown()) replaceBasesFound = true;
                else if (event.key() == GLFW.GLFW_KEY_V && event.hasControlDown()) {
                    String pasted = minecraft.keyboardHandler.getClipboard().trim();
                    if (pasted.matches("[0-9]+")) {
                        String next = (replaceBasesFound ? "" : basesFoundDraft) + pasted;
                        // Remove leading zeroes before bounding long input to a safe integer.
                        next = next.replaceFirst("^0+(?!$)", "");
                        basesFoundDraft = next.length() > 18 ? Integer.toString(ProgressBarSettings.MAX_BASES_FOUND) : next;
                        replaceBasesFound = false;
                    }
                } else if (event.key() == GLFW.GLFW_KEY_BACKSPACE || event.key() == GLFW.GLFW_KEY_DELETE) {
                    basesFoundDraft = replaceBasesFound ? "" : removeLastCharacter(basesFoundDraft);
                    replaceBasesFound = false;
                }
                return true;
            }
        }
        KeyMapping open = KeyMapping.get("key.donut.open_gui");
        if (open != null && !open.isUnbound() && pressed.equals(InputConstants.getKey(open.saveString()))) {
            onClose();
            return true;
        }
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            if (scannerMethodMenu) { scannerMethodMenu = false; }
            else if (colorEditor != null) closeColor();
            else if (searchFocused) { searchFocused = false; query = ""; contentProgress = 0; }
            else onClose();
            return true;
        }
        if (colorEditor == null && !scannerMethodMenu && tab != 2 && tab != 6 && event.key() == GLFW.GLFW_KEY_F && event.hasControlDown()) {
            searchFocused = true;
            keyboardFocus = null;
            return true;
        }
        if (colorEditor != null && colorEditor.hexFocused) {
            if (event.key() == GLFW.GLFW_KEY_V && event.hasControlDown()) {
                String pasted = minecraft.keyboardHandler.getClipboard().trim().replaceFirst("^#", "");
                if (pasted.matches("(?i)[0-9a-f]{6}")) { colorEditor.set(Integer.parseInt(pasted, 16)); flush(); }
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_C && event.hasControlDown()) {
                minecraft.keyboardHandler.setClipboard("#" + colorEditor.hex); return true;
            }
            if (event.key() == GLFW.GLFW_KEY_BACKSPACE) {
                colorEditor.hex = colorEditor.replaceHex ? "" : colorEditor.hex.substring(0, Math.max(0, colorEditor.hex.length() - 1));
                colorEditor.replaceHex = false;
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_ENTER) { closeColor(); return true; }
            if (event.key() == GLFW.GLFW_KEY_A && (event.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0) {
                colorEditor.replaceHex = true; return true;
            }
        }
        if (searchFocused) {
            if (event.key() == GLFW.GLFW_KEY_V && event.hasControlDown()) {
                String pasted = minecraft.keyboardHandler.getClipboard().replaceAll("[\\p{Cntrl}]", "");
                query = (query + pasted).substring(0, Math.min(64, query.length() + pasted.length())); contentProgress = 0; return true;
            }
            if (event.key() == GLFW.GLFW_KEY_BACKSPACE) { query = removeLastCharacter(query); contentProgress = 0; return true; }
            if (event.key() == GLFW.GLFW_KEY_ENTER) { searchFocused = false; return true; }
            if (event.key() == GLFW.GLFW_KEY_A && (event.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0) { query = ""; contentProgress = 0; return true; }
        }
        if (event.key() == GLFW.GLFW_KEY_TAB && !hits.isEmpty()) {
            int index = -1;
            for (int i = 0; i < hits.size(); i++) if (hits.get(i).id.equals(keyboardFocus)) index = i;
            int direction = (event.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0 ? -1 : 1;
            keyboardFocus = hits.get(Math.floorMod(index + direction, hits.size())).id;
            searchFocused = false;
            return true;
        }
        if (keyboardFocus != null && (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_SPACE)) {
            hits.stream().filter(h -> h.id.equals(keyboardFocus)).findFirst().ifPresent(h -> {
                if (h.secondary != null && (event.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0) h.secondary.run();
                else if (h.action != null) h.action.run();
            });
            // Enter/Space that opens capture is not itself the new binding on repeat.
            if (binding >= 0) capturedKey = pressed;
            return true;
        }
        if (keyboardFocus != null && (event.key() == GLFW.GLFW_KEY_LEFT || event.key() == GLFW.GLFW_KEY_RIGHT)) {
            hits.stream().filter(h -> h.id.equals(keyboardFocus)).findFirst().ifPresent(h -> {
                if (h.nudge != null) h.nudge.accept(event.key() == GLFW.GLFW_KEY_RIGHT ? 1 : -1);
            });
            return true;
        }
        if (colorEditor == null && !scannerMethodMenu && !searchFocused) {
            if (event.key() == GLFW.GLFW_KEY_PAGE_DOWN || event.key() == GLFW.GLFW_KEY_PAGE_UP) {
                if (selectedModule >= 0 || tab == 2 || tab == 6) detailScrollTarget = Math.clamp(detailScrollTarget + (event.key() == GLFW.GLFW_KEY_PAGE_DOWN ? s(170) : -s(170)), 0, Math.max(0, detailContentHeight - (detailBottom - detailTop)));
                else scrollTarget = Math.clamp(scrollTarget + (event.key() == GLFW.GLFW_KEY_PAGE_DOWN ? 170 : -170), 0, Math.max(0, contentHeight - (BOTTOM - TOP)));
                keyboardFocus = null; return true;
            }
            if (event.key() == GLFW.GLFW_KEY_HOME) { if (selectedModule >= 0 || tab == 2 || tab == 6) detailScrollTarget = 0; else scrollTarget = 0; return true; }
            if (event.key() == GLFW.GLFW_KEY_END) { if (selectedModule >= 0 || tab == 2 || tab == 6) detailScrollTarget = Math.max(0, detailContentHeight - (detailBottom - detailTop)); else scrollTarget = Math.max(0, contentHeight - (BOTTOM - TOP)); return true; }
        }
        return false;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (InputConstants.getKey(event).equals(openingKey)) openingKey = null;
        if (InputConstants.getKey(event).equals(capturedKey)) capturedKey = null;
        return super.keyReleased(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (closing || binding >= 0 || capturedKey != null) return true;
        if (editingTimer >= 0) {
            if (event.codepoint() >= '0' && event.codepoint() <= '9' || event.codepoint() == ':') {
                if (replaceTimerDuration) { timerDurationDraft = ""; replaceTimerDuration = false; }
                if (timerDurationDraft.length() < 8) timerDurationDraft += event.codepointAsString();
                timerError = -1;
            }
            return true;
        }
        if (basesFoundDraft != null) {
            if (event.codepoint() >= '0' && event.codepoint() <= '9') {
                if (replaceBasesFound) { basesFoundDraft = ""; replaceBasesFound = false; }
                if (basesFoundDraft.length() < 18) basesFoundDraft += event.codepointAsString();
            }
            return true;
        }
        if (colorEditor != null && colorEditor.hexFocused) {
            int c = event.codepoint();
            if (Character.digit(c, 16) >= 0 && c < 128) {
                if (colorEditor.replaceHex) { colorEditor.hex = ""; colorEditor.replaceHex = false; }
                if (colorEditor.hex.length() < 6) colorEditor.hex += Character.toString(c).toUpperCase(Locale.ROOT);
                if (colorEditor.hex.length() == 6) { colorEditor.setter.accept(Integer.parseInt(colorEditor.hex, 16)); dirty = true; flush(); }
            }
            return true;
        }
        if (searchFocused && event.isAllowedChatCharacter() && query.length() < 64) {
            query += event.codepointAsString();
            contentProgress = 0;
            return true;
        }
        return false;
    }

    private void change(Runnable action) { action.run(); dirty = true; flush(); }
    private void flush() { if (dirty) { save.run(); dirty = false; } }
    private String removeFirstCharacter(String value) { return value.isEmpty() ? value : value.substring(value.offsetByCodePoints(0, 1)); }
    private String removeLastCharacter(String value) { return value.isEmpty() ? value : value.substring(0, value.offsetByCodePoints(value.length(), -1)); }

    @Override
    public void tick() {
        // Complete removal during the input tick so cleanup cannot consume the next fresh key press.
        if (closing && screenProgress == 0 && minecraft.screen == this) minecraft.setScreen(null);
    }

    @Override
    public void onClose() {
        if (closing) return;
        commitBasesFound();
        if (!commitTimerDuration()) cancelTimerDuration();
        flush();
        closing = true;
        dragging = null;
        draggingPanel = -1;
        binding = -1;
        keyboardFocus = null;
        searchFocused = false;
    }

    @Override
    public void removed() {
        commitBasesFound();
        if (!commitTimerDuration()) cancelTimerDuration();
        binding = -1;
        capturedKey = null;
        ModuleKeybinds.suppressUntilReleased(minecraft);
        flush();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private record Hit(String id, int x, int y, int w, int h, Runnable action, Runnable secondary, DoubleConsumer drag, boolean vertical, IntConsumer nudge) {
        boolean contains(double mx, double my) { return mx >= x && my >= y && mx < x + w && my < y + h; }
        void move(double mx, double my) { drag.accept(vertical ? (my - y) / h : (mx - x) / w); }
    }

    private record Clip(int left, int right, int top, int bottom) { }

    private final class ColorEditor {
        final String title;
        final IntSupplier getter;
        final IntConsumer setter;
        String hex;
        boolean hexFocused;
        boolean replaceHex;
        ColorEditor(String title, IntSupplier getter, IntConsumer setter) {
            this.title = title;
            this.getter = getter;
            this.setter = setter;
            this.hex = DonutScreen.this.hex(getter.getAsInt()).substring(1);
        }
        void set(int color) {
            setter.accept(color & 0xFFFFFF);
            hex = DonutScreen.this.hex(color).substring(1);
            dirty = true;
        }
    }
}
