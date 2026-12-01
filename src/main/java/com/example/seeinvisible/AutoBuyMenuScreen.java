package com.example.seeinvisible;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Меню авто-покупки: список предметов FunTime (Крушитель, талисманы, сферы, головы дракона и др.).
 *  - Клик по предмету: разрешить / запретить его покупку.
 *  - Поле слева: поиск по списку. Поле справа: свои слова в названии лота.
 *  - Внизу две строки кнопок на всю ширину экрана: страницы и управление.
 */
public class AutoBuyMenuScreen extends Screen {

    private static final int MARGIN = 12;
    private static final int GAP = 6;
    private static final int CELL_H = 22;
    private static final int ROW_PITCH = 26;
    private static final int BTN_H = 20;
    private static final int LIST_Y = 62;

    private final Screen parent;

    private List<FunTimeCatalog.Entry> filtered = new ArrayList<>();
    private TextFieldWidget searchField;
    private TextFieldWidget keywordField;
    private ButtonWidget pageButton;
    private ButtonWidget buyAllButton;

    private int page = 0;
    private int cols = 2;
    private int rows = 6;
    private int cellW = 100;
    private int listX = MARGIN;

    public AutoBuyMenuScreen() {
        this(null);
    }

    public AutoBuyMenuScreen(Screen parent) {
        super(Text.literal("Авто-покупка: что покупать"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int listW = this.width - MARGIN * 2;
        listX = MARGIN;
        cols = Math.max(1, Math.min(3, listW / 190));
        cellW = (listW - (cols - 1) * GAP) / cols;

        // ----- поля ввода (сверху) -----
        int fieldW = (listW - GAP) / 2;
        searchField = new TextFieldWidget(this.textRenderer, MARGIN, 34, fieldW, 18, Text.literal("Поиск"));
        searchField.setPlaceholder(Text.literal("Поиск по списку..."));
        searchField.setChangedListener(text -> {
            page = 0;
            applyFilter();
        });
        this.addDrawableChild(searchField);

        keywordField = new TextFieldWidget(this.textRenderer, MARGIN + fieldW + GAP, 34,
                listW - fieldW - GAP, 18, Text.literal("Слова"));
        keywordField.setMaxLength(200);
        keywordField.setText(String.join(", ", AutoBuyConfig.keywords));
        keywordField.setPlaceholder(Text.literal("Свои слова в названии (через запятую)"));
        keywordField.setChangedListener(AutoBuyConfig::setKeywords);
        this.addDrawableChild(keywordField);

        // ----- кнопки внизу: две строки, каждая на всю ширину, кнопки не заходят друг на друга -----
        int row1Y = this.height - 52;
        int row2Y = this.height - 26;
        int bw = (listW - GAP * 2) / 3;
        int x0 = MARGIN;
        int x1 = MARGIN + bw + GAP;
        int x2 = MARGIN + (bw + GAP) * 2;
        int lastW = listW - (bw + GAP) * 2;

        this.addDrawableChild(ButtonWidget.builder(Text.literal("< Назад"), b -> changePage(-1))
                .dimensions(x0, row1Y, bw, BTN_H).build());

        pageButton = ButtonWidget.builder(Text.literal(""), b -> { })
                .dimensions(x1, row1Y, bw, BTN_H).build();
        pageButton.active = false;
        this.addDrawableChild(pageButton);

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Вперёд >"), b -> changePage(1))
                .dimensions(x2, row1Y, lastW, BTN_H).build());

        buyAllButton = ButtonWidget.builder(buyAllText(), b -> {
                    AutoBuyConfig.buyAll = !AutoBuyConfig.buyAll;
                    b.setMessage(buyAllText());
                })
                .dimensions(x0, row2Y, bw, BTN_H).build();
        this.addDrawableChild(buyAllButton);

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Снять весь выбор"), b -> AutoBuyConfig.clearSelection())
                .dimensions(x1, row2Y, bw, BTN_H).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Готово"), b -> this.close())
                .dimensions(x2, row2Y, lastW, BTN_H).build());

        // ----- сколько строк списка помещается -----
        int listBottom = row1Y - 8;
        rows = Math.max(1, (listBottom - LIST_Y + (ROW_PITCH - CELL_H)) / ROW_PITCH);

        // запоминаем талисманы и сферы из инвентаря, чтобы их можно было выбрать по отдельности
        if (this.client != null && this.client.player != null) {
            AutoBuyConfig.discoverFromInventory(this.client.player.getInventory());
        }

        applyFilter();
    }

    private Text buyAllText() {
        return Text.literal("Покупать всё: " + (AutoBuyConfig.buyAll ? "ВКЛ" : "ВЫКЛ"));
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
        updatePageLabel();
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
        updatePageLabel();
    }

    private void updatePageLabel() {
        if (pageButton != null) {
            pageButton.setMessage(Text.literal("Страница " + (page + 1) + " из " + pageCount()));
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);

        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 10, 0xFFFFFF);
        String hint = "Нажмите на предмет, чтобы разрешить покупку. Выбрано: " + AutoBuyConfig.selected.size()
                + (AutoBuyConfig.discovered.isEmpty() ? ". Талисманы и сферы появятся после просмотра /ah" : "");
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal(this.textRenderer.trimToWidth(hint, this.width - 24)),
                this.width / 2, 22, 0xAAAAAA);

        if (filtered.isEmpty()) {
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("Ничего не найдено"),
                    this.width / 2, LIST_Y + 10, 0xAAAAAA);
            return;
        }

        int start = page * perPage();
        for (int i = 0; i < perPage(); i++) {
            int index = start + i;
            if (index >= filtered.size()) {
                break;
            }
            FunTimeCatalog.Entry entry = filtered.get(index);
            int cx = listX + (i % cols) * (cellW + GAP);
            int cy = LIST_Y + (i / cols) * ROW_PITCH;

            boolean selected = AutoBuyConfig.isSelected(entry.id());
            boolean hover = mouseX >= cx && mouseX < cx + cellW && mouseY >= cy && mouseY < cy + CELL_H;

            int background = selected ? 0x6622AA44 : (hover ? 0x55FFFFFF : 0x33FFFFFF);
            context.fill(cx, cy, cx + cellW, cy + CELL_H, background);
            if (selected) {
                context.drawBorder(cx, cy, cellW, CELL_H, 0xFF33DD66);
            }

            context.drawItem(new ItemStack(entry.icon()), cx + 4, cy + 3);

            String label = this.textRenderer.trimToWidth(entry.label(), cellW - 26 - 34);
            context.drawTextWithShadow(this.textRenderer, label, cx + 26, cy + 7, 0xFFFFFF);

            if (selected) {
                String on = "ВКЛ";
                context.drawTextWithShadow(this.textRenderer, on,
                        cx + cellW - this.textRenderer.getWidth(on) - 5, cy + 7, 0xFF55FF55);
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0 && mouseX >= listX && mouseY >= LIST_Y) {
            int relX = (int) mouseX - listX;
            int relY = (int) mouseY - LIST_Y;
            int col = relX / (cellW + GAP);
            int row = relY / ROW_PITCH;
            boolean insideCell = relX % (cellW + GAP) < cellW && relY % ROW_PITCH < CELL_H;
            if (insideCell && col < cols && row < rows) {
                int index = page * perPage() + row * cols + col;
                if (index < filtered.size()) {
                    AutoBuyConfig.toggle(filtered.get(index).id());
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        changePage(verticalAmount < 0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (super.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_RIGHT_CONTROL) {
            this.close();
            return true;
        }
        return false;
    }

    @Override
    public void close() {
        this.client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void removed() {
        AutoBuyConfig.save();
    }
}
