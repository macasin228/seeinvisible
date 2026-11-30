package com.example.seeinvisible.gui;

import org.lwjgl.glfw.GLFW;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Одна функция в меню: имя, состояние вкл/выкл, назначенная клавиша. */
public class Module {

    public final String name;

    /** Код клавиши бинда (GLFW.GLFW_KEY_UNKNOWN = не назначена). */
    public int key = GLFW.GLFW_KEY_UNKNOWN;

    /** Положение ползунка для анимации: 0 = выкл, 1 = вкл. */
    float anim;

    /** Была ли забинженная клавиша нажата в прошлом тике (для срабатывания по нажатию). */
    boolean wasDown;

    private boolean enabled;
    private final BooleanSupplier getter;
    private final Consumer<Boolean> setter;

    /** Простая функция: состояние хранится в самом модуле (boolean). */
    public Module(String name) {
        this(name, null, null);
    }

    /** Функция, связанная с настоящим состоянием в другом месте мода (getter/setter). */
    public Module(String name, BooleanSupplier getter, Consumer<Boolean> setter) {
        this.name = name;
        this.getter = getter;
        this.setter = setter;
        this.anim = isEnabled() ? 1f : 0f;
    }

    public boolean isEnabled() {
        return getter != null ? getter.getAsBoolean() : enabled;
    }

    public void setEnabled(boolean value) {
        if (setter != null) {
            setter.accept(value);
        } else {
            enabled = value;
        }
    }

    public void toggle() {
        setEnabled(!isEnabled());
    }
}
