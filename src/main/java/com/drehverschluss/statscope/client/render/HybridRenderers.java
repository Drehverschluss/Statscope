package com.drehverschluss.statscope.client.render;

import com.drehverschluss.statscope.Statscope;
import com.drehverschluss.statscope.core.view.hybrid.HybridElement;
import com.drehverschluss.statscope.core.view.hybrid.HybridLayout;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.locale.Language;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import org.joml.Matrix4f;

/**
 * Draws Statscope's own tooltip components. Text goes through {@link #renderText} (batched like vanilla tooltip
 * text, scaled cells with their own matrix), bars, gold accent bars and gem pictures through {@link #renderImage}.
 * Every component reports the shared layout width, so the tooltip is at least that wide and centered rows know the
 * middle. A failure while drawing marks the layout as failed; the tooltip then falls back to the text view.
 */
public final class HybridRenderers {
    private static final int FULL_BRIGHT = 0xF000F0;

    private HybridRenderers() {}

    public static void register(RegisterClientTooltipComponentFactoriesEvent e) {
        e.register(HybridElement.Row.class, RowRenderer::new);
        e.register(HybridElement.Separator.class, SeparatorRenderer::new);
        e.register(HybridElement.Bar.class, BarRenderer::new);
        e.register(HybridElement.Spacer.class, SpacerRenderer::new);
    }

    private static void fail(HybridLayout layout, String where, Throwable t) {
        layout.fail(where, t, msg -> Statscope.LOGGER.error("Statscope: drawing a tooltip component failed, the tooltip falls back to the text view: {}", msg));
    }

    /**
     * A drawn Statscope component and the layout of its tooltip (phase 6.5: Tooltip Overhaul's head line is looked up
     * through it).
     */
    public interface Owned {
        HybridLayout layout();
    }

    private abstract static class Base<T extends HybridElement> implements ClientTooltipComponent, Owned {
        final T el;

        Base(T el) {
            this.el = el;
        }

        @Override
        public HybridLayout layout() {
            return el.layout();
        }

        @Override
        public int getHeight() {
            return el.height();
        }

        @Override
        public int getWidth(Font font) {
            return el.layout().width();
        }
    }

    static final class RowRenderer extends Base<HybridElement.Row> {
        RowRenderer(HybridElement.Row row) {
            super(row);
        }

        private int startX(int x) {
            int w = el.layout().width();
            if ("center".equals(el.align())) return x + Math.max(0, (w - el.naturalWidth()) / 2) + el.indent();
            if ("right".equals(el.align())) return x + Math.max(0, w - el.naturalWidth()) + el.indent();
            return x + el.indent();
        }

        /** x of the first right-aligned cell: they end at the right edge of the layout. */
        private int rightX(int x) {
            int w = 0;
            for (HybridElement.Cell c : el.right()) w += c.width();
            return x + el.layout().width() - w;
        }

        @Override
        public void renderText(Font font, int x, int y, Matrix4f matrix, MultiBufferSource.BufferSource buffer) {
            if (el.layout().failed()) return;
            try {
                texts(font, el.cells(), startX(x), y, matrix, buffer);
                texts(font, el.right(), rightX(x), y, matrix, buffer);
            } catch (Throwable t) {
                fail(el.layout(), "row text", t);
            }
        }

        private static void texts(Font font, java.util.List<HybridElement.Cell> cells, int cx, int y, Matrix4f matrix, MultiBufferSource.BufferSource buffer) {
            for (HybridElement.Cell c : cells) {
                if (c.text() != null) {
                    FormattedCharSequence seq = Language.getInstance().getVisualOrder(c.text());
                    int tx = cx + (c.box() != 0 ? 2 : 0);
                    if (c.scale() == 1F) {
                        font.drawInBatch(seq, tx, y + c.yOffset(), -1, true, matrix, buffer, Font.DisplayMode.NORMAL, 0, FULL_BRIGHT);
                    } else {
                        Matrix4f m = new Matrix4f(matrix).translate(tx, y + c.yOffset(), 0).scale(c.scale(), c.scale(), 1F);
                        font.drawInBatch(seq, 0, 0, -1, true, m, buffer, Font.DisplayMode.NORMAL, 0, FULL_BRIGHT);
                    }
                }
                cx += c.width();
            }
        }

