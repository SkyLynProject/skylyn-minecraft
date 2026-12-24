package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
import static skylyn.minecraft.core.TerrainStepAdvisor.*;
public final class TerrainRouteSmoke {
 public static void main(String[] args){
   var start=new Cell(0,0,0);var east=start.offset(1,0,0);var up=start.offset(0,1,1);var west=start.offset(-1,0,0);
   var goal=new Cell(6,0,0);
   var walk=new TerrainRouteAdvisor.Step(east,new Advice(Kind.WALK,List.of()),0);
   var fill=new TerrainRouteAdvisor.Step(east,new Advice(Kind.FILL,List.of(east.offset(0,-1,0))),20);
   var blocked=new TerrainRouteAdvisor.Step(east,new Advice(Kind.VERIFY,List.of()),0);
   assert TerrainRouteAdvisor.rank(start,goal,false,List.of(fill,walk,blocked,new TerrainRouteAdvisor.Step(west,walk.advice(),0)),Set.of()).equals(List.of(walk,fill));
   assert TerrainRouteAdvisor.rank(start,goal,false,List.of(walk),Set.of(east)).isEmpty();
   assert TerrainRouteAdvisor.rank(start,new Cell(0,8,0),true,List.of(new TerrainRouteAdvisor.Step(up,new Advice(Kind.CLEAR,List.of(up)),150)),Set.of()).size()==1;
   var b=new TerrainRouteAdvisor.Budget(2);assert b.begin(start,east)&&!b.begin(start,east)&&b.begin(east,start)&&b.exhausted()&&!b.begin(start,up);b.reset();assert b.available(start,east);
   var e=new HashMap<Cell,CellState>();e.put(east,CellState.CLEARABLE);e.put(east.offset(0,1,0),CellState.AIR);e.put(east.offset(0,-1,0),CellState.AIR);e.put(east.offset(0,-2,0),CellState.STABLE);
   assert step(start,east,e).kind()==Kind.CLEAR;e.put(east,CellState.AIR);assert step(start,east,e).kind()==Kind.FILL;
   var journey=new ReturnJourney(goal,start);assert journey.begin(start,east,c->true);journey.rejectPending();
   assert !journey.begin(start,east,c->true);journey.repaired(east);assert journey.begin(start,east,c->true)&&journey.observe(east,true);
   var intent=new MissionIntent.Constraint(MissionIntent.Form.OPEN,null,Set.of(),Set.of(MissionIntent.Effect.TERRAIN_MODIFICATION));
   assert !intent.permits(WorkDirector.Kind.ROAD,"gap",MissionIntent.Relation.DEPENDENCY,Set.of(MissionIntent.Effect.TERRAIN_MODIFICATION));
   var floor=east.offset(0,-1,0);var project=new EngineeringProject(List.of(new EngineeringProject.Work(floor,"minecraft:air","minecraft:netherrack","minecraft:netherrack")));
   assert !project.observed(project.id(),floor,"minecraft:air","minecraft:netherrack",0);
   assert !project.observed(project.id(),floor,"minecraft:stone","minecraft:netherrack",1);
   assert project.observed(project.id(),floor,"minecraft:air","minecraft:netherrack",1)&&project.accepted();
   assert !project.observed(project.id(),floor,"minecraft:air","minecraft:netherrack",1);
   var distress=new TerrainDistress();var id=UUID.randomUUID();assert distress.report(new TerrainDistress.Notice(id,start,goal,east,10));
   assert !distress.report(new TerrainDistress.Notice(id,west,goal,null,9));assert distress.current(610).size()==1;assert distress.current(611).isEmpty();
   assert distress.report(new TerrainDistress.Notice(id,start,goal,null,612));distress.clear(id);assert distress.current(612).isEmpty();
 }
}
