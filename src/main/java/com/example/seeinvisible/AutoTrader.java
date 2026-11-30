package com.example.seeinvisible;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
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
 * AutoTrader: авто-покупка самого дешёвого лота и авто-продажа купленного на 20% дороже.
 *
 *  B - вкл/выкл АВТО-ПОКУПКУ  (при запуске игры выключено)
 *  N - вкл/выкл АВТО-ПРОДАЖУ  (при запуске игры выключено)
 *
 * Цикл: открыт аукцион -> берём самый дешёвый лот (тот же, что подсвечивается) ->
 * кликаем -> сами нажимаем подтверждение -> предмет в инвентаре -> (если авто-продажа)
 * выставляем за цену * SELL_MARKUP -> обновляем аукцион каждые REFRESH_INTERVAL тиков.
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

    /** Как часто открывать закрытый аукцион (в тиках: 10 тиков = 0,5 секунды). */
    private static final int REOPEN_INTERVAL = 10;

    /** Как часто обновлять аукцион (в тиках: 10 тиков = 0,5 секунды). */
    private static final int REFRESH_INTERVAL = 10;

    /** Пауза между кликами при продаже (в тиках, 1 тик = 0,05 секунды, 20 тиков = 1 секунда). */
    private static final int ACTION_DELAY = 2;

    /** ПОКУПКА, шаг 1: пауза между тем, как лот найден, и кликом по нему (в тиках: 60 = 3 секунды). */
    private static final int BUY_DELAY = 60;

    /** ПОКУПКА, шаг 2: пауза между кликом по лоту и нажатием подтверждения (в тиках: 60 = 3 секунды). */
    private static final int CONFIRM_DELAY = 60;

    /** Пауза после покупки перед тем, как аукцион снова начнёт обновляться (0 = сразу). */
    private static final int AFTER_BUY_DELAY = 0;

    /** Слова в названии кнопки подтверждения покупки (нижний регистр). */
    private static final List<String> CONFIRM_WORDS = List.of("подтверд", "купить", "confirm", "buy");

    /** Слова в названии кнопки "Обновить" в аукционе (нижний регистр). */
    private static final List<String> REFRESH_WORDS = List.of("обнов", "refresh", "update");

    // ===================================

    private enum State { IDLE, PRE_BUY, WAIT_CONFIRM, WAIT_RESULT, SELL_MOVE, SELL_SELECT, SELL_SEND }

    private static boolean autoBuy = false;
    private static boolean autoSell = false;

    private static State state = State.IDLE;
    private static int timer = 0;
    private static int waitCount = 0;
    private static int idleTicks = 0;
    private static int purchases = 0;
    private static boolean needRefresh = true;
    private static boolean confirmReady = false;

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

        AutoBuyConfig.load();

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ClientPlayerEntity player = client.player;

            while (buyKey.wasPressed()) {
                autoBuy = !autoBuy;
                if (autoBuy) {
                    purchases = 0;
                    idleTicks = 0;
                    needRefresh = true;
                    state = State.IDLE;
                    timer = 0;
                }
                if (player != null) {
                    String message = "Авто-покупка: " + (autoBuy ? "ВКЛ" : "ВЫКЛ");
                    if (autoBuy && !AutoBuyConfig.buyAll && !AutoBuyConfig.hasSelection()) {
                        message += " (правый Ctrl -> Настроить AutoBuy GUI -> Выбор предметов)";
                    }
                    say(player, message);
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

                        // Перед поиском слота (и после каждой покупки) аукцион постоянно
                        // обновляется: обновили -> подождали REFRESH_INTERVAL -> ищем слот.
                        if (needRefresh) {
                            needRefresh = false;
                            refresh(handler, client, player);
                            timer = REFRESH_INTERVAL;
                            return;
                        }
                        needRefresh = true; // следующий проход снова начнётся с обновления

                        Slot target = pickCheapest(handler);
                        if (target == null) {
                            return; // лотов нет, обновляем дальше
                        }

                        // Нашли слот: ждём BUY_DELAY (3 секунды), потом кликаем по нему.
                        state = State.PRE_BUY;
                        timer = BUY_DELAY;
                    } else if (AUTO_REOPEN) {
                        idleTicks++;
                        if (idleTicks >= REOPEN_INTERVAL) {
                            idleTicks = 0;
                            player.networkHandler.sendChatCommand(OPEN_COMMAND);
                        }
                    }
                }

                case PRE_BUY -> {
                    if (!(client.currentScreen instanceof HandledScreen<?>)) {
                        state = State.IDLE;
                        return;
                    }
                    HandledScreen<?> screen = (HandledScreen<?>) client.currentScreen;
                    ScreenHandler handler = screen.getScreenHandler();
                    Slot target = pickCheapest(handler);
                    if (target == null) {
                        state = State.IDLE;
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
                    confirmReady = false;
                    timer = 2;
                }

                case WAIT_CONFIRM -> {
                    waitCount++;
                    if (client.currentScreen instanceof HandledScreen<?> screen) {
                        ScreenHandler handler = screen.getScreenHandler();
                        if (handler.syncId != lotSyncId) {
                            Slot confirm = findConfirm(handler);
                            if (confirm != null) {
                                if (!confirmReady) {
                                    // Окно подтверждения появилось: ждём CONFIRM_DELAY тиков.
                                    confirmReady = true;
                                    timer = CONFIRM_DELAY;
                                    return;
                                }
                                // Подтверждение нажимается автоматически, без вашего участия.
                                client.interactionManager.clickSlot(handler.syncId, confirm.id, 0, SlotActionType.PICKUP, player);
                                confirmReady = false;
                                state = State.WAIT_RESULT;
                                waitCount = 0;
                                timer = 2;
                                return;
                            }
                        }
                    }
                    if (waitCount >= 20) {
                        // Окна подтверждения нет (или кнопка не найдена): ждём результат.
                        state = State.WAIT_RESULT;
                        waitCount = 0;
                    }
                    timer = 1;
                }

                case WAIT_RESULT -> {
                    waitCount++;
                    int slot = findGained(player.getInventory());
                    if (slot >= 0) {
                        purchases++;
                        gainedSlot = slot;
                        say(player, "Куплено! Всего за сессию: " + purchases);
                        needRefresh = true;
                        if (autoSell) {
                            player.closeHandledScreen();
                            state = State.SELL_MOVE;
                            timer = ACTION_DELAY;
                        } else {
                            state = State.IDLE;
                            timer = AFTER_BUY_DELAY;
                        }
                        return;
                    }
                    if (waitCount >= 15) {
                        say(player, "Покупка не подтвердилась (проверьте окно подтверждения)");
                        player.closeHandledScreen();
                        needRefresh = true;
                        state = State.IDLE;
                        timer = 10;
                        return;
                    }
                    timer = 2;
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
                        timer = 10;
                        return;
                    }
                    long sellPrice = Math.max(paidPrice + 1, Math.round(paidPrice * SELL_MARKUP));
                    say(player, "Авто-продажа: выставляю за " + sellPrice);
                    player.networkHandler.sendChatCommand(String.format(Locale.ROOT, SELL_COMMAND, sellPrice));
                    state = State.IDLE;
                    timer = AFTER_BUY_DELAY;
                }
            }
        });
    }

    /** Включена ли авто-покупка (используется ClickGUI). */
    public static boolean isAutoBuy() {
        return autoBuy;
    }

    /** Включает или выключает авто-покупку (используется ClickGUI). */
    public static void setAutoBuy(boolean value) {
        autoBuy = value;
        if (value) {
            purchases = 0;
            idleTicks = 0;
            needRefresh = true;
            state = State.IDLE;
            timer = 0;
        }
    }

    /** Включена ли авто-продажа (используется ClickGUI). */
    public static boolean isAutoSell() {
        return autoSell;
    }

    /** Включает или выключает авто-продажу (используется ClickGUI). */
    public static void setAutoSell(boolean value) {
        autoSell = value;
    }

    /** Обновление аукциона: нажимает кнопку "Обновить", а если её нет, заново открывает /ah. */
    private static void refresh(ScreenHandler handler, MinecraftClient client, ClientPlayerEntity player) {
        Slot button = findByName(handler, REFRESH_WORDS);
        if (button != null && client.interactionManager != null) {
            client.interactionManager.clickSlot(handler.syncId, button.id, 0, SlotActionType.PICKUP, player);
        } else {
            player.networkHandler.sendChatCommand(OPEN_COMMAND);
        }
    }

    /** Самый дешёвый лот среди разрешённых в меню (правый Ctrl). Без ограничений по цене. */
    private static Slot pickCheapest(ScreenHandler handler) {
        Set<Slot> cheap = AuctionHighlighter.findCheapest(handler.slots, AutoBuyConfig::allows);
        for (Slot slot : cheap) {
            return slot;
        }
        return null;
    }

    /** Слот контейнера (не инвентаря игрока), в названии которого есть одно из слов. */
    private static Slot findByName(ScreenHandler handler, List<String> words) {
        for (Slot slot : handler.slots) {
            ItemStack stack = slot.getStack();
            if (stack.isEmpty() || slot.inventory instanceof PlayerInventory) {
                continue;
            }
            String name = stack.getName().getString().toLowerCase(Locale.ROOT);
            for (String word : words) {
                if (name.contains(word)) {
                    return slot;
                }
            }
        }
        return null;
    }

    /** Кнопка подтверждения покупки в открывшемся окне. */
    private static Slot findConfirm(ScreenHandler handler) {
        Slot byName = findByName(handler, CONFIRM_WORDS);
        if (byName != null) {
            return byName;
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
