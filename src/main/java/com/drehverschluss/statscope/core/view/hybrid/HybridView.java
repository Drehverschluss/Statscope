package com.drehverschluss.statscope.core.view.hybrid;

import com.drehverschluss.statscope.core.compare.CompareResult;
import com.drehverschluss.statscope.core.compare.CompareText;
import com.drehverschluss.statscope.core.compare.CompareView;
import com.drehverschluss.statscope.core.classify.Keys;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.text.Glyphs;
import com.drehverschluss.statscope.core.text.Texts;
import com.drehverschluss.statscope.core.view.DebugInfo;
import com.drehverschluss.statscope.core.view.Headings;
import com.drehverschluss.statscope.core.view.SchoolFold;
import com.drehverschluss.statscope.core.view.TextView;
import com.drehverschluss.statscope.core.view.hybrid.HybridElement.Cell;
import com.drehverschluss.statscope.core.view.hybrid.HybridElement.Row;
import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.jetbrains.annotations.Nullable;

/**
 * The drawn view (phase 3, mockups section 1 and 2; the other built-in styles of phase 5 use the same view with other
 * style fields): type and status line, the core stats (big, as properties or as lines), separators only between groups
 * of sections, an icon column for attribute lines, socket and set lines, a footer with durability bar, and lines opened
 * by Alt/Ctrl marked with a gold bar. Phase 5 adds headings and indents per section, the status line on the right or
 * inline, legendary powers with a bullet and the name only with the info key, sockets as symbols or a list, and the
 * debug key.
 * <p>
 * Built from the model only (no NeoForge, no font): the measuring comes from {@link Measure}. Long paragraphs wrap at
 * the style's wrap width, nothing is cut. The result reports one shared {@link HybridLayout} width, so centered lines
 * know where the middle of the tooltip is.
 */
public final class HybridView {
    /** Glyph ascent at scale 1 (baseline of the Minecraft font). */
    private static final float ASCENT = 7F;
    private static final int TEXT_HEIGHT = 9;
    private static final String CENTER = "center";
    private static final String LEFT = "left";
    /** Gap in front of right-aligned cells (comparison markers). */
    private static final int RIGHT_GAP = 6;

    /**
     * Options of one build.
     *
     * @param keyHint     footer line with the key hint, or null
     * @param headerWidth width of the title line including the indent of the tooltip renderer (Tooltip Overhaul's icon)
     * @param compare     comparison with the equipped item (phase 4), or null
     * @param debug       debug key held: rule data for the extra lines (phase 5), or null
     * @param header      the tooltip renderer can show the rarity tier in its head (phase 6.5: Tooltip Overhaul with
     *                    Statscope's mixin, config {@code rarityInHeader}); the style decides whether it does
     * @param headerInset indent of the head line (Tooltip Overhaul's icon), for the width of the tier line
     */
    public record Options(boolean alt, boolean ctrl, @Nullable Component keyHint, int headerWidth, double guiScale, @Nullable CompareView compare,
                          @Nullable DebugInfo debug, boolean header, int headerInset) {
        public Options(boolean alt, boolean ctrl, @Nullable Component keyHint, int headerWidth, double guiScale) {
            this(alt, ctrl, keyHint, headerWidth, guiScale, null, null);
        }

        public Options(boolean alt, boolean ctrl, @Nullable Component keyHint, int headerWidth, double guiScale, @Nullable CompareView compare) {
            this(alt, ctrl, keyHint, headerWidth, guiScale, compare, null);
        }

        public Options(boolean alt, boolean ctrl, @Nullable Component keyHint, int headerWidth, double guiScale, @Nullable CompareView compare,
                       @Nullable DebugInfo debug) {
            this(alt, ctrl, keyHint, headerWidth, guiScale, compare, debug, false, 0);
        }
    }

    /** Result: the elements (without index 0) and their shared layout. */
    public record Result(List<Either<FormattedText, TooltipComponent>> elements, HybridLayout layout) {}

    /** Pixels between an enchantment icon and the name (the glyph's advance already has one). */
    private static final int ENCHANT_ICON_GAP = 2;

    private final StyleDef style;
    private final Options opt;
    private final Measure m;
    private final HybridLayout layout = new HybridLayout();
    private final int lh;
    private final float small;
    private final int iconCol;
    /**
     * Icon column of the enchantment rows (0.1.4): one width for all of them, wide enough for the widest enchantment icon
     * and a small gap, so names with and without icon line up (icon pack enchantment icons are wider than attribute icons).
     */
    private int enchantCol;
    /** Wrap width of this pass (second pass: the width of the widest row that does not wrap). */
    private int wrapAt;
    private boolean wrappedAny;
    private int widestUnwrapped;
    /** Indent of the section being built (style {@code sections[].indent}). */
    private int secIndent;
    /** Comparison of this build (phase 4), or null. */
    @Nullable
    private final CompareView cv;
    /** Its result if markers are shown, or null. */
    @Nullable
    private final CompareResult cmp;
    /** Markers in every section (inline), else only the core stats (compact). */
    private final boolean cmpAll;
    /** The rarity tier goes into the head of the tooltip (phase 6.5). */
    private final boolean tierInHeader;
    /** Width the head line needs (tier line plus the renderer's indent), 0 without. */
    private int headerLineWidth;
    /** Where the rarity tier went, for the debug key: "head", "renderer" or "style" (type line), or null (no tier). */
    @Nullable
    private String tierPlace;

    private HybridView(StyleDef style, Options opt, Measure m) {
        this.style = style;
        this.opt = opt;
        this.m = m;
        this.lh = style.layout().lineHeight();
        this.small = style.layout().snap(style.layout().smallScale(), opt.guiScale());
        this.iconCol = style.layout().iconColumn();
        this.cv = opt.compare() != null && opt.compare().mode() != CompareView.Mode.OFF ? opt.compare() : null;
        this.cmp = cv != null ? cv.result() : null;
        this.cmpAll = cv != null && cv.allSections();
        this.tierInHeader = opt.header() && style.rarity().inHeader();
    }

    /**
     * Builds the view. Paragraphs wrap at the style's wrap width (at least the title width); if a row that cannot wrap
     * (type line, core stats, a long name) makes the tooltip wider anyway, a second pass wraps at that width, so no
     * paragraph breaks earlier than it has to.
     */
    public static Result build(TooltipModel model, StyleDef style, Options opt, Measure m) {
        HybridView first = new HybridView(style, opt, m);
        first.wrapAt = Math.max(style.layout().wrapWidth(), opt.headerWidth);
        Result r = first.build(model);
        if (first.wrappedAny && first.widestUnwrapped > first.wrapAt) {
            HybridView second = new HybridView(style, opt, m);
            second.wrapAt = first.widestUnwrapped;
            return second.build(model);
        }
        return r;
    }

