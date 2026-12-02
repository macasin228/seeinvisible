package com.example.seeinvisible;

import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Список предметов авто-покупки: те же предметы, названия и иконки, что в авто-байе Lunex.
 * Сферы показываются головами игроков с теми же текстурами.
 */
public final class FunTimeCatalog {

    public enum Mode { VANILLA, NAME, LORE }

    /** Лот на аукционе: название и описание нормализуются один раз и только если нужны. */
    public static final class Lot {
        public final ItemStack stack;
        private String name;
        private Set<String> tokens;
        private String lore;

        public Lot(ItemStack stack) {
            this.stack = stack;
        }

        public String name() {
            if (name == null) {
                name = norm(stack.getName().getString());
            }
            return name;
        }

        Set<String> tokens() {
            if (tokens == null) {
                tokens = new HashSet<>();
                for (String part : name().split(" ")) {
                    if (!part.isEmpty()) {
                        tokens.add(part);
                    }
                }
            }
            return tokens;
        }

        String lore() {
            if (lore == null) {
                StringBuilder sb = new StringBuilder();
                LoreComponent component = stack.get(DataComponentTypes.LORE);
                if (component != null) {
                    for (Text line : component.lines()) {
                        sb.append(norm(line.getString())).append(' ');
                    }
                }
                lore = sb.toString();
            }
            return lore;
        }
    }

    /** Один пункт списка. */
    public static final class Entry {
        private final String id;
        private final String label;
        private final Item icon;
        private final String texture;
        private final Mode mode;
        private final boolean checkItem;
        private final String[] tokens;
        private final String[] needles;
        private final int index;
        private ItemStack iconStack;

        Entry(int index, String label, Item icon, String texture, Mode mode, boolean checkItem, String needle) {
            this.index = index;
            this.id = label.toLowerCase(Locale.ROOT);
            this.label = label;
            this.icon = icon;
            this.texture = texture;
            this.mode = mode;
            this.checkItem = checkItem;
            this.tokens = norm(label).split(" ");
            this.needles = needle == null ? new String[0] : needle.split("\\|");
        }

        public String id() {
            return id;
        }

        public String label() {
            return label;
        }

        public int index() {
            return index;
        }

        /** Иконка: предмет или голова игрока с текстурой (для сфер). */
        public ItemStack stack() {
            if (iconStack == null) {
                ItemStack stack = new ItemStack(icon);
                if (texture != null) {
                    try {
                        PropertyMap properties = new PropertyMap();
                        properties.put("textures", new Property("textures", texture));
                        stack.set(DataComponentTypes.PROFILE,
                                new ProfileComponent(Optional.empty(), Optional.of(UUID.nameUUIDFromBytes(label.getBytes())), properties));
                    } catch (RuntimeException ignored) {
                        // остаётся обычная голова
                    }
                }
                iconStack = stack;
            }
            return iconStack;
        }

        public boolean matches(Lot lot) {
            ItemStack stack = lot.stack;
            switch (mode) {
                case VANILLA:
                    if (icon == Items.SHULKER_BOX) {
                        return isShulker(stack);
                    }
                    return stack.isOf(icon) && !stack.contains(DataComponentTypes.CUSTOM_NAME);
                case LORE: {
                    if (!stack.isOf(icon)) {
                        return false;
                    }
                    String lore = lot.lore();
                    String name = lot.name();
                    for (String needle : needles) {
                        if (lore.contains(needle) || name.contains(needle)) {
                            return true;
                        }
                    }
                    return false;
                }
                default: {
                    if (checkItem && !stack.isOf(icon)) {
                        return false;
                    }
                    Set<String> have = lot.tokens();
                    for (String token : tokens) {
                        if (!token.isEmpty() && !have.contains(token)) {
                            return false;
                        }
                    }
                    return true;
                }
            }
        }
    }

    /** Заголовки разделов (String) и пункты (Entry) в порядке показа. */
    public static final List<Object> LAYOUT = new ArrayList<>();
    public static final List<Entry> ENTRIES = new ArrayList<>();

