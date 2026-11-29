package com.drehverschluss.statscope.core.view.hybrid;

import java.util.List;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Statscope's own tooltip components (data only; they are drawn by the client renderers registered through
 * {@code RegisterClientTooltipComponentFactoriesEvent}). All of them report the shared layout width.
 */
public sealed interface HybridElement extends TooltipComponent {
    HybridLayout layout();

    int height();

    /** Width the element needs itself (the layout width is the largest of these). */
    int naturalWidth();

    /**
     * A part of a row: text (scaled) or a small item picture; {@code width} is the width it takes (fixed for the icon
     * column, otherwise measured), {@code yOffset} lines smaller text up with the baseline of bigger text, {@code box}
     * draws a thin frame in that color around the cell (ARGB, 0 = none; the "new" badge of the comparison).
     */
    record Cell(@Nullable FormattedText text, @Nullable ItemStack item, float scale, int width, int yOffset, int box) {
        public Cell(@Nullable FormattedText text, @Nullable ItemStack item, float scale, int width, int yOffset) {
            this(text, item, scale, width, yOffset, 0);
        }
    }

    /**
     * One line of the tooltip made of cells.
     *
     * @param align   "left" or "center" (against the layout width)
     * @param indent  left indent in pixels
     * @param accent  opened by a key: gold bar on the left
     * @param accentX x of the gold bar
     * @param right   cells aligned to the right edge of the layout (comparison markers, phase 4)
     */
    record Row(List<Cell> cells, String align, int indent, boolean accent, int accentX, int accentColor, int height, int naturalWidth,
               HybridLayout layout, List<Cell> right) implements HybridElement {
        public Row(List<Cell> cells, String align, int indent, boolean accent, int accentX, int accentColor, int height, int naturalWidth,
                   HybridLayout layout) {
            this(cells, align, indent, accent, accentX, accentColor, height, naturalWidth, layout, List.of());
        }
    }

    /** Separator between groups: a thin line over the layout width, optionally with a glyph in the middle. */
    record Separator(@Nullable FormattedText glyph, int glyphWidth, float glyphScale, int color, int height, HybridLayout layout)
        implements HybridElement {
        @Override
        public int naturalWidth() {
            return glyphWidth + 16;
        }
    }

    /** Durability bar over the layout width. */
    record Bar(float fill, int color, int background, int barHeight, int height, HybridLayout layout) implements HybridElement {
        @Override
        public int naturalWidth() {
            return 40;
        }
    }

    /** Empty space. */
    record Spacer(int height, HybridLayout layout) implements HybridElement {
        @Override
        public int naturalWidth() {
            return 0;
        }
    }
}