    private Result build(TooltipModel model) {
        enchantCol = iconCol;
        for (TooltipLine l : model.lines()) {
            if (l.payload() instanceof Payload.Enchant en && en.icon() >= 0) enchantCol = Math.max(enchantCol, m.width(icon(en.icon())) + ENCHANT_ICON_GAP);
        }
        Map<SectionId, List<TooltipLine>> all = new EnumMap<>(SectionId.class);
        Map<SectionId, List<TooltipLine>> shown = new EnumMap<>(SectionId.class);
        for (TooltipLine l : model.lines()) {
            if (l.drop() != null) continue;
            if (!style.footer().controlHints() && l.ruleId().startsWith(TextView.CONTROL_HINT_PREFIX)) continue;
            all.computeIfAbsent(style.sectionOf(l), k -> new ArrayList<>()).add(l);
        }
        for (Map.Entry<SectionId, List<TooltipLine>> en : all.entrySet()) {
            List<TooltipLine> list = new ArrayList<>();
            for (TooltipLine l : en.getValue()) {
                Visibility v = effectiveVisibility(l, en.getValue());
                if (v.shown(opt.alt, opt.ctrl)) list.add(v == l.visibility() ? l : l.withVisibility(v));
            }
            list.sort(Comparator.comparingInt(TooltipLine::order));
            if (!list.isEmpty()) shown.put(en.getKey(), list);
        }
        if (slotNamedByHeading(shown) || slotNamedByTypeLine(shown)) {
            // "Slot: Ring" says nothing the heading "When worn as ring:" does not (style type_line.slot: false, phase 5), and
            // nothing the type line "Ring · Power Level: 1" does not (phase 6.5)
            for (List<TooltipLine> list : shown.values()) list.removeIf(l -> style.typeLine().slotRules().contains(l.ruleId()));
            shown.values().removeIf(List::isEmpty);
        }

        List<Object> out = new ArrayList<>();
        int lastGroup = Integer.MIN_VALUE;
        String lastHeading = null;
        int lastHeadingGroup = Integer.MIN_VALUE;
        for (StyleDef.SectionStyle ss : style.orderedSections()) {
            if (!ss.visible()) continue;
            List<TooltipLine> lines = shown.getOrDefault(ss.id(), List.of());
            // a line that becomes the heading ("Enchantments 1/3:", style sections[].heading_rule, phase 5)
            TooltipLine headLine = null;
            if (ss.heading() && !ss.headingRule().isEmpty()) {
                for (TooltipLine l : lines) if (ss.headingRule().equals(l.ruleId()) && l.isText()) headLine = l;
                if (headLine != null) {
                    TooltipLine hl = headLine;
                    lines = new ArrayList<>(lines);
                    lines.removeIf(l -> l == hl);
                }
            }
            List<Object> sec = new ArrayList<>();
            String align = align(ss);
            secIndent = ss.indent();
            switch (ss.id()) {
                case TYPE -> {
                    type(lines, align, sec);
                    compareHeader(align, sec);
                }
                case CORE -> core(lines, align, sec);
                case STATUS -> status(lines, align, sec);
                case FOOTER -> footer(lines, align, sec);
                case SOCKETS -> {
                    String d = style.sockets().display();
                    if (StyleDef.Sockets.SYMBOLS.equals(d) || StyleDef.Sockets.LIST.equals(d)) sockets(lines, align, sec);
                    else generic(ss.id(), lines, align, sec);
                }
                default -> generic(ss.id(), lines, align, sec);
            }
            if (cmpAll && ss.id() == SectionId.SET_BONUS) setChanges(lostAlign(align), sec);
            if (cmpAll && ss.id() != SectionId.FOOTER) lostRows(ss.id(), lostAlign(align), sec);
            if (headLine != null && sec.isEmpty()) {
                // nothing under the heading ("Enchantments 0/6:" on an item without enchantments): a normal line without
                // the heading colon (phase 6, HALT 1 b)
                String t = Headings.fromLine(ss, headLine).getString().replaceFirst("\\s*:\\s*$", "");
                sec.add(row(List.of(text(Component.literal(t).withStyle(Style.EMPTY.withColor(style.hybridColors().status())), 1F)), align, 0, false));
                headLine = null;
                if (opt.debug() != null) debugRows(ss.id(), shown.getOrDefault(ss.id(), lines), sec);
                int g0 = style.groupOf(ss.id());
                if (lastGroup != Integer.MIN_VALUE) {
                    if (g0 != lastGroup) separator(out);
                    else if (style.layout().sectionGap() > 0) out.add(new HybridElement.Spacer(style.layout().sectionGap(), layout));
                }
                lastGroup = g0;
                out.addAll(sec);
                secIndent = 0;
                continue;
            }
            secIndent = 0;
            if (sec.isEmpty() && headLine == null) continue;
            int group = style.groupOf(ss.id());
            // heading (phase 5): skipped when the same heading already stands over this group ("When in Main Hand:" over core and base)
            if (ss.heading()) {
                Component h = headLine != null ? Headings.fromLine(ss, headLine) : Headings.text(ss, lines);
                String hs = h.getString();
                if (!(hs.equals(lastHeading) && group == lastHeadingGroup)) {
                    sec.add(0, row(List.of(text(Component.empty().append(h).withStyle(Style.EMPTY.withColor(style.colors().heading())), 1F)), align, 0, false));
                    lastHeading = hs;
                    lastHeadingGroup = group;
                }
            }
            if (opt.debug() != null) debugRows(ss.id(), headLine != null ? shown.getOrDefault(ss.id(), lines) : lines, sec);
            if (lastGroup != Integer.MIN_VALUE) {
                if (group != lastGroup) separator(out);
                else if (style.layout().sectionGap() > 0) out.add(new HybridElement.Spacer(style.layout().sectionGap(), layout));
            }
            lastGroup = group;
            out.addAll(sec);
        }
        if (opt.debug() != null) debugDropped(model, out);

        int width = Math.max(Math.max(opt.headerWidth, headerLineWidth), style.layout().minWidth());
        List<Either<FormattedText, TooltipComponent>> elements = new ArrayList<>(out.size());
        for (Object o : out) {
            if (o instanceof HybridElement he) {
                width = Math.max(width, he.naturalWidth());
                elements.add(Either.right(he));
            } else if (o instanceof TooltipComponent tc) {
                width = Math.max(width, m.width(tc));
                elements.add(Either.right(tc));
            }
        }
        layout.width(width);
        return new Result(elements, layout);
    }

    /** The visible type line names the slot itself (phase 6.5). */
    private boolean slotNamedByTypeLine(Map<SectionId, List<TooltipLine>> shown) {
        StyleDef.SectionStyle ss = style.section(SectionId.TYPE);
        if (ss != null && !ss.visible()) return false;
        for (TooltipLine l : shown.getOrDefault(SectionId.TYPE, List.of())) {
            if (l.payload() instanceof Payload.Type t && t.slotShown()) return true;
        }
        return false;
    }

    /** Type line without the slot, and a visible core or base section with a heading that names it. */
    private boolean slotNamedByHeading(Map<SectionId, List<TooltipLine>> shown) {
        if (style.typeLine().slot() || style.typeLine().slotRules().isEmpty()) return false;
        for (SectionId id : List.of(SectionId.CORE, SectionId.BASE)) {
            StyleDef.SectionStyle ss = style.section(id);
            if (ss == null || !ss.visible() || !ss.heading()) continue;
            for (TooltipLine l : shown.getOrDefault(id, List.of())) if (l.attribute() != null) return true;
        }
        return false;
    }

    /**
     * Status lines moved into their own section (style {@code rule_sections}, phase 5): one property line each ("Power
     * Level: 9"), the power level factor of the info key behind its line.
     */
    private void status(List<TooltipLine> lines, String align, List<Object> out) {
        Component factor = null;
        for (TooltipLine l : lines) if (l.payload() instanceof Payload.Paragraph p && p.kind().equals("power_factor")) factor = p.body();
        boolean placed = false;
        for (TooltipLine l : lines) {
            if (l.payload() instanceof Payload.Paragraph p && p.kind().equals("power_factor")) continue;
            if (!l.isText() || accent(l)) {
                plain(l, accent(l) ? LEFT : align, out);
                continue;
            }
            MutableComponent c = property(l.text());
            if (factor != null && "dungeon_difficulty_power_level".equals(l.ruleId())) {
                c.append(Component.literal(" ").append(factor).withStyle(Style.EMPTY.withColor(style.hybridColors().accent())));
                placed = true;
            }
            wrapped(List.of(), c, List.of(), align, 0, false, 1F, cmpAll ? right(l) : List.of(), out);
        }
        if (factor != null && !placed) {
            out.add(row(List.of(text(Component.empty().append(factor).withStyle(Style.EMPTY.withColor(style.hybridColors().accent())), small)), align, 0, false));
        }
    }

    private static String align(StyleDef.SectionStyle ss) {
        return switch (ss.align()) {
            case CENTER -> CENTER;
            case RIGHT -> "right";
            default -> LEFT;
        };
    }

    /** "Allows spell casting" only with the abilities key when a spell is shown (nothing gets lost, concept 4.4). */
    private static Visibility effectiveVisibility(TooltipLine l, List<TooltipLine> section) {
        if (l.section() == SectionId.SPELLS && "spell_engine_access".equals(l.ruleId()) && l.visibility() == Visibility.ALWAYS) {
            for (TooltipLine o : section) {
                if (o.payload() instanceof Payload.Spell) return Visibility.ALT;
            }
        }
        return l.visibility();
    }

    // ------------------------------------------------------------------------------------------------ sections

