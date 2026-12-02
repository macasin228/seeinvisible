package com.example.autoswap;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInputC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.PlayerInput;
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

    /**
     * Обход античита при движении (как "Обход Grim" в Lunex): на несколько тиков останавливаем спринт и движение,
     * делаем обмен и отправляем серверу закрытие окна инвентаря, потом возвращаем движение.
     */
    public static boolean bypassGrim = true;

    private static final int BYPASS_TICKS = 3;

    private static int cooldown = 0;
    private static int verifyIn = 0;
    private static Item expectedItem = null;

    /** Сколько тиков ещё держим игрока без движения. */
    private static int bypassTicks = 0;
    private static Predicate<ItemStack> pendingWanted = null;
    private static boolean sprintPaused = false;

    @Override
    public void onInitializeClient() {
        KeyBinding swapKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Переключить талисман / сферу",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_R,
                "AutoSwap"));

        // Пока идёт обмен, клавиши движения считаются отпущенными.
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (bypassTicks > 0 && client.player != null) {
                GameOptions o = client.options;
                o.forwardKey.setPressed(false);
                o.backKey.setPressed(false);
                o.leftKey.setPressed(false);
                o.rightKey.setPressed(false);
                o.jumpKey.setPressed(false);
                o.sneakKey.setPressed(false);
                o.sprintKey.setPressed(false);
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ClientPlayerEntity player = client.player;

            if (cooldown > 0) {
                cooldown--;
            }

            boolean pressed = false;
            while (swapKey.wasPressed()) {
                pressed = true;
            }

            if (player == null) {
                bypassTicks = 0;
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

            // Идёт обмен с обходом: ждём остановки, делаем клик, возвращаем движение.
            if (bypassTicks > 0) {
                player.setSprinting(false);
                bypassTicks--;
                if (bypassTicks == 1) {
                    performSwap(client);
                }
                if (bypassTicks == 0) {
                    restoreMovement(client);
                }
                return;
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

        Predicate<ItemStack> wanted;
        if (main.test(offhand)) {
            // В руке талисман/тотем: берём сферу, а если сфер нет, то другой такой же предмет.
            wanted = findSlot(player.getInventory(), SPHERE) >= 0 ? SPHERE
                    : (findSlot(player.getInventory(), main) >= 0 ? main : null);
            if (wanted == null) {
                say(player, "AutoSwap: нет сферы и нет второго предмета для обмена");
                return;
            }
        } else if (SPHERE.test(offhand)) {
            // В руке сфера: берём талисман/тотем, а если их нет, то другую сферу.
            wanted = findSlot(player.getInventory(), main) >= 0 ? main
                    : (findSlot(player.getInventory(), SPHERE) >= 0 ? SPHERE : null);
            if (wanted == null) {
                say(player, "AutoSwap: нет " + mainName + " и второй сферы в инвентаре");
                return;
            }
        } else {
            wanted = findSlot(player.getInventory(), main) >= 0 ? main
                    : (findSlot(player.getInventory(), SPHERE) >= 0 ? SPHERE : null);
            if (wanted == null) {
                say(player, "AutoSwap: нет ни " + mainName + ", ни сферы в инвентаре");
                return;
            }
        }

        if (bypassGrim && isMoving(client, player)) {
            pendingWanted = wanted;
            bypassTicks = BYPASS_TICKS;
            pauseMovement(client, player);
        } else {
            pendingWanted = wanted;
            performSwap(client);
        }
    }

    private static boolean isMoving(MinecraftClient client, ClientPlayerEntity player) {
        GameOptions o = client.options;
        return player.isSprinting() || o.forwardKey.isPressed() || o.backKey.isPressed()
                || o.leftKey.isPressed() || o.rightKey.isPressed() || o.jumpKey.isPressed();
    }

    /** Останавливает спринт и говорит серверу, что игрок не двигается. */
    private static void pauseMovement(MinecraftClient client, ClientPlayerEntity player) {
        sprintPaused = true;
        player.setSprinting(false);
        if (player.networkHandler != null) {
            player.networkHandler.sendPacket(new PlayerInputC2SPacket(
                    new PlayerInput(false, false, false, false, false, false, false)));
            player.networkHandler.sendPacket(new ClientCommandC2SPacket(
                    player, ClientCommandC2SPacket.Mode.STOP_SPRINTING));
        }
    }

    /** Возвращает движение: клавиши по их реальному состоянию и текущий ввод для сервера. */
    private static void restoreMovement(MinecraftClient client) {
        if (!sprintPaused) {
            return;
        }
        sprintPaused = false;
        KeyBinding.updatePressedStates();
        ClientPlayerEntity player = client.player;
        if (player != null && player.networkHandler != null) {
            GameOptions o = client.options;
            player.networkHandler.sendPacket(new PlayerInputC2SPacket(new PlayerInput(
                    o.forwardKey.isPressed(), o.backKey.isPressed(), o.leftKey.isPressed(), o.rightKey.isPressed(),
                    o.jumpKey.isPressed(), o.sneakKey.isPressed(), o.sprintKey.isPressed())));
        }
    }

    /** Сам обмен: клик SWAP с левой рукой (клавиша F) и закрытие окна инвентаря для сервера. */
    private static void performSwap(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        Predicate<ItemStack> wanted = pendingWanted;
        pendingWanted = null;
        if (player == null || client.interactionManager == null || wanted == null) {
            return;
        }

        PlayerInventory inventory = player.getInventory();
        int index = findSlot(inventory, wanted);
        if (index < 0) {
            say(player, "AutoSwap: предмет пропал из инвентаря");
            return;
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
        if (player.networkHandler != null) {
            player.networkHandler.sendPacket(new CloseHandledScreenC2SPacket(0));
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
