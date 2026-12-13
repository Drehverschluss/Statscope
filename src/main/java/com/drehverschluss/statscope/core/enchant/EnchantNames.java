package com.drehverschluss.statscope.core.enchant;

import com.drehverschluss.statscope.core.text.Glyphs;
import com.drehverschluss.statscope.core.text.Texts;
import net.minecraft.network.chat.Component;

/**
 * Name and level of an enchantment line (concept 14.1, 16.3). Icon packs may put an icon in front of the enchantment's
 * name and also replace the level ("enchantment.level.N") by a badge glyph. The icon of the line comes only from the
 * name, never from the level: a name without icon keeps the whole text "Lucid &lt;II&gt;" and has no icon, so the level
 * stays behind the name as the game appends it.
 */
public final class EnchantNames {
    private EnchantNames() {}

    /** Icon glyph of the enchantment's own name ({@code Enchantment.description()}), or -1. */
    public static int icon(Component name) {
        return Glyphs.firstIcon(name.getString());
    }

    /**
     * Icon column and the rest of the full name ({@code Enchantment.getFullname}: name, a space and the level, styles
     * and the curse color kept). Only the icon of the name is taken out.
     */
    public static Texts.IconSplit split(Component name, Component fullname) {
        return Texts.splitIcon(fullname, icon(name));
    }

    /**
     * "Sharpness V" without the name's icon and without formatting codes, the level (also a level glyph) kept. Label in
     * the info key breakdowns and the name in the line's identity.
     */
    public static String plainName(Component name, Component fullname) {
        int icon = icon(name);
        String s = fullname.getString();
        if (icon >= 0) s = Glyphs.strip(s, icon);
        return s.replaceAll("§.", "").replaceAll("\\s+", " ").strip();
    }
}
