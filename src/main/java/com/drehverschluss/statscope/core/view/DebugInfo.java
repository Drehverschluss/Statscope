package com.drehverschluss.statscope.core.view;

import com.drehverschluss.statscope.core.model.DropReason;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jetbrains.annotations.Nullable;

/**
 * Debug key (phase 5, concept 7 "help instead of an editor"): for every shown line its section, the rule that placed it
 * (id and file), its comparison ident and the mod it comes from; at the end the lines that were dropped, with the reason.
 * The views add these as small extra lines, so the layout of the tooltip itself stays as it is.
 */
public interface DebugInfo {
    /** File the line rule comes from ("statscope:statscope/rules/30_mods.json"), or null (data lines, unknown rule). */
    @Nullable
    String fileOf(String ruleId);

    /** Data source of the rule's {@code replaced_by}, or null. */
    @Nullable
    String replacedBy(String ruleId);

    int EXCERPT = 26;

    /** "▸ affixes" above the entries of a section. */
    static Component sectionHeader(SectionId id, TextColor color) {
        return Component.literal("▸ " + id.id()).withStyle(Style.EMPTY.withColor(color));
    }

    /** "“+9.5 Attack Damage” · data:affix_stat · id affix_stat:… · statscope" for one shown line. */
    static Component entry(TooltipLine l, DebugInfo info, TextColor color, TextColor dim) {
        MutableComponent c = Component.empty();
        c.append(Component.literal("“" + excerpt(l) + "”").withStyle(Style.EMPTY.withColor(dim)));
        c.append(Component.literal(" · " + l.ruleId()).withStyle(Style.EMPTY.withColor(color)));
        String file = info.fileOf(l.ruleId());
        if (file != null) c.append(Component.literal(" (" + shortFile(file) + ")").withStyle(Style.EMPTY.withColor(dim)));
        c.append(Component.literal(" · id " + (l.ident() != null ? l.ident().key() : "–")).withStyle(Style.EMPTY.withColor(color)));
        if (l.payload() instanceof com.drehverschluss.statscope.core.model.Payload.Description d) {
            c.append(Component.literal(" · key " + d.key()).withStyle(Style.EMPTY.withColor(color)));
        }
        c.append(Component.literal(" · " + l.source() + (l.visibility() != com.drehverschluss.statscope.core.model.Visibility.ALWAYS ? " · " + l.visibility().id() : ""))
            .withStyle(Style.EMPTY.withColor(dim)));
        return c;
    }

    /**
     * The dropped original lines: "“Durability: 28 / 55” · replaced · durability_tooltip (30_mods.json) · replaced_by
     * statscope:durability"; empty lines only as a count.
     */
    static List<Component> dropped(TooltipModel model, DebugInfo info, TextColor color, TextColor dim) {
        List<Component> out = new ArrayList<>();
        int blank = 0;
        for (TooltipLine l : model.lines()) {
            if (l.drop() == null) continue;
            if (l.drop() == DropReason.BLANK) {
                blank++;
                continue;
            }
            MutableComponent c = Component.empty();
            c.append(Component.literal("“" + excerpt(l) + "”").withStyle(Style.EMPTY.withColor(dim)));
            c.append(Component.literal(" · " + l.drop().name().toLowerCase(java.util.Locale.ROOT) + " · " + l.ruleId()).withStyle(Style.EMPTY.withColor(color)));
            String file = info.fileOf(l.ruleId());
            if (file != null) c.append(Component.literal(" (" + shortFile(file) + ")").withStyle(Style.EMPTY.withColor(dim)));
            String by = info.replacedBy(l.ruleId());
            if (l.drop() == DropReason.REPLACED && by != null) c.append(Component.literal(" · replaced_by " + by).withStyle(Style.EMPTY.withColor(color)));
            c.append(Component.literal(" · " + l.source()).withStyle(Style.EMPTY.withColor(dim)));
            out.add(c);
        }
        if (blank > 0) out.add(Component.translatable("statscope.debug.blank", blank).withStyle(Style.EMPTY.withColor(dim)));
        return out;
    }

    /**
     * Where the rarity tier stands (phase 6.5): "rarity tier → head (Tooltip Overhaul's rating line) · raritycore" or
     * "rarity tier → type line: <reason>".
     *
     * @param place "head", "renderer" (no Tooltip Overhaul, switched off, mixin missing) or "style" (style says no)
     */
    static Component tierPlace(String place, TextColor color, TextColor dim) {
        MutableComponent c = Component.translatable("statscope.debug.rarity." + ("head".equals(place) ? "head" : "type")).withStyle(Style.EMPTY.withColor(color));
        if (!"head".equals(place)) {
            c.append(Component.literal(": ").withStyle(Style.EMPTY.withColor(color)))
                .append(Component.translatable("statscope.debug.rarity.reason." + place).withStyle(Style.EMPTY.withColor(dim)));
        }
        c.append(Component.literal(" · raritycore").withStyle(Style.EMPTY.withColor(dim)));
        return c;
    }

    static Component droppedHeader(int count, TextColor color) {
        return Component.translatable("statscope.debug.dropped", count).withStyle(Style.EMPTY.withColor(color));
    }

    /** The start of the line's text without formatting codes and icons, or the class of a tooltip component. */
    static String excerpt(TooltipLine l) {
        String s = l.isText() ? l.plain() : l.content().right().map(c -> c.getClass().getSimpleName()).orElse("?");
        s = s.replaceAll("§.", "").replaceAll("[\\uE000-\\uF8FF]", "").strip();
        if (s.isEmpty()) s = l.isText() ? "(empty)" : s;
        return s.length() > EXCERPT ? s.substring(0, EXCERPT - 1) + "…" : s;
    }

    /** "statscope:statscope/rules/30_mods.json" → "30_mods.json"; files from the config keep "config/…". */
    static String shortFile(String file) {
        if (file.startsWith("config/")) return file;
        int i = file.lastIndexOf('/');
        String name = i >= 0 ? file.substring(i + 1) : file;
        int ns = file.indexOf(':');
        return ns > 0 && !file.startsWith("statscope:") ? file.substring(0, ns) + ":" + name : name;
    }
}
