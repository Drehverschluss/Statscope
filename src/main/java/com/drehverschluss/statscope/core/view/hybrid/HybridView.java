package com.drehverschluss.statscope.core.view.hybrid;

import com.drehverschluss.statscope.core.classify.Keys;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.text.Glyphs;
import com.drehverschluss.statscope.core.text.Texts;
import com.drehverschluss.statscope.core.view.TextView;
import com.drehverschluss.statscope.core.view.hybrid.HybridElement.Cell;
import com.drehverschluss.statscope.core.view.hybrid.HybridElement.Row;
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
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.jetbrains.annotations.Nullable;

/**
 * The drawn "Hybrid" view (phase 3, mockups section 1 and 2): centered type and status line, a big core stat with the
 * other core stats in a small line below, separators only between groups of sections, an icon column for attribute
 * lines, compact socket and set lines, a footer with durability bar, and lines opened by Alt/Ctrl marked with a gold bar.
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

    /**
     * Options of one build.
     *
     * @param keyHint     footer line with the key hint, or null
     * @param headerWidth width of the title line including the indent of the tooltip renderer (Tooltip Overhaul's icon)
     */
    public record Options(boolean alt, boolean ctrl, @Nullable Component keyHint, int headerWidth, double guiScale) {}

    /** Result: the elements (without index 0) and their shared layout. */
    public record Result(List<Either<FormattedText, TooltipComponent>> elements, HybridLayout layout) {}

    private final StyleDef style;
    private final Options opt;
    private final Measure m;
    private final HybridLayout layout = new HybridLayout();
    private final int lh;
    private final float small;
    private final int iconCol;
    /** Wrap width of this pass (second pass: the width of the widest row that does not wrap). */
    private int wrapAt;
    private boolean wrappedAny;
    private int widestUnwrapped;

    private HybridView(StyleDef style, Options opt, Measure m) {
        this.style = style;
        this.opt = opt;
        this.m = m;
        this.lh = style.layout().lineHeight();
        this.small = style.layout().snap(style.layout().smallScale(), opt.guiScale());
        this.iconCol = style.layout().iconColumn();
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
        Map<SectionId, List<TooltipLine>> all = new EnumMap<>(SectionId.class);
        Map<SectionId, List<TooltipLine>> shown = new EnumMap<>(SectionId.class);
        for (TooltipLine l : model.lines()) {
            if (l.drop() != null) continue;
            if (!style.footer().controlHints() && l.ruleId().startsWith(TextView.CONTROL_HINT_PREFIX)) continue;
            all.computeIfAbsent(l.section(), k -> new ArrayList<>()).add(l);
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

        List<Object> out = new ArrayList<>();
        int lastGroup = Integer.MIN_VALUE;
        for (StyleDef.SectionStyle ss : style.orderedSections()) {
            if (!ss.visible()) continue;
            List<TooltipLine> lines = shown.getOrDefault(ss.id(), List.of());
            List<Object> sec = new ArrayList<>();
            boolean center = ss.align() == StyleDef.Align.CENTER;
            switch (ss.id()) {
                case TYPE -> type(lines, center, sec);
                case CORE -> core(lines, center, sec);
                case FOOTER -> footer(lines, sec);
                default -> generic(ss.id(), lines, center, sec);
            }
            if (sec.isEmpty()) continue;
            int group = style.groupOf(ss.id());
            if (lastGroup != Integer.MIN_VALUE) {
                if (group != lastGroup) separator(out);
                else if (style.layout().sectionGap() > 0) out.add(new HybridElement.Spacer(style.layout().sectionGap(), layout));
            }
            lastGroup = group;
            out.addAll(sec);
        }

        int width = Math.max(opt.headerWidth, style.layout().minWidth());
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

    private void type(List<TooltipLine> lines, boolean center, List<Object> out) {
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
        String align = center ? CENTER : LEFT;
        if (head != null || !joins.isEmpty()) {
            List<Cell> cells = new ArrayList<>();
            if (head != null) {
                Payload.Type t = (Payload.Type) head.payload();
                cells.add(text(t.main(), 1F));
                if (t.stars() != null) cells.add(text(Component.literal(" ").append(t.stars()), 1F));
            }
            for (TooltipLine j : joins) {
                cells.add(text(Component.literal(cells.isEmpty() ? "" : " · ").withStyle(dim()), 1F));
                cells.add(text(Texts.recolor(j.text(), style.hybridColors().status()), 1F));
            }
            out.add(row(cells, align, 0, false));
        }
        boolean factorPlaced = false;
        if (!status.isEmpty()) {
            MutableComponent c = Component.empty();
            for (int i = 0; i < status.size(); i++) {
                if (i > 0) c.append(Component.literal(" · ").withStyle(dim()));
                c.append(Texts.recolor(status.get(i).text(), style.hybridColors().status()));
                // info key: the power level factor right behind the power level ("Power Level: 9 ×1.76")
                if (factor != null && "dungeon_difficulty_power_level".equals(status.get(i).ruleId())) {
                    c.append(Component.literal(" ").append(factor).withStyle(Style.EMPTY.withColor(style.hybridColors().accent())));
                    factorPlaced = true;
                }
            }
            out.add(row(List.of(text(c, small)), align, 0, false));
        }
        if (factor != null && !factorPlaced) {
            out.add(row(List.of(text(Component.empty().append(factor).withStyle(Style.EMPTY.withColor(style.hybridColors().accent())), small)), align, 0, false));
        }
        for (TooltipLine l : rest) plain(l, accent(l) ? LEFT : align, out);
    }

    private void core(List<TooltipLine> lines, boolean center, List<Object> out) {
        String align = center ? CENTER : LEFT;
        List<TooltipLine> main = new ArrayList<>(), extra = new ArrayList<>();
        for (TooltipLine l : lines) (accent(l) ? extra : main).add(l);
        boolean large = "large".equals(style.coreStats().display());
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
                }
                if (any) out.add(row(List.of(text(c, small)), align, 0, false));
            }
        } else {
            for (TooltipLine l : main) stat(l, null, out);
        }
        for (TooltipLine l : extra) plain(l, LEFT, out);
    }

    private void generic(SectionId id, List<TooltipLine> lines, boolean center, List<Object> out) {
        String align = center ? CENTER : LEFT;
        boolean inline = "line".equals(style.legendary().display());
        for (int i = 0; i < lines.size(); i++) {
            TooltipLine l = lines.get(i);
            if (!l.isText()) {
                foreign(l, out);
                continue;
            }
            Payload p = l.payload();
            // legendary "line": "Cleaving · Attacks have a 50% chance …" in one wrapped paragraph
            if (inline && p instanceof Payload.Paragraph name && name.kind().equals("legendary_name") && i + 1 < lines.size()
                && lines.get(i + 1).payload() instanceof Payload.Paragraph text && text.kind().equals("legendary_text") && !accent(lines.get(i + 1))) {
                MutableComponent c = Component.empty().append(name.body());
                if (name.star()) c.append(star());
                c.append(Component.literal(" · ").withStyle(dim())).append(text.body());
                wrapped(List.of(), c, List.of(), LEFT, 0, false, 1F, out);
                i++;
                continue;
            }
            if (p instanceof Payload.Stat) {
                String bullet = id == SectionId.AFFIXES ? style.bullets().affix() : style.bullets().base();
                stat(l, bullet.isEmpty() ? null : Component.literal(bullet).withStyle(Style.EMPTY.withColor(style.colors().affix())), out);
            } else if (p instanceof Payload.Paragraph para) {
                paragraph(l, para, out);
            } else if (p instanceof Payload.Gem gem) {
                gemRow(gem, out);
            } else if (p instanceof Payload.SetBonus set) {
                setRow(set, out);
            } else if (p instanceof Payload.Enchant en) {
                enchantRow(en, out);
            } else if (id == SectionId.BASE && !accent(l)) {
                stat(l, null, out);
            } else if (id == SectionId.ENCHANTMENTS && "enchantment".equals(l.ruleId()) && !isRed(l.text())) {
                wrapped(List.of(), Texts.recolor(l.text(), style.hybridColors().enchantment()), List.of(), align, 0, false, 1F, out);
            } else {
                plain(l, accent(l) ? LEFT : align, out);
            }
        }
    }

    private void footer(List<TooltipLine> lines, List<Object> out) {
        List<String> join = style.footer().joinRules();
        Payload.Durability dur = null;
        String integrityKey = null;
        List<TooltipLine> joined = new ArrayList<>(), rest = new ArrayList<>();
        for (TooltipLine l : lines) {
            if (l.payload() instanceof Payload.Durability d) dur = d;
            if ("afterwear_integrity".equals(l.ruleId()) && l.isText()) integrityKey = Keys.outerKey(l.text());
            if (l.isText() && !accent(l) && join.contains(l.ruleId())) joined.add(l);
            else rest.add(l);
        }
        // Afterwear: only the state ("Pristine"); the integrity in percent only with the info key
        boolean ctrl = opt.ctrl;
        if (dur != null && style.footer().durabilityBar() && dur.max() > 0) {
            float fill = Math.max(0F, Math.min(1F, dur.current() / (float) dur.max()));
            out.add(new HybridElement.Bar(fill, barColor(integrityKey, fill), argb(style.footer().barColors().background()), 2, 4, layout));
        }
        if (!joined.isEmpty()) {
            MutableComponent c = Component.empty();
            for (int i = 0; i < joined.size(); i++) {
                if (i > 0) c.append(Component.literal(" · ").withStyle(dim()));
                Component t = joined.get(i).text();
                if (!ctrl && "afterwear_integrity".equals(joined.get(i).ruleId())) t = withoutPercent(t);
                c.append(Texts.recolor(t, style.hybridColors().status()));
            }
            wrapped(List.of(), c, List.of(), LEFT, 0, false, small, out);
        }
        for (TooltipLine l : rest) {
            if (!l.isText()) {
                foreign(l, out);
                continue;
            }
            boolean hint = l.ruleId().startsWith(TextView.CONTROL_HINT_PREFIX);
            Component t = hint ? Texts.recolor(l.text(), style.hybridColors().status()) : l.text();
            wrapped(List.of(), Texts.trimStart(t), List.of(), LEFT, 0, accent(l), hint || accent(l) ? small : 1F, out);
        }
        if (opt.keyHint != null && style.footer().keyHint()) {
            out.add(row(List.of(text(opt.keyHint, small)), LEFT, 0, false));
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

    /** Attribute line: [bullet] [icon column] value name [★]. */
    private void stat(TooltipLine l, @Nullable Component bullet, List<Object> out) {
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
        if (iconCol > 0) prefix.add(iconCell(icon));
        else if (icon >= 0) prefix.add(text(Component.empty().append(icon(icon)).append(" "), 1F));
        wrapped(prefix, body, suffix, LEFT, 0, false, 1F, out);
    }

    private void paragraph(TooltipLine l, Payload.Paragraph p, List<Object> out) {
        boolean accent = accent(l);
        switch (p.kind()) {
            case "effect", "resistance" -> {
                String b = p.kind().equals("resistance") ? style.bullets().resistance() : style.bullets().effect();
                TextColor color = p.kind().equals("resistance") ? style.hybridColors().resistance() : style.hybridColors().effect();
                List<Cell> suffix = p.star() ? List.of(text(star(), 1F)) : List.of();
                wrapped(List.of(text(Component.literal(b).withStyle(Style.EMPTY.withColor(color)), 1F)), p.body(), suffix, LEFT, 0, accent, 1F, out);
            }
            case "legendary_name" -> {
                List<Cell> cells = new ArrayList<>();
                cells.add(text(p.body(), 1F));
                if (p.star()) cells.add(text(star(), 1F));
                out.add(row(cells, LEFT, 0, accent));
            }
            case "set_active" -> {
                // no second arrow if the bonus text brings its own (icon packs write "▲+10%")
                String b = style.bullets().bonusActive();
                String t = p.body().getString().replaceAll("§.", "").replaceFirst("^\\(\\d+\\) ", "").stripLeading();
                boolean own = !b.isBlank() && (t.startsWith(b.strip()) || !t.isEmpty() && Glyphs.isIcon(t.codePointAt(0)));
                List<Cell> prefix = own || b.isEmpty() ? List.of()
                    : List.of(text(Component.literal(b).withStyle(Style.EMPTY.withColor(style.hybridColors().setActive())), 1F));
                wrapped(prefix, p.body(), List.of(), LEFT, 0, accent, 1F, out);
            }
            case "set_piece", "set_piece_worn" -> wrapped(List.of(), p.body(), List.of(), LEFT, 0, accent, small, out);
            case "note" -> wrapped(List.of(text(Component.literal(" "), 1F)), p.body(), List.of(), LEFT, iconCol, accent, small, out);
            default -> wrapped(List.of(), p.body(), List.of(), LEFT, 0, accent,
                accent && (l.visibility() == Visibility.CTRL || p.kind().equals("explanation")) ? small : 1F, out);
        }
    }

    /** Filled socket: [gem picture] [icon column] bonus. */
    private void gemRow(Payload.Gem gem, List<Object> out) {
        List<Cell> prefix = new ArrayList<>();
        float s = style.sockets().gemScale();
        prefix.add(new Cell(null, gem.gem(), s, Math.round(16 * s) + 2, 0));
        Texts.IconSplit sp = Texts.splitIcon(gem.bonus());
        if (iconCol > 0) prefix.add(iconCell(sp.icon()));
        wrapped(prefix, Texts.trimStart(sp.rest()), List.of(), LEFT, 0, false, 1F, out);
    }

    /**
     * Enchantment (phase 3.5): [icon column] name and level as the game writes them, the numbers small behind; a long
     * line wraps after the name.
     */
    private void enchantRow(Payload.Enchant en, List<Object> out) {
        List<Cell> prefix = new ArrayList<>();
        if (iconCol > 0) prefix.add(iconCell(en.icon()));
        else if (en.icon() >= 0) prefix.add(text(Component.empty().append(icon(en.icon())).append(" "), 1F));
        if (en.value() == null) {
            wrapped(prefix, en.name(), List.of(), LEFT, 0, false, 1F, out);
            return;
        }
        Cell value = text(Component.literal("  ").append(en.value()), small);
        int pw = 0;
        for (Cell c : prefix) pw += c.width();
        int nameWidth = (int) Math.ceil(m.width(en.name()));
        if (pw + nameWidth + value.width() <= wrapAt) {
            List<Cell> cells = new ArrayList<>(prefix);
            cells.add(text(en.name(), 1F));
            cells.add(value);
            out.add(row(cells, LEFT, 0, false));
        } else {
            wrapped(prefix, en.name(), List.of(), LEFT, 0, false, 1F, out);
            wrapped(List.of(new Cell(null, null, 1F, pw, 0)), en.value(), List.of(), LEFT, 0, false, small, out);
        }
    }

    /** "Astral Regalia ◆ ◆ ◇ ◇ 2/4". */
    private void setRow(Payload.SetBonus set, List<Object> out) {
        MutableComponent c = Component.empty().append(set.name()).append(" ");
        MutableComponent pieces = Component.empty();
        for (int i = 0; i < set.total(); i++) {
            boolean worn = i < set.worn();
            pieces.append(Component.literal((worn ? style.bullets().setActive() : style.bullets().setInactive()) + " ")
                .withStyle(Style.EMPTY.withColor(worn ? style.hybridColors().legendaryText() : style.colors().dim())));
        }
        c.append(pieces).append(Component.literal(set.worn() + "/" + set.total()).withStyle(dim()));
        out.add(row(List.of(text(c, 1F)), LEFT, 0, false));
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
        wrapped(List.of(), t, List.of(), accent ? LEFT : align, 0, accent, scale, out);
    }

    private static void foreign(TooltipLine l, List<Object> out) {
        l.content().right().ifPresent(out::add);
    }

    // ------------------------------------------------------------------------------------------------ building blocks

    private boolean accent(TooltipLine l) {
        return l.visibility() == Visibility.ALT || l.visibility() == Visibility.CTRL;
    }

    /**
     * Rows for [prefix] body [suffix]: if it is wider than the wrap width, the body wraps and the following lines are
     * indented by the prefix width (hanging indent); the suffix goes behind the last line.
     */
    private void wrapped(List<Cell> prefix, FormattedText body, List<Cell> suffix, String align, int indent, boolean accent, float scale,
                         List<Object> out) {
        int in = indent + (accent ? style.layout().accentIndent() : 0);
        int pw = 0, sw = 0;
        for (Cell c : prefix) pw += c.width();
        for (Cell c : suffix) sw += c.width();
        int bodyWidth = (int) Math.ceil(m.width(body) * scale);
        int avail = wrapAt - in - pw - sw;
        if (bodyWidth <= avail || avail < 20) {
            List<Cell> cells = new ArrayList<>(prefix);
            cells.add(new Cell(body, null, scale, bodyWidth, 0));
            cells.addAll(suffix);
            out.add(row(cells, align, indent, accent));
            return;
        }
        wrappedAny = true;
        List<FormattedText> parts = m.wrap(body, Math.max(10, (int) Math.floor(avail / scale)));
        for (int i = 0; i < parts.size(); i++) {
            List<Cell> cells = new ArrayList<>();
            if (i == 0) cells.addAll(prefix);
            else if (pw > 0) cells.add(new Cell(null, null, 1F, pw, 0));
            FormattedText part = parts.get(i);
            cells.add(new Cell(part, null, scale, (int) Math.ceil(m.width(part) * scale), 0));
            if (i == parts.size() - 1) cells.addAll(suffix);
            out.add(row(cells, align, indent, accent));
        }
    }


    /** Finishes a row: height from the biggest cell, baselines lined up, accent indent. */
    private Row row(List<Cell> cells, String align, int indent, boolean accent) {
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
        if (textH == 0) textH = TEXT_HEIGHT;
        List<Cell> done = new ArrayList<>(cells.size());
        int width = indent + (accent ? style.layout().accentIndent() : 0);
        for (Cell c : cells) {
            int y;
            if (c.text() != null) y = Math.round((maxScale - c.scale()) * ASCENT);
            else if (c.item() != null) y = Math.round((textH - 16 * c.scale()) / 2F) - 1;
            else y = 0;
            done.add(new Cell(c.text(), c.item(), c.scale(), c.width(), y));
            width += c.width();
        }
        if (width > widestUnwrapped && !cells.isEmpty()) widestUnwrapped = Math.max(widestUnwrapped, width);
        int height = (int) Math.ceil(textH) + (lh - TEXT_HEIGHT);
        if (maxScale > 0 && maxScale < 1F) height = (int) Math.ceil(textH) + Math.max(1, Math.round((lh - TEXT_HEIGHT) * maxScale));
        int in = indent + (accent ? style.layout().accentIndent() : 0);
        return new Row(List.copyOf(done), align, in, accent, indent, argb(style.hybridColors().accent()), height, width, layout);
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
