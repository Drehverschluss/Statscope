package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.Statscope;
import com.drehverschluss.statscope.core.compare.CompareView;
import com.drehverschluss.statscope.core.data.CompatProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector2ic;

/**
 * Comparison mode "side by side" (phase 4, concept 6): the tooltip of the equipped item (for rings every equipped
 * ring) next to the hovered one. It is drawn through {@link GuiGraphics#renderTooltip} at its own position, so it gets
 * Tooltip Overhaul's frame and header and Statscope's own layout like any tooltip, with a small "Equipped" above it.
 * <p>
 * Drawn in {@link RenderTooltipEvent.Pre} of the hovered tooltip (like a nested tooltip, so Tooltip Overhaul keeps the
 * scroll state of the hovered one). Placement: on the side away from the hovered tooltip (left of it when it sits right
 * of the mouse), else on the other side; if neither side has room for all of them (or a tooltip is taller than the
 * screen without Tooltip Overhaul's scrolling), nothing is drawn and the hovered tooltip keeps its inline markers.
 */
public final class SideBySide {
    private static final int GAP = 6;
    private static boolean drawing;
    /** Last placement ("left", "right" or "none"), for tests. */
    static String lastPlacement = "none";

    private SideBySide() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, RenderTooltipEvent.Pre.class, SideBySide::onPre);
    }

    private record Box(ItemStack stack, List<Component> lines, Optional<TooltipComponent> image, int width, int height, int panel) {}

    private static int panel(ItemStack stack) {
        int w = 0;
        for (CompatProvider p : CompatManager.active()) w = Math.max(w, p.sidePanelWidth(stack));
        return w;
    }

    private static void onPre(RenderTooltipEvent.Pre e) {
        if (drawing) return;
        try {
            TooltipHandler.Built b = TooltipHandler.sideBySideFor(e.getItemStack());
            if (b == null || b.partners() == null || b.compare() == null || b.compare().result() == null) return;
            draw(e, b.partners());
        } catch (Throwable t) {
            failOnce(t);
        }
    }

    private static void draw(RenderTooltipEvent.Pre e, ComparePartners.Result partners) {
        Minecraft mc = Minecraft.getInstance();
        Font font = e.getFont();
        int sw = e.getScreenWidth(), sh = e.getScreenHeight();
        boolean overhaul = ModList.get().isLoaded("tooltipoverhaul");
        // room a tooltip frame takes around its content (Tooltip Overhaul: wider frame, icon header above the title)
        int padX = overhaul ? 10 : 4, padTop = overhaul ? 5 : 4, padBottom = overhaul ? 22 : 4, label = 8;
        int mw = 0, mh = 0;
        for (ClientTooltipComponent c : e.getComponents()) {
            mw = Math.max(mw, c.getWidth(font));
            mh += c.getHeight();
        }
        // Tooltip Overhaul draws an item preview left of armor and tiered items: keep it clear
        int mainPanel = panel(e.getItemStack());
        if (e.getComponents().size() > 1) mh += 2;
        Vector2ic main = e.getTooltipPositioner().positionTooltip(sw, sh, e.getX(), e.getY(), mw, mh);

        List<Box> boxes = new ArrayList<>();
        int total = 0;
        for (ComparePartners.Partner p : partners.partners()) {
            ItemStack st = p.stack();
            List<Component> lines = Screen.getTooltipFromItem(mc, st);
            Optional<TooltipComponent> image = st.getTooltipImage();
            List<ClientTooltipComponent> comps;
            drawing = true; // measured like it is drawn: without the key hint
            try {
                comps = ClientHooks.gatherTooltipComponents(st, lines, image, 0, sw, sh, font);
            } finally {
                drawing = false;
            }
            int w = 0, h = 0;
            for (ClientTooltipComponent c : comps) {
                w = Math.max(w, c.getWidth(font));
                h += c.getHeight();
            }
            if (comps.size() > 1) h += 2;
            // without Tooltip Overhaul a tooltip taller than the screen cannot be shown whole: back to inline markers
            if (!overhaul && h + padTop + padBottom + label > sh) {
                lastPlacement = "none";
                return;
            }
            int panel = panel(st);
            boxes.add(new Box(st, lines, image, w, h, panel));
            total += w + 2 * padX + GAP + panel;
        }
        if (boxes.isEmpty()) return;

        boolean mainRightOfMouse = main.x() >= e.getX();
        int leftEdge = main.x() - padX - GAP - mainPanel, rightEdge = main.x() + mw + padX + GAP;
        boolean leftFits = leftEdge - total >= 0, rightFits = rightEdge + total - GAP <= sw;
        String side = mainRightOfMouse ? (leftFits ? "left" : rightFits ? "right" : "none") : (rightFits ? "right" : leftFits ? "left" : "none");
        if (side.equals("none") && !overhaul && total + mainPanel + mw + 2 * padX + 2 <= sw) {
            // vanilla takes a moved position from the event: the hovered tooltip goes to the right edge, the equipped ones left of it
            int oldX = e.getX();
            int wantX = sw - mw - padX - 2;
            e.setX(wantX - 12);
            Vector2ic moved = e.getTooltipPositioner().positionTooltip(sw, sh, e.getX(), e.getY(), mw, mh);
            if (moved.x() == wantX) {
                main = moved;
                leftEdge = main.x() - padX - GAP - mainPanel;
                side = "left";
            } else {
                e.setX(oldX);
            }
        }
        lastPlacement = side;
        if (side.equals("none")) return;

        GuiGraphics g = e.getGraphics();
        int x = side.equals("left") ? leftEdge : rightEdge;
        for (Box box : boxes) {
            int contentX = side.equals("left") ? x - padX - box.width : x + box.panel + padX;
            int contentY = Math.max(padTop + label, Math.min(main.y(), sh - box.height - padBottom));
            render(g, font, box, contentX, contentY);
            label(g, font, contentX - padX + 2, contentY - padTop - label + 1);
            x = side.equals("left") ? contentX - padX - GAP - box.panel : contentX + box.width + padX + GAP;
        }
    }

    /** Draws a tooltip whose content starts at (x, y): the vanilla positioner puts it 12 px right of and 12 px above the mouse. */
    private static void render(GuiGraphics g, Font font, Box box, int x, int y) {
        drawing = true;
        for (CompatProvider p : CompatManager.active()) p.nestedTooltip(true);
        try {
            g.renderTooltip(font, box.lines, box.image, box.stack, x - 12, y + 12);
        } finally {
            for (CompatProvider p : CompatManager.active()) p.nestedTooltip(false);
            drawing = false;
        }
    }

    /** Small "Equipped" above the frame, over everything else. */
    private static void label(GuiGraphics g, Font font, int x, int y) {
        Component text = Component.translatable("statscope.compare.equipped")
            .withStyle(Style.EMPTY.withColor(RulesLoader.style().hybridColors().status()));
        float s = RulesLoader.style().layout().snap(0.75F, Minecraft.getInstance().getWindow().getGuiScale());
        g.pose().pushPose();
        g.pose().translate(x, Math.max(0, y), 900);
        g.pose().scale(s, s, 1F);
        g.drawString(font, text, 0, 0, -1, true);
        g.pose().popPose();
    }

    private static boolean failed;

    private static void failOnce(Throwable t) {
        if (failed) return;
        failed = true;
        Statscope.LOGGER.error("Statscope: drawing the equipped tooltip next to the hovered one failed: {}", t.toString(), t);
    }

    /** True while the tooltip of an equipped item is drawn next to the hovered one. */
    static boolean isDrawing() {
        return drawing;
    }

    /** The mode in effect for the hovered tooltip. */
    static boolean active() {
        return StatscopeConfig.compareMode() == CompareView.Mode.SIDE_BY_SIDE;
    }
}