    static {
        section("Сферы");
        sphere("Сфера Хаоса", "ewogICJ0aW1lc3RhbXAiIDogMTc1MDI3ODY0MTkwMCwKICAicHJvZmlsZUlkIiA6ICIxNzRjZmRiNGEzY2I0M2I1YmZjZGU0MjRjM2JiMmM2ZSIsCiAgInByb2ZpbGVOYW1lIiA6ICJtYXJhZWwxOCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9lN2E3YWU3Y2RjZjYxNmU4YjdhNDIyMWE2MjFiMjQzNTc1M2M2MGVkNmEyNThlYTA2MGRhZTMwMDJmZmU5ZTI4IiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=");
        sphere("Сфера Сатира", "ewogICJ0aW1lc3RhbXAiIDogMTc1MDI3ODYwODUyOCwKICAicHJvZmlsZUlkIiA6ICJkMTQ4NjFiM2UwZmM0Njk5OTFlMTcyNTllMzdiZjZhZCIsCiAgInByb2ZpbGVOYW1lIiA6ICJyYXhpdG9jbCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS83NzFhOWE0OThiNGZhNWVjNDkzNjJmOWJjODhlZGE0ZjUyYjA0ZGU0OWQ3NWFhM2NhMzMyYTFmZWExYWEwZTU3IiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=");
        sphere("Сфера Бестии", "ewogICJ0aW1lc3RhbXAiIDogMTc1MDM0MzgzNDkzMCwKICAicHJvZmlsZUlkIiA6ICI1MzUzNWIxN2M0ZDY0NWQ0YWUwY2U2ZjM4Zjk0NTFjYSIsCiAgInByb2ZpbGVOYW1lIiA6ICJVYml2aXMiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTQxMWFjMTczODFiOWZjZTliYWIzYzcyYWZkYjdmMTk4NTcwZGFmNDczMmJkODExZDMxYzIyN2Q4MGZhMzliMSIsCiAgICAgICJtZXRhZGF0YSIgOiB7CiAgICAgICAgIm1vZGVsIiA6ICJzbGltIgogICAgICB9CiAgICB9CiAgfQp9");
        sphere("Сфера Ареса", "ewogICJ0aW1lc3RhbXAiIDogMTc1MDM0Mzc3NDI1NSwKICAicHJvZmlsZUlkIiA6ICJhYWMxYjA2OWNkMjE0NWE2ODNlNzQxNzE4MDcxMGU4MiIsCiAgInByb2ZpbGVOYW1lIiA6ICJqdXNhbXUiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYzE2YWRjNmJhZmNiNTdmZDcwN2RlZTdkZDZhNzM2ZmUxMjY3MTFkNTNhMWZkNmNlNzg5ZGE0MWIzYmUxM2YyYSIsCiAgICAgICJtZXRhZGF0YSIgOiB7CiAgICAgICAgIm1vZGVsIiA6ICJzbGltIgogICAgICB9CiAgICB9CiAgfQp9");
        sphere("Сфера Гидры", "ewogICJ0aW1lc3RhbXAiIDogMTc1MDI3ODUzMjE4MywKICAicHJvZmlsZUlkIiA6ICI1OGZmZWI5NTMxNGQ0ODcwYTQwYjVjYjQyZDRlYTU5OCIsCiAgInByb2ZpbGVOYW1lIiA6ICJTa2luREJuZXQiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvM2UzYzExOGQ2OTZkOTEwZTU0ZGUwMmNhNGQ4MDc1NDNmOWIxOGMwMDhjOTgzOGQyZmY2OTM3NzYyMmZiMWQzMiIsCiAgICAgICJtZXRhZGF0YSIgOiB7CiAgICAgICAgIm1vZGVsIiA6ICJzbGltIgogICAgICB9CiAgICB9CiAgfQp9");
        sphere("Сфера Икара", "ewogICJ0aW1lc3RhbXAiIDogMTc1MDI3ODU4MjQ5MSwKICAicHJvZmlsZUlkIiA6ICJhZWNkODIxZTQyYzE0ZDJlOThmNTA1OTg1MWI5OWMzNyIsCiAgInByb2ZpbGVOYW1lIiA6ICJSb2RyaVgyMDc1IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2M2ODAzZTZkNTY2N2EyZDYxMDYyOGJjM2IzMmY4NjNjZGE0OTVjNDY1NjE2ZGU2NTVjYjMyOTkzM2I2MWFmNzciLAogICAgICAibWV0YWRhdGEiIDogewogICAgICAgICJtb2RlbCIgOiAic2xpbSIKICAgICAgfQogICAgfQogIH0KfQ==");
        sphere("Сфера Эрида", "ewogICJ0aW1lc3RhbXAiIDogMTc1MDM0Mzg2MTE4NywKICAicHJvZmlsZUlkIiA6ICJlZGUyYzdhMGFjNjM0MTNiYjA5ZDNmMGJlZTllYzhlYyIsCiAgInByb2ZpbGVOYW1lIiA6ICJ0aGVEZXZKYWRlIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzZlNGUyZjEwNDdmM2VjNmU5ZTQ1OTE4NDczOWUzM2I3YzFmYzYzYWQ4MjAyYmRhYjlmMDI0NTA4YWRkMjNlNWIiLAogICAgICAibWV0YWRhdGEiIDogewogICAgICAgICJtb2RlbCIgOiAic2xpbSIKICAgICAgfQogICAgfQogIH0KfQ==");
        sphere("Сфера Титана", "ewogICJ0aW1lc3RhbXAiIDogMTc1MDM1NDQ1NTE5MiwKICAicHJvZmlsZUlkIiA6ICJkOTcwYzEzZTM4YWI0NzlhOTY1OGM1ZDQ1MjZkMTM0YiIsCiAgInByb2ZpbGVOYW1lIiA6ICJDcmltcHlMYWNlODUxMjciLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvODFlOTY5ODQ1OGI3ODQxYzk2YWU0ZjI0ZWM4NGFlMDE3MjQxMDA2NDFjNTY0ZTJhN2IxODVmNDA2ZThlZDIzIiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=");
        sphere("Сфера Мороза", "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZjNmZDM4MTQxMDhkZDA0MmM4NzU1NWYwMjNkNTcwY2UyNmI4M2MwZTM1YjIxYTdiMTI4MWE3ZTA1NDVjZjllMCJ9fX0=");
        section("Талисманы");
        named("Талисман Крушителя", Items.TOTEM_OF_UNDYING, true);
        named("Талисман Раздора", Items.TOTEM_OF_UNDYING, true);
        named("Талисман Тирана", Items.TOTEM_OF_UNDYING, true);
        named("Талисман Ярости", Items.TOTEM_OF_UNDYING, true);
        named("Талисман Вихря", Items.TOTEM_OF_UNDYING, true);
        named("Талисман Мрака", Items.TOTEM_OF_UNDYING, true);
        named("Талисман Демона", Items.TOTEM_OF_UNDYING, true);
        named("Талисман Карателя", Items.TOTEM_OF_UNDYING, true);
        named("Талисман Гринча", Items.TOTEM_OF_UNDYING, true);
        section("Крушитель");
        named("Шлем крушителя", Items.NETHERITE_HELMET, true);
        named("Нагрудник крушителя", Items.NETHERITE_CHESTPLATE, true);
        named("Поножи крушителя", Items.NETHERITE_LEGGINGS, true);
        named("Ботинки крушителя", Items.NETHERITE_BOOTS, true);
        named("Меч крушителя", Items.NETHERITE_SWORD, true);
        named("Кирка крушителя", Items.NETHERITE_PICKAXE, true);
        named("Арбалет крушителя", Items.CROSSBOW, true);
        named("Лук крушителя", Items.BOW, true);
        named("Трезубец крушителя", Items.TRIDENT, true);
        named("Булава крушителя", Items.MACE, true);
        named("Элитры крушителя", Items.ELYTRA, true);
        section("Разное");
        vanilla("Золотое яблоко", Items.GOLDEN_APPLE);
        vanilla("Яблоко", Items.APPLE);
        vanilla("Зачарованное золотое яблоко", Items.ENCHANTED_GOLDEN_APPLE);
        vanilla("Порох", Items.GUNPOWDER);
        vanilla("Бирка", Items.NAME_TAG);
        vanilla("Трезубец", Items.TRIDENT);
        vanilla("Незеритовый слиток", Items.NETHERITE_INGOT);
        vanilla("Незеритовое улучшение", Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE);
        vanilla("Алмаз", Items.DIAMOND);
        vanilla("Алмазный блок", Items.DIAMOND_BLOCK);
        vanilla("Золотой слиток", Items.GOLD_INGOT);
        vanilla("Блок золота", Items.GOLD_BLOCK);
        vanilla("Маяк", Items.BEACON);
        vanilla("Пузырёк опыта", Items.EXPERIENCE_BOTTLE);
        vanilla("Звезда Незера", Items.NETHER_STAR);
        shulker("Шалкеровый ящик");
        vanilla("Железный слиток", Items.IRON_INGOT);
        vanilla("Железный блок", Items.IRON_BLOCK);
        vanilla("Незеритовый блок", Items.NETHERITE_BLOCK);
        vanilla("Спавнер", Items.SPAWNER);
        vanilla("Элитры", Items.ELYTRA);
        vanilla("Эндер жемчуг", Items.ENDER_PEARL);
        vanilla("Обсидиан", Items.OBSIDIAN);
        vanilla("Тотем бессмертия", Items.TOTEM_OF_UNDYING);
        vanilla("Палка ифрита", Items.BLAZE_ROD);
        vanilla("Динамит", Items.TNT);
        vanilla("Яйцо зомби-жителя", Items.ZOMBIE_VILLAGER_SPAWN_EGG);
        vanilla("Голова скелета", Items.SKELETON_SKULL);
        vanilla("Голова зомби", Items.ZOMBIE_HEAD);
        vanilla("Голова крипера", Items.CREEPER_HEAD);
        vanilla("Голова визер-скелета", Items.WITHER_SKELETON_SKULL);
        vanilla("Голова пиглина", Items.PIGLIN_HEAD);
        vanilla("Голова дракона", Items.DRAGON_HEAD);
        vanilla("Алмазная руда", Items.DIAMOND_ORE);
        vanilla("Изумрудная руда", Items.EMERALD_ORE);
        vanilla("Торт", Items.CAKE);
        vanilla("Фейерверк", Items.FIREWORK_ROCKET);
        vanilla("Яйцо жителя", Items.VILLAGER_SPAWN_EGG);
        vanilla("Яйцо вихря", Items.BREEZE_SPAWN_EGG);
        vanilla("Мешок", Items.BUNDLE);
        vanilla("Булава", Items.MACE);
        vanilla("Зловещий ключ испытаний", Items.OMINOUS_TRIAL_KEY);
        vanilla("Ключ испытаний", Items.TRIAL_KEY);
        vanilla("Заряд ветра", Items.WIND_CHARGE);
        vanilla("Стержень вихря", Items.BREEZE_ROD);
        section("Зелья");
        named("Хлопушка", Items.SPLASH_POTION, true);
        named("Святая вода", Items.SPLASH_POTION, true);
        named("Зелье Гнева", Items.SPLASH_POTION, true);
        named("Зелье Палладина", Items.SPLASH_POTION, true);
        named("Зелье Ассасина", Items.SPLASH_POTION, true);
        named("Зелье Радиации", Items.SPLASH_POTION, true);
        named("Снотворное", Items.SPLASH_POTION, true);
        lore("Мандариновый сок", Items.POTION, "мандариновый сок|витаминов и удачи");
        section("Донатные");
        named("Явная пыль", Items.SUGAR, false);
        named("Дезориентация", Items.ENDER_EYE, false);
        named("Трапка", Items.NETHERITE_SCRAP, false);
        named("Отмычка к Сферам", Items.TRIPWIRE_HOOK, false);
        named("Пласт", Items.IRON_TRAPDOOR, false);
        lore("Пузырек опыта [15 ур]", Items.EXPERIENCE_BOTTLE, "15 ур");
        lore("Пузырёк опыта [30 Ур.]", Items.EXPERIENCE_BOTTLE, "30 ур");
        lore("Пузырек опыта [50 ур]", Items.EXPERIENCE_BOTTLE, "50 ур");
        named("TNT - TIER WHITE", Items.TNT, false);
        named("TNT - TIER BLACK", Items.TNT, false);
        lore("Сигнальный огонь [Случайный]", Items.CAMPFIRE, "уровень лута случайный");
        lore("Сигнальный огонь [Обычный]", Items.CAMPFIRE, "уровень лута обычный");
        lore("Сигнальный огонь [Богатый]", Items.CAMPFIRE, "уровень лута богатый");
        lore("Сигнальный огонь [Легендарный]", Items.SOUL_CAMPFIRE, "уровень лута легендарный");
        named("Блок дамагер", Items.STONECUTTER, false);
        named("Прогрузчик чанков [1x1]", Items.OBSERVER, false);
        named("Прогрузчик чанков [3x3]", Items.OBSERVER, false);
        named("Прогрузчик чанков [5x5]", Items.OBSERVER, false);
        lore("Загадочный маяк", Items.BEACON, "установит временный");
        named("Проклятая душа", Items.SOUL_SAND, false);
        named("Драконий скин", Items.DRAGON_BREATH, false);
        named("Огненный смерч", Items.FIRE_CHARGE, false);
        named("Снежок заморозка", Items.SNOWBALL, false);
        named("Божья аура", Items.GLOWSTONE, false);
        named("Серебро", Items.IRON_NUGGET, false);
        named("Божье касание", Items.ENCHANTED_BOOK, false);
        named("Мощный удар", Items.ENCHANTED_BOOK, false);
        named("Кирка мега-бульдозер", Items.NETHERITE_PICKAXE, false);
        lore("Нерушимые элитры", Items.ELYTRA, "нерушимый предмет");
    }

