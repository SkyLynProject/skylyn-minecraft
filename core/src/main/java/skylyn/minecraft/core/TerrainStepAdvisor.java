package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** Local engineering geometry, not a grant or a native movement receipt. */
public final class TerrainStepAdvisor {
 private TerrainStepAdvisor(){}
 public enum CellState { AIR, STABLE, HAND_BREAK_ROCK, CLEARABLE, OTHER, UNKNOWN }
 public enum Kind { WALK, FILL, CLEAR, VERIFY, BLOCKED }
 public record Advice(Kind kind,List<Cell> cells){
   public Advice{Objects.requireNonNull(kind);cells=List.copyOf(cells);}
 }
 public static Advice step(Cell from,Cell to,Map<Cell,CellState> evidence){
   if(Math.abs((long)from.x()-to.x())+Math.abs((long)from.z()-to.z())!=1||Math.abs((long)from.y()-to.y())>1)
     return new Advice(Kind.BLOCKED,List.of());
   var body=new LinkedHashSet<Cell>();body.add(to);body.add(to.offset(0,1,0));
   if(from.y()!=to.y())body.add((from.y()<to.y()?from:to).offset(0,2,0));
   var floor=to.offset(0,-1,0);
   var clear=new ArrayList<Cell>();var missing=new ArrayList<Cell>();
   for(var c:body){
     var state=evidence.getOrDefault(c,CellState.UNKNOWN);
     if(state==CellState.UNKNOWN)missing.add(c);
     else if(state==CellState.HAND_BREAK_ROCK||state==CellState.CLEARABLE)clear.add(c);
     else if(state!=CellState.AIR)return new Advice(Kind.BLOCKED,List.of(c));
   }
   var fs=evidence.getOrDefault(floor,CellState.UNKNOWN);
   if(fs==CellState.UNKNOWN)missing.add(floor);
   if(!missing.isEmpty())return new Advice(Kind.VERIFY,missing);
   if(fs==CellState.STABLE)return new Advice(clear.isEmpty()?Kind.WALK:Kind.CLEAR,clear);
   if(fs==CellState.AIR){
     var lower=evidence.getOrDefault(floor.offset(0,-1,0),CellState.UNKNOWN);
     if(lower==CellState.UNKNOWN)return new Advice(Kind.VERIFY,List.of(floor.offset(0,-1,0)));
     if(lower==CellState.STABLE)return clear.isEmpty()?new Advice(Kind.FILL,List.of(floor)):new Advice(Kind.CLEAR,clear);
   }
   return new Advice(Kind.BLOCKED,List.of(floor));
 }
}
