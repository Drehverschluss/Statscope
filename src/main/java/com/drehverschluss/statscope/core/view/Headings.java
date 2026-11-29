package com.drehverschluss.statscope.core.view;

import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.style.StyleDef;
import java.util.List;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/**
 * Section headings of a style ({@code sections[].heading}, phase 5): "Affixes:" from {@code statscope.heading.<id>} or the
 * section's own {@code heading_key}; the core and base stats use the slot as the game writes it ("When in Main Hand:",
 * Curios "When worn as ring:").
 */
public final class Headings {
    private Headings() {}

    public static Component text(StyleDef.SectionStyle ss, List<TooltipLine> lines) {
        if (!ss.headingKey().isEmpty()) return Component.translatable(ss.headingKey());
        if (ss.id() == SectionId.CORE || ss.id() == SectionId.BASE) {
            for (TooltipLine l : lines) {
                if (l.attribute() == null) continue;
                String key = slotKey(l.attribute().slotGroup());
                if (key != null) return Component.translatable(key);
            }
            return Component.translatable("statscope.heading.base");
        }
        return Component.translatable("statscope.heading." + ss.id().id());
    }

    /**
     * Heading from a line (style {@code heading_rule}): the style's key filled with the arguments of the line's own
     * translation ("Enchantments: %s/%s" → "Enchantments 1/3:"), else the line's text with a colon.
     */
    public static Component fromLine(StyleDef.SectionStyle ss, TooltipLine line) {
        Component t = line.text();
        net.minecraft.network.chat.contents.TranslatableContents tc = t == null ? null : firstTranslatable(t);
        if (!ss.headingRuleKey().isEmpty() && tc != null) return Component.translatable(ss.headingRuleKey(), tc.getArgs());
        String s = t == null ? "" : t.getString().strip();
        return Component.literal(s.endsWith(":") ? s : s + ":");
    }

    private static net.minecraft.network.chat.contents.TranslatableContents firstTranslatable(Component c) {
        if (c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc) return tc;
        for (Component s : c.getSiblings()) {
            var f = firstTranslatable(s);
            if (f != null) return f;
        }
        return null;
    }

    /** "item.modifiers.mainhand", "curios.modifiers.ring", or null if the game has no such text. */
    static String slotKey(String slotGroup) {
        String key = slotGroup.startsWith("curios:") ? "curios.modifiers." + slotGroup.substring("curios:".length()) : "item.modifiers." + slotGroup;
        Language lang = Language.getInstance();
        return lang != null && lang.has(key) ? key : null;
    }
}
