package com.example.seeinvisible.gui;

import com.example.seeinvisible.AutoBuyConfig;
import com.example.seeinvisible.FunTimeCatalog;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Окно авто-покупки: один список предметов как в Lunex с плавной прокруткой.
 * У каждого предмета: иконка, название, переключатель, макс. цена за 1 шт (клик по ячейке) и мин. количество (- / +).
 */
public class AutoBuyGuiScreen extends Screen {

    private static final int MAX_W = 470;
    private static final int MAX_H = 360;
    private static final int HEADER = 24;
    private static final int PAD = 12;
    private static final int GAP = 6;
    private static final int ROW_H = 26;
    private static final int ROW_PITCH = 30;
    private static final int SECTION_H = 18;
    private static final int BTN_H = 18;

    private static final long ANIM_MS = 200;

    private static final int BG = 0xE6141418;
    private static final int ACCENT = 0xFF6C5CE7;
    private static final int ACCENT_2 = 0xFF00B4D8;
    private static final int SWITCH_OFF = 0xFF3A3A46;

    private static int winX = Integer.MIN_VALUE;
    private static int winY = 0;

    private final Screen parent;

    private int winW = MAX_W;
    private int winH = MAX_H;
    private int fieldW = 100;
    private int listX;
    private int listY;
    private int listW;
    private int listH;

    private final long openTime = System.currentTimeMillis();
    private long closeTime = 0;
    private boolean closing = false;
    private long lastFrameNs = System.nanoTime();

    private boolean dragging = false;
    private int dragOffX = 0;
    private int dragOffY = 0;
    private boolean draggingBar = false;

    private TextFieldWidget searchField;
    private TextFieldWidget keywordField;
    private TextFieldWidget priceField;

    /** Строки списка: String (заголовок раздела) или Entry. */
    private final List<Object> rows = new ArrayList<>();
    private int[] rowTop = new int[0];
    private int contentH = 0;

    private float scroll = 0f;
    private float scrollTarget = 0f;

    private final float[] hoverAnim = new float[FunTimeCatalog.ENTRIES.size()];
    private final float[] switchAnim = new float[FunTimeCatalog.ENTRIES.size()];
    private final float[] buttonHover = new float[4];
    private float closeHover = 0f;

    private FunTimeCatalog.Entry editing = null;

    public AutoBuyGuiScreen(Screen parent) {
        super(Text.literal("AutoBuy"));
        this.parent = parent;
        for (FunTimeCatalog.Entry entry : FunTimeCatalog.ENTRIES) {
            switchAnim[entry.index()] = AutoBuyConfig.isSelected(entry.id()) ? 1f : 0f;
        }
    }

    // ===================== подготовка =====================

    @Override
    protected void init() {
        winW = Math.min(MAX_W, this.width - 16);
        winH = Math.min(MAX_H, this.height - 16);
        if (winX == Integer.MIN_VALUE) {
            winX = (this.width - winW) / 2;
            winY = (this.height - winH) / 2;
        }
        clampWindow();

        fieldW = (winW - PAD * 2 - GAP) / 2;
        listX = PAD;
        listW = winW - PAD * 2;
        // сверху: шапка, поля, кнопки; снизу отступ
        listY = HEADER + 8 + 18 + GAP + BTN_H + GAP;
        listH = winH - listY - PAD;

        searchField = new TextFieldWidget(this.textRenderer, 0, 0, fieldW - 12, 14, Text.literal("Поиск"));
        searchField.setDrawsBackground(false);
        searchField.setPlaceholder(Text.literal("Поиск предмета..."));
        searchField.setChangedListener(text -> {
            scrollTarget = 0f;
            applyFilter();
        });
        this.addSelectableChild(searchField);

        int keywordW = winW - PAD * 2 - fieldW - GAP;
        keywordField = new TextFieldWidget(this.textRenderer, 0, 0, keywordW - 12, 14, Text.literal("Слова"));
        keywordField.setDrawsBackground(false);
        keywordField.setMaxLength(200);
        keywordField.setText(String.join(", ", AutoBuyConfig.keywords));
        keywordField.setPlaceholder(Text.literal("Свои слова в названии (через запятую)"));
        keywordField.setChangedListener(AutoBuyConfig::setKeywords);
        this.addSelectableChild(keywordField);

        priceField = new TextFieldWidget(this.textRenderer, 0, 0, 50, 12, Text.literal("Цена"));
        priceField.setDrawsBackground(false);
        priceField.setMaxLength(12);
        priceField.setTextPredicate(text -> text.isEmpty() || text.matches("\\d{1,12}"));
        priceField.setVisible(false);
        this.addSelectableChild(priceField);

        applyFilter();
    }

