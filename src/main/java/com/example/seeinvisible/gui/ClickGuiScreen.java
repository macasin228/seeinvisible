package com.example.seeinvisible.gui;

import com.example.seeinvisible.AutoBuyConfig;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** Главное окно ClickGUI: список функций с переключателями и бинд-кнопками, плавная анимация, перетаскивание. */
public class ClickGuiScreen extends Screen {

    // ----- размеры и цвета -----
    private static final int W = 320;
    private static final int H = 320;
    private static final int HEADER = 24;
    private static final int ROW_H = 28;
    private static final int LIST_TOP = 32;
    private static final int PAD = 16;

    private static final int SWITCH_W = 26;
    private static final int SWITCH_H = 12;
    private static final int BIND_W = 58;
    private static final int BIND_H = 16;

    private static final int BTN_W = W - 24;
    private static final int BTN_H = 24;

    private static final long ANIM_MS = 220;

    // диапазон ползунка наценки AutoSell (в процентах)
    private static final int PERCENT_MIN = -50;
    private static final int PERCENT_MAX = 100;

    private static final int BG = 0xE6141418;
    private static final int ACCENT = 0xFF6C5CE7;
    private static final int ACCENT_2 = 0xFF00B4D8;
    private static final int SWITCH_OFF = 0xFF3A3A46;

    // ----- положение окна запоминается между открытиями -----
    private static int winX = Integer.MIN_VALUE;
    private static int winY = 0;

    private final long openTime = System.currentTimeMillis();
    private long closeTime = 0;
    private boolean closing = false;
    private long lastFrameNs = System.nanoTime();

    private boolean dragging = false;
    private int dragOffX = 0;
    private int dragOffY = 0;

    private Module listening = null;
    private float buttonHover = 0f;
    private float closeHover = 0f;
    private boolean listeningSellKey = false;
    private boolean draggingSlider = false;

    public ClickGuiScreen() {
        super(Text.literal("ClickGUI"));
    }

    @Override
    protected void init() {
        if (winX == Integer.MIN_VALUE) {
            winX = (this.width - W) / 2;
            winY = (this.height - H) / 2;
        }
        clampWindow();
    }

    private void clampWindow() {
        winX = Math.max(0, Math.min(winX, Math.max(0, this.width - W)));
        winY = Math.max(0, Math.min(winY, Math.max(0, this.height - H)));
    }

    // ===================== анимация появления / закрытия =====================

    private float progress() {
        long now = System.currentTimeMillis();
        float t;
        if (closing) {
            t = 1f - RenderUtil.clamp01((now - closeTime) / (float) ANIM_MS);
        } else {
            t = RenderUtil.clamp01((now - openTime) / (float) ANIM_MS);
        }
        return 1f - (float) Math.pow(1f - t, 3.0); // плавное замедление
    }

    @Override
    public void close() {
        if (!closing) {
            closing = true;
            closeTime = System.currentTimeMillis();
            listening = null;
            listeningSellKey = false;
            draggingSlider = false;
            dragging = false;
        }
    }

    @Override
    public void tick() {
        if (closing && System.currentTimeMillis() - closeTime >= ANIM_MS && this.client != null) {
            this.client.setScreen(null);
        }
    }

    @Override
    public boolean shouldPause() {
        return false; // игра не ставится на паузу
    }

    // ===================== геометрия =====================

    private int rowY(int index) {
        return winY + LIST_TOP + index * ROW_H;
    }

    private int switchX() {
        return winX + W - PAD - SWITCH_W;
    }

    private int bindX() {
        return switchX() - 8 - BIND_W;
    }

    private int buttonX() {
        return winX + 12;
    }

    private int buttonY() {
        return winY + H - 36;
    }

    private int closeX() {
        return winX + W - 24;
    }

    private int closeY() {
        return winY + 3;
    }

    // ----- блок настроек AutoSell (под списком функций) -----

    private int settingsY() {
        return winY + LIST_TOP + ModuleManager.MODULES.size() * ROW_H + 4;
    }

    private int sliderRowY() {
        return settingsY() + 16;
    }

    private int modeRowY() {
        return settingsY() + 40;
    }

    private int sellKeyRowY() {
        return settingsY() + 64;
    }

    private int sliderX() {
        return winX + 96;
    }

    private int sliderW() {
        return W - 96 - PAD - 46;
    }

    private int percentFromMouse(int mx) {
        float t = RenderUtil.clamp01((mx - sliderX()) / (float) sliderW());
        return PERCENT_MIN + Math.round(t * (PERCENT_MAX - PERCENT_MIN));
    }

    private static boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ===================== рисование =====================

