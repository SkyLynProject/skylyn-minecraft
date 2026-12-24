package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
import static skylyn.minecraft.core.EngineeringKnowledge.*;
public final class EngineeringKnowledgeSmoke{
 public static void main(String[] args){
   var soil=new CellEvidence(Surface.SOIL,true,true,false);
   assert clear(soil).equals(List.of(Need.CLEAR));
   assert clearancePlan(soil).candidates().get(0).steps().equals(List.of("clear_soil"));
   assert clear(new CellEvidence(Surface.NATURAL_LEAVES,true,true,false)).equals(List.of(Need.CLEAR));
   assert clearancePlan(new CellEvidence(Surface.NATURAL_LEAVES,true,true,false)).candidates().get(0).steps().equals(List.of("clear_leaves"));
   assert clear(new CellEvidence(Surface.UNKNOWN,true,true,true)).equals(List.of(Need.VERIFY));
   assert clearancePlan(new CellEvidence(Surface.UNKNOWN,true,true,true)).candidates().isEmpty();
   assert clearancePlan(new CellEvidence(Surface.SOIL,false,true,false)).candidates().isEmpty();
   assert clearancePlan(new CellEvidence(Surface.ROCK,true,true,false)).candidates().isEmpty();
   assert clear(new CellEvidence(Surface.SOIL,true,false,false)).equals(List.of(Need.VERIFY));
   assert clearancePlan(new CellEvidence(Surface.ROCK,true,true,true)).candidates().get(0).steps().equals(List.of("excavate_rock"));
   var evidence=new HashSet<>(cellConditions(soil));
   evidence.addAll(Set.of("observed_empty_floor","stable_attachment","safe_placement","observed_light_site","observed_return_link"));
   var solved=solve(Map.of("support_material",1,"torch",1),evidence,Set.of("usable_section"),128,4,4);
   assert !solved.candidates().isEmpty();
   var steps=solved.candidates().get(0).steps();assert steps.size()==4&&steps.get(3).equals("verify_route");
   assert solved.candidates().get(0).state().stock().isEmpty();
   assert solve(Map.of("torch",1),evidence,Set.of("usable_section"),128,4,4).candidates().isEmpty();
   assert !solved.candidates().get(0).state().conditions().contains("observed_soil");
   var p=new Cell(0,64,0);var mine=new MineSitePlan(p,1,0,true);
   assert mine.cells().equals(EngineeringTemplates.mineCells(p,1,0,true));
   assert mine.observedAir(mine.id(),mine.next().orElseThrow(),true);
   assert mine.observedAir(mine.id(),mine.next().orElseThrow(),true);
   var foot=mine.next().orElseThrow();assert mine.ownsIncompleteColumn(foot);
   assert !mine.ownsIncompleteColumn(p.offset(0,-1,0));
   assert mine.observed(mine.id(),foot,true);
   assert mine.completedStands().equals(List.of(p,foot));
   assert !mine.ownsIncompleteColumn(foot);
   var body=new HashMap<Cell,Boolean>();returnClearance(mine.completedStands()).forEach(c->body.put(c,true));
   var support=new HashMap<Cell,Boolean>();mine.completedStands().forEach(c->support.put(c.offset(0,-1,0),true));
   assert route(mine.completedStands(),body,support).state()==RouteState.USABLE_GEOMETRY;
   var head=foot.offset(0,2,0);body.remove(head);
   assert route(mine.completedStands(),body,support).state()==RouteState.UNKNOWN;
   body.put(head,false);assert route(mine.completedStands(),body,support).state()==RouteState.BLOCKED;
   body.put(head,true);support.put(foot.offset(0,-1,0),false);
   assert route(mine.completedStands(),body,support).state()==RouteState.BLOCKED;
   var horizontal=new MineSitePlan(p,0,1);assert horizontal.observedAir(horizontal.id(),horizontal.next().orElseThrow(),true);
   var observed=new HashSet<Cell>();for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++)observed.add(p.offset(x,0,z));
   var plans=EngineeringTemplates.fit(p,observed,Map.of(),Set.of());assert plans.size()==4;
   for(var plan:plans){
     assert plan.slots().size()==6&&new HashSet<>(plan.slots().values()).size()==6;
     assert Collections.disjoint(plan.aisle(),plan.slots().values());
     assert plan.aisle().containsAll(plan.service().values());
     for(var slot:plan.slots().entrySet())assert Math.abs(slot.getValue().x()-plan.service().get(slot.getKey()).x())+Math.abs(slot.getValue().z()-plan.service().get(slot.getKey()).z())==1;
   }
   var first=plans.get(0);
   var warehouse=EngineeringTemplates.warehouse(p,first.rotation(),"minecraft:oak_planks");
   assert warehouse.slots().size()==4&&warehouse.materials().get("minecraft:chest")==4;
   assert warehouse.materials().get("minecraft:oak_planks")==warehouse.shell().size();
   for(var slot:warehouse.slots().entrySet()){
     assert first.slots().get(slot.getKey()).equals(slot.getValue());
     for(int y=0;y<=2;y++){var c=slot.getValue().offset(0,y,0);assert warehouse.shell().stream().noneMatch(w->w.cell().equals(c));}
   }
   for(int y=0;y<2;y++){var c=warehouse.entrance().offset(0,y,0);assert warehouse.shell().stream().noneMatch(w->w.cell().equals(c));}
   assert EngineeringTemplates.fit(p,observed,Map.of("table",first.slots().get("table")),Set.of()).size()==1;
   assert EngineeringTemplates.fit(p,observed,Map.of("table",p),Set.of()).isEmpty();
   assert EngineeringTemplates.fit(p,Set.of(p),Map.of(),Set.of()).isEmpty();
   assert EngineeringTemplates.fit(p,observed,Map.of("table",first.slots().get("table")),Set.of(first.slots().get("materials"))).isEmpty();
   assert EngineeringTemplates.probes(p,null).containsAll(first.slots().values());
   System.out.println("PASS: condition/effect composition, unknown/blocked evidence, template fit, excavation order and stair return geometry");
 }
}
