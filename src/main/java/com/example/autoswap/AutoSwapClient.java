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
 * AutoSwap v2.
 *
 * R  - переключает левую руку между ТОТЕМОМ и ВТОРЫМ предметом (сфера / кристалл):
 *        в руке тотем      -> берём второй предмет
 *        в руке второй     -> берём тотем
 *        в руке другое/пусто -> берём тотем (если нет, то второй предмет)
 * G  - включает/выключает авто-возврат: когда тотем сломался (сработал) и левая рука
 *      опустела, мод сам возвращает в руку второй предмет (если его нет, берёт новый тотем).
 */
public class AutoSwapClient implements ClientModInitializer {

    // ============ НАСТРОЙКИ ============

    /** Пауза между действиями в тиках. */
    private static final int COOLDOWN_TICKS = 3;

    /** Через сколько тиков проверить, что сервер принял обмен. */
    private static final int VERIFY_TICKS = 10;

    /** Кнопка 40 в режиме SWAP = обмен с левой рукой. */
    private static final int OFFHAND_BUTTON = 40;

    /** После сработавшего тотема сначала вернуть второй предмет (true) или сразу новый тотем (false). */
    private static final boolean RETURN_TO_SECOND_AFTER_POP = true;

    /** ПЕРВЫЙ предмет: тотем бессмертия. */
    public static final Predicate<ItemStack> TOTEM = stack -> stack.isOf(Items.TOTEM_OF_UNDYING);

    /**
     * ВТОРОЙ предмет (сфера на сервере или кристалл). Подмените под себя:
     *   nameContains("сфера")                                            - по названию
     *   stack -> stack.isOf(Items.PLAYER_HEAD) && nameContains("сфера").test(stack)
     *   loreContains("текст из описания")                                - по описанию
     */
    public static final Predicate<ItemStack> SECOND =
            stack -> stack.isOf(Items.END_CRYSTAL) || nameContains("сфера").test(stack);

    // ===================================

    private static boolean autoReturn = true;
    private static boolean wasTotem = false;
    private static boolean pendingReturn = false;

    private static int cooldown = 0;
    private static int verifyIn = 0;
    private static int ticksSinceSwap = 1000;
    private static Item expectedItem = null;

    @Override
    public void onInitializeClient() {
        KeyBinding swapKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Переключить тотем / сферу",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_R,
                "AutoSwap"));

        KeyBinding autoKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Авто-возврат после тотема (вкл/выкл)",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_G,
                "AutoSwap"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ClientPlayerEntity player = client.player;

            if (cooldown > 0) {
                cooldown--;
            }
            if (ticksSinceSwap < 1000) {
                ticksSinceSwap++;
            }

            while (autoKey.wasPressed()) {
                autoReturn = !autoReturn;
                if (player != null) {
                    say(player, "AutoSwap: авто-возврат после тотема " + (autoReturn ? "ВКЛ" : "ВЫКЛ"));
                }
            }

            boolean pressed = false;
            while (swapKey.wasPressed()) {
                pressed = true;
            }
            pressed |= swapKey.isPressed();

            if (player == null) {
                wasTotem = false;
                pendingReturn = false;
                return;
            }

            // Проверка, что сервер принял наш обмен.
            if (verifyIn > 0) {
                verifyIn--;
                if (verifyIn == 0 && expectedItem != null) {
                    if (!player.getOffHandStack().isOf(expectedItem)) {
                        say(player, "AutoSwap: сервер не принял обмен");
                    }
                    expectedItem = null;
                }
            }

            // Тотем сработал: раньше он был в левой руке, теперь рука пуста (и это не наш обмен).
            boolean totemNow = TOTEM.test(player.getOffHandStack());
            if (autoReturn && wasTotem && !totemNow
                    && player.getOffHandStack().isEmpty()
                    && ticksSinceSwap > 15
                    && player.isAlive()) {
                pendingReturn = true;
            }
            wasTotem = totemNow;

            if (client.currentScreen != null || cooldown > 0) {
                return;
            }

            if (pendingReturn) {
                pendingReturn = false;
                returnAfterPop(client);
                cooldown = COOLDOWN_TICKS;
                return;
            }

            if (pressed) {
                toggleSwap(client);
                cooldown = COOLDOWN_TICKS;
            }
        });
    }

    /** R: переключение тотем <-> второй предмет. */
    private static void toggleSwap(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.interactionManager == null) {
            return;
        }

        ItemStack offhand = player.getOffHandStack();

        if (TOTEM.test(offhand)) {
            if (!equip(client, SECOND, "беру второй предмет")) {
                say(player, "AutoSwap: второго предмета (сфера/кристалл) нет в инвентаре");
            }
        } else if (SECOND.test(offhand)) {
            if (!equip(client, TOTEM, "беру тотем")) {
                say(player, "AutoSwap: тотема нет в инвентаре");
            }
        } else {
            if (!equip(client, TOTEM, "беру тотем") && !equip(client, SECOND, "беру второй предмет")) {
                say(player, "AutoSwap: нет ни тотема, ни второго предмета в инвентаре");
            }
        }
    }

    /** Авто-возврат после сработавшего тотема. */
    private static void returnAfterPop(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.interactionManager == null) {
            return;
        }
        if (!player.getOffHandStack().isEmpty()) {
            return;
        }

        boolean done;
        if (RETURN_TO_SECOND_AFTER_POP) {
            done = equip(client, SECOND, "тотем сработал, возвращаю второй предмет")
                    || equip(client, TOTEM, "тотем сработал, беру новый тотем");
        } else {
            done = equip(client, TOTEM, "тотем сработал, беру новый тотем")
                    || equip(client, SECOND, "тотем сработал, возвращаю второй предмет");
        }
        if (!done) {
            say(player, "AutoSwap: тотем сработал, но заменить нечем");
        }
    }

    /** Находит в слотах 0-35 первый подходящий предмет и меняет его с левой рукой. */
    private static boolean equip(MinecraftClient client, Predicate<ItemStack> wanted, String reason) {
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

            say(player, "AutoSwap: " + reason + " (" + stack.getName().getString() + ")");

            expectedItem = stack.getItem();
            verifyIn = VERIFY_TICKS;
            ticksSinceSwap = 0;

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
