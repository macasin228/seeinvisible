package com.example.seeinvisible;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Настройки авто-покупки: какие предметы можно покупать.
 * Хранятся в файле config/seeinvisible-autobuy.txt и сохраняются между запусками игры.
 *
 * Лот разрешён к покупке, если:
 *   - включено "Покупать всё", ИЛИ
 *   - его предмет выбран в меню, ИЛИ
 *   - в его названии есть одно из слов из поля "Слова в названии".
 */
public final class AutoBuyConfig {

    /** Выбранные в меню предметы. */
    public static final Set<Item> items = new LinkedHashSet<>();

    /** Слова в названии лота (нижний регистр). Нужны для особых предметов сервера: талисман, сфера и т.д. */
    public static final List<String> keywords = new ArrayList<>();

    /** Покупать любые предметы. */
    public static boolean buyAll = false;

    private static final Path FILE =
            FabricLoader.getInstance().getConfigDir().resolve("seeinvisible-autobuy.txt");

    private AutoBuyConfig() {
    }

    public static boolean hasSelection() {
        return !items.isEmpty() || !keywords.isEmpty();
    }

    /** Можно ли покупать этот лот. */
    public static boolean allows(ItemStack stack) {
        if (buyAll) {
            return true;
        }
        if (items.contains(stack.getItem())) {
            return true;
        }
        if (!keywords.isEmpty()) {
            String name = stack.getName().getString().toLowerCase(Locale.ROOT);
            for (String keyword : keywords) {
                if (name.contains(keyword)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static void toggle(Item item) {
        if (!items.remove(item)) {
            items.add(item);
        }
    }

    public static void clearItems() {
        items.clear();
    }

    /** Разбирает строку "талисман, сфера" в список слов. */
    public static void setKeywords(String text) {
        keywords.clear();
        for (String part : text.split(",")) {
            String word = part.trim().toLowerCase(Locale.ROOT);
            if (!word.isEmpty()) {
                keywords.add(word);
            }
        }
    }

    public static void load() {
        items.clear();
        keywords.clear();
        buyAll = false;

        if (!Files.exists(FILE)) {
            return;
        }
        try {
            for (String raw : Files.readAllLines(FILE)) {
                String line = raw.trim();
                if (line.startsWith("buyAll=")) {
                    buyAll = line.substring("buyAll=".length()).equals("true");
                } else if (line.startsWith("keywords=")) {
                    setKeywords(line.substring("keywords=".length()));
                } else if (line.startsWith("item=")) {
                    Identifier id = Identifier.tryParse(line.substring("item=".length()));
                    if (id != null && Registries.ITEM.containsId(id)) {
                        items.add(Registries.ITEM.get(id));
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("[seeinvisible] Не удалось прочитать настройки: " + e.getMessage());
        }
    }

    public static void save() {
        List<String> lines = new ArrayList<>();
        lines.add("buyAll=" + buyAll);
        lines.add("keywords=" + String.join(", ", keywords));
        for (Item item : items) {
            lines.add("item=" + Registries.ITEM.getId(item));
        }
        try {
            Files.write(FILE, lines);
        } catch (IOException e) {
            System.err.println("[seeinvisible] Не удалось сохранить настройки: " + e.getMessage());
        }
    }
}