    private void text(DrawContext ctx, String s, int x, int y, int color, float p) {
        int col = RenderUtil.withAlpha(color, p);
        if ((col >>> 24) < 8) {
            return; // слишком прозрачный текст игра рисует непрозрачным, поэтому пропускаем
        }
        ctx.drawTextWithShadow(this.textRenderer, s, x, y, col);
    }

    private void centered(DrawContext ctx, String s, int cx, int y, int color, float p) {
        text(ctx, s, cx - this.textRenderer.getWidth(s) / 2, y, color, p);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        long nowNs = System.nanoTime();
        float dt = Math.min(0.05f, (nowNs - lastFrameNs) / 1_000_000_000f);
        lastFrameNs = nowNs;

        float p = progress();
        if (p < 0.03f) {
            return;
        }

        // плавное движение ползунков и подсветки
        for (Module m : ModuleManager.MODULES) {
            float target = m.isEnabled() ? 1f : 0f;
            m.anim += (target - m.anim) * Math.min(1f, dt * 14f);
            if (Math.abs(target - m.anim) < 0.01f) {
                m.anim = target;
            }
        }
        boolean overButton = inside(mouseX, mouseY, buttonX(), buttonY(), BTN_W, BTN_H);
        buttonHover += ((overButton ? 1f : 0f) - buttonHover) * Math.min(1f, dt * 16f);
        boolean overClose = inside(mouseX, mouseY, closeX(), closeY(), 18, 18);
        closeHover += ((overClose ? 1f : 0f) - closeHover) * Math.min(1f, dt * 16f);

        // затемнение экрана
        context.fill(0, 0, this.width, this.height, RenderUtil.withAlpha(0x70000000, p));

        // увеличение окна от центра при появлении
        float scale = 0.92f + 0.08f * p;
        float cx = winX + W / 2f;
        float cy = winY + H / 2f;
        context.getMatrices().push();
        context.getMatrices().translate(cx, cy, 0f);
        context.getMatrices().scale(scale, scale, 1f);
        context.getMatrices().translate(-cx, -cy, 0f);

        drawWindow(context, mouseX, mouseY, p);

        context.getMatrices().pop();
    }

    private void drawWindow(DrawContext ctx, int mouseX, int mouseY, float p) {
        // фон и обводка
        RenderUtil.fillRounded(ctx, winX, winY, W, H, 6, RenderUtil.withAlpha(BG, p));
        RenderUtil.drawRoundedBorder(ctx, winX, winY, W, H, 6, RenderUtil.withAlpha(ACCENT, p * 0.85f));

        // шапка
        text(ctx, "SeeInvisible", winX + 12, winY + 8, 0xFFFFFFFF, p);
        text(ctx, "v1.0", winX + 12 + this.textRenderer.getWidth("SeeInvisible") + 6, winY + 8, 0xFF7C7C88, p);

        // градиентная линия под шапкой
        for (int i = 0; i < W - 2; i += 2) {
            int col = RenderUtil.lerpColor(ACCENT, ACCENT_2, i / (float) (W - 2));
            ctx.fill(winX + 1 + i, winY + HEADER, winX + 3 + i, winY + HEADER + 1, RenderUtil.withAlpha(col, p * 0.9f));
        }

        // кнопка закрытия X
        if (closeHover > 0.02f) {
            RenderUtil.fillRounded(ctx, closeX(), closeY(), 18, 18, 4,
                    RenderUtil.withAlpha(0x66FF4444, p * closeHover));
        }
        centered(ctx, "X", closeX() + 9, closeY() + 5,
                RenderUtil.lerpColor(0xFFAAAAAA, 0xFFFFFFFF, closeHover), p);

        // строки с функциями
        for (int i = 0; i < ModuleManager.MODULES.size(); i++) {
            Module m = ModuleManager.MODULES.get(i);
            int ry = rowY(i);

            boolean hoverRow = inside(mouseX, mouseY, winX + 8, ry, W - 16, ROW_H - 4);
            if (hoverRow) {
                RenderUtil.fillRounded(ctx, winX + 8, ry, W - 16, ROW_H - 4, 5, RenderUtil.withAlpha(0x22FFFFFF, p));
            }

            // название
            int nameColor = RenderUtil.lerpColor(0xFF9A9AA6, 0xFFFFFFFF, m.anim);
            text(ctx, m.name, winX + PAD, ry + 8, nameColor, p);

            // кнопка бинда [KEY]
            boolean isListening = listening == m;
            boolean hoverBind = inside(mouseX, mouseY, bindX(), ry + 4, BIND_W, BIND_H);
            int bindBg = isListening ? 0x556C5CE7 : (hoverBind ? 0x44FFFFFF : 0x28FFFFFF);
            RenderUtil.fillRounded(ctx, bindX(), ry + 4, BIND_W, BIND_H, 4, RenderUtil.withAlpha(bindBg, p));
            String label = isListening ? "[...]" : "[" + ModuleManager.keyName(m.key) + "]";
            centered(ctx, label, bindX() + BIND_W / 2, ry + 8, isListening ? 0xFFFFFFFF : 0xFFC8C8D2, p);

            // переключатель-ползунок
            int sx = switchX();
            int sy = ry + 6;
            int track = RenderUtil.lerpColor(SWITCH_OFF, ACCENT, m.anim);
            RenderUtil.fillRounded(ctx, sx, sy, SWITCH_W, SWITCH_H, SWITCH_H / 2, RenderUtil.withAlpha(track, p));
            int knobX = sx + 6 + Math.round(m.anim * 14f);
            RenderUtil.fillCircle(ctx, knobX, sy + SWITCH_H / 2, 4, RenderUtil.withAlpha(0xFFFFFFFF, p));
        }

        drawSellSettings(ctx, mouseX, mouseY, p);

        // подсказка
        text(ctx, "ЛКМ по [КЛАВИША] - назначить, Esc/Backspace - сбросить",
                winX + 12, winY + H - 52, 0xFF666672, p);

        // широкая кнопка "Настроить AutoBuy GUI" с hover-эффектом
        int bx = buttonX();
        int by = buttonY();
        int fill = RenderUtil.lerpColor(0x446C5CE7, 0xAA6C5CE7, buttonHover);
        RenderUtil.fillRounded(ctx, bx, by, BTN_W, BTN_H, 6, RenderUtil.withAlpha(fill, p));
        RenderUtil.drawRoundedBorder(ctx, bx, by, BTN_W, BTN_H, 6,
                RenderUtil.withAlpha(RenderUtil.lerpColor(0x886C5CE7, 0xFF8E80FF, buttonHover), p));
        centered(ctx, "Настроить AutoBuy GUI", bx + BTN_W / 2, by + 8, 0xFFFFFFFF, p);
    }

