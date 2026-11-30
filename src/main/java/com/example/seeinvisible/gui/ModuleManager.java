package com.example.seeinvisible.gui;

import com.example.seeinvisible.AutoTrader;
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
        // AutoBuy управляет настоящей авто-покупкой (AutoTrader).
        MODULES.add(new Module("AutoBuy", AutoTrader::isAutoBuy, AutoTrader::setAutoBuy));

        // Тестовые функции: пока это просто переключаемые boolean-переменные.
        // Свою логику подключайте так: if (ModuleManager.get("AutoSprint").isEnabled()) { ... }
        MODULES.add(new Module("AutoSprint"));
        MODULES.add(new Module("FullBright"));
        MODULES.add(new Module("TriggerBot"));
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
