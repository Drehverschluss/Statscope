package com.drehverschluss.statscope.core.view.hybrid;

import java.util.List;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

/** Text and component measuring for the layout (the font on the client, a fixed-width fake in unit tests). */
public interface Measure {
    /** Width of the text at scale 1. */
    int width(FormattedText text);

    /** Splits the text into lines of at most {@code width} pixels (styles kept); never returns an empty list. */
    List<FormattedText> wrap(FormattedText text, int width);

    /** Width of a tooltip component of another mod. */
    int width(TooltipComponent component);
}
