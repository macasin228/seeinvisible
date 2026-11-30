package com.example.seeinvisible;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.item.ItemStack;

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
 *   - он подходит под один из выбранных в меню пунктов (FunTimeCatalog), ИЛИ
 *   - в его названии есть одно из ваших слов из поля "Свои слова в названии".
 */
public final class AutoBuyConfig {

    /** id выбранных в меню пунктов (см. FunTimeCatalog). */
    public static final Set<String> selected = new LinkedHashSet<>();

    /** Свои слова в названии лота (нижний регистр). */
    public static final List<String> keywords = new ArrayList<>();

    /** Покупать любые предметы. */
    public static boolean buyAll = false;

    private static final Path FILE =
            FabricLoader.getInstance().getConfigDir().resolve("seeinvisible-autobuy.txt");

    private AutoBuyConfig() {
    }

    public static boolean hasSelection() {
        return !selected.isEmpty() || !keywords.isEmpty();
    }

    public static boolean isSelected(String id) {
        return selected.contains(id);
    }

    public static void toggle(String id) {
        if (!selected.remove(id)) {
            selected.add(id);
        }
    }

    public static void clearSelection() {
        selected.clear();
    }

    /** Можно ли покупать этот лот. */
    public static boolean allows(ItemStack stack) {
        if (buyAll) {
            return true;
        }
        for (String id : selected) {
            FunTimeCatalog.Entry entry = FunTimeCatalog.byId(id);
            if (entry != null && entry.matcher().test(stack)) {
                return true;
            }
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
        selected.clear();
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
                } else if (line.startsWith("entry=")) {
                    String id = line.substring("entry=".length());
                    if (FunTimeCatalog.byId(id) != null) {
                        selected.add(id);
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
        for (String id : selected) {
            lines.add("entry=" + id);
        }
        try {
            Files.write(FILE, lines);
        } catch (IOException e) {
            System.err.println("[seeinvisible] Не удалось сохранить настройки: " + e.getMessage());
        }
    }
}
