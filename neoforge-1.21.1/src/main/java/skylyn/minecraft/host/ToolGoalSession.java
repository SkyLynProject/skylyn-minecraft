package skylyn.minecraft.host;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import skylyn.minecraft.core.*;
/** Experimental parent objective, one child operation at a time. */
final class ToolGoalSession implements AutoCloseable {
 private static final String GOAL="minecraft:stone_pickaxe";
 private static final class Job {
 final SkyLynMod.Actor a;final ServerLevel level;final BlockPos table,furnace;final String goal;ReplanController flow;boolean placementMove;boolean bootstrap,bootstrapGather,furnaceGoal,tableEstablished,furnaceEstablished;
 final long deadline;Future<ResourcePlanner.Answer> pending;long revision;boolean gathering,returning,smelting;String item;int target;
 Job(SkyLynMod.Actor a,ServerLevel l,BlockPos p,BlockPos f,long t){this.a=a;level=l;table=p.immutable();furnace=f==null?null:f.immutable();goal=f==null?GOAL:"minecraft:iron_pickaxe";flow=new ReplanController(goal,1,96);deadline=t+36000;}
 }
 private final SmeltSession smelt;private final MoveSession move;private final ExecutorService worker;private final GatherSession gather;private final ProductionSession production;
 private final Map<UUID,Job> jobs=new LinkedHashMap<>();private final Map<UUID,String> statuses=new HashMap<>();
 private long tick;private int cursor;
 ToolGoalSession(ExecutorService w,GatherSession g,ProductionSession p,MoveSession m,SmeltSession s){smelt=s;move=m;worker=w;gather=g;production=p;}
 private Map<String,Integer> stock(Job j){
 var m=new HashMap<String,Integer>();for(var s:j.a.inventory().snapshot().slots())m.merge(s.itemKey(),s.count(),Integer::sum);return Map.copyOf(m);
 }
 boolean bootstrap(SkyLynMod.Actor a,BlockPos p,BlockPos f){
 stop(a);if(!(a.level() instanceof ServerLevel l)||p.equals(f)||!l.hasChunkAt(p)||!l.hasChunkAt(f)||!l.getWorldBorder().isWithinBounds(p)||!l.getWorldBorder().isWithinBounds(f))return false;
 var j=new Job(a,l,p,f,tick);j.bootstrap=true;jobs.put(a.getUUID(),j);return true;
 }
 boolean assign(SkyLynMod.Actor a,BlockPos p){return assign(a,p,null);}
 boolean assign(SkyLynMod.Actor a,BlockPos p,BlockPos f){stop(a);if(!(a.level() instanceof ServerLevel l)||!CraftBackend.station(a,l,p))return false; if(f!=null&&FurnaceBackend.access(a,f)==null)return false; jobs.put(a.getUUID(),new Job(a,l,p,f,tick));return true;}
 boolean active(SkyLynMod.Actor a){return jobs.containsKey(a.getUUID());}
 String status(SkyLynMod.Actor a){var j=jobs.get(a.getUUID());return j==null?statuses.getOrDefault(a.getUUID(),"IDLE"):j.flow.state()+" "+(j.item==null?"":j.item);}
 void stop(SkyLynMod.Actor a){var j=jobs.remove(a.getUUID());if(j!=null){if(j.pending!=null)j.pending.cancel(true);j.flow.cancel();move.stop(a);smelt.stop(a);gather.stop(a);production.stop(a);statuses.put(a.getUUID(),"CANCELLED");}}
 private void finish(Job j,String s){stop(j.a);statuses.put(j.a.getUUID(),s);}
 private boolean placementReach(Job j,BlockPos target){
   if(j.placementMove&&move.active(j.a))return false;
   if(j.a.getEyePosition().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(target))<=9){j.placementMove=false;return true;}
   if(j.placementMove){finish(j,"PLACEMENT_APPROACH_FAILED");return false;}
   for(var d:List.of(net.minecraft.core.Direction.NORTH,net.minecraft.core.Direction.SOUTH,net.minecraft.core.Direction.WEST,net.minecraft.core.Direction.EAST)){
     var p=target.relative(d);
     if(!MoveSession.supported(j.a.blockPosition(),p)||!j.level.hasChunkAt(p)||!j.level.getWorldBorder().isWithinBounds(p)||!j.level.getBlockState(p).isAir()||!j.level.getBlockState(p.above()).isAir()||!j.level.getBlockState(p.below()).isFaceSturdy(j.level,p.below(),net.minecraft.core.Direction.UP))continue;
     move.assign(j.a,p);j.placementMove=true;return false;
   }
   finish(j,"NO_PLACEMENT_APPROACH");return false;
 }
 void tick(){
 tick++;if(jobs.isEmpty())return;var list=List.copyOf(jobs.values());var j=list.get(Math.floorMod(cursor++,list.size()));
 try{
 if(!j.a.isAlive()||j.a.isRemoved()||j.a.level()!=j.level||j.level.getEntity(j.a.getUUID())!=j.a||tick>j.deadline){finish(j,"UNAVAILABLE_OR_TIMEOUT");return;}
 var stock=stock(j);
 if(j.bootstrap){
   boolean tableExists=j.level.hasChunkAt(j.table)&&j.level.getBlockState(j.table).is(net.minecraft.world.level.block.Blocks.CRAFTING_TABLE);
   boolean furnaceExists=j.level.hasChunkAt(j.furnace)&&j.level.getBlockState(j.furnace).is(net.minecraft.world.level.block.Blocks.FURNACE);
   if(!tableExists){
     if(j.tableEstablished){finish(j,"TABLE_LOST");return;}
     if(j.bootstrapGather){
       if(stock.getOrDefault(j.item,0)<j.target){
         String status=gather.status(j.a);
         if(status.startsWith("BLOCKED")||status.equals("STOPPED")||status.equals("CANCELLED"))finish(j,"BOOTSTRAP_"+status);
         return;
       }
       gather.stop(j.a);j.bootstrapGather=false;j.flow=new ReplanController(j.goal,1,96);
     }
     if(stock.getOrDefault("minecraft:crafting_table",0)>0){
       if(!placementReach(j,j.table))return;
       String result=StationBackend.place(j.a,j.table);
       if(!result.equals("PLACED"))finish(j,"TABLE_"+result);
       return;
     }
     if(stock.getOrDefault("minecraft:oak_planks",0)>=4){
       String result=CraftBackend.craft(j.a,j.level,null,new CraftGrid(2,2,Collections.nCopies(4,"minecraft:oak_planks")),null,"minecraft:crafting_table",1);
       if(!result.equals("COMMITTED"))finish(j,"TABLE_"+result);
       return;
     }
     if(stock.getOrDefault("minecraft:oak_log",0)>0){
       String result=CraftBackend.craft(j.a,j.level,null,new CraftGrid(1,1,List.of("minecraft:oak_log")),null,"minecraft:oak_planks",4);
       if(!result.equals("COMMITTED"))finish(j,"PLANKS_"+result);
       return;
     }
     j.item="minecraft:oak_log";j.target=1;j.gathering=true;
     if(!gather.assign(j.a,null,1,j.item)){finish(j,"BOOTSTRAP_GATHER_REJECTED");return;}
     // Bootstrap gathering has its own explicit waiting flag.
     j.bootstrapGather=true;return;
   }
   if(j.bootstrapGather){gather.stop(j.a);j.bootstrapGather=false;}
   j.tableEstablished=true;
   if(j.furnaceEstablished&&!furnaceExists){finish(j,"FURNACE_LOST");return;}
   if(furnaceExists)j.furnaceEstablished=true;
   if(!furnaceExists&&stock.getOrDefault("minecraft:furnace",0)>0&&j.flow.state()!=ReplanController.State.WAIT_EFFECT){
     if(!placementReach(j,j.furnace))return;
     String result=StationBackend.place(j.a,j.furnace,true);
     if(!result.equals("PLACED"))finish(j,"FURNACE_"+result);
     else j.flow=new ReplanController(j.goal,1,96);
     return;
   }
   if(!furnaceExists&&j.flow.state()==ReplanController.State.COMPLETE)j.flow=new ReplanController("minecraft:furnace",1,96);
   if(!furnaceExists&&!j.furnaceGoal){j.flow=new ReplanController("minecraft:furnace",1,96);j.furnaceGoal=true;}
   if(furnaceExists&&j.furnaceGoal){if(j.pending!=null){j.pending.cancel(true);j.pending=null;}gather.stop(j.a);production.stop(j.a);move.stop(j.a);j.returning=false;j.flow=new ReplanController(j.goal,1,96);j.furnaceGoal=false;}
 }
 j.flow.observe(stock);
 switch(j.flow.state()){
 case COMPLETE -> {if(!j.furnaceGoal)finish(j,"COMPLETED");}
 case BLOCKED,CANCELLED -> finish(j,j.flow.state().name());
 case NEED_PLAN -> {
 if(j.pending==null){j.revision=j.flow.revision();String goal=j.furnaceGoal?"minecraft:furnace":j.goal;boolean furnace=j.furnace!=null&&!j.furnaceGoal;try{j.pending=worker.submit(()->ToolGoalRules.plan(stock,goal,furnace));}catch(RejectedExecutionException ex){return;}}
 else if(j.pending.isDone()){var answer=j.pending.get();j.pending=null;j.flow.accept(j.revision,answer);}
 }
 case READY -> {
 var action=j.flow.next().orElseThrow();j.item=action.item();j.target=stock.getOrDefault(j.item,0)+action.count();j.gathering=action.kind().equals("ACQUIRE");j.smelting=action.rule().equals("smelt_iron");
 BlockPos station=j.smelting?j.furnace:j.table;
 if(j.target>64){finish(j,"TARGET_LIMIT");return;}
 if(j.returning&&move.active(j.a))return;
 if(!j.gathering&&!(j.smelting?FurnaceBackend.access(j.a,station)!=null:CraftBackend.station(j.a,j.level,station))){
   if(j.returning){if(move.active(j.a))return;finish(j,"RETURN_TO_TABLE_FAILED");return;}
   for(var d:List.of(net.minecraft.core.Direction.NORTH,net.minecraft.core.Direction.SOUTH,net.minecraft.core.Direction.WEST,net.minecraft.core.Direction.EAST)){
     var p=station.relative(d);
     if(!MoveSession.supported(j.a.blockPosition(),p)||!j.level.hasChunkAt(p)||!j.level.getWorldBorder().isWithinBounds(p)||!j.level.getBlockState(p).isAir()||!j.level.getBlockState(p.above()).isAir()||!j.level.getBlockState(p.below()).isFaceSturdy(j.level,p.below(),net.minecraft.core.Direction.UP))continue;
     move.assign(j.a,p);j.returning=true;return;
   }
   finish(j,"NO_TABLE_APPROACH");return;
 }
 j.returning=false;
 boolean accepted=j.gathering?gather.assign(j.a,null,j.target,j.item):j.smelting?smelt.assign(j.a,station,1):production.assign(j.a,j.table,j.item,j.target);
 if(!accepted){finish(j,"CHILD_ADMISSION_FAILED");return;}
 j.flow.submitted(j.flow.revision());
 }
 case WAIT_EFFECT -> {
 String s=j.gathering?gather.status(j.a):j.smelting?smelt.status(j.a):production.status(j.a);
 if(stock.getOrDefault(j.item,0)>=j.target&&(!j.smelting||s.equals("COMPLETE"))){gather.stop(j.a);production.stop(j.a);j.flow.effect(j.flow.revision(),stock);}
 else if(s.startsWith("UNKNOWN")||s.startsWith("CANCELLED")||s.equals("COMPLETE")||s.startsWith("BLOCKED")||s.startsWith("ERROR")||Set.of("NOT_FOUND","BUDGET_EXHAUSTED","STATION_INVALID","CANCELLED","STOPPED","COMPLETED").contains(s)){finish(j,"CHILD_"+s);}
 }
 }
 }catch(InterruptedException ex){Thread.currentThread().interrupt();finish(j,"INTERRUPTED");}
 catch(ExecutionException|RuntimeException ex){finish(j,"ERROR_"+ex.getClass().getSimpleName());}
 }
 public void close(){for(var j:List.copyOf(jobs.values()))stop(j.a);statuses.clear();}
}
