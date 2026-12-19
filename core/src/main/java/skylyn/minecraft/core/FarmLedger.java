package skylyn.minecraft.core;
import java.util.*;
/** L2 plot registry: only confirmed group-prepared cells; no adoption of other people's crops. */
public final class FarmLedger<T> {
 public enum Stage { TILLED, PLANTED, MATURE }
 public record Plot<T>(T cell,Stage stage,long observedAt,long harvests){}
 private final Map<T,Plot<T>> plots=new LinkedHashMap<>();
 public boolean prepare(T cell,long now,boolean verified){
  if(!verified||plots.containsKey(cell)||plots.size()>=64)return false;plots.put(cell,new Plot<>(cell,Stage.TILLED,now,0));return true;
 }
 public Optional<Plot<T>> get(T cell){return Optional.ofNullable(plots.get(cell));}
 public List<Plot<T>> snapshot(){return List.copyOf(plots.values());}
 public boolean owns(T cell){return plots.containsKey(cell);}
 public int planted(){return (int)plots.values().stream().filter(p->p.stage()!=Stage.TILLED).count();}
 public boolean plant(T cell,long now,boolean verified){
  var p=plots.get(cell);if(!verified||p==null||p.stage()!=Stage.TILLED||now<p.observedAt())return false;
  plots.put(cell,new Plot<>(cell,Stage.PLANTED,now,p.harvests()));return true;
 }
 public boolean observe(T cell,Stage stage,long now){
  var p=plots.get(cell);if(p==null||now<p.observedAt())return false;
  // Losing a crop or tilled soil does not confer a right to arbitrary replacement.
  if(stage==null){plots.remove(cell);return true;}
  if(p.stage()==Stage.TILLED&&stage!=Stage.TILLED){plots.remove(cell);return false;}
  if(p.stage()!=Stage.TILLED&&stage==Stage.TILLED){plots.remove(cell);return false;}
  plots.put(cell,new Plot<>(cell,stage,now,p.harvests()));return true;
 }
 public boolean renew(T cell,long now,boolean verified){
  var p=plots.get(cell);if(!verified||p==null||p.stage()!=Stage.MATURE||now<p.observedAt())return false;
  plots.put(cell,new Plot<>(cell,Stage.PLANTED,now,p.harvests()+1));return true;
 }
 public boolean harvestBare(T cell,long now,boolean verified){
  var p=plots.get(cell);if(!verified||p==null||p.stage()!=Stage.MATURE||now<p.observedAt())return false;
  plots.put(cell,new Plot<>(cell,Stage.TILLED,now,p.harvests()+1));return true;
 }
 public void invalidate(T cell){plots.remove(cell);}
}
