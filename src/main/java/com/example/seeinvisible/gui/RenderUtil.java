package com.example.seeinvisible.gui;

import net.minecraft.client.gui.DrawContext;

/** Вспомогательные функции рисования: скруглённые прямоугольники, круги, цвета, прозрачность. */
final class RenderUtil {

    private RenderUtil() {
    }

    static float clamp01(float v) {
        return v < 0f ? 0f : Math.min(v, 1f);
    }

    /** Умножает прозрачность цвета ARGB на alpha (0..1). */
    static int withAlpha(int argb, float alpha) {
        int base = (argb >>> 24) & 0xFF;
        int a = Math.round(base * clamp01(alpha));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static int channel(int color, int shift) {
        return (color >>> shift) & 0xFF;
    }

    private static int lerp(int a, int b, float t) {
        return Math.round(a + (b - a) * t);
    }

    /** Плавный переход между двумя цветами ARGB. */
    static int lerpColor(int from, int to, float t) {
        t = clamp01(t);
        int a = lerp(channel(from, 24), channel(to, 24), t);
        int r = lerp(channel(from, 16), channel(to, 16), t);
        int g = lerp(channel(from, 8), channel(to, 8), t);
        int b = lerp(channel(from, 0), channel(to, 0), t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** Отступ слева/справа для строки i у скруглённого прямоугольника высотой h и радиусом r. */
    private static int inset(int i, int h, int r) {
        int row = Math.min(i, h - 1 - i);
        if (r <= 0 || row >= r) {
            return 0;
        }
        double dy = r - row - 0.5;
        return (int) Math.round(r - Math.sqrt(Math.max(0.0, r * r - dy * dy)));
    }

    static void fillRounded(DrawContext ctx, int x, int y, int w, int h, int r, int color) {
        for (int i = 0; i < h; i++) {
            int in = inset(i, h, r);
            if (x + in < x + w - in) {
                ctx.fill(x + in, y + i, x + w - in, y + i + 1, color);
            }
        }
    }

    /** Тонкая (1 пиксель) обводка скруглённого прямоугольника. */
    static void drawRoundedBorder(DrawContext ctx, int x, int y, int w, int h, int r, int color) {
        for (int i = 0; i < h; i++) {
            int in = inset(i, h, r);
            if (i == 0 || i == h - 1) {
                ctx.fill(x + in, y + i, x + w - in, y + i + 1, color);
                continue;
            }
            int prev = inset(i - 1, h, r);
            int next = inset(i + 1, h, r);
            int len = Math.max(in + 1, Math.max(prev, next));
            ctx.fill(x + in, y + i, x + len, y + i + 1, color);
            ctx.fill(x + w - len, y + i, x + w - in, y + i + 1, color);
        }
    }

    static void fillCircle(DrawContext ctx, int cx, int cy, int r, int color) {
        fillRounded(ctx, cx - r, cy - r, r * 2, r * 2, r, color);
    }
}
