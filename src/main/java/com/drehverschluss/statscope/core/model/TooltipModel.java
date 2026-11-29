package com.drehverschluss.statscope.core.model;

import java.util.List;

/**
 * Result of the analysis of one tooltip: every original line (with its assignment or drop reason) plus the data lines.
 *
 * @param template            equipment template id (melee, armor, …)
 * @param lines               data lines and original lines; dropped originals keep their drop reason
 * @param playerDependent     contains parts that depend on the player (short cache lifetime)
 * @param attributesTakenOver Statscope built the attribute section itself (NeoForge's lines were skipped)
 */
public record TooltipModel(String template, List<TooltipLine> lines, boolean playerDependent, boolean attributesTakenOver) {
    public boolean hasContent(Visibility v) {
        for (TooltipLine l : lines) {
            if (l.drop() == null && l.visibility() == v) return true;
        }
        return false;
    }
}
