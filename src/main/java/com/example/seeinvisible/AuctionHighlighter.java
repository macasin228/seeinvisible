package com.example.seeinvisible;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.*;

public class AuctionHighlighter implements ClientModInitializer {
    public static boolean enabled = true;
    /** true: самый дешёвый лот среди одинаковых предметов; false: 5 самых дешёвых лотов на странице */
    public static boolean perItemMode = true;

    @Override
    public void onInitializeClient() {
        KeyBinding toggle = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Подсветка дешёвых лотов (вкл/выкл)", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, "See Invisible"));
        KeyBinding mode = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Режим подсветки лотов", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, "See Invisible"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggle.wasPressed()) {
                enabled = !enabled;
                if (client.player != null) {
                    client.player.sendMessage(Text.literal("Подсветка лотов: " + (enabled ? "ВКЛ" : "ВЫКЛ")), true);
                }
            }
            while (mode.wasPressed()) {
                perItemMode = !perItemMode;
                if (client.player != null) {
                    client.player.sendMessage(Text.literal(perItemMode
                            ? "Режим: дешёвый среди одинаковых предметов"
                            : "Режим: 5 самых дешёвых лотов"), true);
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
            String low = s.toLowerCase(Locale.ROOT);
            if (low.contains("цена") || low.contains("price") || low.contains("стоимость")) {
                int colon = s.lastIndexOf(':');
                String part = colon >= 0 ? s.substring(colon + 1) : s;
                String digits = part.replaceAll("[^0-9]", "");
                if (!digits.isEmpty() && digits.length() <= 15) {
                    return Long.parseLong(digits);
                }
            }
        }
        return -1;
    }

    private static double unit(Slot slot, Map<Slot, Long> prices) {
        return (double) prices.get(slot) / Math.max(1, slot.getStack().getCount());
    }

    public static Set<Slot> findCheapest(List<Slot> slots) {
        Set<Slot> result = new HashSet<>();
        Map<Slot, Long> prices = new HashMap<>();
        List<Slot> priced = new ArrayList<>();

        for (Slot slot : slots) {
            ItemStack stack = slot.getStack();
            if (stack.isEmpty()) continue;
            long p = parsePrice(stack);
            if (p < 0) continue;
            prices.put(slot, p);
            priced.add(slot);
        }
        if (priced.size() < 2) return result;

        if (perItemMode) {
            Map<Item, List<Slot>> groups = new HashMap<>();
            for (Slot s : priced) {
                groups.computeIfAbsent(s.getStack().getItem(), k -> new ArrayList<>()).add(s);
            }
            for (List<Slot> group : groups.values()) {
                if (group.size() < 2) continue;
                double min = Double.MAX_VALUE;
                for (Slot s : group) min = Math.min(min, unit(s, prices));
                for (Slot s : group) {
                    if (unit(s, prices) <= min * 1.0001) result.add(s);
                }
            }
        } else {
            priced.sort(Comparator.comparingLong(prices::get));
            for (int i = 0; i < Math.min(5, priced.size()); i++) result.add(priced.get(i));
        }
        return result;
    }
}
