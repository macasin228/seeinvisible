package com.example.seeinvisible;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Настройки авто-покупки и авто-продажи. Хранятся в config/seeinvisible-autobuy.txt.
 *
 * Лот разрешён к покупке, если:
 *   - включено "Покупать всё", ИЛИ
 *   - он подходит под включённый в меню предмет (список как в Lunex), и его цена за 1 шт не выше
 *     заданной для этого предмета (0 = без ограничения), и количество не меньше минимального, ИЛИ
 *   - в его названии есть одно из ваших слов из поля "Свои слова в названии".
 */
public final class AutoBuyConfig {

    /** id включённых в меню пунктов. */
    public static final Set<String> selected = new LinkedHashSet<>();

    /** Свои слова в названии лота (нижний регистр). */
    public static final List<String> keywords = new ArrayList<>();

    /** Максимальная цена за 1 штуку для предмета (0 или нет записи = без ограничения). */
    public static final Map<String, Long> maxPrice = new HashMap<>();

    /** Минимальное количество в лоте для предмета (нет записи = 1). */
    public static final Map<String, Integer> minCount = new HashMap<>();

    /** Покупать любые предметы. */
    public static boolean buyAll = false;

    // ----- настройки авто-продажи -----

    /**
     * На сколько процентов выставлять дороже (минус = дешевле). Для продажи после покупки отсчёт идёт от
     * цены покупки, для продажи по клавише от самой низкой цены такого предмета на аукционе.
     */
    public static int sellPercent = 20;

    /** true: продавать сразу после покупки; false: продавать по нажатию забинженной клавиши. */
    public static boolean sellOnBuy = true;

    /** Клавиша продажи предмета из правой руки (GLFW_KEY_UNKNOWN = не назначена). */
    public static int sellKey = GLFW.GLFW_KEY_UNKNOWN;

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

    public static void selectAll() {
        for (FunTimeCatalog.Entry entry : FunTimeCatalog.ENTRIES) {
            selected.add(entry.id());
        }
    }

    public static void clearSelection() {
        selected.clear();
    }

    public static long getMaxPrice(String id) {
        return maxPrice.getOrDefault(id, 0L);
    }

    public static void setMaxPrice(String id, long value) {
        if (value <= 0) {
            maxPrice.remove(id);
        } else {
            maxPrice.put(id, value);
        }
    }

    public static int getMinCount(String id) {
        return minCount.getOrDefault(id, 1);
    }

    public static void setMinCount(String id, int value) {
        if (value <= 1) {
            minCount.remove(id);
        } else {
            minCount.put(id, Math.min(value, 64));
        }
    }

    /** Можно ли покупать этот лот. */
    public static boolean allows(ItemStack stack) {
        if (buyAll) {
            return true;
        }
        FunTimeCatalog.Lot lot = new FunTimeCatalog.Lot(stack);
        long unitPrice = -2;
        for (String id : selected) {
            FunTimeCatalog.Entry entry = FunTimeCatalog.byId(id);
            if (entry == null || !entry.matches(lot)) {
                continue;
            }
            if (stack.getCount() < getMinCount(id)) {
                continue;
            }
            long limit = getMaxPrice(id);
            if (limit > 0) {
                if (unitPrice == -2) {
                    long price = AuctionHighlighter.parsePrice(stack);
                    unitPrice = price < 0 ? -1 : price / Math.max(1, stack.getCount());
                }
                if (unitPrice < 0 || unitPrice > limit) {
                    continue;
                }
            }
            return true;
        }
        if (!keywords.isEmpty()) {
            String name = lot.name();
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

    // ----- сохранение -----

    public static void load() {
        selected.clear();
        keywords.clear();
        maxPrice.clear();
        minCount.clear();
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
                } else if (line.startsWith("price=")) {
                    readPair(line.substring("price=".length()), true);
                } else if (line.startsWith("min=")) {
                    readPair(line.substring("min=".length()), false);
                } else if (line.startsWith("sellPercent=")) {
                    try {
                        sellPercent = Math.max(-50, Math.min(100, Integer.parseInt(line.substring("sellPercent=".length()))));
                    } catch (NumberFormatException ignored) {
                        // оставляем значение по умолчанию
                    }
                } else if (line.startsWith("sellOnBuy=")) {
                    sellOnBuy = line.substring("sellOnBuy=".length()).equals("true");
                } else if (line.startsWith("sellKey=")) {
                    try {
                        sellKey = Integer.parseInt(line.substring("sellKey=".length()));
                    } catch (NumberFormatException ignored) {
                        // оставляем значение по умолчанию
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("[seeinvisible] Не удалось прочитать настройки: " + e.getMessage());
        }
    }

    private static void readPair(String text, boolean price) {
        int cut = text.lastIndexOf('|');
        if (cut <= 0) {
            return;
        }
        String id = text.substring(0, cut);
        if (FunTimeCatalog.byId(id) == null) {
            return;
        }
        try {
            long value = Long.parseLong(text.substring(cut + 1));
            if (price) {
                setMaxPrice(id, value);
            } else {
                setMinCount(id, (int) value);
            }
        } catch (NumberFormatException ignored) {
            // пропускаем испорченную строку
        }
    }

    public static void save() {
        List<String> lines = new ArrayList<>();
        lines.add("buyAll=" + buyAll);
        lines.add("keywords=" + String.join(", ", keywords));
        lines.add("sellPercent=" + sellPercent);
        lines.add("sellOnBuy=" + sellOnBuy);
        lines.add("sellKey=" + sellKey);
        for (String id : selected) {
            lines.add("entry=" + id);
        }
        for (Map.Entry<String, Long> e : maxPrice.entrySet()) {
            lines.add("price=" + e.getKey() + "|" + e.getValue());
        }
        for (Map.Entry<String, Integer> e : minCount.entrySet()) {
            lines.add("min=" + e.getKey() + "|" + e.getValue());
        }
        try {
            Files.write(FILE, lines);
        } catch (IOException e) {
            System.err.println("[seeinvisible] Не удалось сохранить настройки: " + e.getMessage());
        }
    }
}
