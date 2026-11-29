package com.drehverschluss.statscope.core.compare;

import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * What the views show of a comparison (phase 4): the mode, the result against the main partner and its name, and small
 * notes (other equipped rings, a free slot).
 *
 * @param result      the comparison, or null if nothing comparable is equipped
 * @param partnerName name of the equipped item in its color, or null
 * @param replaced    the hovered item would take the partner's place (else: a free slot is left)
 * @param notes       extra small lines under the header ("also equipped: …")
 */
public record CompareView(Mode mode, @Nullable CompareResult result, @Nullable Component partnerName, boolean replaced, List<Component> notes) {

    /** Comparison mode (config {@code compare.mode}). */
    public enum Mode {
        OFF, COMPACT, INLINE, SIDE_BY_SIDE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** The next mode for the cycle key. */
        public Mode next() {
            return values()[(ordinal() + 1) % values().length];
        }

        public static Mode byId(String s) {
            for (Mode m : values()) {
                if (m.id().equals(s.toLowerCase(Locale.ROOT))) return m;
            }
            return INLINE;
        }
    }

    public static CompareView nothing(Mode mode) {
        return new CompareView(mode, null, null, false, List.of());
    }

    /** Markers in every section (inline, and the hovered tooltip of side by side). */
    public boolean allSections() {
        return mode == Mode.INLINE || mode == Mode.SIDE_BY_SIDE;
    }
}
