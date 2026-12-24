package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
import static skylyn.minecraft.core.TerrainStepAdvisor.*;
public final class TerrainAdaptationSmoke {
 public static void main(String[] args){
   assert SupportMaterialAdvisor.supported("minecraft:netherrack");
   assert SupportMaterialAdvisor.supported("minecraft:end_stone");
   assert !SupportMaterialAdvisor.supported("minecraft:sand");
   assert !SupportMaterialAdvisor.supported("minecraft:gravel");
   assert !SupportMaterialAdvisor.supported(null);
   var stock=Map.of("minecraft:dirt",3,"minecraft:netherrack",4,"minecraft:end_stone",5,"minecraft:sand",64);
   assert SupportMaterialAdvisor.stock(stock)==12&&SupportMaterialAdvisor.deficit(stock)==0;
   assert SupportMaterialAdvisor.retain("minecraft:dirt",stock)==3;
   assert SupportMaterialAdvisor.retain("minecraft:netherrack",stock)==4;
   assert SupportMaterialAdvisor.retain("minecraft:end_stone",stock)==1;
   assert SupportMaterialAdvisor.deficit(Map.of("minecraft:dirt",3))==5;
   var from=new Cell(0,64,0);var to=from.offset(1,0,0);var floor=to.offset(0,-1,0);
   var e=new HashMap<Cell,CellState>();
   e.put(to,CellState.AIR);e.put(to.offset(0,1,0),CellState.AIR);e.put(floor,CellState.AIR);
   e.put(floor.offset(0,-1,0),CellState.STABLE);
   assert step(from,to,e).equals(new Advice(Kind.FILL,List.of(floor)));
   e.remove(floor.offset(0,-1,0));assert step(from,to,e).kind()==Kind.VERIFY;
   e.put(floor.offset(0,-1,0),CellState.OTHER);
   assert step(from,to,e).kind()==Kind.BLOCKED;
   e.put(floor,CellState.STABLE);assert step(from,to,e).kind()==Kind.WALK;
   e.put(to,CellState.HAND_BREAK_ROCK);assert step(from,to,e).equals(new Advice(Kind.CLEAR,List.of(to)));
   e.put(to.offset(0,1,0),CellState.OTHER);assert step(from,to,e).kind()==Kind.BLOCKED;
   e.remove(to.offset(0,1,0));assert step(from,to,e).kind()==Kind.VERIFY;
   assert step(from,to.offset(0,2,0),e).kind()==Kind.BLOCKED;
   var upper=from.offset(1,1,0);var up=new HashMap<Cell,CellState>();
   up.put(upper,CellState.AIR);up.put(upper.offset(0,1,0),CellState.AIR);up.put(upper.offset(0,-1,0),CellState.STABLE);
   assert step(from,upper,up).kind()==Kind.VERIFY;
   up.put(from.offset(0,2,0),CellState.HAND_BREAK_ROCK);
   assert step(from,upper,up).cells().equals(List.of(from.offset(0,2,0)));
   assert MiningAdvisor.estimate(new MiningAdvisor.Evidence("minecraft:stone",1.5,1,false,false)).status()==MiningAdvisor.Status.NO_HARVEST;
   assert MiningAdvisor.emptyHandGeometry("minecraft:stone",1.5).ticks()==150;
   var map=new ObservedWorldMap(64);var actor=UUID.randomUUID();
   map.observe(to,"minecraft:dirt",actor,100);map.observe(from,"minecraft:sand",actor,100);
   assert map.localFacts(from,100,400,3,24,SupportMaterialAdvisor::supported).size()==1;
   assert map.localFacts(from,501,400,3,24,SupportMaterialAdvisor::supported).isEmpty();
   var old=new ObservedWorldMap(64);old.restoreHistory(map.snapshot());
   assert old.localFacts(from,100,400,3,24,SupportMaterialAdvisor::supported).isEmpty();
   var journey=new ReturnJourney(from,from);assert journey.begin(from,to,c->true);journey.cancelPending();
   assert !journey.observe(to,true)&&journey.begin(from,to,c->true);
   System.out.println("PASS: stable support pool, bounded reserve, known geometry, no-harvest vs hand break, current map and return retry");
 }
}
