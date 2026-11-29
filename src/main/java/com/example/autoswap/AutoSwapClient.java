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
import net.minecraft.item.Item;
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
 * Над хотбаром показываются сообщения о том, что происходит (для диагностики).
 */
public class AutoSwapClient implements ClientModInitializer {

    /** Пауза между действиями в тиках (при зажатой клавише). */
    private static final int COOLDOWN_TICKS = 3;

    /** Через сколько тиков проверить, что сервер принял обмен. */
    private static final int VERIFY_TICKS = 10;

    /** Кнопка 40 в режиме SWAP = обмен с левой рукой. */
    private static final int OFFHAND_BUTTON = 40;

    /**
     * СПИСОК ПРИОРИТЕТОВ: чем выше в списке, тем важнее предмет.
     * Примеры замены:
     *   nameContains("сфера")
     *   stack -> stack.isOf(Items.PLAYER_HEAD) && nameContains("сфера").test(stack)
     *   loreContains("Урон")
     */
    public static final List<Predicate<ItemStack>> PRIORITY = List.of(
            stack -> stack.isOf(Items.TOTEM_OF_UNDYING),   // 1 приоритет: тотем
            stack -> stack.isOf(Items.END_CRYSTAL)         // 2 приоритет: кристалл
    );

    private static int cooldown = 0;
    private static int verifyIn = 0;
    private static Item expectedItem = null;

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

            // Проверяем, что сервер принял обмен.
            if (verifyIn > 0) {
                verifyIn--;
                if (verifyIn == 0 && client.player != null && expectedItem != null) {
                    if (!client.player.getOffHandStack().isOf(expectedItem)) {
                        say(client.player, "AutoSwap: сервер не принял обмен");
                    }
                    expectedItem = null;
                }
            }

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

        int offhandRank = rank(player.getOffHandStack());
        if (offhandRank == 0) {
            say(player, "AutoSwap: в левой руке уже лучший предмет");
            return;
        }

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
            say(player, "AutoSwap: подходящий предмет не найден в инвентаре");
            return;
        }

        ItemStack found = inventory.getStack(bestInventoryIndex);
        say(player, "AutoSwap: перекладываю " + found.getName().getString());

        expectedItem = found.getItem();
        verifyIn = VERIFY_TICKS;

        client.interactionManager.clickSlot(
                player.playerScreenHandler.syncId,
                toScreenSlot(bestInventoryIndex),
                OFFHAND_BUTTON,
                SlotActionType.SWAP,
                player);
    }

    private static void say(ClientPlayerEntity player, String message) {
        player.sendMessage(Text.literal(message), true);
    }

    /** Индекс в инвентаре (0-8 хотбар, 9-35 основной) -> номер слота в окне инвентаря. */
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
