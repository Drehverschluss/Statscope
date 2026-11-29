package com.drehverschluss.statscope.core.compare;

import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * What changes when the hovered item replaces the equipped one (phase 4, concept 6), worked out from both models.
 *
 * @param marks   markers for lines of the hovered item, by ident key ({@link #markOf})
 * @param lost    entries of the equipped item the hovered one does not have, by section of the equipped item (empty
 *                when nothing is replaced, e.g. a free ring slot)
 * @param sets    equipment sets whose worn count changes
 * @param better  number of better values
 * @param worse   number of worse values
 * @param added   number of new entries
 * @param removed number of lost entries
 */
public record CompareResult(Map<String, Mark> marks, Map<SectionId, List<Lost>> lost, List<SetChange> sets,
                            int better, int worse, int added, int removed) {
    public static final CompareResult NONE = new CompareResult(Map.of(), Map.of(), List.of(), 0, 0, 0, 0);
    /** Key of the power level line (an original line without ident). */
    public static final String POWER_LEVEL = "rule:dungeon_difficulty_power_level";

    /** Kind of a marker. */
    public enum Change {
        BETTER, WORSE,
        /** Changed, but neither better nor worse (neutral attribute, more empty sockets). */
        CHANGED,
        /** The equipped item does not have it. */
        NEW
    }

    /**
     * A marker behind a value: "▲ 0.30" (better), "▼ 0.25" (worse), "new".
     *
     * @param amount the difference as shown ("0.30", "38", "5%"), null for {@link Change#NEW}
     * @param up     the hovered value is higher
     * @param equipped what the equipped item has instead, shown with the info key ("Sharpness V (+3 Attack Damage)"), or null
     */
    public record Mark(Change change, @Nullable String amount, boolean up, @Nullable Component equipped) {
        public Mark(Change change, @Nullable String amount, boolean up) {
            this(change, amount, up, null);
        }

        public Mark withEquipped(@Nullable Component c) {
            return new Mark(change, amount, up, c);
        }
    }

    /**
     * An entry of the equipped item that the hovered one does not have.
     *
     * @param name short name ("+20% Overheal", "Loot Piñata")
     * @param line   the line of the equipped item (shown in full with the info key)
     * @param detail the text under it (legendary power description), or null
     */
    public record Lost(SectionId section, Component name, TooltipLine line, @Nullable TooltipLine detail) {}

    /**
     * A set whose worn count changes: "Astral Regalia 2/4 → 1/4".
     *
     * @param ofHovered the set of the hovered item (else the set of the equipped item, which loses a piece)
     * @param gained    bonus lines of the hovered item that become active
     * @param lostBonus bonus lines of the equipped item that stop working
     */
    public record SetChange(String key, Component name, int before, int after, int total, boolean ofHovered,
                            List<TooltipLine> gained, List<TooltipLine> lostBonus) {}

    /** Marker of a line of the hovered item, or null. */
    @Nullable
    public Mark markOf(TooltipLine l) {
        if (l.ident() != null) return marks.get(l.ident().key());
        return marks.get("rule:" + l.ruleId());
    }

    public boolean isEmpty() {
        return marks.isEmpty() && lost.isEmpty() && sets.isEmpty();
    }
}
