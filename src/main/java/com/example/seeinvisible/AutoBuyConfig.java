package com.example.seeinvisible;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.Slot;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Настройки авто-покупки и авто-продажи. Хранятся в config/seeinvisible-autobuy.txt.
 *
 * Лот разрешён к покупке, если:
 *   - включено "Покупать всё", ИЛИ
 *   - он подходит под выбранный в меню пункт (FunTimeCatalog или найденный талисман/сфера), ИЛИ
 *   - в его названии есть одно из ваших слов из поля "Свои слова в названии".
 */
public final class AutoBuyConfig {

    /** id выбранных в меню пунктов. Пункты вида "found:название" это найденные на аукционе талисманы и сферы. */
    public static final Set<String> selected = new LinkedHashSet<>();

    /** Свои слова в названии лота (нижний регистр). */
    public static final List<String> keywords = new ArrayList<>();

    /** Названия талисманов и сфер, которые мод увидел на аукционе или в инвентаре. */
    public static final Set<String> discovered = new LinkedHashSet<>();

    /** Покупать любые предметы. */
    public static boolean buyAll = false;

    // ----- настройки авто-продажи -----

    /** На сколько процентов выставлять дороже (минус = дешевле). 10 = +10%, -10 = на 10% дешевле. */
    public static int sellPercent = 20;

    /** true: продавать сразу после покупки; false: продавать по нажатию забинженной клавиши. */
    public static boolean sellOnBuy = true;

    /** Клавиша продажи для режима "по клавише" (GLFW_KEY_UNKNOWN = не назначена). */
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

    public static void clearSelection() {
        selected.clear();
    }

    /** Можно ли покупать этот лот. */
    public static boolean allows(ItemStack stack) {
        if (buyAll) {
            return true;
        }
        String name = null;
        for (String id : selected) {
            if (id.startsWith("found:")) {
                if (name == null) {
                    name = stack.getName().getString().toLowerCase(Locale.ROOT);
                }
                if (name.equals(id.substring("found:".length()))) {
                    return true;
                }
                continue;
            }
            FunTimeCatalog.Entry entry = FunTimeCatalog.byId(id);
            if (entry != null && entry.matcher().test(stack)) {
                return true;
            }
        }
        if (!keywords.isEmpty()) {
            if (name == null) {
                name = stack.getName().getString().toLowerCase(Locale.ROOT);
            }
            for (String keyword : keywords) {
                if (name.contains(keyword)) {
                    return true;
                }
            }
        }
        return false;
    }

    // ----- найденные талисманы и сферы -----

    /** Пункт меню для найденного талисмана или сферы. */
    public static FunTimeCatalog.Entry foundEntry(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        Item icon = lower.contains("талисман") ? Items.TOTEM_OF_UNDYING : Items.PLAYER_HEAD;
        return new FunTimeCatalog.Entry("found:" + lower, name, icon,
                stack -> stack.getName().getString().toLowerCase(Locale.ROOT).equals(lower));
    }

    private static boolean addDiscovered(ItemStack stack) {
        String name = stack.getName().getString();
        String lower = name.toLowerCase(Locale.ROOT);
        if (!(lower.contains("талисман") || lower.contains("сфер"))) {
            return false;
        }
        for (String existing : discovered) {
            if (existing.toLowerCase(Locale.ROOT).equals(lower)) {
                return false;
            }
        }
        discovered.add(name);
        return true;
    }

    /** Запоминает талисманы и сферы из открытого аукциона (только предметы с ценой). */
    public static void discover(List<Slot> slots) {
        boolean added = false;
        for (Slot slot : slots) {
            if (slot.inventory instanceof PlayerInventory) {
                continue;
            }
            ItemStack stack = slot.getStack();
            if (stack.isEmpty() || AuctionHighlighter.parsePrice(stack) < 0) {
                continue;
            }
            added |= addDiscovered(stack);
        }
        if (added) {
            save();
        }
    }

    /** Запоминает талисманы и сферы из вашего инвентаря. */
    public static void discoverFromInventory(PlayerInventory inventory) {
        boolean added = false;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inventory.getStack(i);
            if (!stack.isEmpty()) {
                added |= addDiscovered(stack);
            }
        }
        if (added) {
            save();
        }
    }

    // ----- слова -----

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
        discovered.clear();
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
                    if (id.startsWith("found:") || FunTimeCatalog.byId(id) != null) {
                        selected.add(id);
                    }
                } else if (line.startsWith("found=")) {
                    String name = line.substring("found=".length());
                    if (!name.isEmpty()) {
                        discovered.add(name);
                    }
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
        for (String name : discovered) {
            lines.add("found=" + name);
        }
        try {
            Files.write(FILE, lines);
        } catch (IOException e) {
            System.err.println("[seeinvisible] Не удалось сохранить настройки: " + e.getMessage());
        }
    }
}
