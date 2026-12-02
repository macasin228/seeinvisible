package com.example.seeinvisible;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Подсвечивает ОДИН самый дешёвый лот в открытом аукционе.
 *  H - вкл/выкл подсветку
 *  J - что считать "дешёвым": цену лота целиком или цену за 1 штуку
 */
public class AuctionHighlighter implements ClientModInitializer {

    /** Цвет заливки ячейки (ARGB). Первые два знака = прозрачность: 00 невидим, FF непрозрачный. */
    public static final int FILL_COLOR = 0x2800FF00;

    /** Цвет рамки ячейки (ARGB). */
    public static final int BORDER_COLOR = 0x9900FF00;

    public static boolean enabled = true;

    /** false: сравниваем цену лота целиком; true: цену за 1 штуку. */
    public static boolean perUnitMode = false;

    @Override
    public void onInitializeClient() {
        KeyBinding toggle = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Подсветка дешёвого лота (вкл/выкл)", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, "See Invisible"));
        KeyBinding mode = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Режим подсветки лота", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, "See Invisible"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggle.wasPressed()) {
                enabled = !enabled;
                if (client.player != null) {
                    client.player.sendMessage(Text.literal("Подсветка лота: " + (enabled ? "ВКЛ" : "ВЫКЛ")), true);
                }
            }
            while (mode.wasPressed()) {
                perUnitMode = !perUnitMode;
                if (client.player != null) {
                    client.player.sendMessage(Text.literal(perUnitMode
                            ? "Режим: самая низкая цена за 1 штуку"
                            : "Режим: самая низкая цена лота"), true);
                }
            }
        });
    }

    /** Достаёт цену из описания (lore) предмета. Ищет строку со словом "Цена" и берёт цифры после последнего ':' */
    public static long parsePrice(ItemStack stack) {
        LoreComponent lore = stack.get(DataComponentTypes.LORE);
        if (lore == null) return -1;
        for (Text line : lore.lines()) {
            String s = line.getString();
            if (!hasPriceWord(s)) {
                continue;
            }
            int colon = s.lastIndexOf(':');
            long value = 0;
            int digits = 0;
            for (int i = colon >= 0 ? colon + 1 : 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c >= '0' && c <= '9') {
                    value = value * 10 + (c - '0');
                    digits++;
                    if (digits > 15) {
                        break;
                    }
                }
            }
            if (digits > 0 && digits <= 15) {
                return value;
            }
        }
        return -1;
    }

    private static boolean hasPriceWord(String s) {
        return s.regionMatches(true, 0, "цена", 0, 4) || containsIgnoreCase(s, "цена")
                || containsIgnoreCase(s, "price") || containsIgnoreCase(s, "стоимость");
    }

    private static boolean containsIgnoreCase(String s, String word) {
        int n = word.length();
        for (int i = 0; i + n <= s.length(); i++) {
            if (s.regionMatches(true, i, word, 0, n)) {
                return true;
            }
        }
        return false;
    }

    // ----- кэш для подсветки: считаем не каждый кадр, а раз в 150 мс -----

    private static ScreenHandler cachedHandler = null;
    private static long cachedAt = 0;
    private static Set<Slot> cachedResult = new HashSet<>();

    /** Подсветка для окна: результат пересчитывается не чаще раза в 150 мс и при смене окна. */
    public static Set<Slot> findCheapestCached(ScreenHandler handler) {
        long now = System.currentTimeMillis();
        if (handler != cachedHandler || now - cachedAt > 150) {
            cachedHandler = handler;
            cachedAt = now;
            cachedResult = findCheapest(handler.slots);
        }
        return cachedResult;
    }

    /**
     * Самый дешёвый лот для подсветки. Если в меню авто-покупки (правый Ctrl) что-то выбрано,
     * подсвечивается самый дешёвый среди выбранных, иначе самый дешёвый из всех.
     */
    public static Set<Slot> findCheapest(List<Slot> slots) {
        Predicate<ItemStack> filter = null;
        if (AutoBuyConfig.hasSelection() || AutoBuyConfig.buyAll) {
            filter = AutoBuyConfig::allows;
        }
        return findCheapest(slots, filter);
    }

    /** Возвращает множество из ОДНОЙ ячейки: самого дешёвого лота, прошедшего фильтр (filter = null: любой). */
    public static Set<Slot> findCheapest(List<Slot> slots, Predicate<ItemStack> filter) {
        Set<Slot> result = new HashSet<>();
        Slot best = null;
        double bestValue = Double.MAX_VALUE;

        for (Slot slot : slots) {
            if (slot.inventory instanceof PlayerInventory) {
                continue; // свои предметы из инвентаря игрока не считаем
            }
            ItemStack stack = slot.getStack();
            if (stack.isEmpty()) {
                continue;
            }
            if (filter != null && !filter.test(stack)) {
                continue;
            }
            long price = parsePrice(stack);
            if (price < 0) {
                continue;
            }
            double value = perUnitMode ? (double) price / Math.max(1, stack.getCount()) : (double) price;
            if (value < bestValue) {
                bestValue = value;
                best = slot;
            }
        }

        if (best != null) {
            result.add(best);
        }
        return result;
    }
}
