package skylyn.minecraft.core;
import java.util.*;
/** L3 owns a persistent condition view for a single attached mission.
 * Observation can invalidate satisfied prerequisites. No fixed recipe path. */
public final class FacilityIntent {
 public enum Condition { ACQUIRE_ITEM, REACH_AND_PLACE }
 public enum Action { DEPENDENCY, PLACE, TARGET_TRAVEL, OTHER }
 private final UUID id=UUID.randomUUID(),task,mission;
 private final PlacementInteraction.Site site;
 private Condition condition;
 public FacilityIntent(UUID task,UUID mission,PlacementInteraction.Site site){this.task=Objects.requireNonNull(task);this.mission=Objects.requireNonNull(mission);this.site=Objects.requireNonNull(site);}
 public UUID id(){return id;} public UUID task(){return task;} public UUID mission(){return mission;} public PlacementInteraction.Site site(){return site;}
 public Condition observe(int held){if(held<0)throw new IllegalArgumentException();return condition=held>0?Condition.REACH_AND_PLACE:Condition.ACQUIRE_ITEM;}
 public Condition condition(){return condition;}
 public boolean permits(Action action){return condition!=null&&permits(condition==Condition.REACH_AND_PLACE?1:0,action);}
 public static boolean permits(int held,Action action){return held>0?action==Action.PLACE||action==Action.TARGET_TRAVEL:action==Action.DEPENDENCY;}
}