    private void clampWindow() {
        winX = Math.max(0, Math.min(winX, Math.max(0, this.width - winW)));
        winY = Math.max(0, Math.min(winY, Math.max(0, this.height - winH)));
    }

    private void applyFilter() {
        commitEdit();
        String query = searchField == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        rows.clear();
        String pendingSection = null;
        for (Object item : FunTimeCatalog.LAYOUT) {
            if (item instanceof String section) {
                pendingSection = section;
            } else {
                FunTimeCatalog.Entry entry = (FunTimeCatalog.Entry) item;
                if (query.isEmpty() || entry.label().toLowerCase(Locale.ROOT).contains(query)) {
                    if (pendingSection != null) {
                        rows.add(pendingSection);
                        pendingSection = null;
                    }
                    rows.add(entry);
                }
            }
        }
        rowTop = new int[rows.size()];
        int y = 0;
        for (int i = 0; i < rows.size(); i++) {
            rowTop[i] = y;
            y += rows.get(i) instanceof String ? SECTION_H : ROW_PITCH;
        }
        contentH = y;
        clampScroll();
    }

    private float maxScroll() {
        return Math.max(0, contentH - listH);
    }

    private void clampScroll() {
        scrollTarget = Math.max(0f, Math.min(scrollTarget, maxScroll()));
        scroll = Math.max(0f, Math.min(scroll, maxScroll()));
    }

    // ===================== редактирование цены =====================

    private void startEdit(FunTimeCatalog.Entry entry) {
        commitEdit();
        editing = entry;
        long price = AutoBuyConfig.getMaxPrice(entry.id());
        priceField.setText(price > 0 ? Long.toString(price) : "");
        priceField.setVisible(true);
        priceField.setFocused(true);
        this.setFocused(priceField);
    }

    private void commitEdit() {
        if (editing == null) {
            return;
        }
        String text = priceField.getText().trim();
        long value = 0;
        if (!text.isEmpty()) {
            try {
                value = Long.parseLong(text);
            } catch (NumberFormatException ignored) {
                value = 0;
            }
        }
        AutoBuyConfig.setMaxPrice(editing.id(), value);
        editing = null;
        priceField.setVisible(false);
        priceField.setFocused(false);
    }

    // ===================== анимация появления и закрытия =====================

    private float progress() {
        long now = System.currentTimeMillis();
        float t;
        if (closing) {
            t = 1f - RenderUtil.clamp01((now - closeTime) / (float) ANIM_MS);
        } else {
            t = RenderUtil.clamp01((now - openTime) / (float) ANIM_MS);
        }
        return 1f - (float) Math.pow(1f - t, 3.0);
    }

    @Override
    public void close() {
        if (!closing) {
            commitEdit();
            closing = true;
            closeTime = System.currentTimeMillis();
            dragging = false;
            draggingBar = false;
        }
    }

