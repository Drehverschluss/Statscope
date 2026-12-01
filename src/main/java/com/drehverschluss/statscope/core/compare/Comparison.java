package com.drehverschluss.statscope.core.compare;

import com.drehverschluss.statscope.core.compare.CompareResult.Change;
import com.drehverschluss.statscope.core.compare.CompareResult.Lost;
import com.drehverschluss.statscope.core.compare.CompareResult.Mark;
import com.drehverschluss.statscope.core.compare.CompareResult.SetChange;
import com.drehverschluss.statscope.core.compare.CompareRules.Polarity;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.model.Visibility;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jetbrains.annotations.Nullable;

/**
 * Compares the Statscope models of two items (phase 4, concept 6): the hovered item against the equipped one, from the
 * data behind the lines (their {@link TooltipLine.Ident}), not from the text.
 * <ul>
 * <li>Values (core, base, stat affixes, gems, the durability bonus, the power level): difference of the shown number,
 *     in its precision; percent values in points ("+70%" against "+32%" → 38). Better or worse by the polarity of the
 *     attribute; numbers of affixes, gems and the durability bonus count as better when higher.</li>
 * <li>Effects, resistances and legendary powers by affix id: the numbers of the same affix if both texts read the same
 *     apart from the numbers ("55% chance" against "50% chance" → 5%), else only new or lost.</li>
 * <li>Enchantments by id: the level ("Sharpness V ▲ 2"); with the info key, when the line shows its numbers, the
 *     number (0.1.1, concept 15.8); curses count as better when lower.</li>
 * <li>Spells by id: new or lost.</li>
 * <li>Sets: Spell Engine counts only worn pieces, so the swap is worked out here: the hovered item's set gains a piece
 *     (unless the replaced item is from the same set), the replaced item's set loses one.</li>
 * </ul>
 * Stat affixes match by affix id first, then by attribute. Lost entries only count when the hovered item replaces the
 * equipped one (a ring into a free slot replaces nothing).
 */
public final class Comparison {
    private Comparison() {}

    /**
     * @param replaces the hovered item would take the equipped item's place
     * @param polarity polarity of an attribute id (rule files first, then the attribute's sentiment)
     */
    public static CompareResult compare(TooltipModel hovered, TooltipModel equipped, boolean replaces, Function<String, Polarity> polarity) {
        Map<String, TooltipLine> h = comparable(hovered), e = comparable(equipped);
        Map<String, Mark> marks = new LinkedHashMap<>();
        Map<String, TooltipLine> unmatchedE = new LinkedHashMap<>(e);
        List<TooltipLine> unmatchedH = new ArrayList<>();
        Map<String, TooltipLine> hText = texts(hovered), eText = texts(equipped);
        // pass 1: same key
        for (Map.Entry<String, TooltipLine> en : h.entrySet()) {
            TooltipLine other = unmatchedE.remove(en.getKey());
            if (other == null) {
                unmatchedH.add(en.getValue());
                continue;
            }
            Mark m = mark(en.getKey(), en.getValue(), other, hText, eText, polarity);
            if (m != null) marks.put(en.getKey(), m);
        }
        // pass 2: looser key (stat affixes of another affix id with the same attribute)
        for (java.util.Iterator<TooltipLine> it = unmatchedH.iterator(); it.hasNext(); ) {
            TooltipLine hl = it.next();
            String alt = hl.ident().alt();
            if (alt == null) continue;
            String found = null;
            for (Map.Entry<String, TooltipLine> en : unmatchedE.entrySet()) {
                if (alt.equals(en.getValue().ident().alt())) {
                    found = en.getKey();
                    break;
                }
            }
            if (found == null) continue;
            TooltipLine el = unmatchedE.remove(found);
            it.remove();
            Mark m = mark(hl.ident().key(), hl, el, hText, eText, polarity);
            if (m != null) marks.put(hl.ident().key(), m);
        }
        int added = 0;
        for (TooltipLine hl : unmatchedH) {
            if (!countsAsEntry(hl.ident().key())) continue;
            // a new gem gets an arrow like a new set piece (0.1.1, concept 15.11); its values compare in the affix group
            marks.put(hl.ident().key(), hl.ident().key().startsWith("gem:") ? new Mark(Change.BETTER, "", true) : new Mark(Change.NEW, null, true));
            added++;
        }
        Map<SectionId, List<Lost>> lost = new EnumMap<>(SectionId.class);
        int removed = 0;
        if (replaces) {
            for (TooltipLine el : unmatchedE.values()) {
                if (!countsAsEntry(el.ident().key())) continue;
                Component name = el.ident().name() != null ? el.ident().name() : el.text() != null ? el.text() : Component.literal(el.plain());
                lost.computeIfAbsent(el.section(), k -> new ArrayList<>()).add(new Lost(el.section(), name, el, eText.get(el.ident().key())));
                removed++;
            }
        }
        powerLevel(hovered, equipped, marks);
        List<SetChange> sets = sets(hovered, equipped, replaces, marks);
        int better = 0, worse = 0;
        for (Mark m : marks.values()) {
            if (m.change() == Change.BETTER) better++;
            else if (m.change() == Change.WORSE) worse++;
        }
        Map<SectionId, List<Lost>> lostCopy = new EnumMap<>(SectionId.class);
        lost.forEach((k, v) -> lostCopy.put(k, List.copyOf(v)));
        return new CompareResult(Map.copyOf(marks), lostCopy, List.copyOf(sets), better, worse, added, removed);
    }

