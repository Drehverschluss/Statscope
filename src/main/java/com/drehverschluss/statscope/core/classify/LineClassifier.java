package com.drehverschluss.statscope.core.classify;

import com.drehverschluss.statscope.core.model.DropReason;
import com.drehverschluss.statscope.core.model.Origin;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.rules.LineRule;
import com.drehverschluss.statscope.core.rules.RuleSet;
import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.jetbrains.annotations.Nullable;

/**
 * Assigns every original tooltip element to a section. Order of recognition: key and class rules → block of the
 * previous recognized line → style rules → "Other" (original order). Data lines are built elsewhere; text lines whose
 * rule names an active data source ({@code replaced_by}) are dropped as replaced.
 */
public final class LineClassifier {
    /**
     * Assignment of one original element.
     *
     * @param index position in the list that was classified
     * @param drop  non-null if the element is not shown
     */
    public record Assignment(int index, SectionId section, Origin origin, String ruleId, String source, Visibility visibility,
                             boolean join, int order, @Nullable DropReason drop) {}

    /** Input of one classification. */
    public record Context(String template, Set<String> activeSources) {}

    private record Candidate(LineRule rule, int stage, int fileOrder) {}

    private record OpenBlock(LineRule rule, SectionId section, Visibility visibility, Visibility keyedVisibility, boolean replaced) {}

    private final RuleSet rules;

    public LineClassifier(RuleSet rules) {
        this.rules = rules;
    }

    public List<Assignment> classify(List<Either<FormattedText, TooltipComponent>> elements, Context ctx) {
        List<Assignment> out = new ArrayList<>(elements.size());
        OpenBlock block = null;
        for (int i = 0; i < elements.size(); i++) {
            Either<FormattedText, TooltipComponent> e = elements.get(i);
            FormattedText text = e.left().orElse(null);
            TooltipComponent comp = e.right().orElse(null);
            if (text != null && text.getString().isBlank()) {
                block = null;
                out.add(new Assignment(i, SectionId.OTHER, Origin.UNKNOWN, "blank", "?", Visibility.ALWAYS, false, 0, DropReason.BLANK));
                continue;
            }
            LineRule rule = text != null ? bestKeyRule(text) : bestClassRule(comp);
            if (rule != null) {
                Assignment a = apply(i, rule, Origin.KEY, ctx);
                out.add(a);
                block = rule.block().isPresent() && text != null
                    ? openBlock(rule, a)
                    : null;
                continue;
            }
            // a line matched by its style (mod name, item id, Better Advanced Tooltips) ends an open block (phase 6: Spell
            // Engine's blocks took the mod name with them)
            LineRule styleEnd = block != null && text != null ? bestStyleRule(text) : null;
            if (styleEnd != null) {
                block = null;
                out.add(apply(i, styleEnd, Origin.STYLE, ctx));
                continue;
            }
            if (block != null && text != null) {
                Visibility vis = Keys.allKeys(text).isEmpty() ? block.visibility : block.keyedVisibility;
                out.add(new Assignment(i, block.section, Origin.BLOCK, block.rule.id() + "/block", block.rule.sourceOr("?"), vis,
                    false, block.rule.order(), block.replaced ? DropReason.REPLACED : null));
                continue;
            }
            block = null;
            LineRule style = text != null ? bestStyleRule(text) : null;
            if (style != null) {
                out.add(apply(i, style, Origin.STYLE, ctx));
            } else {
                out.add(new Assignment(i, SectionId.OTHER, Origin.UNKNOWN, "other", "?", Visibility.ALWAYS, false, 0, null));
            }
        }
        return out;
    }

    private static OpenBlock openBlock(LineRule rule, Assignment a) {
        LineRule.Block b = rule.block().orElseThrow();
        Visibility vis = b.visibility().orElse(a.visibility());
        return new OpenBlock(rule, b.section().orElse(a.section()), vis, b.keyedVisibility().orElse(vis), a.drop() == DropReason.REPLACED);
    }

    private Assignment apply(int i, LineRule r, Origin origin, Context ctx) {
        SectionId section = r.sectionFor(ctx.template());
        if (section == null) section = SectionId.OTHER;
        DropReason drop = null;
        if (r.drop()) drop = DropReason.DROPPED;
        else if (r.replacedBy().isPresent() && ctx.activeSources().contains(r.replacedBy().get())) drop = DropReason.REPLACED;
        return new Assignment(i, section, origin, r.id(), r.sourceOr("?"), r.visibility(), r.join(), r.order(), drop);
    }

    // ------------------------------------------------------------------------------------------------ matching

    @Nullable
    public LineRule bestKeyRule(FormattedText text) {
        String outer = Keys.outerKey(text);
        List<String> all = null;
        Candidate best = null;
        List<LineRule> list = rules.lineRules();
        for (int n = 0; n < list.size(); n++) {
            LineRule r = list.get(n);
            LineRule.Match m = r.match();
            if (!m.hasKeyCondition() || !m.outerMatches(outer)) continue;
            int stage = -1;
            boolean plainKeys = m.key().isPresent() || m.keyPrefix().isPresent() || m.keyPattern().isPresent();
            if (!plainKeys) {
                stage = 0; // only the outer key condition
            } else if (m.scope() != LineRule.Scope.TREE && outer != null && m.keyMatches(outer)) {
                stage = 0;
            } else if (m.scope() != LineRule.Scope.OUTER) {
                if (all == null) all = Keys.allKeys(text);
                for (String k : all) {
                    if (m.keyMatches(k)) {
                        stage = 1;
                        break;
                    }
                }
            }
            if (stage < 0 || !extraConditions(m, text)) continue;
            Candidate c = new Candidate(r, stage, n);
            if (best == null || better(c, best)) best = c;
        }
        return best == null ? null : best.rule;
    }

    @Nullable
    public LineRule bestClassRule(@Nullable TooltipComponent comp) {
        if (comp == null) return null;
        String cls = comp.getClass().getName();
        LineRule best = null;
        for (LineRule r : rules.lineRules()) {
            if (r.match().componentClass().isPresent() && r.match().componentClass().get().equals(cls)
                && (best == null || r.priority() > best.priority())) best = r;
        }
        return best;
    }

    @Nullable
    public LineRule bestStyleRule(FormattedText text) {
        LineRule best = null;
        for (LineRule r : rules.styleRules()) {
            if (extraConditions(r.match(), text) && (best == null || r.priority() > best.priority())) best = r;
        }
        return best;
    }

    private static boolean better(Candidate a, Candidate b) {
        if (a.rule.priority() != b.rule.priority()) return a.rule.priority() > b.rule.priority();
        if (a.stage != b.stage) return a.stage < b.stage;
        return a.fileOrder < b.fileOrder;
    }

    /** Style and literal conditions (also used alone by style rules). */
    private static boolean extraConditions(LineRule.Match m, FormattedText text) {
        if (m.literalPattern().isPresent() && !m.literalPattern().get().matcher(text.getString()).find()) return false;
        if (m.style().isPresent()) {
            LineRule.StyleMatch sm = m.style().get();
            return Keys.anyStyle(text, s -> styleMatches(sm, s));
        }
        return true;
    }

    private static boolean styleMatches(LineRule.StyleMatch sm, Style s) {
        if (sm.color().isPresent() && !sm.color().get().equals(s.getColor())) return false;
        if (sm.font().isPresent() && !sm.font().get().equals(s.getFont())) return false;
        if (sm.bold().isPresent() && sm.bold().get() != s.isBold()) return false;
        return sm.italic().isEmpty() || sm.italic().get() == s.isItalic();
    }
}