    private void type(List<TooltipLine> lines, String align, List<Object> out) {
        TooltipLine head = null;
        List<TooltipLine> joins = new ArrayList<>(), status = new ArrayList<>(), rest = new ArrayList<>();
        Component factor = null;
        for (TooltipLine l : lines) {
            if (l.payload() instanceof Payload.Paragraph p && p.kind().equals("power_factor")) {
                factor = p.body();
                continue;
            }
            if (head == null && l.payload() instanceof Payload.Type) head = l;
            else if (l.join() && l.isText() && !accent(l)) joins.add(l);
            else if (l.isText() && !accent(l) && style.typeLine().statusRules().contains(l.ruleId())) status.add(l);
            else rest.add(l);
        }
        // phase 6.5: the tier with its stars goes into the head of the tooltip, the type line keeps the rest
        Payload.Type t = head != null ? (Payload.Type) head.payload() : null;
        boolean inHead = tierInHeader && t != null && t.split() && t.tier() != null;
        if (t != null && t.tier() != null) tierPlace = inHead ? "head" : opt.header() ? "style" : "renderer";
        if (inHead) {
            layout.header(t.tier(), style.rarity().align());
            headerLineWidth = (int) Math.ceil(m.width(t.tier())) + opt.headerInset();
        }
        String mode = style.typeLine().status(inHead);
        boolean statusDone = false;
        boolean factorPlaced = false;
        // the type line as one text, so it wraps at its " · " separators (phase 6.5)
        MutableComponent line = Component.empty();
        boolean any = false;
        if (t != null && t.split()) {
            if (inHead) {
                if (t.restInHeaderColor() != null) {
                    line.append(t.restInHeaderColor());
                    any = true;
                }
            } else {
                if (t.tier() != null) {
                    line.append(t.tier());
                    any = true;
                }
                if (t.rest() != null) {
                    if (any) line.append(Component.literal(" · ").withStyle(Style.EMPTY.withColor(t.color() != null ? t.color() : style.hybridColors().type())));
                    line.append(t.rest());
                    any = true;
                }
            }
        } else if (t != null) {
            line.append(t.main());
            if (t.stars() != null) line.append(" ").append(t.stars());
            any = true;
        }
        for (TooltipLine j : joins) {
            if (any) line.append(Component.literal(" · ").withStyle(dim()));
            line.append(Texts.recolor(j.text(), style.hybridColors().status()));
            any = true;
        }
        List<Cell> right = List.of();
        if (!status.isEmpty() && "inline".equals(mode)) {
            // phase 5: "[Legendary] ★★★★★ · Power Level: 9" in one line; if that does not fit, the status goes into a line
            // of its own under the type part ("Main Hand · Two-Handed" / "Power Level: 9 · Enchantments: 1/5", HALT 1 phase 6.5)
            MutableComponent st = statusText(status, factor);
            MutableComponent full = line.copy();
            if (any) full.append(Component.literal(" · ").withStyle(dim()));
            full.append(st);
            if (any && m.width(full) > wrapAt - secIndent) {
                wrapped(List.of(), line, List.of(), align, 0, false, 1F, List.of(), out);
                line = st;
            } else {
                line = full;
            }
            any = true;
            statusDone = factorPlaced = true;
        } else if (!status.isEmpty() && "right".equals(mode) && any) {
            // phase 5: the status small at the right edge of the type line ("PL 9" top right in the Diablo mockup)
            right = List.of(text(statusText(status, factor), small));
            statusDone = factorPlaced = true;
        }
        if (any) wrapped(List.of(), line, List.of(), align, 0, false, 1F, right, out);
        if (!statusDone && !status.isEmpty()) {
            if ("lines".equals(mode)) {
                // phase 5: one line each, "Power Level: 9" as a property
                for (TooltipLine s : status) {
                    MutableComponent c = property(s.text());
                    if (factor != null && "dungeon_difficulty_power_level".equals(s.ruleId())) {
                        c.append(Component.literal(" ").append(factor).withStyle(Style.EMPTY.withColor(style.hybridColors().accent())));
                        factorPlaced = true;
                    }
                    wrapped(List.of(), c, List.of(), align, 0, false, 1F, cmpAll ? right(s) : List.of(), out);
                }
            } else {
                wrapped(List.of(), statusText(status, factor), List.of(), align, 0, false, small, out);
                factorPlaced = factor != null && hasPowerLevel(status);
            }
        }
        if (factor != null && !factorPlaced) {
            out.add(row(List.of(text(Component.empty().append(factor).withStyle(Style.EMPTY.withColor(style.hybridColors().accent())), small)), align, 0, false));
        }
        for (TooltipLine l : rest) plain(l, accent(l) ? LEFT : align, out);
    }

    private static boolean hasPowerLevel(List<TooltipLine> status) {
        for (TooltipLine s : status) if ("dungeon_difficulty_power_level".equals(s.ruleId())) return true;
        return false;
    }

    /** "Power Level: 9 · Enchantments: 1/5" with comparison markers and (info key) the power level factor behind its line. */
    private MutableComponent statusText(List<TooltipLine> status, @Nullable Component factor) {
        MutableComponent c = Component.empty();
        for (int i = 0; i < status.size(); i++) {
            if (i > 0) c.append(Component.literal(" · ").withStyle(dim()));
            c.append(Texts.recolor(status.get(i).text(), style.hybridColors().status()));
            CompareResult.Mark mk = cmpAll ? markOf(status.get(i)) : null;
            if (mk != null) c.append(" ").append(markText(mk));
            // info key: the power level factor right behind the power level ("Power Level: 9 ×1.76")
            if (factor != null && "dungeon_difficulty_power_level".equals(status.get(i).ruleId())) {
                c.append(Component.literal(" ").append(factor).withStyle(Style.EMPTY.withColor(style.hybridColors().accent())));
            }
        }
        return c;
    }

    /** "Power Level: 9" → name in {@code property_name}, value in {@code property_value} (split at the first ": "). */
    private MutableComponent property(@Nullable Component text) {
        String s = text == null ? "" : text.getString();
        int i = s.indexOf(": ");
        if (i < 0) return Component.empty().append(Texts.recolor(text == null ? Component.empty() : text, style.propertyColors().value()));
        return Component.empty()
            .append(Component.literal(s.substring(0, i + 2)).withStyle(Style.EMPTY.withColor(style.propertyColors().name())))
            .append(Component.literal(s.substring(i + 2)).withStyle(Style.EMPTY.withColor(style.propertyColors().value())));
    }

    private void core(List<TooltipLine> lines, String align, List<Object> out) {
        List<TooltipLine> main = new ArrayList<>(), extra = new ArrayList<>();
        for (TooltipLine l : lines) (accent(l) ? extra : main).add(l);
        String display = style.coreStats().display();
        boolean large = "large".equals(display);
        if (cv == null && !opt.ctrl && foldSchools(main, display, align, out)) {
            for (TooltipLine l : extra) plain(l, LEFT, out);
            return;
        }
        if (!main.isEmpty() && large) {
            TooltipLine first = main.get(0);
            // the breakdown of the big value goes right under it, the others under the small line
            List<TooltipLine> firstExtra = new ArrayList<>();
            if (first.attribute() != null) {
                for (TooltipLine l : extra) if (first.attribute().equals(l.attribute())) firstExtra.add(l);
                extra.removeAll(firstExtra);
            }
            if (first.payload() instanceof Payload.Stat s) {
                float big = style.layout().snap(style.coreStats().scale(), opt.guiScale());
                List<Cell> cells = new ArrayList<>();
                if (style.coreStats().icons() && s.icon() >= 0) cells.add(text(icon(s.icon()), big));
                if (style.coreStats().icons() && s.icon() >= 0) cells.add(text(Component.literal(" "), big));
                cells.add(text(s.value(), big));
                cells.add(text(Component.literal(" ").append(s.name()), 1F));
                if (s.star()) cells.add(text(star(), 1F));
                // comparison: the marker right behind the big value (mockup section 2)
                CompareResult.Mark mk = markOf(first);
                if (mk != null) {
                    cells.add(text(Component.literal(" "), 1F));
                    cells.add(markCell(mk, 1F));
                }
                out.add(row(cells, align, 0, false));
            } else if (first.isText()) {
                plain(first, align, out);
            } else {
                foreign(first, out);
            }
            for (TooltipLine l : firstExtra) plain(l, LEFT, out);
            if (main.size() > 1) {
                MutableComponent c = Component.empty();
                boolean any = false;
                for (int i = 1; i < main.size(); i++) {
                    TooltipLine l = main.get(i);
                    if (!l.isText()) {
                        foreign(l, out);
                        continue;
                    }
                    if (any) c.append(Component.literal(" · ").withStyle(dim()));
                    any = true;
                    if (l.payload() instanceof Payload.Stat s) {
                        if (style.coreStats().icons() && s.icon() >= 0) c.append(icon(s.icon())).append(" ");
                        c.append(s.text());
                        if (s.star()) c.append(star());
                    } else {
                        Texts.IconSplit sp = Texts.splitIcon(l.text());
                        if (style.coreStats().icons() && sp.icon() >= 0) c.append(icon(sp.icon())).append(" ");
                        c.append(sp.rest());
                    }
                    CompareResult.Mark mk = markOf(l);
                    if (mk != null) c.append(" ").append(markText(mk));
                }
                // breaks only at " · " (four core stats of armor are wider than the tooltip, 0.1.1)
                if (any) wrapped(List.of(), c, List.of(), align, 0, false, small, out);
            }
        } else if ("property".equals(display)) {
            // phase 5 (Path of Exile): "Attack Damage: 24.77", the breakdown of each value right under it
            for (TooltipLine l : main) {
                if (!l.isText()) {
                    foreign(l, out);
                    continue;
                }
                propertyStat(l, align, out);
                if (l.attribute() != null) {
                    for (java.util.Iterator<TooltipLine> it = extra.iterator(); it.hasNext(); ) {
                        TooltipLine x = it.next();
                        if (l.attribute().equals(x.attribute())) {
                            plain(x, LEFT, out);
                            it.remove();
                        }
                    }
                }
            }
        } else {
            for (TooltipLine l : main) stat(l, null, align, out);
        }
        for (TooltipLine l : extra) plain(l, LEFT, out);
    }

