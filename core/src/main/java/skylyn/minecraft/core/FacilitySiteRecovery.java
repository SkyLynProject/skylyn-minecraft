package skylyn.minecraft.core;
import java.util.*;

/** L2 review budget for a prepared but unbuilt facility. Not a placement or
 * admission authority. Episode identity survives individual mission leases. */
public final class FacilitySiteRecovery<T> {
    private static final int MAX_ROLES=16, MAX_REVIEWS=3, REQUIRED_MISSIONS=3;
    private static final long WINDOW=2400, MIN_SPAN=120, REVIEW_INTERVAL=200;
    private static final class Episode<T> {
        final T site;
        final UUID actor,generation;
        final LinkedHashMap<UUID,Long> failures=new LinkedHashMap<>();
        long lastReview=-1;
        Episode(T s,UUID a,UUID g){site=s;actor=a;generation=g;}
    }
    private final Map<String,Episode<T>> episodes=new HashMap<>();
    private final Set<String> recovered=new HashSet<>();
    private final Map<String,Integer> reviews=new HashMap<>();
    public record Review(List<UUID> missions,long first,long last,int attempt) {
        public Review { missions=List.copyOf(missions); }
    }
    /** Cheap early check; at most one adaptive relocation per role per session. */
    public boolean eligible(String role) {
        return role!=null&&!recovered.contains(role)&&reviews.getOrDefault(role,0)<MAX_REVIEWS&&
            (episodes.containsKey(role)||episodes.size()<MAX_ROLES);
    }
    /** Only the host's current, qualified denial reaches this method.
     * Duplicate samples from a single mission add no independent witness. */
    public boolean observe(String role,T site,UUID actor,UUID generation,UUID mission,long now) {
        if(!eligible(role)||site==null||actor==null||generation==null||mission==null||now<0)return false;
        var e=episodes.get(role);
        if(e==null||!e.site.equals(site)||!e.actor.equals(actor)||!e.generation.equals(generation)){
            e=new Episode<>(site,actor,generation);episodes.put(role,e);
        }
        var episode=e;
        if(episode.lastReview>now||episode.failures.values().stream().anyMatch(t->t>now))return false;
        // Keep only recent, independent mission observations; hard bounded.
        episode.failures.entrySet().removeIf(x->now-x.getValue()>WINDOW);
        if(episode.failures.containsKey(mission))return false;
        if(episode.failures.size()>=8)episode.failures.remove(episode.failures.keySet().iterator().next());
        episode.failures.put(mission,now);return true;
    }
    public Optional<Review> beginReview(String role,T site,UUID actor,UUID generation,UUID mission,long now) {
        var e=episodes.get(role);
        if(!eligible(role)||e==null||!e.site.equals(site)||!e.actor.equals(actor)||!e.generation.equals(generation)
            ||now<0||e.lastReview>now||e.lastReview>=0&&now-e.lastReview<REVIEW_INTERVAL)return Optional.empty();
        e.failures.entrySet().removeIf(x->now<x.getValue()||now-x.getValue()>WINDOW);
        if(!e.failures.containsKey(mission)||e.failures.size()<REQUIRED_MISSIONS)return Optional.empty();
        long first=Collections.min(e.failures.values()),last=Collections.max(e.failures.values());
        if(last-first<MIN_SPAN)return Optional.empty();
        e.lastReview=now;int attempt=reviews.merge(role,1,Integer::sum);
        return Optional.of(new Review(new ArrayList<>(e.failures.keySet()),first,last,attempt));
    }
    /** Called only after the owner-thread planned-site compare-and-replace. */
    public void relocated(String role) { if(episodes.containsKey(role))recovered.add(role); }
}
