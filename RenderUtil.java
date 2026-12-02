package com.example.seeinvisible.gui;

import net.minecraft.client.gui.DrawContext;

/** Вспомогательные функции рисования: скруглённые прямоугольники, круги, цвета, прозрачность. */
public final class RenderUtil {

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

    /** Скруглённый прямоугольник: середина одним вызовом, скруглённые края построчно только у углов. */
    static void fillRounded(DrawContext ctx, int x, int y, int w, int h, int r, int color) {
        if (w <= 0 || h <= 0) {
            return;
        }
        r = Math.min(r, Math.min(w, h) / 2);
        if (r <= 0) {
            ctx.fill(x, y, x + w, y + h, color);
            return;
        }
        for (int i = 0; i < r; i++) {
            int in = inset(i, h, r);
            ctx.fill(x + in, y + i, x + w - in, y + i + 1, color);
            ctx.fill(x + in, y + h - 1 - i, x + w - in, y + h - i, color);
        }
        if (h - 2 * r > 0) {
            ctx.fill(x, y + r, x + w, y + h - r, color);
        }
    }

    /** Тонкая (1 пиксель) обводка скруглённого прямоугольника. */
    static void drawRoundedBorder(DrawContext ctx, int x, int y, int w, int h, int r, int color) {
        if (w <= 0 || h <= 0) {
            return;
        }
        r = Math.min(r, Math.min(w, h) / 2);
        if (r <= 0) {
            ctx.fill(x, y, x + w, y + 1, color);
            ctx.fill(x, y + h - 1, x + w, y + h, color);
            ctx.fill(x, y + 1, x + 1, y + h - 1, color);
            ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
            return;
        }
        for (int i = 0; i < r; i++) {
            int in = inset(i, h, r);
            int prev = i == 0 ? in : inset(i - 1, h, r);
            if (i == 0) {
                ctx.fill(x + in, y, x + w - in, y + 1, color);
                ctx.fill(x + in, y + h - 1, x + w - in, y + h, color);
            } else {
                int len = Math.max(in + 1, prev);
                ctx.fill(x + in, y + i, x + len, y + i + 1, color);
                ctx.fill(x + w - len, y + i, x + w - in, y + i + 1, color);
                ctx.fill(x + in, y + h - 1 - i, x + len, y + h - i, color);
                ctx.fill(x + w - len, y + h - 1 - i, x + w - in, y + h - i, color);
            }
        }
        if (h - 2 * r > 0) {
            ctx.fill(x, y + r, x + 1, y + h - r, color);
            ctx.fill(x + w - 1, y + r, x + w, y + h - r, color);
        }
    }

    static void fillCircle(DrawContext ctx, int cx, int cy, int r, int color) {
        fillRounded(ctx, cx - r, cy - r, r * 2, r * 2, r, color);
    }
}
