package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** L2 bounded excavation intent. Future cells are proposals, not observed geology. */
public final class MineSitePlan {
 private final UUID id=UUID.randomUUID();
 private final Cell entrance;private final List<Cell> cells;private int progress;private boolean blocked;
 public MineSitePlan(Cell entrance,int dx,int dz){
   if(Math.abs(dx)+Math.abs(dz)!=1)throw new IllegalArgumentException();
   this.entrance=Objects.requireNonNull(entrance);
   var c=new ArrayList<Cell>();for(int i=1;i<=3;i++){c.add(entrance.offset(dx*i,1,dz*i));c.add(entrance.offset(dx*i,0,dz*i));}cells=List.copyOf(c);
 }
 public UUID id(){return id;} public Cell entrance(){return entrance;}
 public List<Cell> cells(){return cells;}public int progress(){return progress;}
 public boolean terminal(){return blocked||progress==cells.size();}
 public Optional<Cell> next(){return terminal()?Optional.empty():Optional.of(cells.get(progress));}
 public Cell service(){return progress<2?entrance:cells.get((progress/2)*2-1);}
 public boolean observed(UUID project,Cell cell,boolean removed){if(!id.equals(project)||!removed||!next().filter(cell::equals).isPresent())return false;progress++;return true;}
 public void block(){blocked=true;}
}
