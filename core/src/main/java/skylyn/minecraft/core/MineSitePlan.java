package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** L2 bounded excavation intent. Future cells are proposals, not observed geology. */
public final class MineSitePlan {
 private final UUID id=UUID.randomUUID();
 private final Cell entrance;private final List<Cell> cells;private final boolean descending;private int progress,removed;private boolean blocked;
 public MineSitePlan(Cell entrance,int dx,int dz){this(entrance,dx,dz,false);}
 public MineSitePlan(Cell entrance,int dx,int dz,boolean descending){
   if(Math.abs(dx)+Math.abs(dz)!=1)throw new IllegalArgumentException();
   this.entrance=Objects.requireNonNull(entrance);this.descending=descending;
   cells=EngineeringTemplates.mineCells(entrance,dx,dz,descending);
 }
 public boolean descending(){return descending;}
 public int removed(){return removed;}
 public Cell sectionStand(){int stride=descending?3:2;return cells.get(Math.min(cells.size()-1,(progress/stride+1)*stride-1));}
 public UUID id(){return id;} public Cell entrance(){return entrance;}
 public List<Cell> cells(){return cells;}public int progress(){return progress;}
 public boolean terminal(){return blocked||progress==cells.size();}
 public Optional<Cell> next(){return terminal()?Optional.empty():Optional.of(cells.get(progress));}
 public List<Cell> completedStands(){
   int stride=descending?3:2;var result=new ArrayList<Cell>();result.add(entrance);
   for(int i=stride-1;i<progress;i+=stride)result.add(cells.get(i));
   return List.copyOf(result);
 }
 public Cell service(){int stride=descending?3:2;return progress<stride?entrance:cells.get((progress/stride)*stride-1);}
 public boolean observed(UUID project,Cell cell,boolean removed){if(!id.equals(project)||!removed||!next().filter(cell::equals).isPresent())return false;progress++;this.removed++;return true;}
 /** The next planned cell is actually observed air. Not a removal receipt. */
 public boolean observedAir(UUID project,Cell cell,boolean visibleAir){
   if(!id.equals(project)||!visibleAir||!next().filter(cell::equals).isPresent())return false;
   progress++;return true;
 }
 public boolean ownsIncompleteColumn(Cell cell){
   return next().filter(cell::equals).isPresent()&&cells.contains(cell.offset(0,1,0))&&
     completedStands().stream().noneMatch(c->c.offset(0,-1,0).equals(cell));
 }
 /** Active unbuilt intent and actual completed return geometry differ.
  * A stopped project must not fence untouched mineral sources forever. */
 public boolean reserves(Cell cell){
   return !terminal()&&cells.contains(cell)
     ||EngineeringKnowledge.returnClearance(completedStands()).contains(cell)
     ||completedStands().stream().anyMatch(p->p.offset(0,-1,0).equals(cell));
 }
 public boolean completed(){return !blocked&&progress==cells.size();}
 public void block(){blocked=true;}
}
