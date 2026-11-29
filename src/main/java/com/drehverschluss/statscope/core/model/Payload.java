package com.drehverschluss.statscope.core.model;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Structured data of a line for the drawn views (phase 3). The line's text content stays the plain text version (it is
 * what the text view and the dump show); the hybrid view builds its rows from the payload instead.
 */
public sealed interface Payload {

    /**
     * Head of the type line: "Legendary Claymore · Main Hand" plus the stars, in the tier color.
     *
     * @param color tier color, or null without a rarity tier
     */
    record Type(Component main, @Nullable Component stars, @Nullable TextColor color) implements Payload {}

    /**
     * An attribute line (core, base or stat affix).
     *
     * @param icon  icon glyph code point of the attribute name, or -1
     * @param value signed number ("+35%", "30.7")
     * @param name  attribute name without the icon
     * @param text  "value name" without the icon, colored like the line
     * @param star  an affix behind it rolled above its maximum
     */
    record Stat(int icon, Component value, Component name, Component text, boolean star) implements Payload {}

    /**
     * A text block of an affix: effect, resistance or legendary power.
     *
     * @param kind      "effect", "resistance", "legendary_name", "legendary_text"
     * @param body      text without bullet
     * @param effectKey translation key of a mob effect inside the text (effect.ns.path), for the explanation; or null
     */
    record Paragraph(String kind, Component body, boolean star, @Nullable String effectKey) implements Payload {}

    /** A filled socket: the gem item and its bonus. */
    record Gem(ItemStack gem, Component bonus) implements Payload {}

    /** All empty sockets of the item in one line. */
    record EmptySockets(int count) implements Payload {}

    /**
     * Equipment set summary ("Astral Regalia ◆ ◆ ◇ ◇ 2/4"); bonus lines and set pieces are lines of their own
     * ({@link Paragraph} kinds "set_active", "set_inactive", "set_piece", "set_piece_worn").
     */
    record SetBonus(Component name, int worn, int total) implements Payload {}

    /**
     * One spell of the item.
     *
     * @param kind "active", "passive" or "modifier"
     */
    record Spell(String kind, Component name, @Nullable TextColor color) implements Payload {}

    /**
     * An enchantment: full name as the game writes it (with the level and the glyphs of resource packs), the icon moved
     * to the icon column, and the numbers from its data in small type.
     *
     * @param icon  icon glyph at the start of the name, or -1
     * @param name  name and level without the icon, not recolored
     * @param value numbers ("+3 Attack Damage"), colored, or null
     */
    record Enchant(int icon, Component name, @Nullable Component value) implements Payload {}

    /** Durability of the item for the bar in the footer. */
    record Durability(int current, int max) implements Payload {}

    /**
     * Description of an attribute under its first line, with the info key (phase 6).
     *
     * @param body the description text, colored
     * @param key  its translation key ("attribute.name.generic.armor.desc"), named by the debug key
     */
    record Description(Component body, String key) implements Payload {}

}
