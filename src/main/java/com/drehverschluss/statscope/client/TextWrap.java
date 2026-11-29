package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.core.text.Texts;
import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;

/**
 * Wrapping of the text view (phase 6.5, concept 12 "wrapping"): the text view hands plain lines to the game, which
 * wraps them at any space when the tooltip does not fit next to the mouse. Lines made of parts ("Power Level: 9 ·
 * Enchantments: 1/5") are split at their separators here first, with the width the game will use (NeoForge's rule in
 * {@code ClientHooks.gatherTooltipComponents}); a part that is still too wide is left to the game's word wrapping.
 */
final class TextWrap {
    private TextWrap() {}

    static List<Either<FormattedText, TooltipComponent>> atSeparators(List<Either<FormattedText, TooltipComponent>> elements,
                                                                    Either<FormattedText, TooltipComponent> title,
                                                                    RenderTooltipEvent.GatherComponents e, Minecraft mc) {
        Font font = mc.font;
        int textWidth = title.left().map(font::width).orElse(0);
        for (Either<FormattedText, TooltipComponent> el : elements) {
            if (el.left().isPresent()) textWidth = Math.max(textWidth, font.width(el.left().get()));
        }
        int width = wrapWidth(textWidth, e.getScreenWidth(), e.getMaxWidth(), mc);
        if (width <= 0) return elements;
        List<Either<FormattedText, TooltipComponent>> out = null;
        for (int i = 0; i < elements.size(); i++) {
            Either<FormattedText, TooltipComponent> el = elements.get(i);
            FormattedText t = el.left().orElse(null);
            Texts.Parts parts = t != null && font.width(t) > width ? Texts.splitParts(t) : null;
            if (parts == null) {
                if (out != null) out.add(el);
                continue;
            }
            if (out == null) out = new ArrayList<>(elements.subList(0, i));
            for (FormattedText line : Texts.wrapParts(parts, width, font::width, List::of)) out.add(Either.left(line));
        }
        return out != null ? out : elements;
    }

    /** The width the game wraps text lines at, or -1 if it will not wrap (NeoForge 21.1). */
    private static int wrapWidth(int textWidth, int screenWidth, int maxWidth, Minecraft mc) {
        int mouseX = (int) (mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / Math.max(1, mc.getWindow().getScreenWidth()));
        int width = -1;
        if (mouseX + 12 + textWidth + 4 > screenWidth && mouseX - 16 - textWidth < 4) {
            width = mouseX > screenWidth / 2 ? mouseX - 12 - 8 : screenWidth - 16 - mouseX;
        }
        if (maxWidth > 0 && textWidth > maxWidth) width = width > 0 ? Math.min(width, maxWidth) : maxWidth;
        return width;
    }
}
