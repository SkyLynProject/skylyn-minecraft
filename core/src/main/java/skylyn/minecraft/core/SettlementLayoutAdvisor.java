package skylyn.minecraft.core;
import java.util.*;
/** L0 geometric preference over observed/admitted cells; does not mark land as owned. */
public final class SettlementLayoutAdvisor {
 public record Site(String id,double anchorDistance,int traffic,int clearFaces,double nearestFacility,boolean safe,boolean protectedLand,boolean farm,boolean mergeRisk){
  public Site{Objects.requireNonNull(id);if(anchorDistance<0||traffic<0||clearFaces<0||nearestFacility<0)throw new IllegalArgumentException();}
 }
 public static List<Site> rank(Collection<Site> sites){
  return sites.stream().filter(s->s.safe()&&!s.protectedLand()&&!s.farm()&&!s.mergeRisk()&&s.traffic()==0&&s.clearFaces()>=1)
    .sorted(Comparator.<Site>comparingDouble(s->s.anchorDistance()*0.6+Math.max(0,2-s.nearestFacility())*10-s.clearFaces()*2).thenComparing(Site::id)).toList();
 }
}