    /**
     * Several spell schools as core stats (0.1.1, concept 15.10), without the info key and without a comparison: schools
     * with the same shown value fold together under the name they share, the highest value large, the others small below
     * in falling order (variant A). "Healing Power" has no shared name and stays on its own.
     * <pre>
     *            +7 Fire Spell Power
     *   +5 Spell Power: ⚛Arcane · ❄Frost · ⚡Lightning
     * </pre>
     * Property display (Path of Exile): "Spell Power: +5" with the schools in the line below; line display (Vanilla+):
     * "+5 Spell Power: ⚛Arcane · ❄Frost". Returns false if the core stats are not (only) spell schools.
     */
    private boolean foldSchools(List<TooltipLine> main, String display, String align, List<Object> out) {
        if (main.size() < 2) return false;
        for (TooltipLine l : main) if (!l.isText() || !(l.payload() instanceof Payload.Stat s) || s.school() == null) return false;
        // highest value first; equal values keep the order of the schools (HALT 1: Healing Power is not put behind; a pack may
        // also list the schools in fixed slots)
        List<TooltipLine> sorted = new ArrayList<>(main);
        sorted.sort(Comparator.comparingDouble(l -> -shownValue((Payload.Stat) l.payload())));
        List<List<Payload.Stat>> groups = new ArrayList<>();
        List<List<TooltipLine>> groupLines = new ArrayList<>();
        for (TooltipLine l : sorted) {
            Payload.Stat s = (Payload.Stat) l.payload();
            // the group of foldable schools with the same shown value, wherever its first member stands
            int found = -1;
            for (int i = 0; i < groups.size() && s.group() != null; i++) {
                Payload.Stat g = groups.get(i).get(0);
                if (g.group() != null && g.value().getString().equals(s.value().getString())) found = i;
            }
            if (found >= 0) {
                groups.get(found).add(s);
                groupLines.get(found).add(l);
            } else {
                groups.add(new ArrayList<>(List.of(s)));
                groupLines.add(new ArrayList<>(List.of(l)));
            }
        }
        if (groups.size() == main.size()) {
            // nothing to fold: the usual display (highest value first)
            return false;
        }
        boolean large = "large".equals(display), property = "property".equals(display);
        if (large) {
            List<Payload.Stat> top = groups.get(0);
            Payload.Stat s = top.get(0);
            float big = style.layout().snap(style.coreStats().scale(), opt.guiScale());
            List<Cell> cells = new ArrayList<>();
            if (top.size() == 1) {
                if (style.coreStats().icons() && s.icon() >= 0) {
                    cells.add(text(icon(s.icon()), big));
                    cells.add(text(Component.literal(" "), big));
                }
                cells.add(text(s.value(), big));
                cells.add(text(Component.literal(" ").append(s.name()), 1F));
            } else {
                cells.add(text(s.value(), big));
                cells.add(text(Component.literal(" ").append(s.group()), 1F));
            }
            out.add(row(cells, align, 0, false));
            if (top.size() > 1) wrapped(List.of(), schoolList(top), List.of(), align, 0, false, small, out);
            // the others small below: single schools in one line, every folded group in a line of its own
            MutableComponent singles = Component.empty();
            boolean any = false;
            for (int i = 1; i < groups.size(); i++) {
                List<Payload.Stat> g = groups.get(i);
                if (g.size() == 1) {
                    if (any) singles.append(Component.literal(" · ").withStyle(dim()));
                    any = true;
                    Payload.Stat x = g.get(0);
                    if (style.coreStats().icons() && x.icon() >= 0) singles.append(icon(x.icon())).append(" ");
                    singles.append(x.text());
                    continue;
                }
                if (any) {
                    wrapped(List.of(), singles, List.of(), align, 0, false, small, out);
                    singles = Component.empty();
                    any = false;
                }
                wrapped(List.of(), groupLine(g), List.of(), align, 0, false, small, out);
            }
            if (any) wrapped(List.of(), singles, List.of(), align, 0, false, small, out);
            return true;
        }
        for (int i = 0; i < groups.size(); i++) {
            List<Payload.Stat> g = groups.get(i);
            if (g.size() == 1) {
                if (property) propertyStat(groupLines.get(i).get(0), align, out);
                else stat(groupLines.get(i).get(0), null, align, out);
                continue;
            }
            Payload.Stat s = g.get(0);
            if (property) {
                MutableComponent c = Component.empty();
                c.append(Component.literal(s.group().getString() + ": ").withStyle(Style.EMPTY.withColor(style.propertyColors().name())));
                TextColor vc = style.colors().improved().equals(s.value().getStyle().getColor()) ? style.colors().improved() : style.propertyColors().value();
                c.append(Component.literal(s.value().getString()).withStyle(Style.EMPTY.withColor(vc)));
                wrapped(List.of(), c, List.of(), align, 0, false, 1F, out);
                wrapped(List.of(), schoolList(g), List.of(), align, 0, false, 1F, out);
            } else {
                wrapped(List.of(), groupLine(g), List.of(), align, 0, false, 1F, out);
            }
        }
        return true;
    }

    private static double shownValue(Payload.Stat s) {
        com.drehverschluss.statscope.core.compare.Numbers.Shown n = com.drehverschluss.statscope.core.compare.Numbers.first(s.value().getString());
        return n == null ? 0 : n.value();
    }

    /** "⚛Arcane · 🔥Fire · ❄Frost" (icon glyph and the school's own name). */
    private MutableComponent schoolList(List<Payload.Stat> g) {
        MutableComponent c = Component.empty();
        for (int i = 0; i < g.size(); i++) {
            Payload.Stat s = g.get(i);
            if (i > 0) c.append(Component.literal(" · ").withStyle(dim()));
            if (style.coreStats().icons() && s.icon() >= 0) c.append(icon(s.icon()));
            c.append(s.school());
        }
        return c;
    }

    /** "+5 Spell Power: ⚛Arcane · ❄Frost". */
    private MutableComponent groupLine(List<Payload.Stat> g) {
        Payload.Stat s = g.get(0);
        MutableComponent c = Component.empty().append(s.value()).append(Component.literal(" ").append(s.group()).append(": ").withStyle(s.text().getStyle()));
        return c.append(schoolList(g));
    }

    /** A core stat as a property: [icon] name: value [★], the value in "improved" if affixes or gems add to it. */
    private void propertyStat(TooltipLine l, String align, List<Object> out) {
        if (!(l.payload() instanceof Payload.Stat s)) {
            Texts.IconSplit sp = Texts.splitIcon(l.text());
            wrapped(List.of(), Texts.trimStart(sp.rest()), List.of(), align, 0, false, 1F, right(l), out);
            return;
        }
        MutableComponent c = Component.empty();
        if (style.coreStats().icons() && s.icon() >= 0) c.append(icon(s.icon())).append(" ");
        c.append(Component.literal(s.name().getString() + ": ").withStyle(Style.EMPTY.withColor(style.propertyColors().name())));
        TextColor vc = style.colors().improved().equals(s.value().getStyle().getColor()) ? style.colors().improved() : style.propertyColors().value();
        c.append(Component.literal(s.value().getString()).withStyle(Style.EMPTY.withColor(vc)));
        List<Cell> suffix = s.star() ? List.of(text(star(), 1F)) : List.of();
        wrapped(List.of(), c, suffix, align, 0, false, 1F, right(l), out);
    }

    private void generic(SectionId id, List<TooltipLine> lines, String align, List<Object> out) {
        StyleDef.Legendary leg = style.legendary();
        boolean inline = "line".equals(leg.display());
        boolean showName = leg.nameShown(opt.ctrl);
        // 0.1.3 (concept 16.2): equal spell schools in one line, not with the info key and not in a comparison
        SchoolFold.Plan fold = cv == null && !opt.ctrl ? SchoolFold.plan(lines, l -> !baseProperty(id, l)) : SchoolFold.Plan.NONE;
        for (int i = 0; i < lines.size(); i++) {
            TooltipLine l = lines.get(i);
            if (!l.isText()) {
                foreign(l, out);
                continue;
            }
            if (fold.skip(l)) continue;
            List<TooltipLine> group = fold.groupAt(l);
            if (group != null) {
                foldedSchools(group, statBullet(id, l), align, out);
                continue;
            }
            Payload p = l.payload();
            if (p instanceof Payload.Paragraph name && name.kind().equals("legendary_name")) {
                TooltipLine next = i + 1 < lines.size() ? lines.get(i + 1) : null;
                boolean hasText = next != null && next.payload() instanceof Payload.Paragraph t && t.kind().equals("legendary_text") && !accent(next);
                // legendary "line": "Cleaving · Attacks have a 50% chance …" in one wrapped paragraph; without the name (phase 5,
                // name only with the info key) the description alone, with the style's bullet in front
                if (hasText && (inline || !showName)) {
                    Payload.Paragraph text = (Payload.Paragraph) next.payload();
                    MutableComponent c = Component.empty();
                    if (!leg.bullet().isEmpty()) c.append(Component.literal(leg.bullet()).withStyle(Style.EMPTY.withColor(style.colors().legendaryName())));
                    if (showName) {
                        c.append(name.body());
                        if (name.star()) c.append(star());
                        c.append(Component.literal(leg.joiner()).withStyle(dim()));
                    }
                    c.append(text.body());
                    if (!showName && name.star()) c.append(star());
                    wrapped(List.of(), c, List.of(), align, 0, false, 1F, right(l), out);
                    i++;
                    continue;
                }
                if (!showName) continue;
            }
            if (baseProperty(id, l)) {
                // phase 5 (Path of Exile): "Attack Damage: 5" for the absolute values of a tool; "+3 Armor" stays a mod line
                propertyStat(l, align, out);
            } else if (p instanceof Payload.Stat) {
                stat(l, statBullet(id, l), align, out);
            } else if (p instanceof Payload.Paragraph para) {
                paragraph(l, para, align, out);
            } else if (p instanceof Payload.Gem gem) {
                gemRow(gem, l, align, out);
            } else if (p instanceof Payload.SetBonus set) {
                setRow(set, l, align, out);
            } else if (p instanceof Payload.Enchant en) {
                enchantRow(en, l, align, out);
            } else if (id == SectionId.BASE && !accent(l)) {
                stat(l, null, align, out);
            } else if (id == SectionId.ENCHANTMENTS && "enchantment".equals(l.ruleId()) && !isRed(l.text())) {
                wrapped(List.of(), Texts.recolor(l.text(), style.hybridColors().enchantment()), List.of(), align, 0, false, 1F, right(l), out);
            } else {
                plain(l, accent(l) ? LEFT : align, out);
            }
        }
    }

