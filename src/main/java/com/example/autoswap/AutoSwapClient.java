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
 * AutoSwap v4: клавиша R переключает левую руку между "основным" предметом и СФЕРОЙ.
 *
 * Основной предмет:
 *   - если в инвентаре (или уже в левой руке) есть ТАЛИСМАН, то основной это талисман,
 *     а обычный тотем полностью игнорируется (не перемешивается);
 *   - если талисмана нет, основной это обычный тотем бессмертия.
 *
 * Что делает R:
 *   в руке основной предмет -> берём сферу
 *   в руке сфера            -> берём основной предмет
 *   в руке другое / пусто   -> берём основной предмет (если нет, то сферу)
 */
public class AutoSwapClient implements ClientModInitializer {

    // ============ НАСТРОЙКИ ============

    private static final int COOLDOWN_TICKS = 3;
    private static final int VERIFY_TICKS = 10;
    private static final int OFFHAND_BUTTON = 40;

    /** Талисман: предмет, в названии которого есть слово "талисман". */
    public static final Predicate<ItemStack> TALISMAN = nameContains("талисман");

    /** Обычный тотем бессмертия (не талисман). */
    public static final Predicate<ItemStack> PLAIN_TOTEM =
            stack -> stack.isOf(Items.TOTEM_OF_UNDYING) && !TALISMAN.test(stack);

    /** Сфера: предмет, в названии которого есть слово "сфера". */
    public static final Predicate<ItemStack> SPHERE =
            stack -> nameContains("сфера").test(stack) && !TALISMAN.test(stack);

    // Если названия на сервере другие, меняйте слова выше. Другие варианты проверки:
    //   stack -> stack.isOf(Items.PLAYER_HEAD) && nameContains("сфера").test(stack)
    //   loreContains("текст из описания")

    // ===================================

    /** Включён ли AutoSwap (переключается в ClickGUI). */
    public static boolean enabled = true;

    private static int cooldown = 0;
    private static int verifyIn = 0;
    private static Item expectedItem = null;

    @Override
    public void onInitializeClient() {
        KeyBinding swapKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Переключить талисман / сферу",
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

            if (!enabled || !pressed || cooldown > 0 || client.currentScreen != null) {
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

        // Есть ли талисман (в левой руке или в инвентаре)? Тогда основной предмет это талисман.
        boolean hasTalisman = TALISMAN.test(offhand) || findSlot(player.getInventory(), TALISMAN) >= 0;
        Predicate<ItemStack> main = hasTalisman ? TALISMAN : PLAIN_TOTEM;
        String mainName = hasTalisman ? "талисмана" : "тотема";

        if (main.test(offhand)) {
            // В руке талисман/тотем: берём сферу, а если сфер нет, то другой такой же предмет.
            if (!equip(client, SPHERE) && !equip(client, main)) {
                say(player, "AutoSwap: нет сферы и нет второго предмета для обмена");
            }
        } else if (SPHERE.test(offhand)) {
            // В руке сфера: берём талисман/тотем, а если их нет, то другую сферу.
            if (!equip(client, main) && !equip(client, SPHERE)) {
                say(player, "AutoSwap: нет " + mainName + " и второй сферы в инвентаре");
            }
        } else {
            if (!equip(client, main) && !equip(client, SPHERE)) {
                say(player, "AutoSwap: нет ни " + mainName + ", ни сферы в инвентаре");
            }
        }
    }

    /** Индекс первого подходящего предмета в слотах 0-35 или -1. */
    private static int findSlot(PlayerInventory inventory, Predicate<ItemStack> wanted) {
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inventory.getStack(i);
            if (!stack.isEmpty() && wanted.test(stack)) {
                return i;
            }
        }
        return -1;
    }

    /** Находит подходящий предмет в слотах 0-35 и меняет его с левой рукой. */
    private static boolean equip(MinecraftClient client, Predicate<ItemStack> wanted) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.interactionManager == null) {
            return false;
        }

        PlayerInventory inventory = player.getInventory();
        int index = findSlot(inventory, wanted);
        if (index < 0) {
            return false;
        }

        ItemStack stack = inventory.getStack(index);
        say(player, "AutoSwap: беру " + stack.getName().getString());

        expectedItem = stack.getItem();
        verifyIn = VERIFY_TICKS;

        client.interactionManager.clickSlot(
                player.playerScreenHandler.syncId,
                toScreenSlot(index),
                OFFHAND_BUTTON,
                SlotActionType.SWAP,
                player);
        return true;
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
