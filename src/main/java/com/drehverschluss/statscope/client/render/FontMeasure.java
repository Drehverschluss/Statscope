package com.drehverschluss.statscope.client.render;

import com.drehverschluss.statscope.core.view.hybrid.Measure;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

/** {@link Measure} with the game font (the same font the tooltip is drawn with). */
public record FontMeasure(Font font) implements Measure {
    @Override
    public int width(FormattedText text) {
        return font.width(text);
    }

    @Override
    public List<FormattedText> wrap(FormattedText text, int width) {
        List<FormattedText> lines = font.getSplitter().splitLines(text, width, Style.EMPTY);
        return lines.isEmpty() ? List.of(text) : lines;
    }

    @Override
    public int width(TooltipComponent component) {
        return ClientTooltipComponent.create(component).getWidth(font);
    }
}
