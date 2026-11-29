package com.example.seeinvisible;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * AutoTrader: авто-покупка самых дешёвых лотов на аукционе и авто-продажа купленного
 * на 20% дороже.
 *
 *  B - вкл/выкл АВТО-ПОКУПКУ  (при запуске игры выключено)
 *  N - вкл/выкл АВТО-ПРОДАЖУ  (при запуске игры выключено)
 *
 * Как работает:
 *  1. Когда открыт аукцион (/ah), мод берёт самый дешёвый лот (по тем же правилам, что
 *     подсветка: дешёвый среди одинаковых предметов, см. клавишу J) без ограничения по цене и количеству.
 *  2. Кликает по лоту и, если открылось окно подтверждения, нажимает "подтвердить".
 *  3. Когда предмет появился в инвентаре, и авто-продажа включена, берёт его в руку и
 *     отправляет команду SELL_COMMAND с ценой = цена покупки * SELL_MARKUP.
 *  4. Если AUTO_REOPEN = true, сам открывает аукцион командой OPEN_COMMAND.
 */
public class AutoTrader implements ClientModInitializer {

    // ============ НАСТРОЙКИ ============

    /** Во сколько раз дороже выставлять: 1.20 = +20%. */
    private static final double SELL_MARKUP = 1.20;

    /** Команда продажи предмета из руки. %d = цена. */
    private static final String SELL_COMMAND = "ah sell %d";

    /** Команда открытия аукциона (без слеша). */
    private static final String OPEN_COMMAND = "ah";

    /** Самому открывать аукцион, когда он закрыт. */
    private static final boolean AUTO_REOPEN = true;

    /** Как часто открывать аукцион (в тиках, 20 тиков = 1 секунда). */
    private static final int REOPEN_INTERVAL = 100;

    /** Пауза между кликами (в тиках). */
    private static final int ACTION_DELAY = 6;

    /** Слова в названии кнопки подтверждения покупки (в нижнем регистре). */
    private static final List<String> CONFIRM_WORDS = List.of("подтверд", "купить", "confirm", "buy");

    // ===================================

    private enum State { IDLE, WAIT_CONFIRM, WAIT_RESULT, SELL_MOVE, SELL_SELECT, SELL_SEND }

    private static boolean autoBuy = false;
    private static boolean autoSell = false;

    private static State state = State.IDLE;
    private static int timer = 0;
    private static int waitCount = 0;
    private static int idleTicks = 0;
    private static int purchases = 0;

    private static Item boughtItem = null;
    private static long paidPrice = 0;
    private static int lotSyncId = -1;
    private static int gainedSlot = -1;
    private static int sellHotbar = 0;
    private static ItemStack[] before = new ItemStack[36];