    /** Path of Exile: an absolute base value ("Attack Damage: 5") is a property, not a mod line (phase 5). */
    private boolean baseProperty(SectionId id, TooltipLine l) {
        return l.payload() instanceof Payload.Stat s && id == SectionId.BASE && "property".equals(style.coreStats().baseValues()) && !accent(l)
            && !signed(s.value().getString());
    }

    /** Bullet of an attribute line of the section: lines of a gem alone ("◇", 0.1.1) have their own. */
    @Nullable
    private Component statBullet(SectionId id, TooltipLine l) {
        String bullet = id == SectionId.AFFIXES ? ("data:gem_stat".equals(l.ruleId()) ? style.bullets().gem() : style.bullets().affix())
            : style.bullets().base();
        TextColor bc = id == SectionId.AFFIXES ? style.colors().affix() : style.colors().dim();
        return bullet.isEmpty() ? null : Component.literal(bullet).withStyle(Style.EMPTY.withColor(bc));
    }

    /**
     * Equal spell schools in one line (0.1.3, concept 16.2): the first row like an attribute line of its kind ([bullet]
     * [icon of the shared name] "+9.74% Spell Power" [★]), the second row the schools with icon and name, small, indented to
     * where the text of the first row starts (left-aligned sections), breaking only at " · " like the small core stat line.
     */
    private void foldedSchools(List<TooltipLine> group, @Nullable Component bullet, String align, List<Object> out) {
        List<Cell> prefix = new ArrayList<>();
        if (bullet != null) prefix.add(text(bullet, 1F));
        iconPrefix(SchoolFold.headIcon(group), align, prefix);
        List<Cell> suffix = SchoolFold.star(group) ? List.of(text(star(), 1F)) : List.of();
        wrapped(prefix, SchoolFold.head(group), suffix, align, 0, false, 1F, out);
        int pw = 0;
        if (LEFT.equals(align)) for (Cell c : prefix) pw += c.width();
        List<Cell> indent = pw > 0 ? List.of(new Cell(null, null, 1F, pw, 0)) : List.of();
        wrapped(indent, SchoolFold.schools(group, dim()), List.of(), align, 0, false, small, out);
    }

    /**
     * Sockets as symbols ("● ○ ○ +1% Spell Vampire", filled ones in the gem's color; with more than one gem the bonuses
     * below, each behind its symbol) or as one list ("Sockets: +1% Spell Vampire · 2 empty"), phase 5.
     */
    private void sockets(List<TooltipLine> lines, String align, List<Object> out) {
        List<TooltipLine> gems = new ArrayList<>(), rest = new ArrayList<>();
        // the info line of a gem (0.1.1: its bonus with the effective value) stays with its gem
        Map<TooltipLine, TooltipLine> infos = new java.util.IdentityHashMap<>();
        int empty = 0;
        TooltipLine lastGem = null;
        for (TooltipLine l : lines) {
            if (l.payload() instanceof Payload.Gem && !accent(l)) {
                gems.add(l);
                lastGem = l;
            } else if (lastGem != null && "data:socket_info".equals(l.ruleId()) && !infos.containsKey(lastGem)) {
                infos.put(lastGem, l);
            } else if (l.payload() instanceof Payload.EmptySockets es && !accent(l)) {
                empty += es.count();
            } else {
                rest.add(l);
            }
        }
        StyleDef.Bullets b = style.bullets();
        MutableComponent label = Component.empty();
        if (style.sockets().label()) label.append(Component.translatable("statscope.sockets.label").withStyle(Style.EMPTY.withColor(style.propertyColors().name())));
        if (gems.isEmpty() && empty == 0) {
            for (TooltipLine l : rest) plain(l, accent(l) ? LEFT : align, out);
            return;
        }
        if (StyleDef.Sockets.LIST.equals(style.sockets().display())) {
            MutableComponent c = label.copy();
            boolean any = false;
            List<Cell> marks = new ArrayList<>();
            for (TooltipLine g : gems) {
                if (any) c.append(Component.literal(" · ").withStyle(dim()));
                any = true;
                c.append(Texts.trimStart(((Payload.Gem) g.payload()).name()));
                // the markers of the gems go to the right edge like on every other line (HALT 1, d)
                for (Cell mc : right(g)) {
                    if (!marks.isEmpty()) marks.add(text(Component.literal(" "), small));
                    marks.add(mc);
                }
            }
            if (empty > 0) {
                if (any) c.append(Component.literal(" · ").withStyle(dim()));
                c.append(Component.translatable("statscope.sockets.empty_count", empty).withStyle(Style.EMPTY.withColor(style.colors().dim())));
            }
            wrapped(List.of(), c, List.of(), align, 0, false, 1F, marks, out);
            for (TooltipLine g : gems) if (infos.containsKey(g)) plain(infos.get(g), LEFT, out);
        } else {
            MutableComponent sym = label.copy();
            for (TooltipLine g : gems) {
                sym.append(Component.literal(b.socketFilled()).withStyle(Style.EMPTY.withColor(gemColor((Payload.Gem) g.payload())))).append(" ");
            }
            for (int i = 0; i < empty; i++) sym.append(Component.literal(b.socketEmpty()).withStyle(Style.EMPTY.withColor(style.colors().dim()))).append(" ");
            if (gems.size() == 1) {
                Payload.Gem g = (Payload.Gem) gems.get(0).payload();
                sym.append(" ").append(Texts.trimStart(g.name()));
                wrapped(List.of(), sym, List.of(), align, 0, false, 1F, right(gems.get(0)), out);
                if (infos.containsKey(gems.get(0))) plain(infos.get(gems.get(0)), LEFT, out);
            } else {
                out.add(row(List.of(text(sym, 1F)), align, 0, false));
                for (TooltipLine gl : gems) {
                    Payload.Gem g = (Payload.Gem) gl.payload();
                    Cell dot = text(Component.literal(b.socketFilled() + " ").withStyle(Style.EMPTY.withColor(gemColor(g))), 1F);
                    wrapped(List.of(dot), Texts.trimStart(g.name()), List.of(), align, 0, false, 1F, right(gl), out);
                    if (infos.containsKey(gl)) plain(infos.get(gl), LEFT, out);
                }
            }
        }
        for (TooltipLine l : rest) plain(l, accent(l) ? LEFT : align, out);
    }

    /** Color of the gem's name (its rarity), else the affix color. */
    private TextColor gemColor(Payload.Gem g) {
        TextColor c = firstColor(g.gem().getHoverName());
        return c != null ? c : style.colors().affix();
    }

    @Nullable
    private static TextColor firstColor(Component c) {
        TextColor[] found = new TextColor[1];
        c.visit((st, s) -> {
            if (st.getColor() != null && !s.isEmpty()) {
                found[0] = st.getColor();
                return Optional.of(Boolean.TRUE);
            }
            return Optional.empty();
        }, Style.EMPTY);
        return found[0];
    }

    private void footer(List<TooltipLine> lines, String align, List<Object> out) {
        List<String> join = style.footer().joinRules();
        Payload.Durability dur = null;
        String integrityKey = null;
        TooltipLine modName = null;
        boolean modRight = "right".equals(style.footer().modName());
        List<TooltipLine> joined = new ArrayList<>(), rest = new ArrayList<>();
        for (TooltipLine l : lines) {
            if (l.payload() instanceof Payload.Durability d) dur = d;
            if ("afterwear_integrity".equals(l.ruleId()) && l.isText()) integrityKey = Keys.outerKey(l.text());
            if (l.isText() && !accent(l) && join.contains(l.ruleId())) joined.add(l);
            else if (modRight && modName == null && "mod_name".equals(l.ruleId()) && l.isText()) modName = l;
            else rest.add(l);
        }
        // the joined line in the order of the style's join_rules (Diablo: "… · Enchantments: 1/3" at the end)
        joined.sort(Comparator.comparingInt(l -> join.indexOf(l.ruleId())));
        if (modName != null && joined.isEmpty()) {
            rest.add(0, modName);
            rest.sort(Comparator.comparingInt(TooltipLine::order));
            modName = null;
        }
        // Afterwear: only the state ("Pristine"); the integrity in percent only with the info key
        boolean ctrl = opt.ctrl;
        if (dur != null && style.footer().durabilityBar() && dur.max() > 0) {
            float fill = Math.max(0F, Math.min(1F, dur.current() / (float) dur.max()));
            out.add(new HybridElement.Bar(fill, barColor(integrityKey, fill), argb(style.footer().barColors().background()), 2, 4, layout));
        }
        if (!joined.isEmpty()) {
            float sc = style.footer().small() ? small : 1F;
            MutableComponent c = Component.empty();
            for (int i = 0; i < joined.size(); i++) {
                if (i > 0) c.append(Component.literal(" · ").withStyle(dim()));
                Component t = joined.get(i).text();
                if (!ctrl && "afterwear_integrity".equals(joined.get(i).ruleId())) t = withoutPercent(t);
                if (style.footer().durabilityLabel() && joined.get(i).payload() instanceof Payload.Durability) {
                    t = Component.translatable("statscope.durability.labelled", t);
                }
                c.append(Texts.recolor(t, style.hybridColors().status()));
                CompareResult.Mark mk = cmpAll ? markOf(joined.get(i)) : null;
                if (mk != null) c.append(Texts.glued(markText(mk)));
            }
            List<Cell> right = modName != null ? List.of(text(Texts.trimStart(modName.text()), sc)) : List.of();
            wrapped(List.of(), c, List.of(), align, 0, false, sc, right, out);
        }
        for (TooltipLine l : rest) {
            if (!l.isText()) {
                foreign(l, out);
                continue;
            }
            boolean hint = l.ruleId().startsWith(TextView.CONTROL_HINT_PREFIX);
            Component t = hint ? Texts.recolor(l.text(), style.hybridColors().status()) : l.text();
            wrapped(List.of(), Texts.trimStart(t), List.of(), accent(l) ? LEFT : align, 0, accent(l), hint || accent(l) ? small : 1F, out);
        }
        if (cmpAll) lostRows(SectionId.FOOTER, lostAlign(align), out);
        if (opt.keyHint != null && style.footer().keyHint()) {
            out.add(row(List.of(text(opt.keyHint, small)), align, 0, false));
        }
    }

