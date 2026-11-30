package com.example.seeinvisible.gui;

import com.example.seeinvisible.AutoBuyMenuScreen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/**
 * Заглушка окна "Настроить AutoBuy GUI". Кнопка "Назад" возвращает в главное меню.
 * Сюда позже можно добавить свой интерфейс. Пока есть кнопка, которая открывает уже готовое
 * меню выбора предметов (AutoBuyMenuScreen).
 */
public class AutoBuyConfigScreen extends Screen {

    private final Screen parent;

    public AutoBuyConfigScreen(Screen parent) {
        super(Text.literal("Настройка AutoBuy GUI"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int cy = this.height / 2;

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Выбор предметов"),
                        b -> this.client.setScreen(new AutoBuyMenuScreen()))
                .dimensions(cx - 100, cy - 10, 200, 20).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Назад"),
                        b -> this.client.setScreen(parent))
                .dimensions(cx - 100, cy + 16, 200, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, this.height / 2 - 44, 0xFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Заглушка: здесь позже будет ваш список предметов"),
                this.width / 2, this.height / 2 - 30, 0xAAAAAA);
    }

    @Override
    public void close() {
        this.client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
