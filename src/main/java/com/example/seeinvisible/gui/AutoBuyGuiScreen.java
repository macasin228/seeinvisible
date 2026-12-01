package com.example.seeinvisible.gui;

import com.example.seeinvisible.AutoBuyConfig;
import com.example.seeinvisible.FunTimeCatalog;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Окно выбора предметов для авто-покупки в стиле ClickGUI: тёмное скруглённое окно, плавное появление,
 * переключатели-ползунки у каждого предмета, перетаскивание за шапку.
 * Внизу две строки кнопок на всю ширину окна: страницы и управление.
 */
public class AutoBuyGuiScreen extends Screen {

    private static final int MAX_W = 440;
    private static final int MAX_H = 340;
    private static final int HEADER = 24;
    private static final int PAD = 12;
    private static final int GAP = 6;
    private static final int CELL_H = 22;
    private static final int ROW_PITCH = 26;
    private static final int BTN_H = 20;
    private static final int LIST_TOP = 58;

    private static final long ANIM_MS = 220;

    private static final int BG = 0xE6141418;
    private static final int ACCENT = 0xFF6C5CE7;
    private static final int ACCENT_2 = 0xFF00B4D8;
    private static final int SWITCH_OFF = 0xFF3A3A46;

    private static int winX = Integer.MIN_VALUE;
    private static int winY = 0;

    private final Screen parent;

    private int winW = MAX_W;
    private int winH = MAX_H;
    private int cols = 2;
    private int rows = 6;
    private int cellW = 100;
    private int fieldW = 100;
    private int page = 0;

    private final long openTime = System.currentTimeMillis();
    private long closeTime = 0;
    private boolean closing = false;
    private long lastFrameNs = System.nanoTime();

    private boolean dragging = false;
    private int dragOffX = 0;
    private int dragOffY = 0;

    private TextFieldWidget searchField;
    private TextFieldWidget keywordField;

    private List<FunTimeCatalog.Entry> filtered = new ArrayList<>();
    private final Map<String, Float> switchAnim = new HashMap<>();
    private final float[] buttonHover = new float[6];
    private float closeHover = 0f;

    public AutoBuyGuiScreen(Screen parent) {
        super(Text.literal("AutoBuy"));
        this.parent = parent;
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

        cols = winW >= 380 ? 2 : 1;
        cellW = (winW - PAD * 2 - (cols - 1) * GAP) / cols;
        rows = Math.max(1, (winH - 76 - LIST_TOP + (ROW_PITCH - CELL_H)) / ROW_PITCH);
        fieldW = (winW - PAD * 2 - GAP) / 2;

        searchField = new TextFieldWidget(this.textRenderer, 0, 0, fieldW - 12, 14, Text.literal("Поиск"));
        searchField.setDrawsBackground(false);
        searchField.setPlaceholder(Text.literal("Поиск по списку..."));
        searchField.setChangedListener(text -> {
            page = 0;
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

        // запоминаем талисманы и сферы из инвентаря
        if (this.client != null && this.client.player != null) {
            AutoBuyConfig.discoverFromInventory(this.client.player.getInventory());
        }

        applyFilter();
    }

    private void clampWindow() {
        winX = Math.max(0, Math.min(winX, Math.max(0, this.width - winW)));
        winY = Math.max(0, Math.min(winY, Math.max(0, this.height - winH)));
    }

    /** Постоянный список FunTime плюс найденные на аукционе талисманы и сферы (каждый отдельно). */
    private List<FunTimeCatalog.Entry> allEntries() {
        List<FunTimeCatalog.Entry> list = new ArrayList<>(FunTimeCatalog.ENTRIES);
        List<String> names = new ArrayList<>(AutoBuyConfig.discovered);
        names.sort(String.CASE_INSENSITIVE_ORDER);
        for (String name : names) {
            list.add(AutoBuyConfig.foundEntry(name));
        }
        return list;
    }

    private void applyFilter() {
        String query = searchField == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        List<FunTimeCatalog.Entry> result = new ArrayList<>();
        for (FunTimeCatalog.Entry entry : allEntries()) {
            if (query.isEmpty() || entry.label().toLowerCase(Locale.ROOT).contains(query)) {
                result.add(entry);
            }
        }
        filtered = result;
        clampPage();
    }

    private int perPage() {
        return cols * rows;
    }

    private int pageCount() {
        return Math.max(1, (filtered.size() + perPage() - 1) / perPage());
    }

    private void clampPage() {
        int pages = pageCount();
        if (page >= pages) {
            page = pages - 1;
        }
        if (page < 0) {
            page = 0;
        }
    }

    private void changePage(int delta) {
        page += delta;
        clampPage();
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
            closing = true;
            closeTime = System.currentTimeMillis();
            dragging = false;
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
        AutoBuyConfig.save();
    }

    // ===================== геометрия =====================

    private static boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private int buttonX(int index) {
        int bw = (winW - PAD * 2 - GAP * 2) / 3;
        return winX + PAD + (index % 3) * (bw + GAP);
    }

    private int buttonW(int index) {
        int bw = (winW - PAD * 2 - GAP * 2) / 3;
        return index % 3 == 2 ? winW - PAD * 2 - (bw + GAP) * 2 : bw;
    }

    private int buttonY(int index) {
        return winY + winH - 56 + (index / 3) * 26;
    }

    private int cellX(int i) {
        return winX + PAD + (i % cols) * (cellW + GAP);
    }

    private int cellY(int i) {
        return winY + LIST_TOP + (i / cols) * ROW_PITCH;
    }

    private int closeX() {
        return winX + winW - 24;
    }

    private int closeY() {
        return winY + 3;
    }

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
            case 0 -> "< Назад";
            case 1 -> "Страница " + (page + 1) + " из " + pageCount();
            case 2 -> "Вперёд >";
            case 3 -> "Покупать всё: " + (AutoBuyConfig.buyAll ? "ВКЛ" : "ВЫКЛ");
            case 4 -> "Снять весь выбор";
            default -> "Готово";
        };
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

        // затемнение экрана
        context.fill(0, 0, this.width, this.height, RenderUtil.withAlpha(0x70000000, p));

        // появление: окно увеличивается от центра
        float scale = 0.92f + 0.08f * p;
        float cx = winX + winW / 2f;
        float cy = winY + winH / 2f;
        context.getMatrices().push();
        context.getMatrices().translate(cx, cy, 0f);
        context.getMatrices().scale(scale, scale, 1f);
        context.getMatrices().translate(-cx, -cy, 0f);

        drawWindow(context, mouseX, mouseY, p, dt, delta);

        context.getMatrices().pop();
    }

