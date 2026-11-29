package com.drehverschluss.statscope.core.model;

import com.mojang.datafixers.util.Either;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.jetbrains.annotations.Nullable;

/**
 * One line of the Statscope model.
 *
 * @param content       text or tooltip component
 * @param source        mod id the line comes from ("statscope" for lines built by Statscope itself)
 * @param ruleId        rule that assigned it (data lines: the builder, e.g. "data:attributes")
 * @param originalIndex index in the original tooltip list, -1 for data lines
 * @param attribute     structured attribute data, only for attribute lines
 * @param join          joined into the first line of its section (type line)
 * @param order         sort key inside the section (stable sort)
 * @param drop          set when the original line is not shown (blank, replaced, dropped)
 * @param payload       structured data for the drawn views, or null
 * @param ident         what the line stands for, for the comparison with the equipped item (phase 4), or null
 */
public record TooltipLine(Either<FormattedText, TooltipComponent> content, SectionId section, Origin origin, String source,
                          String ruleId, Visibility visibility, int originalIndex, @Nullable AttributeEntry attribute,
                          boolean join, int order, @Nullable DropReason drop, @Nullable Payload payload, @Nullable Ident ident) {

    public TooltipLine(Either<FormattedText, TooltipComponent> content, SectionId section, Origin origin, String source, String ruleId,
                       Visibility visibility, int originalIndex, @Nullable AttributeEntry attribute, boolean join, int order,
                       @Nullable DropReason drop, @Nullable Payload payload) {
        this(content, section, origin, source, ruleId, visibility, originalIndex, attribute, join, order, drop, payload, null);
    }

    /**
     * Identity of a line for the comparison (phase 4).
     *
     * @param key  exact key ("affix:apotheosis:sword/attribute/violent", "ench:minecraft:sharpness", "set:armory:astral")
     * @param alt  looser key for a second matching pass (stat affixes by attribute), or null
     * @param name  short name for collapsed "lost" lines (affix name, gem name), or null (the line text is used)
     * @param value number the comparison uses instead of the shown value (enchantment level, set pieces), or NaN
     */
    public record Ident(String key, @Nullable String alt, @Nullable Component name, double value) {
        public Ident(String key, @Nullable String alt, @Nullable Component name) {
            this(key, alt, name, Double.NaN);
        }

        public static Ident of(String key, @Nullable Component name) {
            return new Ident(key, null, name, Double.NaN);
        }

        public static Ident of(String key, @Nullable Component name, double value) {
            return new Ident(key, null, name, value);
        }
    }

    public static TooltipLine data(Component text, SectionId section, String source, String ruleId, Visibility visibility) {
        return new TooltipLine(Either.left(text), section, Origin.DATA, source, ruleId, visibility, -1, null, false, 0, null, null, null);
    }

    public static TooltipLine data(TooltipComponent comp, SectionId section, String source, String ruleId, Visibility visibility) {
        return new TooltipLine(Either.right(comp), section, Origin.DATA, source, ruleId, visibility, -1, null, false, 0, null, null, null);
    }

    public TooltipLine withAttribute(AttributeEntry entry) {
        return new TooltipLine(content, section, origin, source, ruleId, visibility, originalIndex, entry, join, order, drop, payload, ident);
    }

    public TooltipLine withJoin(boolean j) {
        return new TooltipLine(content, section, origin, source, ruleId, visibility, originalIndex, attribute, j, order, drop, payload, ident);
    }

    public TooltipLine withOrder(int o) {
        return new TooltipLine(content, section, origin, source, ruleId, visibility, originalIndex, attribute, join, o, drop, payload, ident);
    }

    public TooltipLine withPayload(@Nullable Payload p) {
        return new TooltipLine(content, section, origin, source, ruleId, visibility, originalIndex, attribute, join, order, drop, p, ident);
    }

    public TooltipLine withVisibility(Visibility v) {
        return new TooltipLine(content, section, origin, source, ruleId, v, originalIndex, attribute, join, order, drop, payload, ident);
    }

    public TooltipLine withIdent(@Nullable Ident i) {
        return new TooltipLine(content, section, origin, source, ruleId, visibility, originalIndex, attribute, join, order, drop, payload, i);
    }

    public TooltipLine withContent(Either<FormattedText, TooltipComponent> c) {
        return new TooltipLine(c, section, origin, source, ruleId, visibility, originalIndex, attribute, join, order, drop, payload, ident);
    }

    public boolean isText() {
        return content.left().isPresent();
    }

    /** Text of the line as a component; null for tooltip components. */
    @Nullable
    public Component text() {
        return content.left().map(t -> t instanceof Component c ? c : Component.literal(t.getString())).orElse(null);
    }

    public String plain() {
        return content.map(FormattedText::getString, c -> "<" + c.getClass().getName() + ">");
    }
}