    /** Настройки авто-продажи: наценка (ползунок), режим продажи и клавиша продажи. */
    private void drawSellSettings(DrawContext ctx, int mouseX, int mouseY, float p) {
        text(ctx, "Настройки AutoSell", winX + PAD, settingsY(), 0xFF9A8CFF, p);

        // ползунок наценки
        int ry = sliderRowY();
        text(ctx, "Наценка", winX + PAD, ry + 5, 0xFFC8C8D2, p);
        int tx = sliderX();
        int tw = sliderW();
        int ty = ry + 7;
        int range = PERCENT_MAX - PERCENT_MIN;
        float t = (AutoBuyConfig.sellPercent - PERCENT_MIN) / (float) range;

        RenderUtil.fillRounded(ctx, tx, ty, tw, 4, 2, RenderUtil.withAlpha(SWITCH_OFF, p));
        RenderUtil.fillRounded(ctx, tx, ty, Math.max(4, Math.round(t * tw)), 4, 2, RenderUtil.withAlpha(ACCENT, p));
        int zeroX = tx + Math.round((-PERCENT_MIN) / (float) range * tw);
        ctx.fill(zeroX, ty - 2, zeroX + 1, ty + 6, RenderUtil.withAlpha(0x88FFFFFF, p));
        RenderUtil.fillCircle(ctx, tx + Math.round(t * tw), ty + 2, 5, RenderUtil.withAlpha(0xFFFFFFFF, p));

        int percent = AutoBuyConfig.sellPercent;
        String percentText = (percent > 0 ? "+" : "") + percent + "%";
        text(ctx, percentText, tx + tw + 10, ry + 5, 0xFFFFFFFF, p);

        // переключатель режима продажи
        int my = modeRowY();
        boolean hoverMode = inside(mouseX, mouseY, winX + PAD, my, W - 2 * PAD, 18);
        RenderUtil.fillRounded(ctx, winX + PAD, my, W - 2 * PAD, 18, 4,
                RenderUtil.withAlpha(hoverMode ? 0x44FFFFFF : 0x28FFFFFF, p));
        centered(ctx, AutoBuyConfig.sellOnBuy
                        ? "Режим: продажа сразу после покупки"
                        : "Режим: продажа по забинженной клавише",
                winX + W / 2, my + 5, 0xFFFFFFFF, p);

        // клавиша продажи
        int ky = sellKeyRowY();
        text(ctx, "Клавиша продажи", winX + PAD, ky + 5, 0xFFC8C8D2, p);
        int kbx = winX + W - PAD - BIND_W;
        boolean hoverKey = inside(mouseX, mouseY, kbx, ky, BIND_W, 18);
        int keyBg = listeningSellKey ? 0x556C5CE7 : (hoverKey ? 0x44FFFFFF : 0x28FFFFFF);
        RenderUtil.fillRounded(ctx, kbx, ky, BIND_W, 18, 4, RenderUtil.withAlpha(keyBg, p));
        String keyLabel = listeningSellKey ? "[...]" : "[" + ModuleManager.keyName(AutoBuyConfig.sellKey) + "]";
        centered(ctx, keyLabel, kbx + BIND_W / 2, ky + 5, listeningSellKey ? 0xFFFFFFFF : 0xFFC8C8D2, p);
    }