    private void drawWindow(DrawContext ctx, int mouseX, int mouseY, float p, float dt, float delta) {
        // фон и обводка
        RenderUtil.fillRounded(ctx, winX, winY, winW, winH, 6, RenderUtil.withAlpha(BG, p));
        RenderUtil.drawRoundedBorder(ctx, winX, winY, winW, winH, 6, RenderUtil.withAlpha(ACCENT, p * 0.85f));

        // шапка
        text(ctx, "AutoBuy", winX + 12, winY + 8, 0xFFFFFFFF, p);
        text(ctx, "список предметов", winX + 12 + this.textRenderer.getWidth("AutoBuy") + 6, winY + 8, 0xFF7C7C88, p);
        String selectedText = "Выбрано: " + AutoBuyConfig.selected.size();
        text(ctx, selectedText, closeX() - 8 - this.textRenderer.getWidth(selectedText), winY + 8, 0xFF9A9AA6, p);

        for (int i = 0; i < winW - 2; i += 2) {
            int col = RenderUtil.lerpColor(ACCENT, ACCENT_2, i / (float) (winW - 2));
            ctx.fill(winX + 1 + i, winY + HEADER, winX + 3 + i, winY + HEADER + 1, RenderUtil.withAlpha(col, p * 0.9f));
        }

        // кнопка закрытия
        boolean overClose = inside(mouseX, mouseY, closeX(), closeY(), 18, 18);
        closeHover += ((overClose ? 1f : 0f) - closeHover) * Math.min(1f, dt * 16f);
        if (closeHover > 0.02f) {
            RenderUtil.fillRounded(ctx, closeX(), closeY(), 18, 18, 4, RenderUtil.withAlpha(0x66FF4444, p * closeHover));
        }
        centered(ctx, "X", closeX() + 9, closeY() + 5, RenderUtil.lerpColor(0xFFAAAAAA, 0xFFFFFFFF, closeHover), p);

        // поля ввода
        int fy = winY + 32;
        int keywordW = winW - PAD * 2 - fieldW - GAP;
        RenderUtil.fillRounded(ctx, winX + PAD, fy, fieldW, 18, 4, RenderUtil.withAlpha(0x28FFFFFF, p));
        RenderUtil.fillRounded(ctx, winX + PAD + fieldW + GAP, fy, keywordW, 18, 4, RenderUtil.withAlpha(0x28FFFFFF, p));
        searchField.setX(winX + PAD + 6);
        searchField.setY(fy + 2);
        keywordField.setX(winX + PAD + fieldW + GAP + 6);
        keywordField.setY(fy + 2);
        searchField.render(ctx, mouseX, mouseY, delta);
        keywordField.render(ctx, mouseX, mouseY, delta);

        // список предметов
        if (filtered.isEmpty()) {
            centered(ctx, "Ничего не найдено", winX + winW / 2, winY + LIST_TOP + 10, 0xFF9A9AA6, p);
        }
        int start = page * perPage();
        for (int i = 0; i < perPage(); i++) {
            int index = start + i;
            if (index >= filtered.size()) {
                break;
            }
            FunTimeCatalog.Entry entry = filtered.get(index);
            int cx = cellX(i);
            int cy = cellY(i);

            boolean selected = AutoBuyConfig.isSelected(entry.id());
            float anim = switchAnim.getOrDefault(entry.id(), selected ? 1f : 0f);
            anim += ((selected ? 1f : 0f) - anim) * Math.min(1f, dt * 14f);
            if (Math.abs((selected ? 1f : 0f) - anim) < 0.01f) {
                anim = selected ? 1f : 0f;
            }
            switchAnim.put(entry.id(), anim);

            boolean hover = inside(mouseX, mouseY, cx, cy, cellW, CELL_H);
            int bg = RenderUtil.lerpColor(hover ? 0x33FFFFFF : 0x22FFFFFF, 0x446C5CE7, anim);
            RenderUtil.fillRounded(ctx, cx, cy, cellW, CELL_H, 5, RenderUtil.withAlpha(bg, p));
            if (anim > 0.05f) {
                RenderUtil.drawRoundedBorder(ctx, cx, cy, cellW, CELL_H, 5, RenderUtil.withAlpha(ACCENT, p * anim));
            }

            if (p > 0.35f) {
                ctx.drawItem(new ItemStack(entry.icon()), cx + 4, cy + 3);
            }
            String label = this.textRenderer.trimToWidth(entry.label(), cellW - 26 - 34);
            text(ctx, label, cx + 26, cy + 7, RenderUtil.lerpColor(0xFFB0B0BC, 0xFFFFFFFF, anim), p);

            // переключатель-ползунок справа
            int sw = 22;
            int sh = 10;
            int sx = cx + cellW - 6 - sw;
            int sy = cy + (CELL_H - sh) / 2;
            RenderUtil.fillRounded(ctx, sx, sy, sw, sh, sh / 2,
                    RenderUtil.withAlpha(RenderUtil.lerpColor(SWITCH_OFF, ACCENT, anim), p));
            RenderUtil.fillCircle(ctx, sx + 5 + Math.round(anim * 12f), sy + sh / 2, 3,
                    RenderUtil.withAlpha(0xFFFFFFFF, p));
        }

        // подсказка
        String hint = AutoBuyConfig.discovered.isEmpty()
                ? "Откройте /ah и пролистайте аукцион: талисманы и сферы появятся в списке"
                : "Клик по предмету: разрешить или запретить его покупку";
        text(ctx, this.textRenderer.trimToWidth(hint, winW - PAD * 2), winX + PAD, winY + winH - 70, 0xFF666672, p);

        // кнопки внизу: две строки на всю ширину окна, не заходят друг на друга
        for (int i = 0; i < 6; i++) {
            int bx = buttonX(i);
            int by = buttonY(i);
            int bw = buttonW(i);
            boolean active = i != 1;
            boolean hover = active && inside(mouseX, mouseY, bx, by, bw, BTN_H);
            buttonHover[i] += ((hover ? 1f : 0f) - buttonHover[i]) * Math.min(1f, dt * 16f);

            int fill = RenderUtil.lerpColor(active ? 0x2FFFFFFF : 0x18FFFFFF, 0x886C5CE7, buttonHover[i]);
            RenderUtil.fillRounded(ctx, bx, by, bw, BTN_H, 5, RenderUtil.withAlpha(fill, p));
            if (buttonHover[i] > 0.05f) {
                RenderUtil.drawRoundedBorder(ctx, bx, by, bw, BTN_H, 5,
                        RenderUtil.withAlpha(RenderUtil.lerpColor(0x886C5CE7, 0xFF8E80FF, buttonHover[i]), p));
            }
            centered(ctx, buttonLabel(i), bx + bw / 2, by + 6, active ? 0xFFFFFFFF : 0xFF9A9AA6, p);
        }
    }

