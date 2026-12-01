package com.drehverschluss.statscope.core.style;

import com.drehverschluss.statscope.core.model.SectionId;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.network.chat.TextColor;
import org.jetbrains.annotations.Nullable;

/**
 * A style file ({@code assets/<ns>/statscope/styles/<id>.json} or {@code config/statscope/styles/<id>.json}).
 * Holds every point of concept 7. The plain text view of phase 2 uses the section order and visibility, the
 * "improved" color, the key hint and the control hints; the drawn hybrid view of phase 3 ({@code "view": "hybrid"})
 * uses the rest (groups, layout, type line, core stat size, separators, sockets, colors, footer).
 * Every field is optional; missing or faulty fields fall back to the defaults below (faulty ones are logged), so files
 * of phase 2 stay valid (format 1).
 * <p>
 * {@code attribute_descriptions} (phase 6, default true): with the info key a small line under the first line of each
 * attribute (core, base or affix) with its description, if {@code <description id>.desc} is translated.
 * <p>
 * {@code rarity} (phase 6.5): where the rarity tier stands, see {@link Rarity}.
 */
public record StyleDef(int format, String name, List<SectionStyle> sections, CoreStats coreStats, Bullets bullets,
                       Legendary legendary, Separators separators, Sockets sockets, Colors colors, Footer footer,
                       String apotheosisRarityWord, String view, Layout layout, List<List<SectionId>> groups,
                       TypeLine typeLine, HybridColors hybridColors, Compare compare, Spells spells, PropertyColors propertyColors,
                       Map<String, SectionId> ruleSections, boolean attributeDescriptions, Rarity rarity) {
    public static final int FORMAT = 1;
    /** Drawn view with components (phase 3). */
    public static final String VIEW_HYBRID = "hybrid";
    /** Plain text view of phase 2 (also the fallback). */
    public static final String VIEW_TEXT = "text";

    /** Alignment of a section. */
    public enum Align {
        LEFT, CENTER, RIGHT;

        public static final Codec<Align> CODEC = Codec.STRING.comapFlatMap(s -> {
            try {
                return DataResult.success(valueOf(s.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                return DataResult.error(() -> "Unknown alignment: " + s);
            }
        }, a -> a.name().toLowerCase(Locale.ROOT));
    }

    /**
     * Order (list order), visibility, alignment and an optional heading per section.
     *
     * @param heading    a heading line above the section ("Affixes:"; core and base stats: the slot as the game writes it,
     *                   "When in Main Hand:"); the base stats skip theirs if the core stats showed the same one (phase 5)
     * @param headingKey own translation key of the heading instead of {@code statscope.heading.<id>}, or ""
     * @param indent     the lines of the section start this many pixels further right (not the heading; phase 5)
     * @param headingRule    a line of this rule becomes the heading (e.g. "enchantment_limit": "Enchantments 1/3:"),
     *                       or "" (phase 5); without such a line the normal heading is shown
     * @param headingRuleKey translation key of that heading, filled with the arguments of the line's own translation
     *                       ("statscope.heading.enchantment_slots" = "Enchantments %s/%s:"); "" = the line's text
     */
    public record SectionStyle(SectionId id, boolean visible, Align align, boolean heading, String headingKey, int indent,
                               String headingRule, String headingRuleKey) {
        public SectionStyle(SectionId id, boolean visible, Align align, boolean heading) {
            this(id, visible, align, heading, "", 0, "", "");
        }

        public static final Codec<SectionStyle> CODEC = RecordCodecBuilder.create(i -> i.group(
            SectionId.CODEC.fieldOf("id").forGetter(SectionStyle::id),
            Codec.BOOL.optionalFieldOf("visible", true).forGetter(SectionStyle::visible),
            Align.CODEC.optionalFieldOf("align", Align.LEFT).forGetter(SectionStyle::align),
            Codec.BOOL.optionalFieldOf("heading", false).forGetter(SectionStyle::heading),
            Codec.STRING.optionalFieldOf("heading_key", "").forGetter(SectionStyle::headingKey),
            Codec.intRange(0, 32).optionalFieldOf("indent", 0).forGetter(SectionStyle::indent),
            Codec.STRING.optionalFieldOf("heading_rule", "").forGetter(SectionStyle::headingRule),
            Codec.STRING.optionalFieldOf("heading_rule_key", "").forGetter(SectionStyle::headingRuleKey)
        ).apply(i, SectionStyle::new));
    }

    /**
     * Core stat display: "large" (first value big, the others in a small line below), "property" (one line per value as
     * "Attack Damage: 24.77", name in {@code colors.property_name}, value in {@code colors.property_value} or "improved";
     * phase 5) or "line" (normal attribute lines).
     *
     * @param scale size factor of the big number (1 to 3)
     * @param icons attribute icons in front of the core stats
     * @param baseValues base stats with an unsigned value ("5 Attack Damage" on a tool, which has no core stats): "line"
     *                   (as the game writes them) or "property" ("Attack Damage: 5"); signed values stay lines (phase 5)
     */
    public record CoreStats(String display, boolean compareArrow, float scale, boolean icons, String baseValues) {
        public static final CoreStats DEFAULT = new CoreStats("large", true, 1.5F, true, "line");
        public static final Codec<CoreStats> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("display", DEFAULT.display).forGetter(CoreStats::display),
            Codec.BOOL.optionalFieldOf("compare_arrow", DEFAULT.compareArrow).forGetter(CoreStats::compareArrow),
            Codec.floatRange(1F, 3F).optionalFieldOf("scale", DEFAULT.scale).forGetter(CoreStats::scale),
            Codec.BOOL.optionalFieldOf("icons", DEFAULT.icons).forGetter(CoreStats::icons),
            Codec.STRING.optionalFieldOf("base_values", DEFAULT.baseValues).forGetter(CoreStats::baseValues)
        ).apply(i, CoreStats::new));
    }

    /**
     * Bullet characters (including their trailing space). {@code gem} / {@code gem_effect} (0.1.1): lines of the affix group
     * that come from socketed gems alone (an attribute only a gem gives, a gem bonus without an attribute).
     */
    public record Bullets(String affix, String affixStar, String effect, String effectStar, String base, String breakdown,
                          String socketFilled, String socketEmpty, String setActive, String setInactive, String resistance,
                          String star, String bonusActive, String gem, String gemEffect) {
        public static final Bullets DEFAULT = new Bullets("◆ ", "★ ", "• ", "★ ", "", "┇ ", "●", "◇", "◆", "◇", "⛨ ", "★", "▲ ", "◇ ", "◇ ");
        public static final Codec<Bullets> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("affix", DEFAULT.affix).forGetter(Bullets::affix),
            Codec.STRING.optionalFieldOf("affix_star", DEFAULT.affixStar).forGetter(Bullets::affixStar),
            Codec.STRING.optionalFieldOf("effect", DEFAULT.effect).forGetter(Bullets::effect),
            Codec.STRING.optionalFieldOf("effect_star", DEFAULT.effectStar).forGetter(Bullets::effectStar),
            Codec.STRING.optionalFieldOf("base", DEFAULT.base).forGetter(Bullets::base),
            Codec.STRING.optionalFieldOf("breakdown", DEFAULT.breakdown).forGetter(Bullets::breakdown),
            Codec.STRING.optionalFieldOf("socket_filled", DEFAULT.socketFilled).forGetter(Bullets::socketFilled),
            Codec.STRING.optionalFieldOf("socket_empty", DEFAULT.socketEmpty).forGetter(Bullets::socketEmpty),
            Codec.STRING.optionalFieldOf("set_active", DEFAULT.setActive).forGetter(Bullets::setActive),
            Codec.STRING.optionalFieldOf("set_inactive", DEFAULT.setInactive).forGetter(Bullets::setInactive),
            Codec.STRING.optionalFieldOf("resistance", DEFAULT.resistance).forGetter(Bullets::resistance),
            Codec.STRING.optionalFieldOf("star", DEFAULT.star).forGetter(Bullets::star),
            Codec.STRING.optionalFieldOf("bonus_active", DEFAULT.bonusActive).forGetter(Bullets::bonusActive),
            Codec.STRING.optionalFieldOf("gem", DEFAULT.gem).forGetter(Bullets::gem),
            Codec.STRING.optionalFieldOf("gem_effect", DEFAULT.gemEffect).forGetter(Bullets::gemEffect)
        ).apply(i, Bullets::new));
    }

    /**
     * Legendary power: "paragraph" (name, description below) or "line" (name, joiner and description in one wrapped
     * paragraph).
     *
     * @param name   "always", or "ctrl": the affix name only with the info key (Apotheosis itself writes only the
     *               description; phase 5)
     * @param bullet in front of the description ("✦ "), or ""
     * @param joiner between name and description in the "line" display
     */
    public record Legendary(String display, String name, String bullet, String joiner) {
        public static final Legendary DEFAULT = new Legendary("paragraph", "always", "", " · ");
        public static final Codec<Legendary> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("display", DEFAULT.display).forGetter(Legendary::display),
            Codec.STRING.optionalFieldOf("name", DEFAULT.name).forGetter(Legendary::name),
            Codec.STRING.optionalFieldOf("bullet", DEFAULT.bullet).forGetter(Legendary::bullet),
            Codec.STRING.optionalFieldOf("joiner", DEFAULT.joiner).forGetter(Legendary::joiner)
        ).apply(i, Legendary::new));

        /** The name is shown (always, or with the info key held). */
        public boolean nameShown(boolean ctrl) {
            return !"ctrl".equals(name) || ctrl;
        }
    }

    /**
     * Separators inside the content. Text view: between sections "blank", "line", "ornament" or "none". Hybrid view:
     * between groups "ornament" (line with a glyph in the middle), "line", "blank" or "none"; between the sections of
     * one group only a small gap ({@code layout.section_gap}).
     */
    public record Separators(String betweenSections, String betweenGroups, String glyph) {
        public static final Separators DEFAULT = new Separators("blank", "ornament", "◆");
        public static final Codec<Separators> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("between_sections", DEFAULT.betweenSections).forGetter(Separators::betweenSections),
            Codec.STRING.optionalFieldOf("between_groups", DEFAULT.betweenGroups).forGetter(Separators::betweenGroups),
            Codec.STRING.optionalFieldOf("glyph", DEFAULT.glyph).forGetter(Separators::glyph)
        ).apply(i, Separators::new));
    }

    /**
     * Socket display: "compact" (Statscope: filled sockets with gem picture and bonus, all empty ones in one line),
     * "symbols" (one row of socket symbols, filled ones in the gem's color, then the bonuses; phase 5), "list" (one
     * paragraph: the bonuses and "2 empty"; phase 5) or "apotheosis" (Apotheosis' own component). "symbols" and "list"
     * use the same data lines as "compact".
     *
     * @param gemScale size of the gem picture (1 = 16 px)
     * @param label    "Sockets: " in front of the symbols or the list
     */
    public record Sockets(String display, float gemScale, boolean label) {
        public static final String COMPACT = "compact";
        public static final String SYMBOLS = "symbols";
        public static final String LIST = "list";
        public static final Sockets DEFAULT = new Sockets("apotheosis", 0.5F, false);
        public static final Codec<Sockets> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("display", DEFAULT.display).forGetter(Sockets::display),
            Codec.floatRange(0.25F, 1F).optionalFieldOf("gem_scale", DEFAULT.gemScale).forGetter(Sockets::gemScale),
            Codec.BOOL.optionalFieldOf("label", DEFAULT.label).forGetter(Sockets::label)
        ).apply(i, Sockets::new));

        /** Statscope builds the socket lines from the data (every display but "apotheosis"). */
        public boolean fromData() {
            return COMPACT.equals(display) || SYMBOLS.equals(display) || LIST.equals(display);
        }
    }

    /** Text colors. */
    public record Colors(TextColor text, TextColor dim, TextColor heading, TextColor improved, TextColor affix,
                         TextColor legendaryName, TextColor malice, TextColor hint, TextColor debug) {
        public static final Colors DEFAULT = new Colors(rgb(0xFFFFFF), rgb(0xAAAAAA), rgb(0xC9A35A), rgb(0x8888FF), rgb(0x8888FF),
            rgb(0xFF8C1A), rgb(0xFF5555), rgb(0x777777), rgb(0x55AA55));
        public static final Codec<Colors> CODEC = RecordCodecBuilder.create(i -> i.group(
            TextColor.CODEC.optionalFieldOf("text", DEFAULT.text).forGetter(Colors::text),
            TextColor.CODEC.optionalFieldOf("dim", DEFAULT.dim).forGetter(Colors::dim),
            TextColor.CODEC.optionalFieldOf("heading", DEFAULT.heading).forGetter(Colors::heading),
            TextColor.CODEC.optionalFieldOf("improved", DEFAULT.improved).forGetter(Colors::improved),
            TextColor.CODEC.optionalFieldOf("affix", DEFAULT.affix).forGetter(Colors::affix),
            TextColor.CODEC.optionalFieldOf("legendary_name", DEFAULT.legendaryName).forGetter(Colors::legendaryName),
            TextColor.CODEC.optionalFieldOf("malice", DEFAULT.malice).forGetter(Colors::malice),
            TextColor.CODEC.optionalFieldOf("hint", DEFAULT.hint).forGetter(Colors::hint),
            TextColor.CODEC.optionalFieldOf("debug", DEFAULT.debug).forGetter(Colors::debug)
        ).apply(i, Colors::new));

        private static TextColor rgb(int v) {
            return TextColor.fromRgb(v);
        }
    }

    /**
     * Footer: key hint ("[Alt] Abilities · [Ctrl] Info") and control hints of other mods (Quark "Right-Click to Equip").
     * Hybrid view: durability bar, the lines of {@code join_rules} joined into one small line below it, short key names.
     *
     * @param durabilityLabel "Durability: 2031 / 2031" instead of "2031 / 2031" (phase 5)
     * @param small           the joined line in small type (else normal size; phase 5)
     * @param modName         "line" (the mod name stays a line of its own) or "right" (right-aligned on the joined line; phase 5)
     */
    public record Footer(boolean keyHint, boolean controlHints, boolean durabilityBar, boolean shortKeyNames,
                         List<String> joinRules, BarColors barColors, boolean durabilityLabel, boolean small, String modName) {
        public static final Footer DEFAULT = new Footer(true, true, true, true,
            List.of("data:durability", "afterwear_integrity", "data:durability_bonus"), BarColors.DEFAULT, false, true, "line");
        public static final Codec<Footer> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.optionalFieldOf("key_hint", DEFAULT.keyHint).forGetter(Footer::keyHint),
            Codec.BOOL.optionalFieldOf("control_hints", DEFAULT.controlHints).forGetter(Footer::controlHints),
            Codec.BOOL.optionalFieldOf("durability_bar", DEFAULT.durabilityBar).forGetter(Footer::durabilityBar),
            Codec.BOOL.optionalFieldOf("short_key_names", DEFAULT.shortKeyNames).forGetter(Footer::shortKeyNames),
            Codec.STRING.listOf().optionalFieldOf("join_rules", DEFAULT.joinRules).forGetter(Footer::joinRules),
            BarColors.CODEC.optionalFieldOf("bar_colors", DEFAULT.barColors).forGetter(Footer::barColors),
            Codec.BOOL.optionalFieldOf("durability_label", DEFAULT.durabilityLabel).forGetter(Footer::durabilityLabel),
            Codec.BOOL.optionalFieldOf("small", DEFAULT.small).forGetter(Footer::small),
            Codec.STRING.optionalFieldOf("mod_name", DEFAULT.modName).forGetter(Footer::modName)
        ).apply(i, Footer::new));
    }

    /** Colors of the durability bar: background, then fill by Afterwear state (or share of durability without Afterwear). */
    public record BarColors(TextColor background, TextColor pristine, TextColor worn, TextColor damaged, TextColor broken) {
        public static final BarColors DEFAULT = new BarColors(TextColor.fromRgb(0x3A3046), TextColor.fromRgb(0x6CC35F),
            TextColor.fromRgb(0xD9B44A), TextColor.fromRgb(0xE07A33), TextColor.fromRgb(0xE04A3F));
        public static final Codec<BarColors> CODEC = RecordCodecBuilder.create(i -> i.group(
            TextColor.CODEC.optionalFieldOf("background", DEFAULT.background).forGetter(BarColors::background),
            TextColor.CODEC.optionalFieldOf("pristine", DEFAULT.pristine).forGetter(BarColors::pristine),
            TextColor.CODEC.optionalFieldOf("worn", DEFAULT.worn).forGetter(BarColors::worn),
            TextColor.CODEC.optionalFieldOf("damaged", DEFAULT.damaged).forGetter(BarColors::damaged),
            TextColor.CODEC.optionalFieldOf("broken", DEFAULT.broken).forGetter(BarColors::broken)
        ).apply(i, BarColors::new));
    }

    /**
     * Measures of the hybrid view (GUI pixels).
     *
     * @param wrapWidth    long paragraphs (legendary power, effects, spell details, explanations) wrap at this width
     * @param iconColumn   width of the icon column in front of attribute lines
     * @param smallScale   size of small lines (status line, footer line, key hint), 0.5 to 1
     * @param sectionGap   space between the sections of one group
     * @param lineHeight   height of a normal line
     * @param minWidth     minimum width of the content
     * @param accentIndent indent of lines opened by a key (the gold bar sits left of them)
     * @param pixelSnap    round scaled text (small lines, big core value, separator glyph) to whole screen pixels per
     *                     font pixel at the current GUI scale, so it stays crisp (0.75 → 1.0 at GUI 2, 2/3 at GUI 3,
     *                     0.75 at GUI 4)
     */
    public record Layout(int wrapWidth, int iconColumn, float smallScale, int sectionGap, int lineHeight, int minWidth, int accentIndent,
                         boolean pixelSnap) {
        public static final Layout DEFAULT = new Layout(240, 10, 0.75F, 2, 10, 0, 5, true);

        /** The scale rounded to whole screen pixels per font pixel (at least one), if {@code pixel_snap} is on. */
        public float snap(float scale, double guiScale) {
            if (!pixelSnap || guiScale <= 0 || scale == 1F) return scale;
            long px = Math.max(1, Math.round(scale * guiScale));
            return (float) (px / guiScale);
        }
        public static final Codec<Layout> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(80, 1000).optionalFieldOf("wrap_width", DEFAULT.wrapWidth).forGetter(Layout::wrapWidth),
            Codec.intRange(0, 32).optionalFieldOf("icon_column", DEFAULT.iconColumn).forGetter(Layout::iconColumn),
            Codec.floatRange(0.5F, 1F).optionalFieldOf("small_scale", DEFAULT.smallScale).forGetter(Layout::smallScale),
            Codec.intRange(0, 10).optionalFieldOf("section_gap", DEFAULT.sectionGap).forGetter(Layout::sectionGap),
            Codec.intRange(9, 14).optionalFieldOf("line_height", DEFAULT.lineHeight).forGetter(Layout::lineHeight),
            Codec.intRange(0, 1000).optionalFieldOf("min_width", DEFAULT.minWidth).forGetter(Layout::minWidth),
            Codec.intRange(0, 16).optionalFieldOf("accent_indent", DEFAULT.accentIndent).forGetter(Layout::accentIndent),
            Codec.BOOL.optionalFieldOf("pixel_snap", DEFAULT.pixelSnap).forGetter(Layout::pixelSnap)
        ).apply(i, Layout::new));
    }

    /**
     * Type line of the hybrid view.
     *
     * @param stripRarityBrackets "[Legendary]" becomes "Legendary"
     * @param itemKind            item kind after the tier ("Legendary Claymore"), concept 3.4
     * @param statusRules         rule ids of the lines joined into the small status line ("Power Level 9 · Enchantments 1/5")
     * @param status              where the status lines go (phase 5): "below" (one small line under the type line),
     *                            "right" (small, right-aligned on the type line), "inline" (joined into the type line) or
     *                            "lines" (one line each, "Power Level: 9" as a property)
     * @param slot                the slot in the type line ("· Main Hand"); false when a heading names it (phase 5)
     * @param slotRules           lines that only name the slot ("Slot: Ring"); with {@code slot: false} they are hidden
     *                            while a heading of the core or base stats names the slot
     * @param statusWithHeader    where the status lines go while the rarity tier stands in the head of the tooltip
     *                            (phase 6.5, {@link Rarity#inHeader}); "" = like {@code status}
     */
    public record TypeLine(boolean stripRarityBrackets, boolean itemKind, List<String> statusRules, String status, boolean slot,
                           List<String> slotRules, String statusWithHeader) {
        public static final TypeLine DEFAULT = new TypeLine(true, true, List.of("dungeon_difficulty_power_level", "enchantment_limit"), "below",
            true, List.of("curios_slot", "accessories_slot"), "");
        public static final Codec<TypeLine> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.optionalFieldOf("strip_rarity_brackets", DEFAULT.stripRarityBrackets).forGetter(TypeLine::stripRarityBrackets),
            Codec.BOOL.optionalFieldOf("item_kind", DEFAULT.itemKind).forGetter(TypeLine::itemKind),
            Codec.STRING.listOf().optionalFieldOf("status_rules", DEFAULT.statusRules).forGetter(TypeLine::statusRules),
            Codec.STRING.optionalFieldOf("status", DEFAULT.status).forGetter(TypeLine::status),
            Codec.BOOL.optionalFieldOf("slot", DEFAULT.slot).forGetter(TypeLine::slot),
            Codec.STRING.listOf().optionalFieldOf("slot_rules", DEFAULT.slotRules).forGetter(TypeLine::slotRules),
            Codec.STRING.optionalFieldOf("status_with_header", DEFAULT.statusWithHeader).forGetter(TypeLine::statusWithHeader)
        ).apply(i, TypeLine::new));

        /** Status mode of one build: {@code status_with_header} while the tier stands in the head, else {@code status}. */
        public String status(boolean tierInHeader) {
            return tierInHeader && !statusWithHeader.isEmpty() ? statusWithHeader : status;
        }
    }

    /**
     * Rarity tier (phase 6.5, concept 12 "rarity in the head"): RarityCore's tier with its stars right under the item
     * name, in Tooltip Overhaul's rating line ("Legendary ★★★★★"), like Diablo and Path of Exile. Only for equipment and
     * only where Statscope's drawn view is in the tooltip; without Tooltip Overhaul, with the config switch
     * {@code rarityInHeader} off or when the mixin did not apply, the tier stays at the front of the type line.
     *
     * @param inHeader tier and stars in the head (default true)
     * @param itemKind the item kind behind the tier ("Legendary Claymore ★★★★★", concept 3.4); missing = the older field
     *                 {@code type_line.item_kind}, so style files of phase 5 keep their item kind
     * @param brackets "[Legendary]" as RarityCore writes it; missing = the opposite of {@code type_line.strip_rarity_brackets}
     * @param align    alignment of the line in the head: "" = Tooltip Overhaul's own setting (rating alignment of the
     *                 frame or {@code RATING_X_ALIGNMENT}), else "left", "middle" or "right"
     */
    public record Rarity(boolean inHeader, boolean itemKind, boolean brackets, String align) {
        public static final Rarity DEFAULT = new Rarity(true, TypeLine.DEFAULT.itemKind, !TypeLine.DEFAULT.stripRarityBrackets, "");

        /** The fields of the file; missing ones are taken from the type line. */
        record Raw(boolean inHeader, java.util.Optional<Boolean> itemKind, java.util.Optional<Boolean> brackets, String align) {
            static final Codec<Raw> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.optionalFieldOf("in_header", DEFAULT.inHeader).forGetter(Raw::inHeader),
                Codec.BOOL.optionalFieldOf("item_kind").forGetter(Raw::itemKind),
                Codec.BOOL.optionalFieldOf("brackets").forGetter(Raw::brackets),
                Codec.STRING.validate(s -> s.isEmpty() || s.equals("left") || s.equals("middle") || s.equals("right") ? DataResult.success(s)
                    : DataResult.error(() -> "Unknown alignment: " + s + " (left, middle, right or empty)")).optionalFieldOf("align", "").forGetter(Raw::align)
            ).apply(i, Raw::new));

            Rarity resolve(TypeLine t) {
                return new Rarity(inHeader, itemKind.orElse(t.itemKind()), brackets.orElse(!t.stripRarityBrackets()), align);
            }
        }

        /** The block of a file without {@code "rarity"}: in the head, the rest like the type line says. */
        static Rarity of(TypeLine t) {
            return new Rarity(DEFAULT.inHeader, t.itemKind(), !t.stripRarityBrackets(), DEFAULT.align);
        }
    }

    /**
     * Spells (phase 5).
     *
     * @param labelKey translation key prefix of the spell line: the key is {@code <label_key>.<kind>} with the kinds
     *                 active, passive and modifier ("statscope.spell" → "Spell: Flurry", "statscope.spell.skill" →
     *                 "Skill: Flurry"); a missing key falls back to {@code statscope.spell.<kind>}
     */
    public record Spells(String labelKey) {
        public static final Spells DEFAULT = new Spells("statscope.spell");
        public static final Codec<Spells> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("label_key", DEFAULT.labelKey).forGetter(Spells::labelKey)
        ).apply(i, Spells::new));
    }

    /**
     * Colors of the hybrid view; read from the same {@code "colors"} object as {@link Colors}.
     *
     * @param type         type line without a rarity tier
     * @param status       small status, footer and hint lines
     * @param breakdownGem gem names in the breakdown of the info key
     * @param enchantment  vanilla enchantment lines when Statscope does not build them itself
     * @param enchantmentValue numbers next to an enchantment ("+3 Attack Damage"); "improved" when gems or affixes
     *                     raise its level (phase 3.5)
     */
    public record HybridColors(TextColor type, TextColor status, TextColor effect, TextColor resistance, TextColor legendaryText,
                               TextColor separator, TextColor star, TextColor setName, TextColor setActive, TextColor setInactive,
                               TextColor spell, TextColor accent, TextColor breakdownGem, TextColor enchantment,
                               TextColor enchantmentValue) {
        public static final HybridColors DEFAULT = new HybridColors(rgb(0xD6CFC4), rgb(0xBDB4C7), rgb(0xE8D9A0), rgb(0x9FD0FF),
            rgb(0xD6CFC4), rgb(0x9C8BB0), rgb(0xF0C94A), rgb(0xF0A43A), rgb(0x7BC96F), rgb(0x8C8496), rgb(0x7FD3E8),
            rgb(0xF0A43A), rgb(0xBDB4C7), rgb(0xC4A7F5), rgb(0xA99CB8));
        public static final Codec<HybridColors> CODEC = RecordCodecBuilder.create(i -> i.group(
            TextColor.CODEC.optionalFieldOf("type", DEFAULT.type).forGetter(HybridColors::type),
            TextColor.CODEC.optionalFieldOf("status", DEFAULT.status).forGetter(HybridColors::status),
            TextColor.CODEC.optionalFieldOf("effect", DEFAULT.effect).forGetter(HybridColors::effect),
            TextColor.CODEC.optionalFieldOf("resistance", DEFAULT.resistance).forGetter(HybridColors::resistance),
            TextColor.CODEC.optionalFieldOf("legendary_text", DEFAULT.legendaryText).forGetter(HybridColors::legendaryText),
            TextColor.CODEC.optionalFieldOf("separator", DEFAULT.separator).forGetter(HybridColors::separator),
            TextColor.CODEC.optionalFieldOf("star", DEFAULT.star).forGetter(HybridColors::star),
            TextColor.CODEC.optionalFieldOf("set_name", DEFAULT.setName).forGetter(HybridColors::setName),
            TextColor.CODEC.optionalFieldOf("set_active", DEFAULT.setActive).forGetter(HybridColors::setActive),
            TextColor.CODEC.optionalFieldOf("set_inactive", DEFAULT.setInactive).forGetter(HybridColors::setInactive),
            TextColor.CODEC.optionalFieldOf("spell", DEFAULT.spell).forGetter(HybridColors::spell),
            TextColor.CODEC.optionalFieldOf("accent", DEFAULT.accent).forGetter(HybridColors::accent),
            TextColor.CODEC.optionalFieldOf("breakdown_gem", DEFAULT.breakdownGem).forGetter(HybridColors::breakdownGem),
            TextColor.CODEC.optionalFieldOf("enchantment", DEFAULT.enchantment).forGetter(HybridColors::enchantment),
            TextColor.CODEC.optionalFieldOf("enchantment_value", DEFAULT.enchantmentValue).forGetter(HybridColors::enchantmentValue)
        ).apply(i, HybridColors::new));

        private static TextColor rgb(int v) {
            return TextColor.fromRgb(v);
        }
    }

    /**
     * Colors of property lines (phase 5); read from the same {@code "colors"} object as {@link Colors}.
     *
     * @param name  name of a property line ("Attack Damage: "; core stats as "property", status lines as "lines", the
     *              socket label)
     * @param value its value when it is not improved
     */
    public record PropertyColors(TextColor name, TextColor value) {
        public static final PropertyColors DEFAULT = new PropertyColors(TextColor.fromRgb(0x7F7F7F), TextColor.fromRgb(0xF0F0F0));
        public static final Codec<PropertyColors> CODEC = RecordCodecBuilder.create(i -> i.group(
            TextColor.CODEC.optionalFieldOf("property_name", DEFAULT.name).forGetter(PropertyColors::name),
            TextColor.CODEC.optionalFieldOf("property_value", DEFAULT.value).forGetter(PropertyColors::value)
        ).apply(i, PropertyColors::new));
    }

    /**
     * Markers of the comparison with the equipped item (phase 4): colors and glyphs.
     *
     * @param better   difference that is better ("▲ 0.30")
     * @param worse    difference that is worse ("▼ 0.25")
     * @param added    "new" entries
     * @param lost     lost entries ("▼ lost: +20% Overheal")
     * @param changed  difference that is neither better nor worse (neutral attributes)
     * @param up       glyph for a higher value
     * @param down     glyph for a lower value
     * @param newBadge draw "new" in a small frame (hybrid view)
     * @param glyphGap a space between the glyph and the number ("▲ 0.30"; false: "+0.30", phase 5)
     * @param align    the collapsed "lost" lines and the set swap: "left" (default) or "section" (aligned like their
     *                 section, e.g. centered; phase 5)
     */
    public record Compare(TextColor better, TextColor worse, TextColor added, TextColor lost, TextColor changed, String up, String down,
                          boolean newBadge, boolean glyphGap, String align) {
        public static final Compare DEFAULT = new Compare(TextColor.fromRgb(0x7BC96F), TextColor.fromRgb(0xE8706A), TextColor.fromRgb(0x7BC96F),
            TextColor.fromRgb(0xE8706A), TextColor.fromRgb(0xBDB4C7), "▲", "▼", true, true, "left");
        public static final Codec<Compare> CODEC = RecordCodecBuilder.create(i -> i.group(
            TextColor.CODEC.optionalFieldOf("better", DEFAULT.better).forGetter(Compare::better),
            TextColor.CODEC.optionalFieldOf("worse", DEFAULT.worse).forGetter(Compare::worse),
            TextColor.CODEC.optionalFieldOf("new", DEFAULT.added).forGetter(Compare::added),
            TextColor.CODEC.optionalFieldOf("lost", DEFAULT.lost).forGetter(Compare::lost),
            TextColor.CODEC.optionalFieldOf("changed", DEFAULT.changed).forGetter(Compare::changed),
            Codec.STRING.optionalFieldOf("up", DEFAULT.up).forGetter(Compare::up),
            Codec.STRING.optionalFieldOf("down", DEFAULT.down).forGetter(Compare::down),
            Codec.BOOL.optionalFieldOf("new_badge", DEFAULT.newBadge).forGetter(Compare::newBadge),
            Codec.BOOL.optionalFieldOf("glyph_gap", DEFAULT.glyphGap).forGetter(Compare::glyphGap),
            Codec.STRING.optionalFieldOf("align", DEFAULT.align).forGetter(Compare::align)
        ).apply(i, Compare::new));
    }

    /** Default groups of the hybrid view (separator between groups, only a small gap inside a group). */
    public static final List<List<SectionId>> DEFAULT_GROUPS = List.of(
        List.of(SectionId.TYPE, SectionId.CORE),
        List.of(SectionId.BASE),
        List.of(SectionId.AFFIXES, SectionId.RESISTANCES, SectionId.EFFECTS),
        List.of(SectionId.LEGENDARY, SectionId.SOCKETS, SectionId.ENCHANTMENTS),
        List.of(SectionId.SET_BONUS, SectionId.SPELLS),
        List.of(SectionId.OTHER),
        List.of(SectionId.MALICE, SectionId.FOOTER, SectionId.ADVANCED));

    public static final List<SectionId> DEFAULT_ORDER = List.of(SectionId.values());
    public static final StyleDef DEFAULT = new StyleDef(FORMAT, "Default", defaultSections(), CoreStats.DEFAULT, Bullets.DEFAULT,
        Legendary.DEFAULT, Separators.DEFAULT, Sockets.DEFAULT, Colors.DEFAULT, Footer.DEFAULT, "never", VIEW_HYBRID,
        Layout.DEFAULT, DEFAULT_GROUPS, TypeLine.DEFAULT, HybridColors.DEFAULT, Compare.DEFAULT, Spells.DEFAULT, PropertyColors.DEFAULT, Map.of(), true,
        Rarity.DEFAULT);

    public boolean hybrid() {
        return VIEW_HYBRID.equals(view);
    }

    /** The same style with another view (fallback to the text view). */
    public StyleDef withView(String v) {
        return new StyleDef(format, name, sections, coreStats, bullets, legendary, separators, sockets, colors, footer,
            apotheosisRarityWord, v, layout, groups, typeLine, hybridColors, compare, spells, propertyColors, ruleSections, attributeDescriptions,
            rarity);
    }

    /**
     * Section a line is shown in: the style can move the lines of a rule to another section ({@code "rule_sections":
     * {"enchantment_limit": "footer"}}, phase 5). The power level factor (info key) goes with the power level line.
     */
    public SectionId sectionOf(com.drehverschluss.statscope.core.model.TooltipLine l) {
        if (ruleSections.isEmpty()) return l.section();
        SectionId s = ruleSections.get(l.ruleId());
        if (s == null && l.payload() instanceof com.drehverschluss.statscope.core.model.Payload.Paragraph p && p.kind().equals("power_factor")) {
            s = ruleSections.get("dungeon_difficulty_power_level");
        }
        return s != null ? s : l.section();
    }

    /** Index of the group a section belongs to; unlisted sections get their own group behind the listed ones. */
    public int groupOf(SectionId id) {
        for (int g = 0; g < groups.size(); g++) {
            if (groups.get(g).contains(id)) return g;
        }
        return groups.size() + id.ordinal();
    }

    private static List<SectionStyle> defaultSections() {
        List<SectionStyle> l = new ArrayList<>();
        for (SectionId s : DEFAULT_ORDER) l.add(new SectionStyle(s, true, Align.LEFT, false));
        return List.copyOf(l);
    }

    /** Style of a section, or null if the section is not listed (then it is placed after the listed ones). */
    @Nullable
    public SectionStyle section(SectionId id) {
        for (SectionStyle s : sections) {
            if (s.id == id) return s;
        }
        return null;
    }

    /** Sections in display order: listed ones first, unlisted ones (still visible) in default order behind them. */
    public List<SectionStyle> orderedSections() {
        List<SectionStyle> out = new ArrayList<>(sections);
        Set<SectionId> seen = EnumSet.noneOf(SectionId.class);
        for (SectionStyle s : sections) seen.add(s.id);
        for (SectionId id : DEFAULT_ORDER) {
            if (!seen.contains(id)) out.add(new SectionStyle(id, true, Align.LEFT, false));
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ parsing

    /**
     * Reads a style file field by field. A faulty field (or list entry) is logged and replaced by its default; the rest
     * of the file still counts.
     */
    public static StyleDef parse(String file, JsonElement json, Consumer<String> log) {
        if (!json.isJsonObject()) {
            log.accept(file + ": not a JSON object, using the default style");
            return DEFAULT;
        }
        JsonObject o = json.getAsJsonObject();
        int format = FORMAT;
        if (!o.has("format")) log.accept(file + ": no \"format\" field, reading as format " + FORMAT);
        else if (!o.get("format").isJsonPrimitive() || o.get("format").getAsInt() != FORMAT) log.accept(file + ": unknown format " + o.get("format") + ", reading as format " + FORMAT);
        String name = field(file, o, "name", Codec.STRING, DEFAULT.name, log);
        List<SectionStyle> sections = DEFAULT.sections;
        if (o.has("sections")) {
            if (!o.get("sections").isJsonArray()) {
                log.accept(file + " at sections: not a list (default order used)");
            } else {
                List<SectionStyle> list = new ArrayList<>();
                JsonArray arr = o.getAsJsonArray("sections");
                for (int i = 0; i < arr.size(); i++) {
                    DataResult<SectionStyle> r = SectionStyle.CODEC.parse(JsonOps.INSTANCE, arr.get(i));
                    if (r.error().isPresent()) log.accept(file + " at sections[" + i + "]: " + r.error().get().message() + " (entry skipped)");
                    else r.result().ifPresent(list::add);
                }
                sections = List.copyOf(list);
            }
        }
        TypeLine typeLine = field(file, o, "type_line", TypeLine.CODEC, TypeLine.DEFAULT, log);
        Rarity.Raw rawRarity = field(file, o, "rarity", Rarity.Raw.CODEC, null, log);
        Rarity rarity = rawRarity != null ? rawRarity.resolve(typeLine) : Rarity.of(typeLine);
        return new StyleDef(format, name, sections,
            field(file, o, "core_stats", CoreStats.CODEC, CoreStats.DEFAULT, log),
            field(file, o, "bullets", Bullets.CODEC, Bullets.DEFAULT, log),
            field(file, o, "legendary", Legendary.CODEC, Legendary.DEFAULT, log),
            field(file, o, "separators", Separators.CODEC, Separators.DEFAULT, log),
            field(file, o, "sockets", Sockets.CODEC, Sockets.DEFAULT, log),
            field(file, o, "colors", Colors.CODEC, Colors.DEFAULT, log),
            field(file, o, "footer", Footer.CODEC, Footer.DEFAULT, log),
            field(file, o, "apotheosis_rarity_word", Codec.STRING, DEFAULT.apotheosisRarityWord, log),
            view(file, o, log),
            field(file, o, "layout", Layout.CODEC, Layout.DEFAULT, log),
            groups(file, o, log),
            typeLine,
            field(file, o, "colors", HybridColors.CODEC, HybridColors.DEFAULT, log),
            field(file, o, "compare", Compare.CODEC, Compare.DEFAULT, log),
            field(file, o, "spells", Spells.CODEC, Spells.DEFAULT, log),
            field(file, o, "colors", PropertyColors.CODEC, PropertyColors.DEFAULT, log),
            field(file, o, "rule_sections", Codec.unboundedMap(Codec.STRING, SectionId.CODEC), Map.of(), log),
            field(file, o, "attribute_descriptions", Codec.BOOL, DEFAULT.attributeDescriptions, log),
            rarity);
    }

    private static String view(String file, JsonObject o, Consumer<String> log) {
        String v = field(file, o, "view", Codec.STRING, DEFAULT.view, log);
        if (!v.equals(VIEW_HYBRID) && !v.equals(VIEW_TEXT)) {
            log.accept(file + " at view: unknown view '" + v + "' (hybrid used)");
            return VIEW_HYBRID;
        }
        return v;
    }

    /** "groups": [["type", "core"], ["base"], ...]; unknown section ids are logged and skipped. */
    private static List<List<SectionId>> groups(String file, JsonObject o, Consumer<String> log) {
        if (!o.has("groups")) return DEFAULT_GROUPS;
        if (!o.get("groups").isJsonArray()) {
            log.accept(file + " at groups: not a list (default groups used)");
            return DEFAULT_GROUPS;
        }
        List<List<SectionId>> out = new ArrayList<>();
        JsonArray arr = o.getAsJsonArray("groups");
        for (int g = 0; g < arr.size(); g++) {
            if (!arr.get(g).isJsonArray()) {
                log.accept(file + " at groups[" + g + "]: not a list (group skipped)");
                continue;
            }
            List<SectionId> group = new ArrayList<>();
            JsonArray ga = arr.get(g).getAsJsonArray();
            for (int i = 0; i < ga.size(); i++) {
                DataResult<SectionId> r = SectionId.CODEC.parse(JsonOps.INSTANCE, ga.get(i));
                if (r.error().isPresent()) log.accept(file + " at groups[" + g + "][" + i + "]: " + r.error().get().message() + " (skipped)");
                else r.result().ifPresent(group::add);
            }
            if (!group.isEmpty()) out.add(List.copyOf(group));
        }
        return List.copyOf(out);
    }

    private static <T> T field(String file, JsonObject o, String key, Codec<T> codec, T def, Consumer<String> log) {
        if (!o.has(key)) return def;
        DataResult<T> r = codec.parse(JsonOps.INSTANCE, o.get(key));
        if (r.error().isPresent()) {
            log.accept(file + " at " + key + ": " + r.error().get().message() + " (default used)");
            return def;
        }
        return r.result().orElse(def);
    }
}