    /** Lines that take part: shown without a key, with an ident; sets are handled on their own. */
    private static Map<String, TooltipLine> comparable(TooltipModel model) {
        Map<String, TooltipLine> out = new LinkedHashMap<>();
        for (TooltipLine l : model.lines()) {
            if (!main(l) || l.ident() == null) continue;
            String k = l.ident().key();
            if (k.startsWith("set:") || k.startsWith("set_bonus:") || k.endsWith("#text")) continue;
            out.putIfAbsent(k, l);
        }
        return out;
    }

    /** Text lines of legendary powers ("affix:…#text"), by the key of their name line. */
    private static Map<String, TooltipLine> texts(TooltipModel model) {
        Map<String, TooltipLine> out = new HashMap<>();
        for (TooltipLine l : model.lines()) {
            if (main(l) && l.ident() != null && l.ident().key().endsWith("#text")) {
                String k = l.ident().key();
                out.putIfAbsent(k.substring(0, k.length() - "#text".length()), l);
            }
        }
        return out;
    }

    private static boolean main(TooltipLine l) {
        return l.drop() == null && (l.visibility() == Visibility.ALWAYS || l.visibility() == Visibility.NO_CTRL || l.visibility() == Visibility.NO_ALT);
    }

    /** Empty sockets are not an entry of their own (more of them is neither new nor lost). */
    private static boolean countsAsEntry(String key) {
        return !key.equals("sockets_empty");
    }

    @Nullable
    private static Mark mark(String key, TooltipLine h, TooltipLine e, Map<String, TooltipLine> hText, Map<String, TooltipLine> eText,
                             Function<String, Polarity> polarity) {
        if (key.startsWith("total:") || key.startsWith("affix_stat:") || key.startsWith("gem_stat:")) {
            String a = statValue(h), b = statValue(e);
            Numbers.Shown x = Numbers.first(a), y = Numbers.first(b);
            if (x == null || y == null) return null;
            return of(x, y, polarity.apply(attributeOf(key)), false);
        }
        if (key.startsWith("ench:") || key.startsWith("curse:")) {
            // with the info key the number at the enchantment ("+2 Attack Damage" against "+3": 1); without it the line
            // has no number and the level counts ("Sharpness V ▲ 2", 0.1.1), as for enchantments without a number
            Polarity p = key.startsWith("curse:") ? Polarity.LOWER : Polarity.HIGHER;
            double lh = h.ident().value(), le = e.ident().value();
            String vh = enchantValue(h), ve = enchantValue(e);
            Mark m = null;
            if (vh != null && ve != null && Numbers.template(vh).equals(Numbers.template(ve))) {
                m = numbers(vh, ve, p);
            } else if (!Double.isNaN(lh) && !Double.isNaN(le) && lh != le) {
                String d = Numbers.difference(lh, le);
                m = d == null ? null : new Mark(change(lh > le, p), d, lh > le);
            }
            return m == null ? null : m.withEquipped(enchantText(e));
        }
        if (key.startsWith("affix:") || key.startsWith("gem_effect:")) {
            TooltipLine th = hText.getOrDefault(key, h), te = eText.getOrDefault(key, e);
            return numbers(paragraph(th), paragraph(te), Polarity.HIGHER);
        }
        // the same gem in both: no marker (0.1.1); a different purity shows in the lines of the affix group
        if (key.startsWith("gem:")) return null;
        if (key.equals("sockets_empty")) return count(h, e, Polarity.NEUTRAL);
        if (key.equals("durability_bonus")) return count(h, e, Polarity.HIGHER);
        return null;
    }

    @Nullable
    private static Mark count(TooltipLine h, TooltipLine e, Polarity p) {
        double a = h.ident().value(), b = e.ident().value();
        if (Double.isNaN(a) || Double.isNaN(b)) return null;
        String d = Numbers.difference(a, b);
        return d == null ? null : new Mark(change(a > b, p), d, a > b);
    }

    /**
     * Same text apart from the numbers: the first number that differs ("5%"); a different text gives no marker (the
     * entry is there in both, it just reads differently).
     */
    @Nullable
    private static Mark numbers(@Nullable String a, @Nullable String b, Polarity p) {
        if (a == null || b == null || !Numbers.template(a).equals(Numbers.template(b))) return null;
        List<Numbers.Shown> x = Numbers.all(a), y = Numbers.all(b);
        for (int i = 0; i < Math.min(x.size(), y.size()); i++) {
            Mark m = of(x.get(i), y.get(i), p, true);
            if (m != null) return m;
        }
        return null;
    }

    @Nullable
    private static Mark of(Numbers.Shown x, Numbers.Shown y, Polarity p, boolean withUnit) {
        String d = Numbers.difference(x, y);
        if (d == null) return null;
        boolean up = x.value() > y.value();
        return new Mark(change(up, p), withUnit ? d + x.unit() : d, up);
    }

