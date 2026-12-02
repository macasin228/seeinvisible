package com.example.seeinvisible.gui;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/** Точка входа ClickGUI: клавиша открытия меню (правый Ctrl) и обработка биндов функций. */
public class ClickGuiMod implements ClientModInitializer {

    public static KeyBinding openKey;

    @Override
    public void onInitializeClient() {
        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Открыть меню (ClickGUI)",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_CONTROL,
                "See Invisible"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean pressed = false;
            while (openKey.wasPressed()) {
                pressed = true;
            }
            // Открываем только в игре и только если нет другого окна (чат, инвентарь и т.д.).
            if (pressed && client.player != null && client.currentScreen == null) {
                client.setScreen(new ClickGuiScreen());
            }

            ModuleManager.tick(client);
        });
    }
}