    /** "Pristine (100%)" → "Pristine" (the mod's own translation, only the trailing percentage removed). */
    static Component withoutPercent(Component c) {
        String s = c.getString();
        String cut = s.replaceFirst("\\s*\\([^()]*%\\)\\s*$", "");
        if (cut.equals(s)) return c;
        return Component.literal(cut).withStyle(c.getStyle());
    }

    // ------------------------------------------------------------------------------------------------ line kinds

    /**
     * Icon in front of an attribute line: the fixed icon column (left-aligned sections), else the glyph inline (centered
     * lines would shift by the empty column).
     */
    private void iconPrefix(int icon, String align, List<Cell> prefix) {
        if (iconCol > 0 && LEFT.equals(align)) prefix.add(iconCell(icon));
        else if (icon >= 0) prefix.add(text(Component.empty().append(icon(icon)).append(" "), 1F));
    }

    /** Attribute line: [bullet] [icon column] value name [★]. */
    private void stat(TooltipLine l, @Nullable Component bullet, String align, List<Object> out) {
        boolean accent = accent(l);
        if (accent) {
            plain(l, LEFT, out);
            return;
        }
        List<Cell> prefix = new ArrayList<>();
        if (bullet != null) prefix.add(text(bullet, 1F));
        Component body;
        List<Cell> suffix = new ArrayList<>();
        int icon;
        if (l.payload() instanceof Payload.Stat s) {
            icon = s.icon();
            body = s.text();
            if (s.star()) suffix.add(text(star(), 1F));
        } else {
            Texts.IconSplit sp = Texts.splitIcon(l.text());
            icon = sp.icon();
            body = Texts.trimStart(sp.rest());
        }
        iconPrefix(icon, align, prefix);
        wrapped(prefix, body, suffix, align, 0, false, 1F, right(l), out);
    }

    private void paragraph(TooltipLine l, Payload.Paragraph p, String align, List<Object> out) {
        boolean accent = accent(l);
        String a = accent ? LEFT : align;
        switch (p.kind()) {
            case "effect", "resistance", "gem_effect" -> {
                String b = p.kind().equals("resistance") ? style.bullets().resistance()
                    : p.kind().equals("gem_effect") ? style.bullets().gemEffect() : style.bullets().effect();
                TextColor color = p.kind().equals("resistance") ? style.hybridColors().resistance() : style.hybridColors().effect();
                List<Cell> suffix = p.star() ? List.of(text(star(), 1F)) : List.of();
                List<Cell> prefix = b.isEmpty() ? List.of() : List.of(text(Component.literal(b).withStyle(Style.EMPTY.withColor(color)), 1F));
                wrapped(prefix, p.body(), suffix, a, 0, accent, 1F, right(l), out);
            }
            case "legendary_name" -> {
                List<Cell> cells = new ArrayList<>();
                cells.add(text(p.body(), 1F));
                if (p.star()) cells.add(text(star(), 1F));
                out.add(row(cells, a, 0, accent, right(l)));
            }
            case "legendary_text" -> {
                String b = style.legendary().bullet();
                List<Cell> prefix = b.isEmpty() ? List.of() : List.of(text(Component.literal(b).withStyle(Style.EMPTY.withColor(style.colors().legendaryName())), 1F));
                wrapped(prefix, p.body(), List.of(), a, 0, accent, accent && l.visibility() == Visibility.CTRL ? small : 1F, right(l), out);
            }
            case "set_active" -> {
                // no second arrow if the bonus text brings its own (icon packs write "▲+10%")
                String b = style.bullets().bonusActive();
                String t = p.body().getString().replaceAll("§.", "").replaceFirst("^\\(\\d+\\) ", "").stripLeading();
                boolean own = !b.isBlank() && (t.startsWith(b.strip()) || !t.isEmpty() && Glyphs.isIcon(t.codePointAt(0)));
                List<Cell> prefix = own || b.isEmpty() ? List.of()
                    : List.of(text(Component.literal(b).withStyle(Style.EMPTY.withColor(style.hybridColors().setActive())), 1F));
                wrapped(prefix, p.body(), List.of(), a, 0, accent, 1F, right(l), out);
            }
            case "set_piece", "set_piece_worn" -> wrapped(List.of(), p.body(), List.of(), a, 0, accent, small, out);
            case "note" -> wrapped(List.of(text(Component.literal(" "), 1F)), p.body(), List.of(), a, iconCol, accent, small, out);
            default -> wrapped(List.of(), p.body(), List.of(), a, 0, accent,
                accent && (l.visibility() == Visibility.CTRL || p.kind().equals("explanation")) ? small : 1F, right(l), out);
        }
    }

    /** Filled socket: [gem picture] gem name in the color of its purity (0.1.1; the values stand in the affix group). */
    private void gemRow(Payload.Gem gem, TooltipLine l, String align, List<Object> out) {
        List<Cell> prefix = new ArrayList<>();
        float s = style.sockets().gemScale();
        prefix.add(new Cell(null, gem.gem(), s, Math.round(16 * s) + 2, 0));
        wrapped(prefix, Texts.trimStart(gem.name()), List.of(), align, 0, false, 1F, right(l), out);
    }

    /**
     * Enchantment (phase 3.5): [icon column] name and level as the game writes them, the numbers small behind; a long
     * line wraps after the name. With the info key and a comparison: what the equipped item has ("equipped: Sharpness
     * V (+3 Attack Damage)", phase 5).
     */
    private void enchantRow(Payload.Enchant en, TooltipLine l, String align, List<Object> out) {
        List<Cell> prefix = new ArrayList<>();
        if (iconCol > 0 && LEFT.equals(align)) {
            // the same column width in every enchantment row: names line up (0.1.4)
            prefix.add(new Cell(en.icon() >= 0 ? icon(en.icon()) : null, null, 1F, enchantCol, 0));
        } else {
            iconPrefix(en.icon(), align, prefix);
        }
        List<Cell> right = right(l);
        int pw = 0, rw = rightWidth(right);
        for (Cell c : prefix) pw += c.width();
        if (en.value() == null) {
            wrapped(prefix, en.name(), List.of(), align, 0, false, 1F, right, out);
        } else {
            Cell value = text(Component.literal("  ").append(en.value()), small);
            int nameWidth = (int) Math.ceil(m.width(en.name()));
            if (pw + nameWidth + value.width() + rw + secIndent <= wrapAt) {
                List<Cell> cells = new ArrayList<>(prefix);
                cells.add(text(en.name(), 1F));
                cells.add(value);
                out.add(row(cells, align, 0, false, right));
            } else {
                wrapped(prefix, en.name(), List.of(), align, 0, false, 1F, right, out);
                wrapped(List.of(new Cell(null, null, 1F, pw, 0)), en.value(), List.of(), align, 0, false, small, out);
            }
        }
        CompareResult.Mark mk = opt.ctrl && cmpAll ? markOf(l) : null;
        if (mk != null && mk.equipped() != null) {
            wrapped(List.of(new Cell(null, null, 1F, pw, 0)), CompareText.equipped(mk.equipped(), dim()), List.of(), align, 0, false, small, out);
        }
    }

    /** "Astral Regalia ◆ ◆ ◇ ◇ 2/4"; with the comparison "2/4 → 3/4" when the swap changes the worn pieces. */
    private void setRow(Payload.SetBonus set, TooltipLine l, String align, List<Object> out) {
        MutableComponent c = Component.empty().append(set.name()).append(" ");
        MutableComponent pieces = Component.empty();
        for (int i = 0; i < set.total(); i++) {
            boolean worn = i < set.worn();
            pieces.append(Component.literal((worn ? style.bullets().setActive() : style.bullets().setInactive()) + " ")
                .withStyle(Style.EMPTY.withColor(worn ? style.hybridColors().legendaryText() : style.colors().dim())));
        }
        c.append(pieces).append(Component.literal(set.worn() + "/" + set.total()).withStyle(dim()));
        CompareResult.SetChange ch = cmpAll && l.ident() != null ? setChange(l.ident().key()) : null;
        if (ch != null) {
            TextColor col = ch.after() > ch.before() ? style.compare().better() : style.compare().worse();
            c.append(Component.literal(" → " + ch.after() + "/" + ch.total()).withStyle(Style.EMPTY.withColor(col)));
        }
        out.add(row(List.of(text(c, 1F)), align, 0, false));
    }

