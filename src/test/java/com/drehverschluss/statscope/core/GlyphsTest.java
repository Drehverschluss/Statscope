package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.drehverschluss.statscope.core.text.Glyphs;
import org.junit.jupiter.api.Test;

/** Icon glyph detection (concept 4.2) with strings from the phase 1 dumps. */
class GlyphsTest {
    private static final int ATTACK_DAMAGE = 0x1CD03; // RPG_Series_Icons, "§f𜴃 30.7 Attack Damage"
    private static final int POWER_LEVEL = 0x1CEE0; // Dungeon Difficulty, not an attribute icon

    @Test
    void findsTheIconInATranslatedName() {
        String name = "§f" + Glyphs.toString(ATTACK_DAMAGE) + "§r Attack Damage";
        assertEquals(ATTACK_DAMAGE, Glyphs.firstIcon(name));
        assertEquals("Attack Damage", Glyphs.strip(name, ATTACK_DAMAGE));
    }

    @Test
    void stripsTheIconInTheMiddleOfALine() {
        String line = "30.7 §f" + Glyphs.toString(ATTACK_DAMAGE) + "§r Attack Damage";
        assertEquals("30.7 Attack Damage", Glyphs.strip(line, ATTACK_DAMAGE));
        String gem = "+10 §f" + Glyphs.toString(ATTACK_DAMAGE) + "§r Attack Damage";
        assertEquals("+10 Attack Damage", Glyphs.strip(gem, ATTACK_DAMAGE));
    }

    @Test
    void ranges() {
        assertTrue(Glyphs.isIcon(0xE000));
        assertTrue(Glyphs.isIcon(0xF8020)); // "Icons" pack, enchantment glyph
        assertTrue(Glyphs.isIcon(0x1FB00));
        assertTrue(Glyphs.isIcon(0x10FFFD));
        assertFalse(Glyphs.isIcon(POWER_LEVEL));
        assertFalse(Glyphs.isIcon('★'));
        assertFalse(Glyphs.isIcon(0x1F31F)); // Apotheosis' star prefix
    }

    @Test
    void noIcon() {
        assertEquals(-1, Glyphs.firstIcon("+34% Healing Received"));
        assertEquals(-1, Glyphs.firstIcon("§f" + Glyphs.toString(POWER_LEVEL) + "§r Power Level: 9"));
        assertEquals("Attack Damage", Glyphs.strip("Attack Damage", ATTACK_DAMAGE));
    }

    @Test
    void formattingCodesAreSkipped() {
        // "§" followed by a private-use char must not count as icon
        assertEquals(-1, Glyphs.firstIcon("§" + Glyphs.toString(0xE000).charAt(0)));
    }
}
