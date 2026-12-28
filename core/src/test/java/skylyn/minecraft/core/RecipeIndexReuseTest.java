package skylyn.minecraft.core;

import java.util.*;
import java.util.concurrent.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;

/** Cache lifetime is the immutable captured catalog, never a live decision. */
public final class RecipeIndexReuseTest {
 static void check(boolean value){if(!value)throw new AssertionError();}
 static RuleCatalog.Ingredient in(int n,String... keys){return new RuleCatalog.Ingredient(Set.of(keys),n);}
 static RuleCatalog.Recipe r(String id,String out,String station,int count,RuleCatalog.Ingredient... inputs){
  return new RuleCatalog.Recipe(id,List.of(inputs),out,count,station);
 }
 public static void main(String[] args)throws Exception{
  var furnace=r("f","minecraft:furnace","table",1,in(8,"minecraft:cobblestone","minecraft:blackstone"));
  var pick=r("p","minecraft:stone_pickaxe","table",1,in(3,"minecraft:cobblestone","minecraft:blackstone"),in(2,"stick"));
  var heat=r("h","minecraft:iron_ingot","furnace",1,in(1,"minecraft:raw_iron"),in(1,"minecraft:coal","charcoal"));
  var basic=r("b","planks","personal",4,in(1,"oak","birch"));
  var table=new RuleCatalog("rev1",List.of(furnace,pick,basic));var small=new RuleCatalog("small",List.of(basic));
  var index=new Index(table,small,List.of(heat));
  // Race the first publication and verify that all readers see the same completed view.
  var pool=Executors.newFixedThreadPool(8);Index tech;
  try{
   var jobs=new ArrayList<Callable<Index>>();for(int i=0;i<128;i++)jobs.add(index::technologyView);
   var results=pool.invokeAll(jobs);tech=results.get(0).get();for(var f:results)check(f.get()==tech);
  }finally{pool.shutdownNow();}
  check(tech!=index&&tech==tech.technologyView()&&tech.revision().equals(index.revision()));
  check(index.inputs("minecraft:furnace").equals(Set.of("minecraft:blackstone","minecraft:cobblestone")));
  check(tech.inputs("minecraft:furnace").equals(Set.of("minecraft:cobblestone")));
  check(tech.inputs("minecraft:stone_pickaxe").equals(Set.of("minecraft:cobblestone","stick")));
  check(tech.inputs("minecraft:iron_ingot").equals(Set.of("minecraft:raw_iron","minecraft:coal")));
  check(index.inputs("minecraft:iron_ingot").contains("charcoal"));
  check(index.inputs("missing").isEmpty());check(index.inputs("planks")==index.inputs("planks"));
  check(new ArrayList<>(index.inputs("planks")).equals(List.of("birch","oak")));
  try{index.inputs("planks").add("bad");throw new AssertionError();}catch(UnsupportedOperationException expected){}
  var replacement=new Index(new RuleCatalog("rev2",List.of(r("b","planks","personal",4,in(1,"spruce")))),new RuleCatalog("small2",List.of()));
  check(replacement.inputs("planks").equals(Set.of("spruce"))&&replacement.technologyView()!=tech);
  check(replacement.technologyView().inputs("minecraft:furnace").isEmpty());
  check(index.inputs("planks").equals(Set.of("birch","oak")));
  var root=new Root("facility","minecraft:furnace",1,1);
  for(int cobble=0;cobble<=8;cobble++)for(int black=0;black<=8;black++){
   var stock=Map.of("minecraft:cobblestone",cobble,"minecraft:blackstone",black);
   check(plan(index,stock,List.of(),true,root,1000).status()==(cobble==8||black==8?Status.FOUND:Status.NO_PLAN));
   check(plan(tech,stock,List.of(),true,root,1000).status()==(cobble==8?Status.FOUND:Status.NO_PLAN));
  }
  System.out.println("PASS: 128 concurrent readers, immutable input keys, catalog replacement, 162 ordinary/technology plans");
 }
}
