package skylyn.minecraft.core;
import java.util.*;
/** Compare observed sites without assuming that suitability confers permission. */
public final class SettlementAdvisor {
 public record Site(String id,boolean complete,boolean protectedOverlap,boolean accessPreserved,
 int usableCells,int terrainEdits,int travelCost,int humanBuffer){}
 public static List<Site> rank(Collection<Site> sites,int minimumCells,int minimumBuffer,int limit){
  if(minimumCells<1||minimumBuffer<0||limit<1||limit>64)throw new IllegalArgumentException();
  return sites.stream().filter(s->s.complete()&&!s.protectedOverlap()&&s.accessPreserved()&&s.usableCells()>=minimumCells&&s.humanBuffer()>=minimumBuffer&&s.terrainEdits()>=0&&s.travelCost()>=0)
   .sorted(Comparator.comparingInt(Site::terrainEdits).thenComparingInt(Site::travelCost).thenComparing(Comparator.comparingInt(Site::humanBuffer).reversed()).thenComparing(Site::id)).limit(limit).toList();
 }
}
