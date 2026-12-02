package com.example.seeinvisible;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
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
 * AutoTrader: авто-покупка самого дешёвого разрешённого лота и авто-продажа купленного.
 *
 *  B - вкл/выкл АВТО-ПОКУПКУ  (при запуске игры выключено)
 *  N - вкл/выкл АВТО-ПРОДАЖУ  (при запуске игры выключено)
 *
 * СКОРОСТЬ: мод покупает максимально быстро и сам подстраивается под сервер. Как только сервер пишет
 * что вы делаете это слишком быстро, мод скрывает это сообщение из чата и увеличивает паузы. Когда покупки
 * идут без сообщений, паузы понемногу уменьшаются обратно.
 *
 * ПРОДАЖА: цена = цена покупки * (1 + процент / 100). Процент и режим (сразу после покупки или по
 * забинженной клавише) настраиваются в ClickGUI (правый Ctrl).
 */
public class AutoTrader implements ClientModInitializer {

    // ============ НАСТРОЙКИ ============

    /** Команда продажи предмета из руки. %d = цена. */
    private static final String SELL_COMMAND = "ah sell %d";

    /** Команда открытия аукциона (без слеша). */
    private static final String OPEN_COMMAND = "ah";

    /** Самому открывать аукцион, когда он закрыт. */
    private static final boolean AUTO_REOPEN = true;

    /** Как часто открывать закрытый аукцион (в тиках: 10 тиков = 0,5 секунды). */
    private static final int REOPEN_INTERVAL = 10;

    /**
     * Быстрая покупка: клик по лоту с зажатым Shift. На многих серверах так предмет покупается
     * сразу, без окна подтверждения. Если сервер всё равно открывает окно подтверждения,
     * мод мгновенно нажимает кнопку подтверждения сам.
     */
    private static final boolean QUICK_BUY = true;

    /** Сколько тиков ждать, прежде чем считать покупку удавшейся (сервер должен поправить инвентарь). */
    private static final int MIN_RESULT_WAIT = 6;

    /** Пауза между шагами продажи (в тиках, 1 тик = 0,05 секунды). */
    private static final int ACTION_DELAY = 2;

    // --- скорость покупки: задержка = минимум + уровень * шаг (в тиках; 20 тиков = 1 секунда) ---
    private static final int MIN_BUY_DELAY = 1;      // пауза перед кликом по лоту
    private static final int MIN_CONFIRM_DELAY = 1;  // пауза перед подтверждением
    private static final int MIN_REFRESH = 4;        // пауза между обновлениями аукциона
    private static final int STEP_BUY = 3;
    private static final int STEP_CONFIRM = 3;
    private static final int STEP_REFRESH = 2;
    private static final int START_LEVEL = 2;        // с какого уровня замедления начинать
    private static final int MAX_LEVEL = 14;         // самый медленный уровень
    private static final int CLEAN_PURCHASES_TO_SPEED_UP = 12;

    /** Слова в названии кнопки подтверждения покупки (нижний регистр). */
    private static final List<String> CONFIRM_WORDS = List.of("подтверд", "купить", "confirm", "buy");

    /** Слова в названии кнопки "Обновить" в аукционе (нижний регистр). */
    private static final List<String> REFRESH_WORDS = List.of("обнов", "refresh", "update");

    // ===================================

    private enum State { IDLE, PRE_BUY, WAIT_RESULT, SELL_MOVE, SELL_SELECT, SELL_SEND }

    /** Купленный предмет, который нужно продать. */
    private record Sale(Item item, long price, int slot) {
    }

    private static boolean autoBuy = false;
    private static boolean autoSell = false;

    private static State state = State.IDLE;
    private static int timer = 0;
    private static int waitCount = 0;
    private static int idleTicks = 0;
    private static int purchases = 0;
    private static boolean needRefresh = true;
    private static boolean confirmClicked = false;

    private static int level = START_LEVEL;
    private static int cleanStreak = 0;

    private static Item boughtItem = null;
    private static long paidPrice = 0;
    private static int lotSyncId = -1;
    private static ItemStack[] before = new ItemStack[36];