    private static Change change(boolean up, Polarity p) {
        return switch (p) {
            case HIGHER -> up ? Change.BETTER : Change.WORSE;
            case LOWER -> up ? Change.WORSE : Change.BETTER;
            case NEUTRAL -> Change.CHANGED;
        };
    }

    @Nullable
    private static String statValue(TooltipLine l) {
        return l.payload() instanceof Payload.Stat s ? s.value().getString() : l.plain();
    }

    @Nullable
    private static String enchantValue(TooltipLine l) {
        return l.payload() instanceof Payload.Enchant en && en.value() != null ? en.value().getString() : null;
    }

    /** "Sharpness V (+3 Attack Damage)": name and level of the equipped enchantment with its numbers. */
    @Nullable
    private static Component enchantText(TooltipLine l) {
        if (!(l.payload() instanceof Payload.Enchant en)) return l.text();
        net.minecraft.network.chat.MutableComponent c = Component.empty().append(en.name());
        if (en.value() != null) c.append(" (").append(en.value()).append(")");
        return c;
    }

    @Nullable
    private static String paragraph(TooltipLine l) {
        return l.payload() instanceof Payload.Paragraph p ? p.body().getString() : l.text() != null ? l.text().getString() : null;
    }

    /** Attribute id inside a "total:" or "affix_stat:" key. */
    static String attributeOf(String key) {
        String[] parts = key.split("\\|");
        if (key.startsWith("total:")) return parts[0].substring("total:".length());
        if (key.startsWith("gem_stat:")) return parts[0].substring("gem_stat:".length());
        return parts.length >= 3 ? parts[parts.length - 2] : parts[0];
    }

    /** Power level in the status line (Dungeon Difficulty's own line, its first number). */
    private static void powerLevel(TooltipModel hovered, TooltipModel equipped, Map<String, Mark> marks) {
        String a = ruleText(hovered, "dungeon_difficulty_power_level"), b = ruleText(equipped, "dungeon_difficulty_power_level");
        if (a == null || b == null) return;
        Numbers.Shown x = Numbers.first(a), y = Numbers.first(b);
        if (x == null || y == null) return;
        Mark m = of(x, y, Polarity.HIGHER, false);
        if (m != null) marks.put(CompareResult.POWER_LEVEL, m);
    }

    @Nullable
    private static String ruleText(TooltipModel model, String rule) {
        for (TooltipLine l : model.lines()) {
            if (l.drop() == null && rule.equals(l.ruleId()) && l.text() != null) {
                // the translation arguments are the data ("Power Level: %s"); the text is the fallback
                if (l.text().getContents() instanceof TranslatableContents tc && tc.getArgs().length > 0) {
                    return String.valueOf(tc.getArgs()[0] instanceof Component c ? c.getString() : tc.getArgs()[0]);
                }
                return l.text().getString();
            }
        }
        return null;
    }

    /** The set swap (concept 6): Spell Engine counts only worn pieces. */
    private static List<SetChange> sets(TooltipModel hovered, TooltipModel equipped, boolean replaces, Map<String, Mark> marks) {
        List<SetChange> out = new ArrayList<>();
        TooltipLine hs = setLine(hovered), es = setLine(equipped);
        String hk = hs != null ? hs.ident().key() : null, ek = es != null ? es.ident().key() : null;
        if (hs != null && hs.payload() instanceof Payload.SetBonus p) {
            int before = (int) hs.ident().value();
            int after = before + 1 - (replaces && hk.equals(ek) ? 1 : 0);
            if (after != before) {
                List<TooltipLine> gained = bonuses(hovered, hk, before, after);
                for (TooltipLine g : gained) marks.put(g.ident().key(), new Mark(Change.NEW, null, true));
                out.add(new SetChange(hk, p.name(), before, Math.min(after, p.total()), p.total(), true, gained, List.of()));
            }
        }
        if (replaces && es != null && !es.ident().key().equals(hk) && es.payload() instanceof Payload.SetBonus p) {
            int before = (int) es.ident().value();
            int after = Math.max(0, before - 1);
            out.add(new SetChange(ek, p.name(), before, after, p.total(), false, List.of(), bonuses(equipped, ek, after, before)));
        }
        return out;
    }

    @Nullable
    private static TooltipLine setLine(TooltipModel model) {
        for (TooltipLine l : model.lines()) {
            if (main(l) && l.ident() != null && l.ident().key().startsWith("set:") && l.payload() instanceof Payload.SetBonus) return l;
        }
        return null;
    }

    /** Bonus lines of the set whose piece count lies in (from, to]. */
    private static List<TooltipLine> bonuses(TooltipModel model, String setKey, int from, int to) {
        String prefix = "set_bonus:" + setKey.substring("set:".length()) + "#";
        List<TooltipLine> out = new ArrayList<>();
        for (TooltipLine l : model.lines()) {
            if (!main(l) || l.ident() == null || !l.ident().key().startsWith(prefix)) continue;
            double n = l.ident().value();
            if (n > from && n <= to) out.add(l);
        }
        return out;
    }
}