    private FunTimeCatalog() {
    }

    private static void section(String title) {
        LAYOUT.add(title);
    }

    private static void put(String label, Item icon, String texture, Mode mode, boolean checkItem, String needle) {
        Entry entry = new Entry(ENTRIES.size(), label, icon, texture, mode, checkItem, needle);
        ENTRIES.add(entry);
        LAYOUT.add(entry);
    }

    private static void sphere(String label, String texture) {
        put(label, Items.PLAYER_HEAD, texture, Mode.NAME, true, null);
    }

    private static void named(String label, Item icon, boolean checkItem) {
        put(label, icon, null, Mode.NAME, checkItem, null);
    }

    private static void vanilla(String label, Item icon) {
        put(label, icon, null, Mode.VANILLA, true, null);
    }

    private static void lore(String label, Item icon, String needle) {
        put(label, icon, null, Mode.LORE, true, needle);
    }

    /** Шалкеры любого цвета. */
    private static void shulker(String label) {
        put(label, Items.SHULKER_BOX, null, Mode.VANILLA, true, null);
    }

    public static Entry byId(String id) {
        for (Entry entry : ENTRIES) {
            if (entry.id().equals(id)) {
                return entry;
            }
        }
        return null;
    }

    /** Любой шалкер (для пункта "Шалкеровый ящик"). */
    public static boolean isShulker(ItemStack stack) {
        return Registries.ITEM.getId(stack.getItem()).getPath().endsWith("shulker_box");
    }

    /** Нижний регистр, без ★ и скобок, только буквы, цифры и пробелы (как в Lunex). */
    public static String norm(String text) {
        if (text == null) {
            return "";
        }
        String lower = text.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(lower.length());
        boolean space = true;
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            boolean keep = (c >= 'a' && c <= 'z') || (c >= '\u0430' && c <= '\u044f') || c == '\u0451'
                    || (c >= '0' && c <= '9') || c == '(' || c == ')' || c == '\'' || c == '+';
            if (keep) {
                sb.append(c);
                space = false;
            } else if ((c == ' ' || c == '[' || c == ']' || Character.isWhitespace(c)) && !space) {
                sb.append(' ');
                space = true;
            }
        }
        int len = sb.length();
        if (len > 0 && sb.charAt(len - 1) == ' ') {
            sb.setLength(len - 1);
        }
        return sb.toString();
    }
}
