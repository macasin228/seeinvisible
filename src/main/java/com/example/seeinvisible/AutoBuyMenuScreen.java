package com.example.seeinvisible;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Меню выбора предметов для авто-покупки (открывается правым Ctrl).
 *  - Клик по предмету: выбрать / снять выбор (зелёная рамка = можно покупать).
 *  - Поиск по названию вверху слева.
 *  - Поле справа: слова в названии лота через запятую (для талисманов, сфер и других особых предметов).
 *  - Колёсико мыши или кнопки < > листают страницы.
 */
public class AutoBuyMenuScreen extends Screen {

    private static final int CELL = 20;
    private static final int COLS = 14;

    private final List<Item> allItems = new ArrayList<>();
    private List<Item> filtered = new ArrayList<>();

    private TextFieldWidget searchField;
    private TextFieldWidget keywordField;
    private ButtonWidget buyAllButton;

    private int page = 0;
    private int rows = 8;
    private int gridX = 0;
    private int gridY = 62;

    public AutoBuyMenuScreen() {
        super(Text.literal("Авто-покупка: какие предметы покупать"));
        for (Item item : Registries.ITEM) {
            if (item != Items.AIR) {
                allItems.add(item);
            }
        }
    }

    @Override
    protected void init() {
        gridX = (this.width - COLS * CELL) / 2;
        gridY = 62;
        rows = Math.max(1, (this.height - gridY - 40) / CELL);

        searchField = new TextFieldWidget(this.textRenderer, gridX, 30, 150, 18, Text.literal("Поиск"));
        searchField.setPlaceholder(Text.literal("Поиск предмета..."));
        searchField.setChangedListener(text -> {
            page = 0;
            applyFilter();
        });
        this.addDrawableChild(searchField);

        keywordField = new TextFieldWidget(this.textRenderer, gridX + 160, 30, COLS * CELL - 160, 18, Text.literal("Слова"));
        keywordField.setMaxLength(200);
        keywordField.setText(String.join(", ", AutoBuyConfig.keywords));
        keywordField.setPlaceholder(Text.literal("Слова в названии: талисман, сфера"));
        keywordField.setChangedListener(AutoBuyConfig::setKeywords);
        this.addDrawableChild(keywordField);

        int by = this.height - 28;

        this.addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> changePage(-1))
                .dimensions(gridX, by, 20, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> changePage(1))
                .dimensions(gridX + 80, by, 20, 20).build());

        buyAllButton = ButtonWidget.builder(buyAllText(), b -> {
                    AutoBuyConfig.buyAll = !AutoBuyConfig.buyAll;
                    b.setMessage(buyAllText());
                })
                .dimensions(gridX + 110, by, 150, 20).build();
        this.addDrawableChild(buyAllButton);

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Снять выбор"), b -> AutoBuyConfig.clearItems())
                .dimensions(gridX + 270, by, 90, 20).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Готово"), b -> this.close())
                .dimensions(gridX + COLS * CELL - 80, by, 80, 20).build());

        applyFilter();
    }

    private Text buyAllText() {
        return Text.literal("Покупать всё: " + (AutoBuyConfig.buyAll ? "ВКЛ" : "ВЫКЛ"));
    }

    private void applyFilter() {
        String query = searchField == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        List<Item> result = new ArrayList<>();
        for (Item item : allItems) {
            if (query.isEmpty()) {
                result.add(item);
                continue;
            }
            String name = item.getName().getString().toLowerCase(Locale.ROOT);
            String id = Registries.ITEM.getId(item).getPath();
            if (name.contains(query) || id.contains(query)) {
                result.add(item);
            }
        }
        filtered = result;
        clampPage();
    }

    private int perPage() {
        return COLS * rows;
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

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);

        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 10, 0xFFFFFF);

        int start = page * perPage();
        Item hovered = null;

        for (int i = 0; i < perPage(); i++) {
            int index = start + i;
            if (index >= filtered.size()) {
                break;
            }
            Item item = filtered.get(index);
            int cx = gridX + (i % COLS) * CELL;
            int cy = gridY + (i / COLS) * CELL;

            if (AutoBuyConfig.items.contains(item)) {
                context.fill(cx, cy, cx + CELL, cy + CELL, 0x6600FF00);
                context.drawBorder(cx, cy, CELL, CELL, 0xFF00FF00);
            }
            context.drawItem(new ItemStack(item), cx + 2, cy + 2);

            if (mouseX >= cx && mouseX < cx + CELL && mouseY >= cy && mouseY < cy + CELL) {
                context.fill(cx, cy, cx + CELL, cy + CELL, 0x40FFFFFF);
                hovered = item;
            }
        }

        int by = this.height - 22;
        context.drawTextWithShadow(this.textRenderer, (page + 1) + "/" + pageCount(), gridX + 30, by, 0xFFFFFF);
        context.drawTextWithShadow(this.textRenderer,
                "Выбрано предметов: " + AutoBuyConfig.items.size(), gridX, this.height - 46, 0xAAAAAA);

        if (hovered != null) {
            context.drawItemTooltip(this.textRenderer, new ItemStack(hovered), mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0 && mouseX >= gridX && mouseY >= gridY) {
            int col = (int) ((mouseX - gridX) / CELL);
            int row = (int) ((mouseY - gridY) / CELL);
            if (col >= 0 && col < COLS && row >= 0 && row < rows) {
                int index = page * perPage() + row * COLS + col;
                if (index < filtered.size()) {
                    AutoBuyConfig.toggle(filtered.get(index));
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
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void removed() {
        AutoBuyConfig.save();
    }
}
