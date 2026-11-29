package com.example.autoswap;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * AutoSwap: по нажатию клавиши (по умолчанию R) перекладывает в левую руку
 * самый приоритетный предмет из инвентаря (слоты 0-35).
 */
public class AutoSwapClient implements ClientModInitializer {

    /** Пауза между действиями в тиках (при зажатой клавише). */
    private static final int COOLDOWN_TICKS = 3;

    /** Кнопка 40 в режиме SWAP = обмен с левой рукой. */
    private static final int OFFHAND_BUTTON = 40;

    /**
     * СПИСОК ПРИОРИТЕТОВ: чем выше в списке, тем важнее предмет.
     * Чтобы подменить цель, меняйте строки ниже. Примеры:
     *   stack -> stack.isOf(Items.PLAYER_HEAD) && nameContains("сфера").test(stack)
     *   nameContains("Сфера")                      // любой предмет с таким словом в названии
     *   loreContains("Урон")                       // по строке в описании (lore)
     */
    public static final List<Predicate<ItemStack>> PRIORITY = List.of(
            stack -> stack.isOf(Items.TOTEM_OF_UNDYING),   // 1 приоритет: тотем
            stack -> stack.isOf(Items.END_CRYSTAL)         // 2 приоритет: кристалл (замените на нужный предмет)
    );

    private static int cooldown = 0;

    @Override
    public void onInitializeClient() {
        KeyBinding swapKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Взять предмет в левую руку",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_R,
                "AutoSwap"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (cooldown > 0) {
                cooldown--;
            }

            // Ловим и короткое нажатие, и удержание клавиши.
            boolean pressed = false;
            while (swapKey.wasPressed()) {
                pressed = true;
            }
            pressed |= swapKey.isPressed();

            if (!pressed || cooldown > 0) {
                return;
            }
            if (client.player == null || client.currentScreen != null) {
                return;
            }

            trySwap(client);
            cooldown = COOLDOWN_TICKS;
        });
    }

    private static void trySwap(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.interactionManager == null) {
            return;
        }

        PlayerInventory inventory = player.getInventory();

        // Что сейчас в левой руке. Если там уже предмет с наивысшим приоритетом, ничего не делаем.
        int offhandRank = rank(player.getOffHandStack());
        if (offhandRank == 0) {
            return;
        }

        // Ищем в слотах 0-35 предмет, который важнее того, что в левой руке.
        int bestRank = offhandRank;
        int bestInventoryIndex = -1;
        for (int i = 0; i < 36; i++) {
            int r = rank(inventory.getStack(i));
            if (r < bestRank) {
                bestRank = r;
                bestInventoryIndex = i;
                if (r == 0) {
                    break;
                }
            }
        }
        if (bestInventoryIndex < 0) {
            return; // подходящего предмета нет, либо в руке уже лучший из доступных
        }

        // Обмен с левой рукой: clickSlot(..., button = 40, SWAP, ...)
        client.interactionManager.clickSlot(
                player.playerScreenHandler.syncId,
                toScreenSlot(bestInventoryIndex),
                OFFHAND_BUTTON,
                SlotActionType.SWAP,
                player);
    }

    /**
     * Переводит индекс в инвентаре игрока (0-8 хотбар, 9-35 основной) в номер слота
     * в окне инвентаря (PlayerScreenHandler): хотбар = 36-44, основной = 9-35.
     */
    private static int toScreenSlot(int inventoryIndex) {
        return inventoryIndex < 9 ? 36 + inventoryIndex : inventoryIndex;
    }

    /** Приоритет предмета: 0 = самый важный; Integer.MAX_VALUE = не подходит. */
    private static int rank(ItemStack stack) {
        if (stack.isEmpty()) {
            return Integer.MAX_VALUE;
        }
        for (int i = 0; i < PRIORITY.size(); i++) {
            if (PRIORITY.get(i).test(stack)) {
                return i;
            }
        }
        return Integer.MAX_VALUE;
    }

    /** Предмет, в названии которого есть текст (без учёта регистра). */
    public static Predicate<ItemStack> nameContains(String text) {
        String needle = text.toLowerCase(Locale.ROOT);
        return stack -> stack.getName().getString().toLowerCase(Locale.ROOT).contains(needle);
    }

    /** Предмет, в описании (lore) которого есть текст (без учёта регистра). */
    public static Predicate<ItemStack> loreContains(String text) {
        String needle = text.toLowerCase(Locale.ROOT);
        return stack -> {
            LoreComponent lore = stack.get(DataComponentTypes.LORE);
            if (lore == null) {
                return false;
            }
            for (Text line : lore.lines()) {
                if (line.getString().toLowerCase(Locale.ROOT).contains(needle)) {
                    return true;
                }
            }
            return false;
        };
    }
}
