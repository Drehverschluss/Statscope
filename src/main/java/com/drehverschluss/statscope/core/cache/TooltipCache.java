package com.drehverschluss.statscope.core.cache;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import org.jetbrains.annotations.Nullable;

/**
 * Small LRU cache for finished tooltips (concept 4.7). Entries with player-dependent parts (spell details, set count)
 * expire after a short time; all entries are dropped on reload, config change and world change.
 * <p>
 * The key only finds an entry: its item hash can be the same for different stacks (concept 16.4). A lookup therefore also
 * takes a check of what the entry was built from ({@link TooltipSource}); an entry that fails it is dropped and counts as a
 * miss, the caller builds anew and stores the new entry under the same key.
 * Only used on the render thread.
 */
public final class TooltipCache<V> {
    /**
     * Cache key.
     *
     * @param itemHash   {@code ItemStack.hashItemAndComponents} (finds the entry; the item itself is checked on every hit)
     * @param keyState   bit set of the held Statscope keys (1 = abilities, 2 = info)
     * @param advanced   F3+H
     * @param inputSize  number of tooltip elements that came in (changes when another mod adds a line)
     * @param takenOver  Statscope built the attribute section itself for this tooltip
     * @param generation bumped on every reload, config or world change
     * @param compare    state of the comparison (mode, partners), 0 without (phase 4)
     */
    public record Key(int itemHash, int count, int keyState, boolean advanced, String language, String style, int inputSize,
                      boolean takenOver, int generation, int compare) {
        public Key(int itemHash, int count, int keyState, boolean advanced, String language, String style, int inputSize,
                   boolean takenOver, int generation) {
            this(itemHash, count, keyState, advanced, language, style, inputSize, takenOver, generation, 0);
        }
    }

    private record Entry<V>(V value, long expiresAt) {}

    private final int capacity;
    private final LongSupplier clock;
    private final Map<Key, Entry<V>> map;
    private int generation;
    private long hits, misses, stale;

    /**
     * @param clock time source in milliseconds (injectable for tests)
     */
    public TooltipCache(int capacity, LongSupplier clock) {
        this.capacity = capacity;
        this.clock = clock;
        this.map = new LinkedHashMap<>(capacity * 2, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Key, Entry<V>> eldest) {
                return size() > TooltipCache.this.capacity;
            }
        };
    }

    public int generation() {
        return generation;
    }

    /**
     * The entry for this key, if it has not expired and {@code same} accepts it (same item, same incoming lines); otherwise
     * null, and an entry that failed the check is dropped.
     */
    @Nullable
    public V get(Key key, Predicate<? super V> same) {
        Entry<V> e = map.get(key);
        if (e == null || e.expiresAt < clock.getAsLong()) {
            if (e != null) map.remove(key);
            misses++;
            return null;
        }
        if (!same.test(e.value)) {
            map.remove(key);
            misses++;
            stale++;
            return null;
        }
        hits++;
        return e.value;
    }

    /**
     * @param ttlMillis lifetime, or a negative value for "until invalidated"
     */
    public void put(Key key, V value, long ttlMillis) {
        map.put(key, new Entry<>(value, ttlMillis < 0 ? Long.MAX_VALUE : clock.getAsLong() + ttlMillis));
    }

    /** Drops everything and starts a new generation (old keys can never match again). */
    public void invalidate() {
        map.clear();
        generation++;
    }

    public int size() {
        return map.size();
    }

    public long hits() {
        return hits;
    }

    public long misses() {
        return misses;
    }

    /** Misses where an entry was found under the key but was built from something else (counted in {@link #misses()} too). */
    public long stale() {
        return stale;
    }
}