    private static Item saleItem = null;
    private static long salePrice = 0;
    private static int saleSlot = -1;
    private static int sellHotbar = 0;

    private static boolean sellKeyWasDown = false;

    // ----- доступ из ClickGUI -----

    public static boolean isAutoBuy() {
        return autoBuy;
    }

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

    public static boolean isAutoSell() {
        return autoSell;
    }

    public static void setAutoSell(boolean value) {
        autoSell = value;
    }

    @Override
    public void onInitializeClient() {
        AutoBuyConfig.load();

        KeyBinding buyKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Авто-покупка (вкл/выкл)", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_B, "See Invisible"));
        KeyBinding sellToggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Авто-продажа (вкл/выкл)", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_N, "See Invisible"));

        // Сообщение сервера "слишком быстро": скрываем из чата и замедляемся.
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            if (overlay || !autoBuy) {
                return true;
            }
            String text = message.getString().toLowerCase(Locale.ROOT);
            if (text.contains("быстро") || text.contains("слишком част") || text.contains("помедлен")) {
                level = Math.min(MAX_LEVEL, level + 2);
                cleanStreak = 0;
                return false;
            }
            return true;
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> tick(client, buyKey, sellToggleKey));
    }

    // ----- текущие задержки (в тиках) -----

    private static int buyDelay() {
        return MIN_BUY_DELAY + level * STEP_BUY;
    }

    private static int confirmDelay() {
        return MIN_CONFIRM_DELAY + level * STEP_CONFIRM;
    }

    private static int refreshInterval() {
        return MIN_REFRESH + level * STEP_REFRESH;
    }

    private static void tick(MinecraftClient client, KeyBinding buyKey, KeyBinding sellToggleKey) {
        ClientPlayerEntity player = client.player;

        while (buyKey.wasPressed()) {
            setAutoBuy(!autoBuy);
            if (player != null) {
                String message = "Авто-покупка: " + (autoBuy ? "ВКЛ" : "ВЫКЛ");
                if (autoBuy && !AutoBuyConfig.buyAll && !AutoBuyConfig.hasSelection()) {
                    message += " (правый Ctrl -> Настроить AutoBuy GUI -> выбор предметов)";
                }
                say(player, message);
            }
        }
        while (sellToggleKey.wasPressed()) {
            autoSell = !autoSell;
            if (player != null) {
                say(player, "Авто-продажа: " + (autoSell ? "ВКЛ" : "ВЫКЛ"));
            }
        }

        if (player == null || client.interactionManager == null) {
            state = State.IDLE;
            return;
        }

        handleSellKey(client, player);
        if (handSelling) {
            tickHandSell(client, player);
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

                    // Перед поиском слота и после каждой покупки аукцион обновляется.
                    if (needRefresh) {
                        needRefresh = false;
                        refresh(handler, client, player);
                        timer = refreshInterval();
                        return;
                    }
                    needRefresh = true;

                    Slot target = pickCheapest(handler);
                    if (target == null) {
                        return; // подходящих лотов нет, обновляем дальше
                    }
                    state = State.PRE_BUY;
                    timer = buyDelay();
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
                client.interactionManager.clickSlot(handler.syncId, target.id, 0,
                        QUICK_BUY ? SlotActionType.QUICK_MOVE : SlotActionType.PICKUP, player);
                state = State.WAIT_RESULT;
                waitCount = 0;
                confirmClicked = false;
                timer = 1;
            }

            case WAIT_RESULT -> {
                waitCount++;

                // Если сервер всё же открыл окно подтверждения, сразу нажимаем кнопку подтверждения.
                if (!confirmClicked && client.currentScreen instanceof HandledScreen<?> confirmScreen) {
                    ScreenHandler confirmHandler = confirmScreen.getScreenHandler();
                    if (confirmHandler.syncId != lotSyncId) {
                        Slot confirm = findConfirm(confirmHandler);
                        if (confirm != null) {
                            client.interactionManager.clickSlot(
                                    confirmHandler.syncId, confirm.id, 0, SlotActionType.PICKUP, player);
                            confirmClicked = true;
                            waitCount = 0;
                            timer = 1;
                            return;
                        }
                    }
                }

                int slot = waitCount >= MIN_RESULT_WAIT ? findGained(player.getInventory()) : -1;
                if (slot >= 0) {
                    purchases++;
                    cleanStreak++;
                    if (cleanStreak >= CLEAN_PURCHASES_TO_SPEED_UP) {
                        cleanStreak = 0;
                        if (level > 0) {
                            level--;
                        }
                    }
                    needRefresh = true;
                    say(player, "Куплено! Всего: " + purchases + " (пауза " + (buyDelay() * 50) + " мс)");

                    if (autoSell && AutoBuyConfig.sellOnBuy) {
                        startSale(player, new Sale(boughtItem, paidPrice, slot));
                    } else {
                        state = State.IDLE;
                    }
                    return;
                }
                if (waitCount >= 30) {
                    say(player, "Покупка не подтвердилась (проверьте окно подтверждения)");
                    player.closeHandledScreen();
                    needRefresh = true;
                    state = State.IDLE;
                    timer = 10;
                    return;
                }
                timer = 1;
            }

            case SELL_MOVE -> {
                PlayerInventory inventory = player.getInventory();
                int slot = saleSlot;
                if (slot < 0 || slot >= 36 || !inventory.getStack(slot).isOf(saleItem)) {
                    slot = indexOfItem(inventory, saleItem);
                }
                if (slot < 0) {
                    say(player, "Авто-продажа: предмет не найден в инвентаре");
                    state = State.IDLE;
                    timer = 10;
                    return;
                }
                if (slot < 9) {
                    sellHotbar = slot;
                    state = State.SELL_SELECT;
                    timer = 2;
                } else {
                    // Переносим предмет из основного инвентаря в 9-й слот хотбара (индекс 8).
                    client.interactionManager.clickSlot(
                            player.playerScreenHandler.syncId, slot, 8, SlotActionType.SWAP, player);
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
                if (saleItem == null || !player.getMainHandStack().isOf(saleItem)) {
                    say(player, "Авто-продажа: не удалось взять предмет в руку");
                    state = State.IDLE;
                    timer = 10;
                    return;
                }
                long sellPrice = Math.max(1L, Math.round(salePrice * (100 + AutoBuyConfig.sellPercent) / 100.0));
                String sign = AutoBuyConfig.sellPercent > 0 ? "+" : "";
                say(player, "Авто-продажа: выставляю за " + sellPrice + " (" + sign + AutoBuyConfig.sellPercent + "%)");
                player.networkHandler.sendChatCommand(String.format(Locale.ROOT, SELL_COMMAND, sellPrice));
                state = State.IDLE;
                timer = 10;
            }
        }
    }

    // ===== продажа предмета из правой руки по клавише (как AutoSell в Lunex) =====

    private static boolean handSelling = false;
    private static long handStart = 0;
    private static int handWait = 0;
    private static ItemStack handStack = ItemStack.EMPTY;
    private static String handName = "";

    /**
     * По нажатию забинженной клавиши: берём предмет из правой руки, ищем его на аукционе (/ah search),
     * находим самую низкую цену такого же предмета и выставляем свой с наценкой из настроек (/ah sell).
     */
    private static void handleSellKey(MinecraftClient client, ClientPlayerEntity player) {
        int key = AutoBuyConfig.sellKey;
        boolean down = key != GLFW.GLFW_KEY_UNKNOWN
                && InputUtil.isKeyPressed(client.getWindow().getHandle(), key);
        boolean pressedNow = down && !sellKeyWasDown;
        sellKeyWasDown = down;

        if (!pressedNow || handSelling || state != State.IDLE) {
            return;
        }
        // Не реагируем, пока открыт чат или меню мода (разрешены только окна с предметами).
        if (client.currentScreen != null && !(client.currentScreen instanceof HandledScreen<?>)) {
            return;
        }
        if (!autoSell) {
            say(player, "Включите AutoSell (правый Ctrl или клавиша N)");
            return;
        }
        if (autoBuy) {
            say(player, "Сначала выключите авто-покупку");
            return;
        }

        ItemStack hand = player.getMainHandStack();
        if (hand.isEmpty()) {
            say(player, "Возьмите предмет в правую руку");
            return;
        }
        handStack = hand.copy();
        handName = FunTimeCatalog.norm(hand.getName().getString());
        if (handName.isEmpty()) {
            say(player, "Не удалось определить название предмета");
            return;
        }
        handSelling = true;
        handStart = System.currentTimeMillis();
        handWait = 10;
        if (player.currentScreenHandler != player.playerScreenHandler) {
            player.closeHandledScreen();
        }
        player.networkHandler.sendChatCommand("ah search " + handName);
        say(player, "Ищу на аукционе: " + hand.getName().getString());
    }

    private static void tickHandSell(MinecraftClient client, ClientPlayerEntity player) {
        long elapsed = System.currentTimeMillis() - handStart;
        if (elapsed > 8000) {
            handSelling = false;
            say(player, "Не нашёл такой предмет на аукционе");
            return;
        }
        if (handWait > 0) {
            handWait--;
            return;
        }
        if (!(client.currentScreen instanceof HandledScreen<?> screen)
                || screen.getScreenHandler() == player.playerScreenHandler) {
            return;
        }

        long bestUnit = Long.MAX_VALUE;
        for (Slot slot : screen.getScreenHandler().slots) {
            if (slot.inventory instanceof PlayerInventory) {
                continue;
            }
            ItemStack lot = slot.getStack();
            if (lot.isEmpty() || !lot.isOf(handStack.getItem())) {
                continue;
            }
            if (!FunTimeCatalog.norm(lot.getName().getString()).equals(handName)) {
                continue;
            }
            long price = AuctionHighlighter.parsePrice(lot);
            if (price < 0) {
                continue;
            }
            long unit = price / Math.max(1, lot.getCount());
            if (unit < bestUnit) {
                bestUnit = unit;
            }
        }
        if (bestUnit == Long.MAX_VALUE) {
            return; // лоты ещё не загрузились, ждём дальше
        }

        ItemStack inHand = player.getMainHandStack();
        int count = Math.max(1, inHand.isEmpty() ? handStack.getCount() : inHand.getCount());
        long sellPrice = Math.max(1L, Math.round(bestUnit * (double) count * (100 + AutoBuyConfig.sellPercent) / 100.0));
        String sign = AutoBuyConfig.sellPercent > 0 ? "+" : "";
        say(player, "Выставляю за " + sellPrice + " (" + sign + AutoBuyConfig.sellPercent + "% к минимуму " + bestUnit + ")");
        handSelling = false;
        player.closeHandledScreen();
        player.networkHandler.sendChatCommand(String.format(Locale.ROOT, SELL_COMMAND, sellPrice));
        timer = 10;
    }

    private static void startSale(ClientPlayerEntity player, Sale sale) {
        saleItem = sale.item();
        salePrice = sale.price();
        saleSlot = sale.slot();
        if (player.currentScreenHandler != player.playerScreenHandler) {
            player.closeHandledScreen();
        }
        state = State.SELL_MOVE;
        timer = ACTION_DELAY;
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
            if (isConfirmIcon(stack)) {
                return slot;
            }
        }
        return null;
    }

    /** Зелёные предметы, которыми обычно обозначают кнопку "подтвердить". */
    private static boolean isConfirmIcon(ItemStack stack) {
        return stack.isOf(Items.LIME_STAINED_GLASS_PANE)
                || stack.isOf(Items.GREEN_STAINED_GLASS_PANE)
                || stack.isOf(Items.LIME_CONCRETE)
                || stack.isOf(Items.GREEN_CONCRETE)
                || stack.isOf(Items.LIME_WOOL)
                || stack.isOf(Items.GREEN_WOOL)
                || stack.isOf(Items.EMERALD_BLOCK)
                || stack.isOf(Items.EMERALD);
    }

    private static int indexOfItem(PlayerInventory inventory, Item item) {
        for (int i = 0; i < 36; i++) {
            if (inventory.getStack(i).isOf(item)) {
                return i;
            }
        }
        return -1;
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
