package com.drehverschluss.statscope.core.view;

import com.drehverschluss.statscope.core.compare.CompareResult;
import com.drehverschluss.statscope.core.compare.CompareText;
import com.drehverschluss.statscope.core.compare.CompareView;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.text.Glyphs;
import com.drehverschluss.statscope.core.text.Texts;
import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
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
     * @param compare    comparison with the equipped item (phase 4), or null
     * @param debug      debug key held: rule data for the extra lines (phase 5), or null
     */
    public record Options(boolean alt, boolean ctrl, boolean labels, @Nullable Component keyHint, @Nullable CompareView compare,
                          @Nullable DebugInfo debug) {
        public Options(boolean alt, boolean ctrl, boolean labels, @Nullable Component keyHint) {
            this(alt, ctrl, labels, keyHint, null, null);
        }

        public Options(boolean alt, boolean ctrl, boolean labels, @Nullable Component keyHint, @Nullable CompareView compare) {
            this(alt, ctrl, labels, keyHint, compare, null);
        }
    }

    private TextView() {}

    public static List<Either<FormattedText, TooltipComponent>> build(TooltipModel model, StyleDef style, Options opt) {
        Map<SectionId, List<TooltipLine>> bySection = new EnumMap<>(SectionId.class);
        for (TooltipLine l : model.lines()) {
            if (l.drop() != null || !l.visibility().shown(opt.alt, opt.ctrl)) continue;
            if (!style.footer().controlHints() && l.ruleId().startsWith(CONTROL_HINT_PREFIX)) continue;
            // the name of a legendary power only with the info key, if the style says so (phase 5)
            if (l.payload() instanceof com.drehverschluss.statscope.core.model.Payload.Paragraph p && p.kind().equals("legendary_name")
                && !style.legendary().nameShown(opt.ctrl)) continue;
            bySection.computeIfAbsent(style.sectionOf(l), k -> new ArrayList<>()).add(l);
        }
        bySection.values().forEach(list -> list.sort(Comparator.comparingInt(TooltipLine::order)));
        // "Slot: Ring" when the type line already names the slot (phase 6.5)
        boolean slotInType = bySection.getOrDefault(SectionId.TYPE, List.of()).stream()
            .anyMatch(l -> l.payload() instanceof com.drehverschluss.statscope.core.model.Payload.Type t && t.slotShown());
        if (slotInType) {
            for (List<TooltipLine> list : bySection.values()) list.removeIf(l -> style.typeLine().slotRules().contains(l.ruleId()));
            bySection.values().removeIf(List::isEmpty);
        }
        CompareView cv = opt.compare != null && opt.compare.mode() != CompareView.Mode.OFF ? opt.compare : null;
        CompareResult cmp = cv != null ? cv.result() : null;
        boolean all = cv != null && cv.allSections();
        List<Either<FormattedText, TooltipComponent>> out = new ArrayList<>();
        boolean first = true;
        for (StyleDef.SectionStyle ss : style.orderedSections()) {
            if (!ss.visible()) continue;
            List<TooltipLine> lines = bySection.getOrDefault(ss.id(), List.of());
            boolean hint = ss.id() == SectionId.FOOTER && opt.keyHint != null && style.footer().keyHint();
            boolean cmpLines = ss.id() == SectionId.TYPE && cv != null || all && cmp != null && (cmp.lost().containsKey(ss.id()) || ss.id() == SectionId.SET_BONUS && !cmp.sets().isEmpty());
            if (lines.isEmpty() && !hint && !cmpLines) continue;
            if (!first) separator(out, style);
            first = false;
            if (opt.labels) {
                MutableComponent h = Component.translatable(ss.id().langKey());
                out.add(Either.left(Component.literal("[").append(h).append("]").withStyle(Style.EMPTY.withColor(style.colors().debug()))));
            } else if (ss.heading()) {
                out.add(Either.left(Component.empty().append(Headings.text(ss, lines)).withStyle(Style.EMPTY.withColor(style.colors().heading()))));
            }
            List<TooltipLine> raw = lines;
            if (ss.id() == SectionId.TYPE) lines = joinTypeLine(lines);
            // 0.1.3 (concept 16.2): equal spell schools in one line, not with the info key and not in a comparison
            SchoolFold.Plan fold = cv == null && !opt.ctrl ? SchoolFold.plan(lines, l -> true) : SchoolFold.Plan.NONE;
            for (TooltipLine l : lines) {
                if (fold.skip(l)) continue;
                List<TooltipLine> group = fold.groupAt(l);
                if (group != null) {
                    foldedSchools(out, group, style, opt.labels);
                    continue;
                }
                add(out, l, style, opt.labels, cmp, all);
                // the equipped enchantment with the info key ("equipped: Sharpness V (+3 Attack Damage)", phase 5)
                CompareResult.Mark mk = opt.ctrl && cmp != null && all ? cmp.markOf(l) : null;
                if (mk != null && mk.equipped() != null) {
                    out.add(Either.left(Component.literal("   ").append(CompareText.equipped(mk.equipped(), Style.EMPTY.withColor(style.colors().dim())))));
                }
            }
            if (ss.id() == SectionId.TYPE) compareHeader(out, style, cv);
            if (cmp != null && all) compareTail(out, ss.id(), style, cmp, opt.ctrl);
            if (hint) out.add(Either.left(opt.keyHint));
            if (opt.debug != null && !raw.isEmpty()) {
                out.add(Either.left(DebugInfo.sectionHeader(ss.id(), style.colors().debug())));
                for (TooltipLine l : raw) out.add(Either.left(Component.literal("  ").append(DebugInfo.entry(l, opt.debug, style.colors().debug(), style.colors().hint()))));
            }
        }
        if (opt.debug != null) {
            List<Component> dropped = DebugInfo.dropped(model, opt.debug, style.colors().debug(), style.colors().hint());
            if (!dropped.isEmpty()) {
                out.add(Either.left(DebugInfo.droppedHeader(dropped.size(), style.colors().debug())));
                for (Component c : dropped) out.add(Either.left(Component.literal("  ").append(c)));
            }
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

    private static void add(List<Either<FormattedText, TooltipComponent>> out, TooltipLine l, StyleDef style, boolean labels,
                            @Nullable CompareResult cmp, boolean all) {
        if (l.isText()) {
            Component t = l.text();
            CompareResult.Mark mk = cmp != null && (all || l.section() == SectionId.CORE) ? cmp.markOf(l) : null;
            if (mk != null) t = Component.empty().append(t).append(" ").append(markText(mk, style));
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

    /** Equal spell schools, plain: "◇ +9.74% Spell Power" and the schools indented in the line below (0.1.3). */
    private static void foldedSchools(List<Either<FormattedText, TooltipComponent>> out, List<TooltipLine> group, StyleDef style, boolean labels) {
        TooltipLine first = group.get(0);
        boolean star = SchoolFold.star(group);
        String bullet = switch (first.ruleId()) {
            case "data:gem_stat" -> style.bullets().gem();
            case "data:affix_stat" -> star ? style.bullets().affixStar() : style.bullets().affix();
            default -> style.bullets().base();
        };
        MutableComponent c = Component.empty();
        if (!bullet.isEmpty()) {
            c.append(Component.literal(bullet).withStyle("data:base".equals(first.ruleId()) ? Style.EMPTY : Style.EMPTY.withColor(style.colors().affix())));
        }
        int icon = SchoolFold.headIcon(group);
        if (icon >= 0) c.append(Component.literal(Glyphs.toString(icon) + " ").withStyle(ChatFormatting.WHITE));
        c.append(SchoolFold.head(group));
        if (star && "data:base".equals(first.ruleId())) c.append(Component.literal(" " + style.bullets().star()).withStyle(Style.EMPTY.withColor(style.hybridColors().star())));
        if (labels) c.append(Component.literal(" [" + first.ruleId() + " ×" + group.size() + "]").withStyle(Style.EMPTY.withColor(style.colors().debug())));
        out.add(Either.left(c));
        out.add(Either.left(Component.literal("   ").append(SchoolFold.schools(group, Style.EMPTY.withColor(style.colors().dim())))));
    }

    /** "▲ 0.30", "▼ 0.25" or "new" in the style colors. */
    static Component markText(CompareResult.Mark mk, StyleDef style) {
        return CompareText.mark(mk, style.compare());
    }

    /** "vs. equipped: …" (or "Nothing comparable equipped"), notes, and in compact mode the counts. */
    private static void compareHeader(List<Either<FormattedText, TooltipComponent>> out, StyleDef style, @Nullable CompareView cv) {
        if (cv == null) return;
        Style dim = Style.EMPTY.withColor(style.colors().dim());
        if (cv.result() == null || cv.partnerName() == null) {
            out.add(Either.left(Component.translatable("statscope.compare.nothing").withStyle(dim)));
            return;
        }
        out.add(Either.left(Component.translatable(cv.replaced() ? "statscope.compare.vs" : "statscope.compare.vs_free", cv.partnerName()).withStyle(dim)));
        for (Component n : cv.notes()) out.add(Either.left(Component.empty().append(n).withStyle(dim)));
        if (cv.mode() == CompareView.Mode.COMPACT || cv.result().isEmpty()) {
            out.add(Either.left(Component.empty().append(CompareText.summary(cv.result(), style.compare(), dim, false))));
        }
    }

    /** Lost entries of the section and, in the set section, the set of the equipped item that loses a piece. */
    private static void compareTail(List<Either<FormattedText, TooltipComponent>> out, SectionId id, StyleDef style, CompareResult cmp, boolean ctrl) {
        Style red = Style.EMPTY.withColor(style.compare().lost());
        String down = style.compare().down();
        if (id == SectionId.SET_BONUS) {
            for (CompareResult.SetChange s : cmp.sets()) {
                out.add(Either.left(Component.literal((s.ofHovered() ? style.compare().up() : down) + " " + s.name().getString() + " " + s.before() + "/" + s.total()
                    + " → " + s.after() + "/" + s.total()).withStyle(s.ofHovered() ? Style.EMPTY.withColor(style.compare().better()) : red)));
                for (TooltipLine b : s.lostBonus()) if (b.text() != null) out.add(Either.left(Component.literal("  ").append(b.text()).withStyle(red)));
            }
        }
        List<CompareResult.Lost> lost = cmp.lost().get(id);
        if (lost == null) return;
        if (ctrl) {
            for (CompareResult.Lost l : lost) out.add(Either.left(Component.literal(down + " ").append(l.line().text() != null ? l.line().text() : l.name()).withStyle(red)));
            return;
        }
        MutableComponent names = Component.empty();
        for (int i = 0; i < lost.size(); i++) {
            if (i > 0) names.append(", ");
            names.append(Texts.plainKeepGlyphs(lost.get(i).name().getString())); // level badges stay white (phase 11)
        }
        out.add(Either.left((lost.size() == 1 ? Component.translatable("statscope.compare.lost.one", down, names)
            : Component.translatable("statscope.compare.lost.many." + id.id(), down, lost.size(), names)).withStyle(red)));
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