    // ===================== мышь =====================

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (closing || progress() < 0.9f) {
            return true;
        }
        // поля ввода (фокус и курсор)
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != 0) {
            return true;
        }
        int mx = (int) mouseX;
        int my = (int) mouseY;

        if (inside(mx, my, closeX(), closeY(), 18, 18)) {
            close();
            return true;
        }

        for (int i = 0; i < 6; i++) {
            if (inside(mx, my, buttonX(i), buttonY(i), buttonW(i), BTN_H)) {
                switch (i) {
                    case 0 -> changePage(-1);
                    case 2 -> changePage(1);
                    case 3 -> AutoBuyConfig.buyAll = !AutoBuyConfig.buyAll;
                    case 4 -> AutoBuyConfig.clearSelection();
                    case 5 -> close();
                    default -> { }
                }
                return true;
            }
        }

        int start = page * perPage();
        for (int i = 0; i < perPage(); i++) {
            int index = start + i;
            if (index >= filtered.size()) {
                break;
            }
            if (inside(mx, my, cellX(i), cellY(i), cellW, CELL_H)) {
                AutoBuyConfig.toggle(filtered.get(index).id());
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
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        changePage(verticalAmount < 0 ? 1 : -1);
        return true;
    }

    // ===================== клавиатура =====================

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // ввод текста в полях и Esc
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
