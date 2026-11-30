package com.example.seeinvisible;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Список предметов FunTime, которые можно разрешить авто-покупке.
 *
 * Особые предметы сервера (Крушитель, талисманы, сферы...) распознаются по СЛОВАМ В НАЗВАНИИ,
 * потому что сервер называет обычные предметы по-своему. Если какой-то предмет не находится,
 * в меню авто-покупки впишите его слово в поле "Свои слова в названии".
 */
public final class FunTimeCatalog {

    /** Один пункт списка: id для сохранения, название, иконка и правило "подходит ли лот". */
    public record Entry(String id, String label, Item icon, Predicate<ItemStack> matcher) {
    }

    public static final List<Entry> ENTRIES = new ArrayList<>();

    static {
        // ---------- Крушитель ----------
        add("crusher_sword", "Меч Крушителя", Items.NETHERITE_SWORD, name("меч", "крушител"));
        add("crusher_helmet", "Шлем Крушителя", Items.NETHERITE_HELMET, name("шлем", "крушител"));
        add("crusher_chest", "Нагрудник Крушителя", Items.NETHERITE_CHESTPLATE, name("нагрудник", "крушител"));
        add("crusher_legs", "Поножи Крушителя", Items.NETHERITE_LEGGINGS, name("поножи", "крушител"));
        add("crusher_boots", "Ботинки Крушителя", Items.NETHERITE_BOOTS,
                name("ботинки", "крушител").or(name("сапоги", "крушител")));
        add("crusher_full", "Фулл сет Крушителя (всё)", Items.NETHERITE_CHESTPLATE,
                name("крушител").and(name("талисман").negate()));

        // ---------- Талисманы, сферы, головы ----------
        add("talismans", "Все талисманы", Items.TOTEM_OF_UNDYING, name("талисман"));
        add("spheres", "Все сферы", Items.PLAYER_HEAD, name("сфер"));
        add("dragon_head", "Голова дракона", Items.DRAGON_HEAD,
                is(Items.DRAGON_HEAD).or(name("голова", "дракон")));

        // ---------- Остальные предметы сервера (названия проверьте на сервере) ----------
        add("god_aura", "Божья аура", Items.NETHER_STAR, name("божья", "аур"));
        add("trapka", "Трапка", Items.IRON_BARS, name("трапк"));
        add("plast", "Пласт", Items.IRON_TRAPDOOR, name("пласт"));
        add("disorient", "Дезориентация", Items.ENDER_EYE, name("дезориентац"));
        add("dust", "Явная пыль", Items.GLOWSTONE_DUST, name("явная", "пыль"));
        add("snowball", "Снежок заморозка", Items.SNOWBALL, name("снежок"));
        add("tornado", "Огненный смерч", Items.FIRE_CHARGE, name("смерч"));

        // ---------- Обычные ценные предметы ----------
        add("totem", "Обычный тотем бессмертия", Items.TOTEM_OF_UNDYING,
                is(Items.TOTEM_OF_UNDYING).and(name("талисман").negate()));
        add("gapple", "Зачарованное золотое яблоко", Items.ENCHANTED_GOLDEN_APPLE, is(Items.ENCHANTED_GOLDEN_APPLE));
        add("elytra", "Элитры", Items.ELYTRA, is(Items.ELYTRA));
        add("dragon_egg", "Яйцо дракона", Items.DRAGON_EGG, is(Items.DRAGON_EGG));
        add("end_crystal", "Кристалл Края", Items.END_CRYSTAL, is(Items.END_CRYSTAL));
        add("trident", "Трезубец", Items.TRIDENT, is(Items.TRIDENT));
        add("netherite_ingot", "Незеритовый слиток", Items.NETHERITE_INGOT, is(Items.NETHERITE_INGOT));
        add("beacon", "Маяк", Items.BEACON, is(Items.BEACON));
        add("shulker", "Шалкеры (любые)", Items.SHULKER_BOX,
                stack -> Registries.ITEM.getId(stack.getItem()).getPath().endsWith("shulker_box"));
    }

    private FunTimeCatalog() {
    }

    private static void add(String id, String label, Item icon, Predicate<ItemStack> matcher) {
        ENTRIES.add(new Entry(id, label, icon, matcher));
    }

    public static Entry byId(String id) {
        for (Entry entry : ENTRIES) {
            if (entry.id().equals(id)) {
                return entry;
            }
        }
        return null;
    }

    private static Predicate<ItemStack> is(Item item) {
        return stack -> stack.isOf(item);
    }

    /** Предмет, в названии которого есть ВСЕ перечисленные слова (без учёта регистра). */
    private static Predicate<ItemStack> name(String... parts) {
        return stack -> {
            String name = stack.getName().getString().toLowerCase(Locale.ROOT);
            for (String part : parts) {
                if (!name.contains(part)) {
                    return false;
                }
            }
            return true;
        };
    }
}
