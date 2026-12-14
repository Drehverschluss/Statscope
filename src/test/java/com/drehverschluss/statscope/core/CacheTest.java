package com.drehverschluss.statscope.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.drehverschluss.statscope.core.cache.TooltipCache;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** Cache key and cache behaviour (concept 4.7). */
class CacheTest {
    private static TooltipCache.Key key(int hash, int keys, boolean advanced, String lang, int gen) {
        return new TooltipCache.Key(hash, 1, keys, advanced, lang, "hybrid", 20, true, gen);
    }

    @Test
    void keyEquality() {
        assertEquals(key(1, 0, false, "en_us", 0), key(1, 0, false, "en_us", 0));
        assertNotEquals(key(1, 0, false, "en_us", 0), key(1, 1, false, "en_us", 0));
        assertNotEquals(key(1, 0, false, "en_us", 0), key(1, 0, true, "en_us", 0));
        assertNotEquals(key(1, 0, false, "en_us", 0), key(1, 0, false, "de_de", 0));
        assertNotEquals(key(1, 0, false, "en_us", 0), key(2, 0, false, "en_us", 0));
        assertNotEquals(new TooltipCache.Key(1, 1, 0, false, "en_us", "hybrid", 20, true, 0),
            new TooltipCache.Key(1, 1, 0, false, "en_us", "hybrid", 20, false, 0));
    }

    @Test
    void hitMissAndLifetime() {
        AtomicLong now = new AtomicLong(1000);
        TooltipCache<String> c = new TooltipCache<>(4, now::get);
        TooltipCache.Key k = key(1, 0, false, "en_us", c.generation());
        assertNull(c.get(k, v -> true));
        c.put(k, "forever", -1);
        TooltipCache.Key p = key(2, 0, false, "en_us", c.generation());
        c.put(p, "player", 750);
        assertEquals("forever", c.get(k, v -> true));
        assertEquals("player", c.get(p, v -> true));
        now.addAndGet(800);
        assertNull(c.get(p, v -> true), "player dependent entry expired");
        assertEquals("forever", c.get(k, v -> true));
        assertEquals(3, c.hits());
        assertEquals(2, c.misses());
    }

    @Test
    void lruAndInvalidate() {
        TooltipCache<Integer> c = new TooltipCache<>(3, () -> 0);
        for (int i = 0; i < 3; i++) c.put(key(i, 0, false, "en_us", 0), i, -1);
        c.get(key(0, 0, false, "en_us", 0), v -> true); // touch 0, so 1 is the eldest
        c.put(key(3, 0, false, "en_us", 0), 3, -1);
        assertEquals(3, c.size());
        assertNull(c.get(key(1, 0, false, "en_us", 0), v -> true));
        assertEquals(0, c.get(key(0, 0, false, "en_us", 0), v -> true));
        int gen = c.generation();
        c.invalidate();
        assertEquals(0, c.size());
        assertEquals(gen + 1, c.generation());
    }
}