    /** Any other text line, wrapped; lines opened by a key are small with the gold bar. */
    private void plain(TooltipLine l, String align, List<Object> out) {
        if (!l.isText()) {
            foreign(l, out);
            return;
        }
        boolean accent = accent(l);
        Component t = accent ? Texts.trimStart(l.text()) : l.text();
        if (l.payload() instanceof Payload.Paragraph p && p.kind().equals("breakdown")) t = p.body(); // without the text view's "┇"
        // info lines (Ctrl) are small like the mockup; ability details (Alt) keep the normal size
        float scale = l.visibility() == Visibility.CTRL ? small : 1F;
        wrapped(List.of(), t, List.of(), accent ? LEFT : align, 0, accent, scale, accent ? List.of() : right(l), out);
    }

    /** "+3", "-46%", "−2": a signed value (a mod line), not an absolute one. */
    private static boolean signed(String v) {
        String s = v.strip();
        return !s.isEmpty() && (s.charAt(0) == '+' || s.charAt(0) == '-' || s.charAt(0) == '−');
    }

    private static void foreign(TooltipLine l, List<Object> out) {
        l.content().right().ifPresent(out::add);
    }

    // ------------------------------------------------------------------------------------------------ comparison

    @Nullable
    private CompareResult.Mark markOf(TooltipLine l) {
        if (cmp == null || !cmpAll && l.section() != SectionId.CORE) return null;
        return cmp.markOf(l);
    }

    /** "▲ 0.30" / "▼ 0.25" / "new" in the style's colors. */
    private Component markText(CompareResult.Mark mk) {
        return CompareText.mark(mk, style.compare());
    }

    /** A marker cell; "new" gets a thin frame if the style wants the badge. */
    private Cell markCell(CompareResult.Mark mk, float scale) {
        Component t = markText(mk);
        int w = (int) Math.ceil(m.width(t) * scale);
        if (mk.change() == CompareResult.Change.NEW && style.compare().newBadge()) {
            return new Cell(t, null, scale, w + 4, 0, 0xA0000000 | style.compare().added().getValue());
        }
        return new Cell(t, null, scale, w, 0);
    }

    /** Right-aligned marker of a line (small), or nothing. */
    private List<Cell> right(@Nullable TooltipLine l) {
        if (l == null) return List.of();
        CompareResult.Mark mk = markOf(l);
        return mk == null ? List.of() : List.of(markCell(mk, small));
    }

    private static int rightWidth(List<Cell> right) {
        if (right.isEmpty()) return 0;
        int w = RIGHT_GAP;
        for (Cell c : right) w += c.width();
        return w;
    }

    /**
     * Under the status line: "vs. equipped: Smoldering Aeternium Claymore" (small), the notes (other rings, a free
     * slot), in compact mode the summary; or "Nothing comparable equipped" dimmed.
     */
    private void compareHeader(String align, List<Object> out) {
        if (cv == null) return;
        TextColor dim = style.hybridColors().status();
        if (cv.result() == null || cv.partnerName() == null) {
            out.add(row(List.of(text(Component.translatable("statscope.compare.nothing").withStyle(Style.EMPTY.withColor(style.colors().dim())), small)),
                align, 0, false));
            return;
        }
        Component head = Component.translatable(cv.replaced() ? "statscope.compare.vs" : "statscope.compare.vs_free",
            Component.empty().append(cv.partnerName())).withStyle(Style.EMPTY.withColor(dim));
        wrapped(List.of(), head, List.of(), align, 0, false, small, out);
        for (Component n : cv.notes()) wrapped(List.of(), Component.empty().append(n).withStyle(Style.EMPTY.withColor(dim)), List.of(), align, 0, false, small, out);
        if (cv.mode() == CompareView.Mode.COMPACT || cv.result().isEmpty()) {
            wrapped(List.of(), CompareText.summary(cv.result(), style.compare(), dim(), false), List.of(), align, 0, false, small, out);
        }
    }

    /**
     * Lost entries of a section: collapsed into one small red line ("▼ lost: +20% Overheal", "▼ 2 effects lost: Loot
     * Piñata, Weakness"); with the info key every lost line in full.
     */
    /** Alignment of "lost" lines and the set swap: left, or like the section ({@code compare.align}, phase 5). */
    private String lostAlign(String sectionAlign) {
        return "section".equals(style.compare().align()) ? sectionAlign : LEFT;
    }

    private void lostRows(SectionId id, String align, List<Object> out) {
        if (cmp == null) return;
        List<CompareResult.Lost> lost = cmp.lost().get(id);
        if (lost == null || lost.isEmpty()) return;
        TextColor col = style.compare().lost();
        String down = style.compare().down();
        if (id == SectionId.SOCKETS) {
            // a gem the equipped item has and the hovered one not: "▼ Flawed Gem of the Samurai", like the set swap (0.1.1)
            List<CompareResult.Lost> rest = new ArrayList<>();
            for (CompareResult.Lost l : lost) {
                if (!(l.line().payload() instanceof Payload.Gem g)) {
                    rest.add(l);
                    continue;
                }
                MutableComponent c = Component.literal(down + (style.compare().glyphGap() ? " " : "")).withStyle(Style.EMPTY.withColor(style.compare().worse()));
                c.append(Texts.trimStart(g.name()));
                wrapped(List.of(), c, List.of(), align, 0, false, 1F, out);
            }
            if (rest.isEmpty()) return;
            lost = rest;
        }
        if (opt.ctrl) {
            out.add(row(List.of(text(Component.literal(down + " ").append(Component.translatable("statscope.compare.lost.title"))
                .withStyle(Style.EMPTY.withColor(col)), small)), align, 0, false));
            for (CompareResult.Lost l : lost) {
                Component full = l.line().payload() instanceof Payload.Stat s ? s.text() : l.line().payload() instanceof Payload.Paragraph p ? p.body()
                    : l.line().payload() instanceof Payload.Gem g ? g.bonus() : l.line().text() != null ? l.line().text() : l.name();
                if (l.detail() != null && l.detail().payload() instanceof Payload.Paragraph d) full = Component.empty().append(full).append(": ").append(d.body());
                wrapped(List.of(text(Component.literal("  "), small)), Texts.recolor(Component.empty().append(full), col), List.of(), align, 0, false, small, out);
            }
            return;
        }
        MutableComponent names = Component.empty();
        for (int i = 0; i < lost.size(); i++) {
            if (i > 0) names.append(", ");
            // only an icon in front goes; a later glyph is an enchantment's level badge and stays (phase 11)
            names.append(Texts.plainKeepGlyphs(Texts.stripLeadingIcon(lost.get(i).name().getString())));
        }
        Component line = lost.size() == 1
            ? Component.translatable("statscope.compare.lost.one", down, names)
            : Component.translatable("statscope.compare.lost.many." + id.id(), down, lost.size(), names);
        wrapped(List.of(), Component.empty().append(line).withStyle(Style.EMPTY.withColor(col)), List.of(), align, 0, false, small, out);
    }

    @Nullable
    private CompareResult.SetChange setChange(String key) {
        if (cmp == null) return null;
        for (CompareResult.SetChange s : cmp.sets()) if (s.key().equals(key)) return s;
        return null;
    }

