package com.drehverschluss.statscope.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.drehverschluss.statscope.core.data.CompatProvider;
import com.drehverschluss.statscope.core.style.StyleDef;
import com.google.gson.JsonParser;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

/** Phase 8 (0.1.1): the style field apotheosis_rarity_word in its three settings. */
class RarityWordTest {
    private static final CompatProvider APOTHEOSIS = new CompatProvider() {
        @Override
        public String id() {
            return "apotheosis";
        }

        @Override
        public Component rarityWord(ItemStack stack) {
            return Component.literal("Mythic");
        }
    };
    private static final CompatProvider NONE = () -> "other";

    private static StyleDef style(String word) {
        return StyleDef.parse("test.json", JsonParser.parseString("{\"format\":1,\"apotheosis_rarity_word\":\"" + word + "\"}"), s -> {});
    }

    @Test
    void never() {
        assertNull(TooltipBuilder.rarityWord(ItemStack.EMPTY, List.of(APOTHEOSIS), style("never"), false));
        assertNull(TooltipBuilder.rarityWord(ItemStack.EMPTY, List.of(APOTHEOSIS), style("never"), true));
    }

    @Test
    void onlyWithTheInfoKey() {
        assertNull(TooltipBuilder.rarityWord(ItemStack.EMPTY, List.of(APOTHEOSIS), style("ctrl"), false));
        assertEquals("Mythic", TooltipBuilder.rarityWord(ItemStack.EMPTY, List.of(APOTHEOSIS), style("ctrl"), true).getString());
    }

    @Test
    void always() {
        assertEquals("Mythic", TooltipBuilder.rarityWord(ItemStack.EMPTY, List.of(APOTHEOSIS), style("always"), false).getString());
        // without Apotheosis no effect
        assertNull(TooltipBuilder.rarityWord(ItemStack.EMPTY, List.of(NONE), style("always"), false));
    }

    @Test
    void shippedStylesSayNever() {
        for (String id : new String[] {"hybrid", "diablo", "poe", "vanilla_plus"}) {
            StyleDef s = StyleDef.parse(id + ".json", com.drehverschluss.statscope.core.TestData.json("/assets/statscope/statscope/styles/" + id + ".json"), x -> {});
            assertEquals("never", s.apotheosisRarityWord(), id);
        }
    }
}