        @Override
        public void renderImage(Font font, int x, int y, GuiGraphics g) {
            if (el.layout().failed()) return;
            try {
                if (el.accent()) {
                    int ax = x + el.accentX();
                    g.fill(ax, y - 1, ax + 2, y + el.height() - 1, el.accentColor());
                }
                images(el.cells(), startX(x), y, g);
                images(el.right(), rightX(x), y, g);
            } catch (Throwable t) {
                fail(el.layout(), "row image", t);
            }
        }

        private static void images(java.util.List<HybridElement.Cell> cells, int cx, int y, GuiGraphics g) {
            for (HybridElement.Cell c : cells) {
                if (c.item() != null && !c.item().isEmpty()) {
                    g.pose().pushPose();
                    g.pose().translate(cx, y + c.yOffset(), 0);
                    g.pose().scale(c.scale(), c.scale(), 1F);
                    g.renderItem(c.item(), 0, 0);
                    g.pose().popPose();
                }
                if (c.box() != 0 && c.text() != null) {
                    // thin frame around a badge ("new"): 1 px, the text sits 2 px inside
                    int top = y + c.yOffset() - 1, bottom = y + c.yOffset() + Math.round(8 * c.scale()) + 1, right = cx + c.width() - 1;
                    g.fill(cx, top, right, top + 1, c.box());
                    g.fill(cx, bottom - 1, right, bottom, c.box());
                    g.fill(cx, top, cx + 1, bottom, c.box());
                    g.fill(right - 1, top, right, bottom, c.box());
                }
                cx += c.width();
            }
        }
    }

    static final class SeparatorRenderer extends Base<HybridElement.Separator> {
        SeparatorRenderer(HybridElement.Separator s) {
            super(s);
        }

        private int glyphX(int x) {
            return x + (el.layout().width() - el.glyphWidth()) / 2;
        }

        @Override
        public void renderText(Font font, int x, int y, Matrix4f matrix, MultiBufferSource.BufferSource buffer) {
            if (el.layout().failed() || el.glyph() == null) return;
            try {
                float gy = y + el.height() / 2F - 4.5F * el.glyphScale();
                Matrix4f m = new Matrix4f(matrix).translate(glyphX(x), gy, 0).scale(el.glyphScale(), el.glyphScale(), 1F);
                font.drawInBatch(Language.getInstance().getVisualOrder(el.glyph()), 0, 0, -1, false, m, buffer, Font.DisplayMode.NORMAL, 0, FULL_BRIGHT);
            } catch (Throwable t) {
                fail(el.layout(), "separator", t);
            }
        }

        @Override
        public void renderImage(Font font, int x, int y, GuiGraphics g) {
            if (el.layout().failed()) return;
            try {
                int w = el.layout().width();
                int ly = y + el.height() / 2 - 1;
                if (el.glyph() == null) {
                    g.fill(x + 4, ly, x + w - 4, ly + 1, el.color());
                    return;
                }
                int gx = glyphX(x);
                g.fill(x + 4, ly, gx - 3, ly + 1, el.color());
                g.fill(gx + el.glyphWidth() + 3, ly, x + w - 4, ly + 1, el.color());
            } catch (Throwable t) {
                fail(el.layout(), "separator", t);
            }
        }
    }

    static final class BarRenderer extends Base<HybridElement.Bar> {
        BarRenderer(HybridElement.Bar b) {
            super(b);
        }

        @Override
        public void renderImage(Font font, int x, int y, GuiGraphics g) {
            if (el.layout().failed()) return;
            try {
                int w = el.layout().width();
                int top = y + 1;
                g.fill(x, top, x + w, top + el.barHeight(), el.background());
                int fw = Math.round(w * el.fill());
                if (fw > 0) g.fill(x, top, x + fw, top + el.barHeight(), el.color());
            } catch (Throwable t) {
                fail(el.layout(), "bar", t);
            }
        }
    }

    static final class SpacerRenderer extends Base<HybridElement.Spacer> {
        SpacerRenderer(HybridElement.Spacer s) {
            super(s);
        }
    }
}
