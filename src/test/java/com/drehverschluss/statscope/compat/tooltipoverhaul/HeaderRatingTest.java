package com.drehverschluss.statscope.compat.tooltipoverhaul;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.drehverschluss.statscope.client.render.HybridRenderers;
import com.drehverschluss.statscope.core.model.Payload;
import com.drehverschluss.statscope.core.model.SectionId;
import com.drehverschluss.statscope.core.model.TooltipLine;
import com.drehverschluss.statscope.core.model.TooltipModel;
import com.drehverschluss.statscope.core.model.Visibility;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.view.hybrid.HybridLayout;
import com.drehverschluss.statscope.core.view.hybrid.HybridView;
import com.drehverschluss.statscope.core.view.hybrid.Measure;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.junit.jupiter.api.Test;

/** Phase 6.5: Tooltip Overhaul's rating line only changes where Statscope's components are in the tooltip. */
class HeaderRatingTest {
    /** Stands in for Tooltip Overhaul's TooltipContext (only getComponents() is read). */
    public static final class FakeContext {
        private final List<Object> components;

        FakeContext(List<Object> components) {
            this.components = components;
        }

        public List<Object> getComponents() {
            return components;
        }
    }

    private static final Measure FAKE = new Measure() {
        @Override
        public int width(FormattedText text) {
            return text.getString().length() * 6;
        }

        @Override
        public List<FormattedText> wrap(FormattedText text, int width) {
            return List.of(text);
        }

        @Override
        public int width(TooltipComponent component) {
            return 0;
        }
    };

    private static HybridLayout layout(boolean header) {
        Component tier = Component.literal("Legendary ★★★★★");
        Component rest = Component.literal("Main Hand");
        TooltipLine type = TooltipLine.data(Component.literal("Legendary ★★★★★ · Main Hand"), SectionId.TYPE, "statscope", "data:type",
            Visibility.ALWAYS).withPayload(new Payload.Type(tier, null, null, tier, rest, rest, true));
        StyleDef style = StyleDef.parse("hybrid.json", com.drehverschluss.statscope.core.TestData.json("/assets/statscope/statscope/styles/hybrid.json"), s -> {});
        return HybridView.build(new TooltipModel("melee", List.of(type), false, true), style,
            new HybridView.Options(false, false, null, 0, 2, null, null, header, 0), FAKE).layout();
    }

    @Test
    void onlyWithStatscopeComponents() {
        HybridLayout l = layout(true);
        HybridRenderers.Owned own = () -> l;
        assertNotNull(HeaderRating.lineOf(new FakeContext(List.of("title", own))));
        assertEquals("Legendary ★★★★★", HeaderRating.lineOf(new FakeContext(List.of("title", own))).getString());
        // any other tooltip (other items, Tooltip Overhaul's raw lines): Tooltip Overhaul decides
        assertNull(HeaderRating.lineOf(new FakeContext(List.of("title", "line"))));
        // Statscope's view without a head line (fallback): Tooltip Overhaul decides as well
        HybridLayout fb = layout(false);
        HybridRenderers.Owned own2 = () -> fb;
        assertNull(HeaderRating.lineOf(new FakeContext(List.of("title", own2))));
        assertNull(HeaderRating.lineOf(null));
    }
}
