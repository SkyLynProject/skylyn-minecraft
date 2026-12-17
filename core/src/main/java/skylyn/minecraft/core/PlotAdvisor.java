package skylyn.minecraft.core;
import java.util.*;
/** Geometry and evidence ranking only; never grants authority. */
public final class PlotAdvisor {
 public record Cell(int x,int y,int z){}
 public record Region(Cell min,Cell max){
  public Region{
   if(min.x()>max.x()||min.y()>max.y()||min.z()>max.z()||(long)max.x()-min.x()>16||(long)max.y()-min.y()>8||(long)max.z()-min.z()>16)throw new IllegalArgumentException("region bounds");
  }
  public boolean contains(Cell p){return p.x()>=min.x()&&p.x()<=max.x()&&p.y()>=min.y()&&p.y()<=max.y()&&p.z()>=min.z()&&p.z()<=max.z();}
  public boolean overlaps(Region r){return min.x()<=r.max.x()&&max.x()>=r.min.x()&&min.y()<=r.max.y()&&max.y()>=r.min.y()&&min.z()<=r.max.z()&&max.z()>=r.min.z();}
 }
 public record Candidate(Cell cell,boolean observed,boolean protectedCell,boolean renewable,boolean mature,double distanceSquared){}
 public static List<Cell> rank(Region region,Collection<Candidate> candidates,int limit){
  if(limit<1||limit>64)throw new IllegalArgumentException();
  return candidates.stream().filter(c->region.contains(c.cell())&&c.observed()&&!c.protectedCell()&&c.renewable()&&c.mature()&&Double.isFinite(c.distanceSquared())&&c.distanceSquared()>=0)
   .sorted(Comparator.comparingDouble(Candidate::distanceSquared).thenComparingInt(c->c.cell().x()).thenComparingInt(c->c.cell().y()).thenComparingInt(c->c.cell().z())).map(Candidate::cell).distinct().limit(limit).toList();
 }
}