    /**
     * The set of the equipped item that loses a piece: "▼ Astral Regalia 2/4 → 1/4" and the bonuses that stop working
     * (small, red). The hovered item's own set is shown in its set row ("2/4 → 3/4"), new bonuses get "new".
     */
    private void setChanges(String align, List<Object> out) {
        if (cmp == null) return;
        TextColor col = style.compare().lost();
        for (CompareResult.SetChange s : cmp.sets()) {
            if (s.ofHovered()) continue;
            Component head = Component.literal(style.compare().down() + " " + s.name().getString() + " " + s.before() + "/" + s.total()
                + " → " + s.after() + "/" + s.total()).withStyle(Style.EMPTY.withColor(col));
            out.add(row(List.of(text(head, small)), align, 0, false));
            for (TooltipLine b : s.lostBonus()) {
                Component body = b.payload() instanceof Payload.Paragraph p ? p.body() : b.text();
                if (body == null) continue;
                wrapped(List.of(text(Component.literal("  "), small)), Texts.recolor(Component.empty().append(body), col), List.of(), align, 0, false, small, out);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ debug key

    /** Under the section: "▸ affixes" and one small line per shown line (rule, file, ident, source), phase 5. */
    private void debugRows(SectionId id, List<TooltipLine> lines, List<Object> sec) {
        if (lines.isEmpty()) return;
        DebugInfo d = opt.debug();
        TextColor col = style.colors().debug(), dim = style.colors().hint();
        sec.add(row(List.of(text(DebugInfo.sectionHeader(id, col), small)), LEFT, 0, false));
        for (TooltipLine l : lines) {
            wrapped(List.of(text(Component.literal("  "), small)), DebugInfo.entry(l, d, col, dim), List.of(), LEFT, 0, false, small, sec);
        }
        // phase 6.5: where the rarity tier stands and why
        if (id == SectionId.TYPE && tierPlace != null) {
            wrapped(List.of(text(Component.literal("  "), small)), DebugInfo.tierPlace(tierPlace, col, dim), List.of(), LEFT, 0, false, small, sec);
        }
    }

    /** At the end: the dropped original lines with the reason. */
    private void debugDropped(TooltipModel model, List<Object> out) {
        DebugInfo d = opt.debug();
        TextColor col = style.colors().debug(), dim = style.colors().hint();
        List<Component> dropped = DebugInfo.dropped(model, d, col, dim);
        if (dropped.isEmpty()) return;
        separator(out);
        out.add(row(List.of(text(DebugInfo.droppedHeader(dropped.size(), col), small)), LEFT, 0, false));
        for (Component c : dropped) wrapped(List.of(text(Component.literal("  "), small)), c, List.of(), LEFT, 0, false, small, out);
    }

    // ------------------------------------------------------------------------------------------------ building blocks

    private boolean accent(TooltipLine l) {
        return l.visibility() == Visibility.ALT || l.visibility() == Visibility.CTRL;
    }

    private void wrapped(List<Cell> prefix, FormattedText body, List<Cell> suffix, String align, int indent, boolean accent, float scale,
                         List<Object> out) {
        wrapped(prefix, body, suffix, align, indent, accent, scale, List.of(), out);
    }

    /**
     * Rows for [prefix] body [suffix]: if it is wider than the wrap width, the body wraps and the following lines are
     * indented by the prefix width (hanging indent); the suffix goes behind the last line, the right-aligned cells
     * (comparison marker) on the first line.
     */
    private void wrapped(List<Cell> prefix, FormattedText body, List<Cell> suffix, String align, int indent, boolean accent, float scale,
                         List<Cell> right, List<Object> out) {
        int in = indent + secIndent + (accent ? style.layout().accentIndent() : 0);
        int pw = 0, sw = 0;
        for (Cell c : prefix) pw += c.width();
        for (Cell c : suffix) sw += c.width();
        int bodyWidth = (int) Math.ceil(m.width(body) * scale);
        int avail = wrapAt - in - pw - sw - rightWidth(right);
        if (bodyWidth <= avail || avail < 20) {
            List<Cell> cells = new ArrayList<>(prefix);
            FormattedText plain = Texts.restoreSpaces(body); // a glued marker keeps its protected space only for wrapping
            cells.add(new Cell(plain, null, scale, (int) Math.ceil(m.width(plain) * scale), 0));
            cells.addAll(suffix);
            out.add(row(cells, align, indent, accent, right));
            return;
        }
        wrappedAny = true;
        // right-aligned cells (comparison marker, the mod name in the Diablo footer) only take room on the first line
        int restAvail = avail + rightWidth(right);
        List<FormattedText> parts = wrapLines(body, Math.max(10, (int) Math.floor(avail / scale)), Math.max(10, (int) Math.floor(restAvail / scale)));
        for (int i = 0; i < parts.size(); i++) {
            List<Cell> cells = new ArrayList<>();
            if (i == 0) cells.addAll(prefix);
            else if (pw > 0) cells.add(new Cell(null, null, 1F, pw, 0));
            FormattedText part = Texts.restoreSpaces(parts.get(i));
            cells.add(new Cell(part, null, scale, (int) Math.ceil(m.width(part) * scale), 0));
            if (i == parts.size() - 1) cells.addAll(suffix);
            out.add(row(cells, align, indent, accent, i == 0 ? right : List.of()));
        }
    }

    /**
     * Lines of a text that is too wide: a line of parts ("2031 / 2031 · Pristine · ignores 66% durability damage") only
     * breaks at its separators and drops the separator at the end of a line (phase 6.5); everything else, and a single
     * part wider than the line, breaks at word boundaries but never inside […] or (…) (phase 5, HALT 1 c).
     */
    private List<FormattedText> wrapLines(FormattedText body, int firstWidth, int width) {
        Texts.Parts p = Texts.splitParts(body);
        if (p == null) return m.wrap(Texts.keepGroups(body), firstWidth);
        return Texts.wrapParts(p, firstWidth, width, m::width, (t, w) -> m.wrap(Texts.keepGroups(t), w));
    }

    private Row row(List<Cell> cells, String align, int indent, boolean accent) {
        return row(cells, align, indent, accent, List.of());
    }

    /**
     * Finishes a row: height from the biggest cell, baselines lined up, accent indent, the section indent; right cells
     * after a gap.
     */
    private Row row(List<Cell> cells, String align, int indent, boolean accent, List<Cell> right) {
        indent += secIndent;
        float maxScale = 0;
        float textH = 0;
        for (Cell c : cells) {
            if (c.text() != null) {
                maxScale = Math.max(maxScale, c.scale());
                textH = Math.max(textH, TEXT_HEIGHT * c.scale());
            } else if (c.item() != null) {
                textH = Math.max(textH, 16 * c.scale());
            }
        }
        for (Cell c : right) {
            if (c.text() != null) {
                maxScale = Math.max(maxScale, c.scale());
                textH = Math.max(textH, TEXT_HEIGHT * c.scale());
            }
        }
        if (textH == 0) textH = TEXT_HEIGHT;
        List<Cell> done = new ArrayList<>(cells.size());
        int width = indent + (accent ? style.layout().accentIndent() : 0);
        for (Cell c : cells) {
            done.add(placed(c, maxScale, textH));
            width += c.width();
        }
        List<Cell> doneRight = new ArrayList<>(right.size());
        for (Cell c : right) doneRight.add(placed(c, maxScale, textH));
        width += rightWidth(right);
        if (width > widestUnwrapped && !cells.isEmpty()) widestUnwrapped = Math.max(widestUnwrapped, width);
        int height = (int) Math.ceil(textH) + (lh - TEXT_HEIGHT);
        if (maxScale > 0 && maxScale < 1F) height = (int) Math.ceil(textH) + Math.max(1, Math.round((lh - TEXT_HEIGHT) * maxScale));
        int in = indent + (accent ? style.layout().accentIndent() : 0);
        return new Row(List.copyOf(done), align, in, accent, indent, argb(style.hybridColors().accent()), height, width, layout, List.copyOf(doneRight));
    }

    /** The cell with its y offset: smaller text on the baseline of bigger text, pictures centered. */
    private static Cell placed(Cell c, float maxScale, float textH) {
        int y;
        if (c.text() != null) y = Math.round((maxScale - c.scale()) * ASCENT);
        else if (c.item() != null) y = Math.round((textH - 16 * c.scale()) / 2F) - 1;
        else y = 0;
        return new Cell(c.text(), c.item(), c.scale(), c.width(), y, c.box());
    }

    private Cell text(FormattedText t, float scale) {
        return new Cell(t, null, scale, (int) Math.ceil(m.width(t) * scale), 0);
    }

    /** Fixed icon column: the glyph if there is one, otherwise empty space of the same width. */
    private Cell iconCell(int icon) {
        if (icon < 0) return new Cell(null, null, 1F, iconCol, 0);
        Component g = icon(icon);
        return new Cell(g, null, 1F, Math.max(iconCol, m.width(g) + 1), 0);
    }

    private static Component icon(int cp) {
        return Component.literal(Glyphs.toString(cp)).withStyle(ChatFormatting.WHITE);
    }

    private Component star() {
        return Component.literal(" " + style.bullets().star()).withStyle(Style.EMPTY.withColor(style.hybridColors().star()));
    }

    private Style dim() {
        return Style.EMPTY.withColor(style.hybridColors().status());
    }

    private void separator(List<Object> out) {
        int color = argb(style.hybridColors().separator());
        switch (style.separators().betweenGroups()) {
            case "none" -> {
            }
            case "blank" -> out.add(new HybridElement.Spacer(lh / 2, layout));
            case "line" -> out.add(new HybridElement.Separator(null, 0, 1F, color, 5, layout));
            default -> {
                Component g = Component.literal(style.separators().glyph()).withStyle(Style.EMPTY.withColor(style.hybridColors().separator()));
                float s = style.layout().snap(0.75F, opt.guiScale());
                out.add(new HybridElement.Separator(g, (int) Math.ceil(m.width(g) * s), s, color, 6, layout));
            }
        }
    }

    /** Fill color by Afterwear state (key of its line), else by the share of durability (same thresholds). */
    private int barColor(@Nullable String integrityKey, float fill) {
        StyleDef.BarColors c = style.footer().barColors();
        TextColor col;
        if (integrityKey != null && integrityKey.endsWith(".pristine")) col = c.pristine();
        else if (integrityKey != null && integrityKey.endsWith(".worn")) col = c.worn();
        else if (integrityKey != null && integrityKey.endsWith(".damaged")) col = c.damaged();
        else if (integrityKey != null && integrityKey.endsWith(".broken")) col = c.broken();
        else col = fill >= 0.75F ? c.pristine() : fill >= 0.25F ? c.worn() : fill > 0F ? c.damaged() : c.broken();
        return argb(col);
    }

    private static boolean isRed(Component c) {
        TextColor red = TextColor.fromLegacyFormat(ChatFormatting.RED);
        return Keys.anyStyle(c, s -> red.equals(s.getColor()));
    }

    private static int argb(TextColor c) {
        return 0xFF000000 | c.getValue();
    }
}
