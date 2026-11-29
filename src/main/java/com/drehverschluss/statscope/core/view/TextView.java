package com.drehverschluss.statscope.core.view;

import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.jetbrains.annotations.Nullable;

/**
 * Plain text view of phase 2: the sections in style order as text lines (existing tooltip components such as the
 * socket component stay), separated by the style's separator. It is also the fallback if the drawn components of
 * later phases fail.
 */
public final class TextView {
    /** Rules whose id starts with this are control hints of other mods (style "footer.control_hints"). */
    public static final String CONTROL_HINT_PREFIX = "control_hint";
    private static final Component JOINER = Component.literal(" · ");

    /**
     * Options of one build.
     *
     * @param keyHint    footer line with the key hint, or null
     * @param labels     test aid: section name in front of every section and rule id behind every line
     */
    public record Options(boolean alt, boolean ctrl, boolean labels, @Nullable Component keyHint) {}

    private TextView() {}

    public static List<Either<FormattedText, TooltipComponent>> build(TooltipModel model, StyleDef style, Options opt) {
        Map<SectionId, List<TooltipLine>> bySection = new EnumMap<>(SectionId.class);
        for (TooltipLine l : model.lines()) {
            if (l.drop() != null || !l.visibility().shown(opt.alt, opt.ctrl)) continue;
            if (!style.footer().controlHints() && l.ruleId().startsWith(CONTROL_HINT_PREFIX)) continue;
            bySection.computeIfAbsent(l.section(), k -> new ArrayList<>()).add(l);
        }
        bySection.values().forEach(list -> list.sort(Comparator.comparingInt(TooltipLine::order)));
        List<Either<FormattedText, TooltipComponent>> out = new ArrayList<>();
        boolean first = true;
        for (StyleDef.SectionStyle ss : style.orderedSections()) {
            if (!ss.visible()) continue;
            List<TooltipLine> lines = bySection.getOrDefault(ss.id(), List.of());
            boolean hint = ss.id() == SectionId.FOOTER && opt.keyHint != null && style.footer().keyHint();
            if (lines.isEmpty() && !hint) continue;
            if (!first) separator(out, style);
            first = false;
            if (opt.labels || ss.heading()) {
                MutableComponent h = Component.translatable(ss.id().langKey());
                out.add(Either.left(opt.labels
                    ? Component.literal("[").append(h).append("]").withStyle(Style.EMPTY.withColor(style.colors().debug()))
                    : h.withStyle(Style.EMPTY.withColor(style.colors().heading()))));
            }
            if (ss.id() == SectionId.TYPE) lines = joinTypeLine(lines);
            for (TooltipLine l : lines) add(out, l, style, opt.labels);
            if (hint) out.add(Either.left(opt.keyHint));
        }
        return out;
    }

    /** Joins lines marked "join" (e.g. Two-Handed) into the first line of the type section. */
    private static List<TooltipLine> joinTypeLine(List<TooltipLine> lines) {
        List<TooltipLine> joined = new ArrayList<>(), rest = new ArrayList<>();
        TooltipLine head = null;
        for (TooltipLine l : lines) {
            if (l.join() && l.isText()) joined.add(l);
            else if (head == null && "data:type".equals(l.ruleId())) head = l;
            else rest.add(l);
        }
        if (joined.isEmpty() && head == null) return lines;
        MutableComponent c = Component.empty();
        String rule = head != null ? head.ruleId() : joined.get(0).ruleId();
        boolean any = false;
        if (head != null && head.text() != null) {
            c.append(head.text());
            any = true;
        }
        for (TooltipLine j : joined) {
            if (any) c.append(JOINER.copy().withStyle(Style.EMPTY.withColor(0x777777)));
            c.append(j.text());
            any = true;
            rule = rule + "+" + j.ruleId();
        }
        List<TooltipLine> out = new ArrayList<>();
        TooltipLine base = head != null ? head : joined.get(0);
        out.add(new TooltipLine(Either.left(c), base.section(), base.origin(), base.source(), rule, base.visibility(), base.originalIndex(),
            null, false, base.order(), null, base.payload()));
        out.addAll(rest);
        return out;
    }

    private static void add(List<Either<FormattedText, TooltipComponent>> out, TooltipLine l, StyleDef style, boolean labels) {
        if (l.isText()) {
            Component t = l.text();
            if (labels) {
                out.add(Either.left(Component.empty().append(t).append(Component.literal(" [" + l.ruleId() + "]")
                    .withStyle(Style.EMPTY.withColor(style.colors().debug())))));
            } else {
                out.add(Either.left(t));
            }
        } else {
            out.add(Either.right(l.content().right().orElseThrow()));
            if (labels) out.add(Either.left(Component.literal("  [" + l.ruleId() + "]").withStyle(Style.EMPTY.withColor(style.colors().debug()))));
        }
    }

    private static void separator(List<Either<FormattedText, TooltipComponent>> out, StyleDef style) {
        switch (style.separators().betweenSections()) {
            case "none" -> {
            }
            case "line" -> out.add(Either.left(Component.literal("──────────").withStyle(Style.EMPTY.withColor(style.colors().dim()))));
            case "ornament" -> out.add(Either.left(Component.literal("·  ·  ·").withStyle(Style.EMPTY.withColor(style.colors().dim()))));
            default -> out.add(Either.left(Component.empty()));
        }
    }
}
