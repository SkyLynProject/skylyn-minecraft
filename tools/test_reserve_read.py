"""Isolated host reserve-query witness, not a NeoForge build or runtime test.

Compile the exact production query methods with minimal inventory/host ports,
and real Core knowledge classes. Count inventory projections; do not assert
elapsed time or replace the native transfer/authority rules.
"""
import pathlib
import subprocess
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
HOST = ROOT / "neoforge-1.21.1/src/main/java/skylyn/minecraft/host/SettlementSession.java"


class ReserveQueryTests(unittest.TestCase):
    def test_host_scope(self):
        host = HOST.read_text(encoding="utf-8")
        worker = host.split("private static final class Worker {", 1)[1].split("private static", 1)[0]
        self.assertNotIn("ReserveRead", worker)
        reserve = host.split("private static int reserve(Worker w,ItemStack s,ReserveRead read){", 1)[1].split("private static boolean betterMiningToolReady(", 1)[0]
        self.assertIn("ordinaryReserve(w,s,read,false)", reserve)
        self.assertIn("terrainFree(w,read)", reserve)
        free = host.split("private static Map<String,Integer> terrainFree(Worker w,ReserveRead read){", 1)[1].split("private static int terrainDeficit(", 1)[0]
        self.assertIn("ordinaryReserve(w,new ItemStack(material),read,false)", free)
        self.assertNotIn("CraftBackend.plainStock", reserve + free)
        transfer = host.split("private String transfer(Worker w,Candidate c){", 1)[1]
        self.assertLess(transfer.index("reserve(w,s,local,localStock)"), transfer.index("dst.addItem("))
        self.assertIn("StorageExecution.same(before,w.actor.inventory().stage())", transfer)
        self.assertIn("var actualLocal=CraftBackend.plainStock(w.actor.inventory().stage());", transfer)

    def test_actual_query_methods_with_counting_ports(self):
        host = HOST.read_text(encoding="utf-8")
        start = host.index(" private static final class ReserveRead {")
        end = host.index(" private static boolean betterMiningToolReady(", start)
        production = host[start:end]
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            def write(name, text):
                p = root / name
                p.parent.mkdir(parents=True, exist_ok=True)
                p.write_text(text, encoding="utf-8")
                return p
            simple = write("net/minecraft/world/SimpleContainer.java", """
package net.minecraft.world;
public final class SimpleContainer {
 public final java.util.Map<String,Integer> counts;
 public SimpleContainer(java.util.Map<String,Integer> counts){this.counts=new java.util.HashMap<>(counts);}
}
""")
            resource = write("net/minecraft/resources/ResourceLocation.java", """
package net.minecraft.resources;
public record ResourceLocation(String key) {
 public static ResourceLocation parse(String s){return new ResourceLocation(s);}
}
""")
            harness = write("ReserveQueryHarness.java", """
import java.util.*;
import net.minecraft.world.SimpleContainer;
import net.minecraft.resources.ResourceLocation;
import skylyn.minecraft.core.*;
import skylyn.minecraft.core.SettlementPolicy.*;
public final class ReserveQueryHarness {
 static final String COBBLE="minecraft:cobblestone", DIRT="minecraft:dirt", STICK="minecraft:stick";
 static final class Items {static final String COBBLESTONE=COBBLE;}
 record ItemStack(String key){boolean is(String other){return key.equals(other);}}
 static final class BuiltInRegistries {static final Registry ITEM=new Registry();}
 static final class Registry {String get(ResourceLocation id){return id.key();}}
 static final class CraftBackend {
   static int reads;
   static Map<String,Integer> plainStock(SimpleContainer inv){reads++;return Map.copyOf(inv.counts);}
 }
 static final class Inventory {
   SimpleContainer source;
   SimpleContainer stage(){return new SimpleContainer(source.counts);}
 }
 static final class Actor {
   final UUID id=UUID.randomUUID();
   final Inventory inventory=new Inventory();
   UUID getUUID(){return id;}
   Inventory inventory(){return inventory;}
 }
 static final class Level {long getGameTime(){return 100;}}
 record Mission(UUID id,Goal goal){}
 static final class Commitments {
   Mission mission;
   Optional<Mission> current(UUID id){return Optional.ofNullable(mission);}
 }
 static final class Group {final Commitments commitments=new Commitments();boolean cx0;}
 record AdviceKey(Map<String,Integer> stock){}
 static final class Worker {
   final Actor actor=new Actor();
   final Level level=new Level();
   final Group group=new Group();
   boolean tech=true,production=true;
   TechnologyProgress.Stage stage=TechnologyProgress.Stage.FURNACE;
   LocalProductionPlan localPlan;
   Object activePlanStep;
   AdviceKey adviceKey;
   List<RecipeNeedAdvisor.Advice> advice=List.of();
   final Map<String,Integer> floors=new HashMap<>();
 }
 static boolean technology(Worker w){return w.tech;}
 static boolean productionTerrain(Worker w){return w.production;}
 static int stageReads;
 static TechnologyProgress.Stage technologyStage(Worker w){stageReads++;return w.stage;}
 static int count(Map<String,Integer> stock,String item){return stock.getOrDefault(item,0);}
 static String item(ItemStack s){return s.key();}
 // Model port: native ordinary floor and live task state, joined with actual plannedKeep.
 static int ordinaryReserve(Worker w,ItemStack s,ReserveRead read,boolean safetyUse){
   return Math.max(w.floors.getOrDefault(s.key(),0),plannedKeep(w,s,read,safetyUse));
 }
""" + production + """
 static void require(boolean ok,String label){if(!ok)throw new AssertionError(label);}
 static void reset(){CraftBackend.reads=0;stageReads=0;}
 public static void main(String[] args){
   Worker w=new Worker();
   var stock=Map.of("minecraft:coarse_dirt",2,DIRT,3,"minecraft:netherrack",1,
                    COBBLE,10,"minecraft:cobbled_deepslate",3,"minecraft:end_stone",5);
   var inv=new SimpleContainer(stock);
   w.actor.inventory.source=inv;
   var goal=TechnologyProgress.goal(TechnologyProgress.Stage.FURNACE).orElseThrow();
   var mission=new Mission(UUID.randomUUID(),goal);
   w.group.commitments.mission=mission;
   var advice=new RecipeNeedAdvisor.Advice("native",new RecipeNeedAdvisor.Root(goal.key(),"minecraft:furnace",1,88),
       RecipeNeedAdvisor.Status.FOUND,List.of(),Set.of(),1,Map.of(COBBLE,4,DIRT,1));
   w.localPlan=new LocalProductionPlan(mission.id(),advice,100);
   w.advice=List.of(advice);
   w.adviceKey=new AdviceKey(stock);
   // Independent oracle for the exact sample: ordinary floor cobble=8, dirt=1;
   // free support order 2,2,1,2,3,5 consumes the single 8-block support budget.
   var expected=Map.of("minecraft:coarse_dirt",2,DIRT,3,"minecraft:netherrack",1,
                       COBBLE,10,"minecraft:cobbled_deepslate",1,"minecraft:end_stone",0);
   for(var key:SupportMaterialAdvisor.materials()){
     reset();
     require(reserve(w,new ItemStack(key),inv)==expected.get(key),"reserve "+key);
     require(CraftBackend.reads==1,"single lazy projection "+key+" reads="+CraftBackend.reads);
     reset();
     require(reserve(w,new ItemStack(key),inv,stock)==expected.get(key),"captured reserve "+key);
     require(CraftBackend.reads==0,"pre-captured projection "+key);
   }
   reset();
   require(terrainDeficit(w)==0&&CraftBackend.reads==1,"terrain deficit single projection");
   reset();
   var read=new ReserveRead(inv);
   require(plannedKeep(w,new ItemStack(COBBLE),read,false)==8,"furnace floor");
   require(plannedKeep(w,new ItemStack(COBBLE),read,true)==0,"safety bypass");
   require(CraftBackend.reads==1,"same read for policy checks");
   // No cross-query state. Once a real furnace is held, remove furnace prep
   // demand; the old advice stock no longer agrees, and the plan is closed.
   inv.counts.put("minecraft:furnace",1);
   w.localPlan=null;
   reset();
   require(plannedKeep(w,new ItemStack(COBBLE),new ReserveRead(inv),false)==0,"prepared furnace new read");
   require(CraftBackend.reads==1,"fresh projection on new query");
   // Live floor is not memoized even while a detached inventory is reused.
   var next=new ReserveRead(inv);
   w.production=false;
   w.floors.put(DIRT,1);
   require(reserve(w,new ItemStack(DIRT),next)==1,"ordinary floor before");
   w.floors.put(DIRT,3);
   require(reserve(w,new ItemStack(DIRT),next)==3,"ordinary floor after");
   w.tech=false;w.group.commitments.mission=null;w.adviceKey=null;
   reset();
   require(reserve(w,new ItemStack(STICK),inv)==0,"unrelated item");
   require(CraftBackend.reads==0&&stageReads==0,"no unrelated scans");
   // A live mission alone (without local plan or matching advice) is not a reason to scan.
   w.group.commitments.mission=mission;
   require(reserve(w,new ItemStack(STICK),inv)==0,"inactive recipe advice");
   require(CraftBackend.reads==0&&stageReads==0,"no empty advice scans");
   System.out.println("Reserve query witness PASS");
 }
}
""")
            classes = root / "classes"
            classes.mkdir()
            sources = sorted((ROOT / "core/src/main/java").rglob("*.java")) + [simple, resource, harness]
            argfile = write("sources.txt", "\n".join(f'"{p.as_posix()}"' for p in sources) + "\n")
            subprocess.run(["javac", "--release", "21", "-encoding", "UTF-8", "-d", str(classes), "@" + str(argfile)], check=True)
            result = subprocess.run(["java", "-ea", "-cp", str(classes), "ReserveQueryHarness"], check=True, capture_output=True, text=True)
            self.assertIn("Reserve query witness PASS", result.stdout)


if __name__ == "__main__":
    unittest.main()
