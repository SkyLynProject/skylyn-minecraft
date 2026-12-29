package skylyn.minecraft.core;

import java.util.*;

/** Host simulation budget only. No action authority, observations or production credit. */
public final class FarmTickBudget {
    public static final int MAX_CHUNKS = 16;
    private FarmTickBudget() {}

    /** Preserve eligible existing tickets before filling remaining slots, once per world/chunk key. */
    public static <T> Set<T> select(Collection<T> current, Collection<T> eligible) {
        var candidates = new LinkedHashSet<>(eligible);
        var selected = new LinkedHashSet<T>();
        for (T key : current) if (candidates.contains(key) && selected.size() < MAX_CHUNKS) selected.add(key);
        for (T key : candidates) if (selected.size() < MAX_CHUNKS) selected.add(key);
        return Collections.unmodifiableSet(selected);
    }
}