    @Override
    public void tick() {
        if (closing && System.currentTimeMillis() - closeTime >= ANIM_MS && this.client != null) {
            this.client.setScreen(parent);
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void removed() {
        commitEdit();
        AutoBuyConfig.save();
    }

    // ===================== геометрия =====================

    private static boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private int closeX() {
        return winX + winW - 24;
    }

    private int closeY() {
        return winY + 3;
    }

    private int buttonW() {
        return (winW - PAD * 2 - GAP * 3) / 4;
    }

    private int buttonX(int i) {
        return winX + PAD + i * (buttonW() + GAP);
    }

    private int buttonY() {
        return winY + HEADER + 8 + 18 + GAP;
    }

    /** Экранная координата Y строки с индексом i (с учётом прокрутки). */
    private int rowY(int i) {
        return winY + listY + rowTop[i] - Math.round(scroll);
    }

    // правая часть строки: [переключатель] [цена] [- n +]
    private int switchX() {
        return winX + listX + listW - 6 - 22 - 4;
    }

    private int priceX() {
        return switchX() - 8 - 62;
    }

    private int minMinusX() {
        return priceX() - 8 - 50;
    }

    private static final int PRICE_W = 62;
    private static final int MIN_W = 50;

    // ===================== рисование =====================

    private void text(DrawContext ctx, String s, int x, int y, int color, float p) {
        int col = RenderUtil.withAlpha(color, p);
        if ((col >>> 24) < 8) {
            return;
        }
        ctx.drawTextWithShadow(this.textRenderer, s, x, y, col);
    }

    private void centered(DrawContext ctx, String s, int cx, int y, int color, float p) {
        text(ctx, s, cx - this.textRenderer.getWidth(s) / 2, y, color, p);
    }

    private String buttonLabel(int index) {
        return switch (index) {
            case 0 -> "Все вкл";
            case 1 -> "Все выкл";
            case 2 -> "Покупать всё: " + (AutoBuyConfig.buyAll ? "ВКЛ" : "ВЫКЛ");
            default -> "Готово";
        };
    }

    private static String shortNumber(long v) {
        if (v >= 1_000_000) {
            return String.format(Locale.ROOT, "%.1fM", v / 1_000_000.0);
        }
        if (v >= 1_000) {
            return String.format(Locale.ROOT, "%.1fK", v / 1_000.0);
        }
        return Long.toString(v);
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

        // плавная прокрутка
        scroll += (scrollTarget - scroll) * Math.min(1f, dt * 14f);
        if (Math.abs(scrollTarget - scroll) < 0.05f) {
            scroll = scrollTarget;
        }

        context.fill(0, 0, this.width, this.height, RenderUtil.withAlpha(0x70000000, p));
        drawWindow(context, mouseX, mouseY, p, dt, delta);
    }

    private void drawWindow(DrawContext ctx, int mouseX, int mouseY, float p, float dt, float delta) {
        // лёгкий сдвиг вверх при появлении
        int slide = Math.round((1f - p) * 12f);
        int oy = winY;
        winY += slide;

        RenderUtil.fillRounded(ctx, winX, winY, winW, winH, 6, RenderUtil.withAlpha(BG, p));
        RenderUtil.drawRoundedBorder(ctx, winX, winY, winW, winH, 6, RenderUtil.withAlpha(ACCENT, p * 0.85f));

        // шапка
        text(ctx, "AutoBuy", winX + 12, winY + 8, 0xFFFFFFFF, p);
        text(ctx, "как в Lunex", winX + 12 + this.textRenderer.getWidth("AutoBuy") + 6, winY + 8, 0xFF7C7C88, p);
        String selectedText = "Выбрано: " + AutoBuyConfig.selected.size() + " / " + FunTimeCatalog.ENTRIES.size();
        text(ctx, selectedText, closeX() - 8 - this.textRenderer.getWidth(selectedText), winY + 8, 0xFF9A9AA6, p);

        for (int i = 0; i < winW - 2; i += 4) {
            int col = RenderUtil.lerpColor(ACCENT, ACCENT_2, i / (float) (winW - 2));
            ctx.fill(winX + 1 + i, winY + HEADER, winX + 5 + i, winY + HEADER + 1, RenderUtil.withAlpha(col, p * 0.9f));
        }

        boolean overClose = inside(mouseX, mouseY, closeX(), closeY(), 18, 18);
        closeHover += ((overClose ? 1f : 0f) - closeHover) * Math.min(1f, dt * 16f);
        if (closeHover > 0.02f) {
            RenderUtil.fillRounded(ctx, closeX(), closeY(), 18, 18, 4, RenderUtil.withAlpha(0x66FF4444, p * closeHover));
        }
        centered(ctx, "X", closeX() + 9, closeY() + 5, RenderUtil.lerpColor(0xFFAAAAAA, 0xFFFFFFFF, closeHover), p);

        // поля ввода
        int fy = winY + HEADER + 8;
        int keywordW = winW - PAD * 2 - fieldW - GAP;
        RenderUtil.fillRounded(ctx, winX + PAD, fy, fieldW, 18, 4, RenderUtil.withAlpha(0x28FFFFFF, p));
        RenderUtil.fillRounded(ctx, winX + PAD + fieldW + GAP, fy, keywordW, 18, 4, RenderUtil.withAlpha(0x28FFFFFF, p));
        searchField.setX(winX + PAD + 6);
        searchField.setY(fy + 2);
        keywordField.setX(winX + PAD + fieldW + GAP + 6);
        keywordField.setY(fy + 2);
        searchField.render(ctx, mouseX, mouseY, delta);
        keywordField.render(ctx, mouseX, mouseY, delta);

        // кнопки
        for (int i = 0; i < 4; i++) {
            int bx = buttonX(i);
            int by = buttonY();
            int bw = buttonW();
            boolean hover = inside(mouseX, mouseY, bx, by, bw, BTN_H);
            buttonHover[i] += ((hover ? 1f : 0f) - buttonHover[i]) * Math.min(1f, dt * 16f);
            boolean on = i == 2 && AutoBuyConfig.buyAll;
            int base = on ? 0x556C5CE7 : 0x2FFFFFFF;
            int fill = RenderUtil.lerpColor(base, 0x886C5CE7, buttonHover[i]);
            RenderUtil.fillRounded(ctx, bx, by, bw, BTN_H, 5, RenderUtil.withAlpha(fill, p));
            if (buttonHover[i] > 0.05f || on) {
                RenderUtil.drawRoundedBorder(ctx, bx, by, bw, BTN_H, 5,
                        RenderUtil.withAlpha(RenderUtil.lerpColor(0x886C5CE7, 0xFF8E80FF, buttonHover[i]), p));
            }
            centered(ctx, this.textRenderer.trimToWidth(buttonLabel(i), bw - 6), bx + bw / 2, by + 5, 0xFFFFFFFF, p);
        }

        drawList(ctx, mouseX, mouseY, p, dt, delta);
        winY = oy;
    }

    private void drawList(DrawContext ctx, int mouseX, int mouseY, float p, float dt, float delta) {
        int x0 = winX + listX;
        int y0 = winY + listY;
        if (rows.isEmpty()) {
            centered(ctx, "Ничего не найдено", winX + winW / 2, y0 + 10, 0xFF9A9AA6, p);
            return;
        }

        ctx.enableScissor(x0, y0, x0 + listW, y0 + listH);
        boolean showEdit = false;
        for (int i = 0; i < rows.size(); i++) {
            int ry = y0 + rowTop[i] - Math.round(scroll);
            int h = rows.get(i) instanceof String ? SECTION_H : ROW_H;
            if (ry + h < y0 || ry > y0 + listH) {
                continue;
            }
            Object row = rows.get(i);
            if (row instanceof String section) {
                text(ctx, section.toUpperCase(Locale.ROOT), x0 + 4, ry + 6, 0xFF8E80FF, p);
                ctx.fill(x0 + 4 + this.textRenderer.getWidth(section) + 8, ry + 10, x0 + listW - 10, ry + 11,
                        RenderUtil.withAlpha(0x33FFFFFF, p));
                continue;
            }
            FunTimeCatalog.Entry entry = (FunTimeCatalog.Entry) row;
            int idx = entry.index();
            boolean selected = AutoBuyConfig.isSelected(entry.id());
            float target = selected ? 1f : 0f;
            switchAnim[idx] += (target - switchAnim[idx]) * Math.min(1f, dt * 14f);
            if (Math.abs(target - switchAnim[idx]) < 0.01f) {
                switchAnim[idx] = target;
            }
            float anim = switchAnim[idx];

            boolean hover = inside(mouseX, mouseY, x0, ry, listW - 8, ROW_H)
                    && inside(mouseX, mouseY, x0, y0, listW, listH);
            hoverAnim[idx] += ((hover ? 1f : 0f) - hoverAnim[idx]) * Math.min(1f, dt * 16f);

            int bg = RenderUtil.lerpColor(0x22FFFFFF, 0x33FFFFFF, hoverAnim[idx]);
            bg = RenderUtil.lerpColor(bg, 0x446C5CE7, anim);
            RenderUtil.fillRounded(ctx, x0, ry, listW - 8, ROW_H, 5, RenderUtil.withAlpha(bg, p));
            if (anim > 0.05f) {
                RenderUtil.drawRoundedBorder(ctx, x0, ry, listW - 8, ROW_H, 5, RenderUtil.withAlpha(ACCENT, p * anim));
            }

            ctx.drawItem(entry.stack(), x0 + 6, ry + 5);
            int labelW = minMinusX() - (x0 + 28) - 6;
            text(ctx, this.textRenderer.trimToWidth(entry.label(), Math.max(20, labelW)), x0 + 28, ry + 9,
                    RenderUtil.lerpColor(0xFFB0B0BC, 0xFFFFFFFF, Math.max(anim, hoverAnim[idx])), p);

            // мин. количество: - n +
            int mx = minMinusX();
            int min = AutoBuyConfig.getMinCount(entry.id());
            RenderUtil.fillRounded(ctx, mx, ry + 5, MIN_W, 16, 4, RenderUtil.withAlpha(0x28FFFFFF, p));
            centered(ctx, "-", mx + 8, ry + 9, 0xFFCCCCD6, p);
            centered(ctx, Integer.toString(min), mx + MIN_W / 2, ry + 9, 0xFFFFFFFF, p);
            centered(ctx, "+", mx + MIN_W - 8, ry + 9, 0xFFCCCCD6, p);

            // макс. цена за 1 шт
            int px = priceX();
            RenderUtil.fillRounded(ctx, px, ry + 5, PRICE_W, 16, 4, RenderUtil.withAlpha(0x28FFFFFF, p));
            if (editing == entry) {
                RenderUtil.drawRoundedBorder(ctx, px, ry + 5, PRICE_W, 16, 4, RenderUtil.withAlpha(ACCENT_2, p));
                priceField.setX(px + 4);
                priceField.setY(ry + 8);
                priceField.setWidth(PRICE_W - 8);
                showEdit = true;
            } else {
                long price = AutoBuyConfig.getMaxPrice(entry.id());
                centered(ctx, price > 0 ? shortNumber(price) : "цена", px + PRICE_W / 2, ry + 9,
                        price > 0 ? 0xFFFFFFFF : 0xFF7C7C88, p);
            }

            // переключатель
            int sw = 22;
            int sh = 10;
            int sx = switchX();
            int sy = ry + (ROW_H - sh) / 2;
            RenderUtil.fillRounded(ctx, sx, sy, sw, sh, sh / 2,
                    RenderUtil.withAlpha(RenderUtil.lerpColor(SWITCH_OFF, ACCENT, anim), p));
            RenderUtil.fillCircle(ctx, sx + 5 + Math.round(anim * 12f), sy + sh / 2, 3,
                    RenderUtil.withAlpha(0xFFFFFFFF, p));
        }
        if (showEdit) {
            priceField.render(ctx, mouseX, mouseY, delta);
        }
        ctx.disableScissor();

        // полоса прокрутки
        if (maxScroll() > 0) {
            int barX = x0 + listW - 5;
            ctx.fill(barX, y0, barX + 3, y0 + listH, RenderUtil.withAlpha(0x22FFFFFF, p));
            int thumbH = Math.max(24, Math.round(listH * (listH / (float) contentH)));
            int thumbY = y0 + Math.round((listH - thumbH) * (scroll / maxScroll()));
            ctx.fill(barX, thumbY, barX + 3, thumbY + thumbH, RenderUtil.withAlpha(ACCENT, p));
        }
    }

    // ===================== мышь =====================

    private void scrollFromBar(double mouseY) {
        int y0 = winY + listY;
        int thumbH = Math.max(24, Math.round(listH * (listH / (float) contentH)));
        float t = (float) ((mouseY - y0 - thumbH / 2.0) / Math.max(1, listH - thumbH));
        scrollTarget = RenderUtil.clamp01(t) * maxScroll();
        scroll = scrollTarget;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (closing || progress() < 0.9f) {
            return true;
        }
        int mx = (int) mouseX;
        int my = (int) mouseY;

        // клик вне поля цены завершает ввод
        if (editing != null && !inside(mx, my, priceX(), 0, PRICE_W, this.height)) {
            commitEdit();
        }

        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != 0) {
            return true;
        }

        if (inside(mx, my, closeX(), closeY(), 18, 18)) {
            close();
            return true;
        }

        for (int i = 0; i < 4; i++) {
            if (inside(mx, my, buttonX(i), buttonY(), buttonW(), BTN_H)) {
                switch (i) {
                    case 0 -> AutoBuyConfig.selectAll();
                    case 1 -> AutoBuyConfig.clearSelection();
                    case 2 -> AutoBuyConfig.buyAll = !AutoBuyConfig.buyAll;
                    default -> close();
                }
                return true;
            }
        }

        // полоса прокрутки
        int y0 = winY + listY;
        int x0 = winX + listX;
        if (maxScroll() > 0 && inside(mx, my, x0 + listW - 9, y0, 9, listH)) {
            draggingBar = true;
            scrollFromBar(mouseY);
            return true;
        }

        // строки списка
        if (inside(mx, my, x0, y0, listW - 8, listH)) {
            for (int i = 0; i < rows.size(); i++) {
                if (!(rows.get(i) instanceof FunTimeCatalog.Entry entry)) {
                    continue;
                }
                int ry = rowY(i);
                if (my < ry || my >= ry + ROW_H) {
                    continue;
                }
                int minX = minMinusX();
                if (inside(mx, my, minX, ry + 5, 16, 16)) {
                    AutoBuyConfig.setMinCount(entry.id(), AutoBuyConfig.getMinCount(entry.id()) - 1);
                } else if (inside(mx, my, minX + MIN_W - 16, ry + 5, 16, 16)) {
                    AutoBuyConfig.setMinCount(entry.id(), AutoBuyConfig.getMinCount(entry.id()) + 1);
                } else if (inside(mx, my, priceX(), ry + 5, PRICE_W, 16)) {
                    startEdit(entry);
                } else {
                    AutoBuyConfig.toggle(entry.id());
                }
                return true;
            }
        }

        if (inside(mx, my, winX, winY, winW, HEADER)) {
            dragging = true;
            dragOffX = mx - winX;
            dragOffY = my - winY;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (draggingBar && button == 0) {
            scrollFromBar(mouseY);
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
        draggingBar = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scrollTarget -= (float) verticalAmount * 48f;
        clampScroll();
        return true;
    }

    // ===================== клавиатура =====================

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (editing != null && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            commitEdit();
            return true;
        }
        if (editing != null && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            commitEdit();
            return true;
        }
        if (super.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_RIGHT_CONTROL && System.currentTimeMillis() - openTime > 400) {
            close();
            return true;
        }
        return false;
    }
}