    // ===================== мышь =====================

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (closing || progress() < 0.9f) {
            return true;
        }
        int mx = (int) mouseX;
        int my = (int) mouseY;

        // любой клик отменяет ожидание клавиши
        if (listening != null || listeningSellKey) {
            listening = null;
            listeningSellKey = false;
            return true;
        }
        if (button != 0) {
            return true;
        }

        if (inside(mx, my, closeX(), closeY(), 18, 18)) {
            close();
            return true;
        }

        if (inside(mx, my, buttonX(), buttonY(), BTN_W, BTN_H)) {
            this.client.setScreen(new com.example.seeinvisible.AutoBuyMenuScreen(this));
            return true;
        }

        for (int i = 0; i < ModuleManager.MODULES.size(); i++) {
            Module m = ModuleManager.MODULES.get(i);
            int ry = rowY(i);

            if (inside(mx, my, bindX(), ry + 4, BIND_W, BIND_H)) {
                listening = m;
                return true;
            }
            // переключатель и название: клик по ним включает / выключает функцию
            boolean onSwitch = inside(mx, my, switchX() - 2, ry, SWITCH_W + 4, ROW_H - 4);
            boolean onName = inside(mx, my, winX + 8, ry, bindX() - winX - 12, ROW_H - 4);
            if (onSwitch || onName) {
                m.toggle();
                return true;
            }
        }

        // настройки AutoSell: ползунок, режим, клавиша продажи
        if (inside(mx, my, sliderX() - 6, sliderRowY(), sliderW() + 12, 18)) {
            draggingSlider = true;
            AutoBuyConfig.sellPercent = percentFromMouse(mx);
            return true;
        }
        if (inside(mx, my, winX + PAD, modeRowY(), W - 2 * PAD, 18)) {
            AutoBuyConfig.sellOnBuy = !AutoBuyConfig.sellOnBuy;
            AutoBuyConfig.save();
            return true;
        }
        if (inside(mx, my, winX + W - PAD - BIND_W, sellKeyRowY(), BIND_W, 18)) {
            listeningSellKey = true;
            return true;
        }

        // перетаскивание за шапку
        if (inside(mx, my, winX, winY, W, HEADER)) {
            dragging = true;
            dragOffX = mx - winX;
            dragOffY = my - winY;
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (draggingSlider && button == 0) {
            AutoBuyConfig.sellPercent = percentFromMouse((int) mouseX);
            return true;
        }
        if (dragging && button == 0) {
            winX = (int) mouseX - dragOffX;
            winY = (int) mouseY - dragOffY;
            clampWindow();
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = false;
        if (draggingSlider) {
            draggingSlider = false;
            AutoBuyConfig.save();
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    // ===================== клавиатура =====================

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // режим ожидания клавиши продажи
        if (listeningSellKey) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                AutoBuyConfig.sellKey = GLFW.GLFW_KEY_UNKNOWN;
            } else {
                AutoBuyConfig.sellKey = keyCode;
            }
            listeningSellKey = false;
            AutoBuyConfig.save();
            return true;
        }

        // режим ожидания клавиши для бинда
        if (listening != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                listening.key = GLFW.GLFW_KEY_UNKNOWN;
            } else {
                listening.key = keyCode;
            }
            listening = null;
            return true;
        }

        // клавиша открытия меню закрывает его (первые 0,4 секунды игнорируем, чтобы не закрыть сразу при повторе клавиши)
        if (ClickGuiMod.openKey != null
                && ClickGuiMod.openKey.matchesKey(keyCode, scanCode)
                && System.currentTimeMillis() - openTime > 400) {
            close();
            return true;
        }

        return super.keyPressed(keyCode, scanCode, modifiers); // Esc закрывает через close()
    }
}