    @Override
    public void onInitializeClient() {
        KeyBinding buyKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Авто-покупка (вкл/выкл)", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_B, "See Invisible"));
        KeyBinding sellKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Авто-продажа +20% (вкл/выкл)", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_N, "See Invisible"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ClientPlayerEntity player = client.player;

            while (buyKey.wasPressed()) {
                autoBuy = !autoBuy;
                if (autoBuy) {
                    purchases = 0;
                    idleTicks = 0;
                }
                if (player != null) {
                    say(player, "Авто-покупка: " + (autoBuy ? "ВКЛ" : "ВЫКЛ"));
                }
            }
            while (sellKey.wasPressed()) {
                autoSell = !autoSell;
                if (player != null) {
                    say(player, "Авто-продажа: " + (autoSell ? "ВКЛ" : "ВЫКЛ"));
                }
            }

            if (player == null || client.interactionManager == null) {
                state = State.IDLE;
                return;
            }

            if (timer > 0) {
                timer--;
                return;
            }

            switch (state) {
                case IDLE -> {
                    if (!autoBuy) {
                        return;
                    }
                    if (client.currentScreen instanceof HandledScreen<?> screen) {
                        idleTicks = 0;
                        ScreenHandler handler = screen.getScreenHandler();
                        Slot target = pickCheapest(handler, player);
                        if (target == null) {
                            return;
                        }
                        before = snapshot(player.getInventory());
                        boughtItem = target.getStack().getItem();
                        paidPrice = AuctionHighlighter.parsePrice(target.getStack());
                        lotSyncId = handler.syncId;
                        say(player, "Авто-покупка: беру " + target.getStack().getName().getString() + " за " + paidPrice);
                        client.interactionManager.clickSlot(handler.syncId, target.id, 0, SlotActionType.PICKUP, player);
                        state = State.WAIT_CONFIRM;
                        waitCount = 0;
                        timer = ACTION_DELAY;
                    } else if (AUTO_REOPEN) {
                        idleTicks++;
                        if (idleTicks >= REOPEN_INTERVAL) {
                            idleTicks = 0;
                            player.networkHandler.sendChatCommand(OPEN_COMMAND);
                        }
                    }
                }

                case WAIT_CONFIRM -> {
                    waitCount++;
                    if (client.currentScreen instanceof HandledScreen<?> screen) {
                        ScreenHandler handler = screen.getScreenHandler();
                        if (handler.syncId != lotSyncId) {
                            Slot confirm = findConfirm(handler);
                            if (confirm != null) {
                                client.interactionManager.clickSlot(handler.syncId, confirm.id, 0, SlotActionType.PICKUP, player);
                                state = State.WAIT_RESULT;
                                waitCount = 0;
                                timer = ACTION_DELAY;
                                return;
                            }
                        }
                    }
                    if (waitCount >= 5) {
                        // Окна подтверждения нет (или кнопка не найдена): ждём результат.
                        state = State.WAIT_RESULT;
                        waitCount = 0;
                    }
                    timer = 3;
                }

                case WAIT_RESULT -> {
                    waitCount++;
                    int slot = findGained(player.getInventory());
                    if (slot >= 0) {
                        purchases++;
                        gainedSlot = slot;
                        say(player, "Куплено! Всего за сессию: " + purchases);
                        if (autoSell) {
                            player.closeHandledScreen();
                            state = State.SELL_MOVE;
                            timer = ACTION_DELAY;
                        } else {
                            state = State.IDLE;
                            timer = ACTION_DELAY;
                        }
                        return;
                    }
                    if (waitCount >= 8) {
                        say(player, "Покупка не подтвердилась (проверьте окно подтверждения)");
                        player.closeHandledScreen();
                        state = State.IDLE;
                        timer = 20;
                        return;
                    }
                    timer = 4;
                }

                case SELL_MOVE -> {
                    if (gainedSlot < 9) {
                        sellHotbar = gainedSlot;
                        state = State.SELL_SELECT;
                        timer = 2;
                    } else {
                        // Переносим предмет из основного инвентаря в 9-й слот хотбара (индекс 8).
                        client.interactionManager.clickSlot(
                                player.playerScreenHandler.syncId, gainedSlot, 8, SlotActionType.SWAP, player);
                        sellHotbar = 8;
                        state = State.SELL_SELECT;
                        timer = ACTION_DELAY;
                    }
                }

                case SELL_SELECT -> {
                    player.getInventory().selectedSlot = sellHotbar;
                    state = State.SELL_SEND;
                    timer = 4;
                }

                case SELL_SEND -> {
                    if (boughtItem == null || !player.getMainHandStack().isOf(boughtItem)) {
                        say(player, "Авто-продажа: не удалось взять предмет в руку");
                        state = State.IDLE;
                        timer = 20;
                        return;
                    }
                    long sellPrice = Math.max(paidPrice + 1, Math.round(paidPrice * SELL_MARKUP));
                    say(player, "Авто-продажа: выставляю за " + sellPrice);
                    player.networkHandler.sendChatCommand(String.format(Locale.ROOT, SELL_COMMAND, sellPrice));
                    state = State.IDLE;
                    timer = 30;
                }
            }
        });
    }

    /** Самый дешёвый лот из подходящих (без ограничения по цене). */
    private static Slot pickCheapest(ScreenHandler handler, ClientPlayerEntity player) {
        Set<Slot> cheap = AuctionHighlighter.findCheapest(handler.slots);
        Slot best = null;
        long bestPrice = Long.MAX_VALUE;
        for (Slot slot : cheap) {
            if (slot.inventory instanceof PlayerInventory) {
                continue;
            }
            long price = AuctionHighlighter.parsePrice(slot.getStack());
            if (price >= 0 && price < bestPrice) {
                best = slot;
                bestPrice = price;
            }
        }
        return best;
    }

    /** Кнопка подтверждения покупки в открывшемся окне. */
    private static Slot findConfirm(ScreenHandler handler) {
        for (Slot slot : handler.slots) {
            ItemStack stack = slot.getStack();
            if (stack.isEmpty() || slot.inventory instanceof PlayerInventory) {
                continue;
            }
            String name = stack.getName().getString().toLowerCase(Locale.ROOT);
            for (String word : CONFIRM_WORDS) {
                if (name.contains(word)) {
                    return slot;
                }
            }
        }
        // Запасной вариант: зелёное стекло.
        for (Slot slot : handler.slots) {
            ItemStack stack = slot.getStack();
            if (slot.inventory instanceof PlayerInventory) {
                continue;
            }
            if (stack.isOf(Items.LIME_STAINED_GLASS_PANE) || stack.isOf(Items.GREEN_STAINED_GLASS_PANE)) {
                return slot;
            }
        }
        return null;
    }

    private static ItemStack[] snapshot(PlayerInventory inventory) {
        ItemStack[] copy = new ItemStack[36];
        for (int i = 0; i < 36; i++) {
            copy[i] = inventory.getStack(i).copy();
        }
        return copy;
    }

    /** Слот, в котором после покупки появился купленный предмет, или -1. */
    private static int findGained(PlayerInventory inventory) {
        if (boughtItem == null) {
            return -1;
        }
        for (int i = 0; i < 36; i++) {
            ItemStack now = inventory.getStack(i);
            if (now.isEmpty() || !now.isOf(boughtItem)) {
                continue;
            }
            ItemStack old = before[i];
            if (old == null || old.isEmpty() || !old.isOf(boughtItem) || now.getCount() > old.getCount()) {
                return i;
            }
        }
        return -1;
    }

    private static void say(ClientPlayerEntity player, String message) {
        player.sendMessage(Text.literal(message), true);
    }
}
