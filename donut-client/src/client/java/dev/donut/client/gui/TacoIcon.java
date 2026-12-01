package dev.donut.client.gui;

import net.minecraft.client.gui.GuiGraphics;

/** Crisp pixel-art taco, drawn as coloured cells so it stays sharp at any GUI scale. */
final class TacoIcon {
    private static final String[] PIXELS = {
            "................",
            ".....kkkkkk.....",
            "...kkggrrggkk...",
            "..kgggRRRggggk..",
            "..kggrrrrrgggk..",
            ".kgGgrrrrmgggGk.",
            ".kGgmmmmmgggGGk.",
            ".kOOooooooooOOk.",
            ".kOooooooooooOk.",
            ".kOohoohoooohOk.",
            "..kOooooooooOk..",
            "..kkOOOOOOOkkk..",
            "....kkkkkkkk...."
    };

    private TacoIcon() { }

    /** Draw a taco whose width is {@code size}; the icon is slightly wider than tall. */
    static void draw(GuiGraphics g, float x, float y, float size) {
        int columns = 0;
        for (String row : PIXELS) columns = Math.max(columns, row.length());
        if (columns == 0 || size <= 0) return;
        float cell = size / columns;
        for (int row = 0; row < PIXELS.length; row++) {
            String line = PIXELS[row];
            for (int column = 0; column < line.length(); column++) {
                int color = color(line.charAt(column));
                if (color == 0) continue;
                // A hair of overlap keeps neighbouring cells from showing seams.
                UiPaint.round(g, x + column * cell, y + row * cell, cell + .4f, cell + .4f,
                        0, UiPaint.withOpacity(color));
            }
        }
    }

    static float height(float size) {
        int columns = 0;
        for (String row : PIXELS) columns = Math.max(columns, row.length());
        return columns == 0 ? 0 : size / columns * PIXELS.length;
    }

    private static int color(char pixel) {
        return switch (pixel) {
            case 'k' -> 0xFF3A1F10; // crisp outline
            case 'o' -> 0xFFE8A33D; // toasted shell
            case 'O' -> 0xFFC4812A; // shaded shell
            case 'h' -> 0xFFF6C878; // shell highlight
            case 'g' -> 0xFF7CB342; // lettuce
            case 'G' -> 0xFF4E7F28; // lettuce shade
            case 'r' -> 0xFFD64545; // tomato
            case 'R' -> 0xFFA82F2F; // tomato shade
            case 'm' -> 0xFF8B5A3C; // meat
            default -> 0;
        };
    }
}
