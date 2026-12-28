package skylyn.minecraft.core;

import java.util.Objects;
import java.util.UUID;

/** L2 negative availability memory for the group's single registered furnace.
 * A retry window is only permission to recheck; it is never a load/collection grant.
 * Keep native contents and uncertain-effect fences outside this bounded memory. */
public final class HeatSiteRetry<T> {
    public record Site<T>(T position, UUID generation) {
        public Site { Objects.requireNonNull(position); Objects.requireNonNull(generation); }
    }
    private Site<T> site;
    private long retryAt;
    private int failures;

    public boolean tracked(Site<T> candidate) { return candidate != null && candidate.equals(site); }
    public boolean mayRetry(Site<T> candidate, long now) {
        return candidate != null && now >= 0 && (!tracked(candidate) || now >= retryAt);
    }
    /** Only a qualified host denial or a known abandoned batch can defer a site.
     * Multiple members reporting during the same window cannot amplify the backoff. */
    public long defer(Site<T> candidate, long now) {
        Objects.requireNonNull(candidate);
        if (now < 0) throw new IllegalArgumentException("negative time");
        if (tracked(candidate) && now < retryAt) return retryAt;
        if (!tracked(candidate)) failures = 0;
        site = candidate;
        failures = Math.min(4, failures + 1);
        long delay = Math.min(1200L, 200L << (failures - 1));
        retryAt = Math.min(now, Long.MAX_VALUE - delay) + delay;
        return retryAt;
    }
    /** Host must have freshly confirmed empty native slots or a successful new load.
     * A different generation cannot clear the current episode. */
    public boolean verifiedAvailable(Site<T> candidate) {
        if (!tracked(candidate)) return false;
        site = null; failures = 0; retryAt = 0;
        return true;
    }
}
