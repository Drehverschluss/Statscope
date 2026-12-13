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
     * <p>
     * Since phase 6.5 split in two: {@code tier} is the rarity tier with its stars ("Legendary ★★★★★", with the item kind
     * if the style wants it), which can go into the head of the tooltip (style {@code rarity.in_header}); {@code rest} is
     * the remainder ("Main Hand"). If the tier stays in the type line, the view shows "tier · rest".
     *
     * @param color tier color, or null without a rarity tier
     * @param tier  tier (and item kind) with the stars in the tier color, or null (phase 6.5)
     * @param rest  the rest of the type line in the type color (slot, parts of other mods), or null (phase 6.5)
     * @param restInHeaderColor the rest in the status color, for the type line while the tier stands in the head
     * @param slotShown the type line names the slot ("Ring"), so a line that only names the slot again ("Slot: Ring") can
     *                  go (phase 6.5, HALT 1 question 4)
     */
    record Type(Component main, @Nullable Component stars, @Nullable TextColor color, @Nullable Component tier, @Nullable Component rest,
                @Nullable Component restInHeaderColor, boolean slotShown) implements Payload {
        public Type(Component main, @Nullable Component stars, @Nullable TextColor color) {
            this(main, stars, color, null, null, null, false);
        }

        /** Built in two parts (phase 6.5). */
        public boolean split() {
            return tier != null || rest != null;
        }
    }

    /**
     * An attribute line (core, base or stat affix).
     *
     * @param icon  icon glyph code point of the attribute name, or -1
     * @param value signed number ("+35%", "30.7")
     * @param name  attribute name without the icon
     * @param text  "value name" without the icon, colored like the line
     * @param star  an affix behind it rolled above its maximum
     * @param school the school's own name ("Fire") of a spell school core stat, or null (0.1.1)
     * @param group  the name the schools share ("Spell Power") if this school may be folded together with others of the
     *               same value, or null (0.1.1, concept 15.10)
     * @param fold   what a school line of the base values or the affix group needs to fold together with others (0.1.3,
     *               concept 16.2), or null (core stats, other attributes)
     */
    record Stat(int icon, Component value, Component name, Component text, boolean star, @Nullable Component school,
                @Nullable Component group, @Nullable Fold fold) implements Payload {
        public Stat(int icon, Component value, Component name, Component text, boolean star) {
            this(icon, value, name, text, star, null, null, null);
        }

        public Stat(int icon, Component value, Component name, Component text, boolean star, @Nullable Component school, @Nullable Component group) {
            this(icon, value, name, text, star, school, group, null);
        }

        public Stat withSchool(@Nullable Component school, @Nullable Component group) {
            return new Stat(icon, value, name, text, star, school, group, fold);
        }

        public Stat withFold(@Nullable Fold f) {
            return new Stat(icon, value, name, text, star, school, group, f);
        }
    }

    /**
     * Data of a spell school line outside the core stats for folding equal schools (0.1.3, concept 16.2).
     *
     * @param operation  the modifier operation the line shows ("add_multiplied_total"; "merged" for a base attribute line),
     *                   lines of different operations never fold together
     * @param order      position of the school in the school list (Spell Power's registry, then the rule files): the order
     *                   of the schools in the second line, as in the small core stat line
     * @param groupIcon  icon glyph of the shared name ({@code spell_power:generic} of an icon pack), or -1
     */
    record Fold(String operation, int order, int groupIcon) {}

    /**
     * A text block of an affix: effect, resistance or legendary power.
     *
     * @param kind      "effect", "resistance", "legendary_name", "legendary_text", "gem_effect" (a gem bonus without an attribute, 0.1.1)
     * @param body      text without bullet
     * @param effectKey translation key of a mob effect inside the text (effect.ns.path), for the explanation; or null
     */
    record Paragraph(String kind, Component body, boolean star, @Nullable String effectKey) implements Payload {}

    /**
     * A filled socket: the gem item, its bonus and its name.
     *
     * @param bonus the gem's bonus as Apotheosis words it (shown with the info key and in the comparison's "lost" lines)
     * @param name  the gem's name in the color of its purity (0.1.1: the socket line shows the name, the values stand in
     *              the affix group)
     */
    record Gem(ItemStack gem, Component bonus, Component name) implements Payload {
        public Gem(ItemStack gem, Component bonus) {
            this(gem, bonus, bonus);
        }
    }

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
