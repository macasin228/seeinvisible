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

import java.util.Locale;
import java.util.function.Predicate;

/**
 * AutoSwap v3: по нажатию R переключает левую руку ТОЛЬКО между тотемом и сферой.
 *
 *   в левой руке тотем      -> берём сферу
 *   в левой руке сфера      -> берём тотем
 *   в левой руке другое/пусто -> берём тотем (если нет, то сферу)
 *
 * Больше ничего мод не делает: никакого авто-возврата и других предметов.
 */
public class AutoSwapClient implements ClientModInitializer {

    // ============ НАСТРОЙКИ ============

    private static final int COOLDOWN_TICKS = 3;
    private static final int VERIFY_TICKS = 10;
    private static final int OFFHAND_BUTTON = 40;

    /** Тотем бессмертия. */
    public static final Predicate<ItemStack> TOTEM = stack -> stack.isOf(Items.TOTEM_OF_UNDYING);

    /**
     * Сфера: любой предмет, в названии которого есть слово "сфера".
     * Если у сферы на сервере другое название, поменяйте текст ниже. Другие варианты:
     *   stack -> stack.isOf(Items.PLAYER_HEAD) && nameContains("сфера").test(stack)
     *   loreContains("текст из описания")
     */
    public static final Predicate<ItemStack> SPHERE = nameContains("сфера");

    // ===================================

    private static int cooldown = 0;
    private static int verifyIn = 0;
    private static Item expectedItem = null;

    @Override
    public void onInitializeClient() {
        KeyBinding swapKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Переключить тотем / сферу",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_R,
                "AutoSwap"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ClientPlayerEntity player = client.player;

            if (cooldown > 0) {
                cooldown--;
            }

            boolean pressed = false;
            while (swapKey.wasPressed()) {
                pressed = true;
            }
            pressed |= swapKey.isPressed();

            if (player == null) {
                return;
            }

            // Проверка, что сервер принял обмен.
            if (verifyIn > 0) {
                verifyIn--;
                if (verifyIn == 0 && expectedItem != null) {
                    if (!player.getOffHandStack().isOf(expectedItem)) {
                        say(player, "AutoSwap: сервер не принял обмен");
                    }
                    expectedItem = null;
                }
            }

            if (!pressed || cooldown > 0 || client.currentScreen != null) {
                return;
            }

            toggleSwap(client);
            cooldown = COOLDOWN_TICKS;
        });
    }

    private static void toggleSwap(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.interactionManager == null) {
            return;
        }

        ItemStack offhand = player.getOffHandStack();

        if (TOTEM.test(offhand)) {
            if (!equip(client, SPHERE)) {
                say(player, "AutoSwap: сферы нет в инвентаре");
            }
        } else if (SPHERE.test(offhand)) {
            if (!equip(client, TOTEM)) {
                say(player, "AutoSwap: тотема нет в инвентаре");
            }
        } else {
            if (!equip(client, TOTEM) && !equip(client, SPHERE)) {
                say(player, "AutoSwap: нет ни тотема, ни сферы в инвентаре");
            }
        }
    }

    /** Находит в слотах 0-35 первый подходящий предмет и меняет его с левой рукой. */
    private static boolean equip(MinecraftClient client, Predicate<ItemStack> wanted) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.interactionManager == null) {
            return false;
        }

        PlayerInventory inventory = player.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inventory.getStack(i);
            if (stack.isEmpty() || !wanted.test(stack)) {
                continue;
            }

            say(player, "AutoSwap: беру " + stack.getName().getString());

            expectedItem = stack.getItem();
            verifyIn = VERIFY_TICKS;

            client.interactionManager.clickSlot(
                    player.playerScreenHandler.syncId,
                    toScreenSlot(i),
                    OFFHAND_BUTTON,
                    SlotActionType.SWAP,
                    player);
            return true;
        }
        return false;
    }

    private static void say(ClientPlayerEntity player, String message) {
        player.sendMessage(Text.literal(message), true);
    }

    /** Индекс в инвентаре (0-8 хотбар, 9-35 основной) -> номер слота в окне инвентаря. */
    private static int toScreenSlot(int inventoryIndex) {
        return inventoryIndex < 9 ? 36 + inventoryIndex : inventoryIndex;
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
