package com.example.seeinvisible.gui;

import com.example.autoswap.AutoSwapClient;
import com.example.seeinvisible.AuctionHighlighter;
import com.example.seeinvisible.AutoTrader;
import com.example.seeinvisible.SeeInvisibleClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Список функций и обработка их забинженных клавиш. */
public final class ModuleManager {

    public static final List<Module> MODULES = new ArrayList<>();

    static {
        // Все функции здесь настоящие: переключатель меняет то же самое состояние, что и клавиша функции.
        MODULES.add(new Module("AutoBuy", AutoTrader::isAutoBuy, AutoTrader::setAutoBuy));
        MODULES.add(new Module("AutoSell", AutoTrader::isAutoSell, AutoTrader::setAutoSell));
        MODULES.add(new Module("AH Helper",
                () -> AuctionHighlighter.enabled, value -> AuctionHighlighter.enabled = value));
        MODULES.add(new Module("See Invisible",
                () -> SeeInvisibleClient.enabled, value -> SeeInvisibleClient.enabled = value));
        MODULES.add(new Module("AutoSwap",
                () -> AutoSwapClient.enabled, value -> AutoSwapClient.enabled = value));
    }

    private ModuleManager() {
    }

    public static Module get(String name) {
        for (Module module : MODULES) {
            if (module.name.equalsIgnoreCase(name)) {
                return module;
            }
        }
        return null;
    }

    /** Вызывается каждый тик: переключает функцию, когда нажата её клавиша (если нет открытого окна). */
    public static void tick(MinecraftClient client) {
        long window = client.getWindow().getHandle();
        boolean canToggle = client.currentScreen == null && client.player != null;

        for (Module module : MODULES) {
            boolean down = module.key != GLFW.GLFW_KEY_UNKNOWN && InputUtil.isKeyPressed(window, module.key);
            if (canToggle && down && !module.wasDown) {
                module.toggle();
            }
            module.wasDown = down;
        }
    }

    /** Красивое название клавиши для кнопки бинда: NONE, R, SPACE и т.д. */
    public static String keyName(int key) {
        if (key == GLFW.GLFW_KEY_UNKNOWN) {
            return "NONE";
        }
        String name = InputUtil.fromKeyCode(key, 0).getLocalizedText().getString().toUpperCase(Locale.ROOT);
        return name.length() > 7 ? name.substring(0, 7) : name;
    }
}
