package skylyn.minecraft.host;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import skylyn.minecraft.core.*;

/**
 * M60 production experiment: server-side owner of autonomous work.
 * Explicit operator land lease, no sleep schedule, no legacy script fallback.
 * Native backends remain narrow adapters; this is not general mod/plugin claim support.
 */
final class SettlementSession {
 private static final int HORIZONTAL=24,VERTICAL=12,MAX_ACTORS=16;
 private static final long LEASE=24000L*7;
 private record Candidate(WorkDirector.Offer offer,BlockPos pos,String item,int quantity,Mob enemy,UUID drop,String claim){}
 private record Warehouse(BlockPos pos,ChestBlockEntity identity,String category,Map<String,Integer> observed){}
 static final class Group {
   final UUID id=UUID.randomUUID();final ServerLevel level;final SharedFacilityBoard<BlockPos> board=new SharedFacilityBoard<>();
   final Map<String,Warehouse> warehouses=new HashMap<>();
   final Map<BlockPos,Seen> resources=new LinkedHashMap<>();final Map<BlockPos,Integer> traffic=new LinkedHashMap<>();
   Group(ServerLevel l){level=l;}
 }
 private record Seen(BlockPos pos,BlockState state,String output,long at){}
 private static final class Worker {
   final SkyLynMod.Actor actor;final ServerLevel level;final BlockPos home;final long expires;final Group group;
   final Map<String,Long> cooldown=new HashMap<>();final Map<BlockPos,Integer> traffic=new LinkedHashMap<>();
   final Map<BlockPos,Seen> resources=new LinkedHashMap<>();final Map<String,Warehouse> warehouses=new HashMap<>();
   BlockPos last,station,furnace,scanOrigin;int scan;long sample,lastStarve,lastHeartbeat,lastHeal,lastThreatCheck=-100,nextDecision,lastBlocked=-100;Mob cachedThreat;String buildRole;WorkDirector.Ledger.Task task;Candidate selected;
   String phase="IDLE";final Set<UUID> priorDrops=new HashSet<>();long ready;FoodExecution.Candidate food;BlockState expected;
   Worker(SkyLynMod.Actor a,ServerLevel l,Group g){actor=a;level=l;group=g;home=a.blockPosition().immutable();expires=l.getGameTime()+LEASE;}
 }
 private final Map<UUID,Worker> workers=new LinkedHashMap<>();
 private final WorkDirector.Ledger ledger=new WorkDirector.Ledger();
 private final MoveSession move;private final MiningSession mine;private final PickupSession pickup;
 private final ProductionSession production;private final CombatSession combat;private final SmeltSession smelt;
 private final FairWork observations=new FairWork(),decisions=new FairWork(),urgent=new FairWork();
 private static final List<BlockPos> SENSE_OFFSETS=offsets();
 private static List<BlockPos> offsets(){var out=new ArrayList<BlockPos>();for(int y=-2;y<=2;y++)for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++)out.add(new BlockPos(x,y,z));out.sort(Comparator.comparingDouble(p->p.distSqr(BlockPos.ZERO)));return List.copyOf(out);}
 SettlementSession(MoveSession m,MiningSession n,PickupSession p,ProductionSession c,CombatSession b,SmeltSession s){move=m;mine=n;pickup=p;production=c;combat=b;smelt=s;}
 int size(){return workers.size();}
 int availableSlots(){return Math.max(0,MAX_ACTORS-workers.size());}
 boolean owns(SkyLynMod.Actor a){return workers.containsKey(a.getUUID());}
 boolean grant(SkyLynMod.Actor a,Group group){
   if(!(a.level() instanceof ServerLevel l)||!a.isAlive()||workers.size()>=MAX_ACTORS||group.level!=l)return false;
   var w=new Worker(a,l,group);workers.put(a.getUUID(),w);a.autonomous=true;report(w,"REGISTER","group="+group.id+" zone=24x12 lease="+LEASE);return true;
 }
 private static void report(Worker w,String event,String detail){
   var a=w.actor;String safe=detail.replace('\n',' ').replace('\r',' ');
   a.autoStatus=event+" "+safe;
   SkyLynMod.LOG.info("SKYLYN_WORK tick="+w.level.getGameTime()+" actor="+a.getUUID()+" task="+(w.task==null?"none":w.task.id())+" event="+event+" pos="+a.blockPosition().toShortString()+" "+safe);
 }
 String status(SkyLynMod.Actor a){var w=workers.get(a.getUUID());return w==null?"no production lease":"group="+w.group.id+" phase="+w.phase+" action="+a.visualAction()+" task="+(w.task==null?"none":w.task.id()+" "+w.task.offer().identity())+" observed="+w.resources.size()+" shared_observed="+w.group.resources.size()+" roads="+w.group.traffic.size()+" warehouses="+w.warehouses.size()+" movement="+move.diagnostic(a)+" until="+w.expires;}
 private static boolean live(Worker w){var a=w.actor;var l=w.level;return a.autonomous&&a.isAlive()&&!a.isRemoved()&&a.level()==l&&l.getEntity(a.getUUID())==a&&l.getGameTime()<=w.expires;}
 private static boolean inside(Worker w,BlockPos p){return Math.abs(p.getX()-w.home.getX())<=HORIZONTAL&&Math.abs(p.getZ()-w.home.getZ())<=HORIZONTAL&&Math.abs(p.getY()-w.home.getY())<=VERTICAL;}
 private static boolean known(Worker w,BlockPos p){return inside(w,p)&&!w.level.isOutsideBuildHeight(p)&&w.level.hasChunkAt(p)&&w.level.getWorldBorder().isWithinBounds(p);}
 /** Explicit selected region is necessary but not sufficient. Buffer known human edits and recheck every mutation. */
 private static boolean land(Worker w,BlockPos p){
   if(!known(w,p)||!w.level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING))return false;
   for(int dx:new int[]{-1,1})for(int dz:new int[]{-1,1})for(int dy:new int[]{-1,1})
     if(!known(w,p.offset(dx,dy,dz)))return false;
   if(HumanProtection.protectedNear(w.level,p))return false;
   return true;
 }
 private static boolean sight(Worker w,BlockPos p,boolean air){return sight(w,p,air,false);}
 private static boolean walkSight(Worker w,BlockPos p){return sight(w,p,true,true);}
 private static boolean sight(Worker w,BlockPos p,boolean air,boolean walking){
   if(!known(w,p)||w.actor.getEyePosition().distanceToSqr(Vec3.atCenterOf(p))>100)return false;
   // Do not trace through unloaded chunks.
   var from=w.actor.blockPosition();
   for(int x=Math.min(from.getX(),p.getX())>>4;x<=(Math.max(from.getX(),p.getX())>>4);x++)
    for(int z=Math.min(from.getZ(),p.getZ())>>4;z<=(Math.max(from.getZ(),p.getZ())>>4);z++)
     if(!w.level.hasChunkAt(new BlockPos(x*16,p.getY(),z*16)))return false;
   var hit=w.level.clip(new ClipContext(w.actor.getEyePosition(),Vec3.atCenterOf(p),walking?ClipContext.Block.COLLIDER:ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,w.actor));
   return air?hit.getType()==HitResult.Type.MISS:hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(p);
 }
 private static boolean walkStand(Worker w,BlockPos p){return known(w,p)&&known(w,p.above())&&known(w,p.below())&&MoveSession.stand(w.level,p);}
 private static boolean stand(Worker w,BlockPos p){
   if(!known(w,p)||!known(w,p.above())||!known(w,p.below()))return false;
   var l=w.level;var floor=l.getBlockState(p.below());
   return l.getBlockState(p).isAir()&&l.getBlockState(p.above()).isAir()&&floor.isFaceSturdy(l,p.below(),Direction.UP)&&floor.getFluidState().isEmpty()&&!floor.is(Blocks.MAGMA_BLOCK);
 }
 private static boolean reach(Worker w,BlockPos p,boolean air){return w.actor.getEyePosition().distanceToSqr(Vec3.atCenterOf(p))<=9&&sight(w,p,air);}
 private String claim(Worker w,BlockPos p){return w.level.dimension().location()+":"+p.asLong();}
 private void halt(Worker w){move.stop(w.actor);mine.stop(w.actor);MiningAuthority.revoke(w.actor.getUUID());pickup.stop(w.actor);production.stop(w.actor);combat.stop(w.actor);smelt.stop(w.actor);}
 void revoke(SkyLynMod.Actor a){
   var w=workers.remove(a.getUUID());if(w==null)return;
   halt(w);w.group.board.releaseActor(a.getUUID());a.clearPresentation(a.visualAction());if(w.task!=null)ledger.finish(w.task);w.task=null;a.autonomous=false;report(w,"REVOKED","production lease lost");
 }
 void close(){for(var w:List.copyOf(workers.values()))revoke(w.actor);}
 /** Run before all native jobs each tick, so stale authority cannot submit. */
 void beforeTick(){
   for(var w:List.copyOf(workers.values())){
     if(!live(w)){revoke(w.actor);continue;}
     if(!inside(w,w.actor.blockPosition())){revoke(w.actor);continue;}
     if(w.task!=null&&w.selected.offer().kind()==WorkDirector.Kind.DEFEND&&w.selected.enemy()!=null&&w.selected.enemy().isAlive()&&!inside(w,w.selected.enemy().blockPosition())){
       finish(w,false,"THREAT_LEFT_SCOPE");continue;
     }
     if(w.task!=null&&w.selected.pos()!=null&&w.selected.offer().kind()!=WorkDirector.Kind.SCOUT&&!land(w,w.selected.pos())){
       finish(w,false,"LAND_REVOKED");continue;
     }
     if(w.task!=null&&w.buildRole!=null&&!w.group.board.reserve(w.buildRole,w.actor.getUUID(),w.level.getGameTime(),w.level.getGameTime()+300)){finish(w,false,"FACILITY_ALREADY_AVAILABLE");continue;}
     var p=w.actor.blockPosition().immutable();
     if(!p.equals(w.last)&&w.actor.onGround()){
       if(w.traffic.size()<4096||w.traffic.containsKey(p))w.traffic.merge(p,1,(a,b)->Math.min(1000,a+b));
       if(w.group.traffic.size()<4096||w.group.traffic.containsKey(p))w.group.traffic.merge(p,1,(a,b)->Math.min(1000,a+b));
       w.last=p;
     }
   }
 }
 void tick(){
   if(workers.isEmpty())return;
   var ws=List.copyOf(workers.values());
   // L3 progress is polled for every active actor each tick. Heavy decisions/observation are separately bounded.
   for(var w:ws){
     if(!live(w))continue;long now=w.level.getGameTime();
     long elapsed=Math.max(0,now-w.sample);
     if(w.sample!=0){long total=w.actor.hungerTicks+Math.min(elapsed,200);w.actor.hungerTicks=(int)(total%600);if(total>=600)w.actor.hunger=Math.max(0,w.actor.hunger-(int)(total/600));}
     w.sample=now;
     try{
       if(w.actor.hunger==0&&now-w.lastStarve>=80){w.lastStarve=now;w.actor.hurt(w.level.damageSources().starve(),1.0f);if(!w.actor.isAlive())continue;}
       // Stagger threat sensing (up to four ticks) instead of one actor every N ticks.
       if(now-w.lastThreatCheck>=4&&(Math.floorMod(w.actor.getUUID().hashCode(),4)==Math.floorMod(now,4)||now-w.lastThreatCheck>=8)){
         w.cachedThreat=threat(w);w.lastThreatCheck=now;
       }
       var threat=w.cachedThreat;if(threat!=null&&!threat.isAlive())threat=w.cachedThreat=null;
       if(threat==null&&w.actor.hunger>=18&&w.actor.getHealth()<w.actor.getMaxHealth()&&now-w.lastHeal>=200){w.lastHeal=now;w.actor.hunger--;w.actor.heal(1.0f);}
       if(threat!=null&&w.task!=null&&w.selected.offer().kind()!=WorkDirector.Kind.DEFEND&&w.selected.offer().kind()!=WorkDirector.Kind.EVADE)
         finish(w,false,"PREEMPTED_BY_THREAT");
       if(w.task!=null)advance(w);
       if(now-w.lastHeartbeat>=100){w.lastHeartbeat=now;report(w,"OBSERVE","phase="+w.phase+" action="+w.actor.visualAction()+" movement="+move.diagnostic(w.actor)+" hunger="+w.actor.hunger+" hp="+w.actor.getHealth()+" ground="+w.actor.onGround()+" water="+w.actor.isInWater()+" resources="+w.resources.size()+" shared_resources="+w.group.resources.size()+" production="+production.status(w.actor)+" pickup="+pickup.status(w.actor));}
     }catch(RuntimeException ex){if(w.task!=null)finish(w,false,"EXCEPTION_"+ex.getClass().getSimpleName());else report(w,"ERROR",ex.getClass().getSimpleName());}
   }
   // Fixed global sensing budget, near-first. Never perform a full volume scan per actor in one tick.
   for(var w:observations.slice(ws,2))if(live(w))try{observe(w);}catch(RuntimeException ex){report(w,"OBSERVE_ERROR",ex.getClass().getSimpleName());}
   var ready=ws.stream().filter(w->live(w)&&w.task==null&&w.actor.onGround()&&!w.actor.isInWater()&&(w.cachedThreat!=null||w.level.getGameTime()>=w.nextDecision)).toList();
   // A separate urgent slot does not starve routine decisions.
   var urgentNow=urgent.slice(ready.stream().filter(w->w.cachedThreat!=null).toList(),1);
   var admitted=new ArrayList<Worker>(urgentNow);admitted.addAll(decisions.slice(ready.stream().filter(w->!urgentNow.contains(w)).toList(),2));
   for(var w:admitted)try{
     choose(w,w.cachedThreat);if(w.task==null)w.nextDecision=w.level.getGameTime()+5;
   }catch(RuntimeException ex){if(w.task!=null)finish(w,false,"EXCEPTION_"+ex.getClass().getSimpleName());else{w.nextDecision=w.level.getGameTime()+10;report(w,"ERROR",ex.getClass().getSimpleName());}}
 }
 private static Mob threat(Worker w){
   Mob best=null;double dist=64;
   for(var m:w.level.getEntitiesOfClass(Mob.class,w.actor.getBoundingBox().inflate(8),e->e instanceof Enemy&&e.isAlive()&&w.actor.hasLineOfSight(e))){
     double d=w.actor.distanceToSqr(m);if(d<dist){best=m;dist=d;}
   }return best;
 }
 private static String id(BlockState state){return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();}
 private static String item(ItemStack stack){return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();}
 private static boolean naturalLog(Worker w,BlockPos p){
   // Conservative domain recognizer: visible canopy in the immediate column/neighborhood.
   for(int dy=1;dy<=5;dy++)for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
     var q=p.offset(dx,dy,dz);
     if(known(w,q)&&w.level.getBlockState(q).is(BlockTags.LEAVES)&&sight(w,q,false))return true;
   }return false;
 }
 private static String resource(Worker w,BlockPos p,BlockState s){
   if(s.hasBlockEntity()||!BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace().equals("minecraft"))return null;
   if(s.is(BlockTags.LOGS))return naturalLog(w,p)?id(s):null;
   if(s.is(Blocks.SWEET_BERRY_BUSH)&&s.getValue(SweetBerryBushBlock.AGE)>=2)return "minecraft:sweet_berries";
   if(s.is(Blocks.STONE)||s.is(Blocks.COBBLESTONE))return "minecraft:cobblestone";
   if(s.is(Blocks.COAL_ORE)||s.is(Blocks.DEEPSLATE_COAL_ORE))return "minecraft:coal";
   if(s.is(Blocks.IRON_ORE)||s.is(Blocks.DEEPSLATE_IRON_ORE))return "minecraft:raw_iron";
   return null;
 }
 /** Slice observation work; no omniscient mining through walls. */
 private void observe(Worker w){
   var now=w.level.getGameTime();var origin=w.actor.blockPosition();
   w.resources.values().removeIf(s->now-s.at()>400||!known(w,s.pos()));
   w.group.resources.values().removeIf(s->now-s.at()>400);
   if(w.scanOrigin==null||origin.distSqr(w.scanOrigin)>9){w.scanOrigin=origin.immutable();w.scan=0;}
   for(int n=0;n<48;n++){
     var p=w.scanOrigin.offset(SENSE_OFFSETS.get(Math.floorMod(w.scan++,SENSE_OFFSETS.size())));
     if(!known(w,p))continue;
     var state=w.level.getBlockState(p);
     if(!(state.is(BlockTags.LOGS)||state.is(Blocks.SWEET_BERRY_BUSH)||state.is(Blocks.STONE)||state.is(Blocks.COBBLESTONE)||state.is(Blocks.COAL_ORE)||state.is(Blocks.DEEPSLATE_COAL_ORE)||state.is(Blocks.IRON_ORE)||state.is(Blocks.DEEPSLATE_IRON_ORE)))continue;
     if(!sight(w,p,false)||!land(w,p))continue;
     var shared=w.group.resources.get(p);
     // Reuse a recent semantic observation ONLY after this actor independently confirms state and visibility.
     // Its original timestamp is retained so canopy recognition cannot be extended indefinitely.
     Seen observed=shared!=null&&state.equals(shared.state())&&now-shared.at()<60?shared:null;
     if(observed==null){String output=resource(w,p,state);if(output==null){w.group.resources.remove(p);w.resources.remove(p);continue;}observed=new Seen(p.immutable(),state,output,now);}
     if(w.resources.size()<256||w.resources.containsKey(p))w.resources.put(p.immutable(),observed);
     if(w.group.resources.size()<512||w.group.resources.containsKey(p))w.group.resources.put(p.immutable(),observed);
   }
 }
 private static boolean canMine(Worker w,BlockState state){
   if(!state.requiresCorrectToolForDrops())return true;
   for(int i=0;i<36;i++)if(w.actor.inventory().toolAt(i).isCorrectToolForDrops(state))return true;
   return false;
 }
 private static int count(Map<String,Integer> stock,String item){return stock.getOrDefault(item,0);}
 private static boolean hasPick(Worker w){
   for(int i=0;i<36;i++)if(w.actor.inventory().toolAt(i).is(net.minecraft.tags.ItemTags.PICKAXES))return true;
   return false;
 }
 private static boolean ironOreTool(Worker w){
   for(int i=0;i<36;i++)if(w.actor.inventory().toolAt(i).isCorrectToolForDrops(Blocks.IRON_ORE.defaultBlockState()))return true;
   return false;
 }
 private static boolean weapon(Worker w){
   if(!w.actor.getMainHandItem().isEmpty())return true;
   for(int i=0;i<36;i++)if(w.actor.inventory().toolAt(i).is(net.minecraft.tags.ItemTags.SWORDS))return true;
   return false;
 }
 private void offer(List<Candidate> out,Worker w,WorkDirector.Kind kind,String target,BlockPos pos,String item,int quantity,double benefit,double effort,Mob enemy,UUID drop,boolean exclusive){
   String claim=drop!=null?w.level.dimension().location()+":drop:"+drop:exclusive&&pos!=null?claim(w,pos):null;
   if(!ledger.free(claim))return;
   out.add(new Candidate(new WorkDirector.Offer(kind,target,benefit,effort,true,true),pos,item,quantity,enemy,drop,claim));
 }
 private static String roleForItem(String item){
   return "minecraft:crafting_table".equals(item)?"table":"minecraft:furnace".equals(item)?"furnace":null;
 }
 private static boolean canBuild(Worker w,String role){return role!=null&&w.group.board.mayBuild(role,w.actor.getUUID(),w.level.getGameTime());}
 private static String chestRole(Worker w){
   for(String r:List.of("materials","minerals","food"))if(canBuild(w,r))return r;
   return null;
 }
 private static String constructionRole(Worker w,Candidate c){
   if(c.offer().kind()==WorkDirector.Kind.FACILITY){
     if("minecraft:chest".equals(c.item()))return c.offer().target().split(":",2)[0];
     return roleForItem(c.item());
   }
   if(c.offer().kind()==WorkDirector.Kind.PRODUCE){
     if("minecraft:chest".equals(c.item()))return chestRole(w);
     return roleForItem(c.item());
   }
   return null;
 }
 private void refreshFacilities(Worker w){
   var g=w.group;g.board.expire(w.level.getGameTime());
   for(var entry:g.board.snapshot().entrySet()){
     var p=entry.getValue();if(!w.level.hasChunkAt(p))continue;
     var block=w.level.getBlockState(p);String role=entry.getKey();var warehouse=g.warehouses.get(role);
     boolean valid=role.equals("table")?block.is(Blocks.CRAFTING_TABLE):role.equals("furnace")?block.is(Blocks.FURNACE):warehouse!=null&&block.is(Blocks.CHEST)&&w.level.getBlockEntity(p)==warehouse.identity()&&!warehouse.identity().isRemoved();
     if(!valid||HumanProtection.protectedNear(w.level,p)){g.board.invalidate(role,p);g.warehouses.remove(role);report(w,"FACILITY_INVALID","role="+role+" site="+p.toShortString());}
   }
   w.station=g.board.site("table").filter(p->land(w,p)).orElse(null);
   w.furnace=g.board.site("furnace").filter(p->land(w,p)).orElse(null);
   w.warehouses.clear();for(var e:g.warehouses.entrySet())if(warehouseLive(w,e.getValue()))w.warehouses.put(e.getKey(),e.getValue());
 }
 private void craftOffer(List<Candidate> out,Worker w,String item,int quantity,double value,boolean table){
   String role=roleForItem(item);if(role!=null&&!canBuild(w,role)||"minecraft:chest".equals(item)&&chestRole(w)==null)return;
   BlockPos station=table?w.station:null;
   if(table&&(station==null||!land(w,station)||!w.level.getBlockState(station).is(Blocks.CRAFTING_TABLE)))return;
   offer(out,w,WorkDirector.Kind.PRODUCE,item,station,item,quantity,value,table&&!reach(w,station,false)?Math.sqrt(w.actor.blockPosition().distSqr(station))/6:0,null,null,false);
 }
 private static String category(Worker w,ItemStack stack){
   if(FoodExecution.inspect(w.actor,0,stack).isPresent())return "food";
   if(stack.is(net.minecraft.tags.ItemTags.LOGS)||stack.is(net.minecraft.tags.ItemTags.PLANKS))return "materials";
   if(stack.is(Items.COBBLESTONE)||stack.is(Items.COAL)||stack.is(Items.RAW_IRON))return "minerals";
   return null;
 }
 private static int reserve(Worker w,ItemStack s){return switch(Objects.toString(category(w,s),"")){case "food"->12;case "materials"->8;case "minerals"->16;default->Integer.MAX_VALUE;};}
 private void choose(Worker w,Mob threat){
   var now=w.level.getGameTime();w.cooldown.entrySet().removeIf(e->e.getValue()<=now);
   refreshFacilities(w);var out=new ArrayList<Candidate>();var a=w.actor;var inv=a.inventory().stage();var stock=CraftBackend.plainStock(inv);
   if(threat!=null&&threat.isAlive()&&a.hasLineOfSight(threat)&&a.distanceToSqr(threat)<=64){
     boolean close=a.isWithinMeleeAttackRange(threat);
     boolean strong=a.getHealth()>a.getMaxHealth()*.65f&&a.hunger>6;
     var others=move.visibleThreats(a,threat.getUUID());var projectiles=move.incomingProjectiles(a);
     boolean engage=strong&&inside(w,threat.blockPosition())&&(close||weapon(w))&&!others.saturated()&&others.count()==0&&!projectiles.saturated()&&projectiles.count()==0;
     offer(out,w,engage?WorkDirector.Kind.DEFEND:WorkDirector.Kind.EVADE,threat.getUUID().toString(),null,null,0,1000,0,threat,null,false);
     commitBest(w,out);return;
   }
   if(a.hunger<16&&FoodExecution.choose(a,16).isPresent())offer(out,w,WorkDirector.Kind.EAT,"nutrition",null,null,0,130,0,null,null,false);
   int inspected=0;
   for(var e:w.level.getEntitiesOfClass(ItemEntity.class,a.getBoundingBox().inflate(8),x->x.isAlive()&&!x.hasPickUpDelay())){
     if(inspected++>=24)break;
     if(FoodExecution.inspect(a,0,e.getItem()).isEmpty()||!a.hasLineOfSight(e)||!land(w,e.blockPosition())||!PickupSession.unrestricted(e))continue;
     offer(out,w,WorkDirector.Kind.ACQUIRE_FOOD,e.getUUID().toString(),e.blockPosition(),item(e.getItem()),1,a.hunger<16?110:28,Math.sqrt(a.distanceToSqr(e))/8,null,e.getUUID(),false);
   }
   // Needs are evaluated independently; production uses native recipe search, not a fixed build order.
   int wood=0;for(var e:stock.entrySet())if(e.getKey().endsWith("_log")||e.getKey().endsWith("_planks"))wood+=e.getValue();
   var capability=new HashMap<BlockState,Boolean>();
   for(var s:w.group.resources.values().stream().filter(x->x.pos().distSqr(a.blockPosition())<=100&&known(w,x.pos())&&capability.computeIfAbsent(x.state(),state->canMine(w,state))).sorted(Comparator.comparingDouble(x->x.pos().distSqr(a.blockPosition()))).limit(16).toList()){
     var p=s.pos();if(!known(w,p)||!w.level.getBlockState(p).equals(s.state())||!sight(w,p,false)||!land(w,p))continue;
     if(s.state().is(Blocks.SWEET_BERRY_BUSH)){
       if(count(stock,s.output())<12)offer(out,w,WorkDirector.Kind.ACQUIRE_FOOD,p.toShortString(),p,s.output(),1,a.hunger<16?150:58,Math.sqrt(a.blockPosition().distSqr(p))/8,null,null,true);
       continue;
     }
     // Preserve the surface and existing traveled support; mine only exposed side/top resources.
     if(p.equals(a.blockPosition().below())||w.group.traffic.containsKey(p.above()))continue;
     boolean log=s.state().is(BlockTags.LOGS);
     int have=count(stock,s.output());int desired=log?16:s.output().equals("minecraft:cobblestone")?32:12;
     if(have>=desired||(log&&wood>=24))continue;
     double val=log?50:s.output().equals("minecraft:cobblestone")?39:42;
     offer(out,w,WorkDirector.Kind.ACQUIRE,p.toShortString(),p,s.output(),1,val+Math.min(15,desired-have),Math.sqrt(a.blockPosition().distSqr(p))/7,null,null,true);
   }
   if(w.station!=null&&(!known(w,w.station)||!w.level.getBlockState(w.station).is(Blocks.CRAFTING_TABLE)||!land(w,w.station)))w.station=null;
   if(canBuild(w,"table")&&count(stock,"minecraft:crafting_table")==0&&wood>0)craftOffer(out,w,"minecraft:crafting_table",1,77,false);
   if(w.furnace!=null&&(!known(w,w.furnace)||!land(w,w.furnace)||!w.level.getBlockState(w.furnace).is(Blocks.FURNACE)))w.furnace=null;
   if(w.station!=null){
     if(!hasPick(w)&&wood>0)craftOffer(out,w,"minecraft:wooden_pickaxe",1,84,true);
     if(count(stock,"minecraft:cobblestone")>=3&&wood>0&&!ironOreTool(w))craftOffer(out,w,"minecraft:stone_pickaxe",1,82,true);
     if(canBuild(w,"furnace")&&count(stock,"minecraft:furnace")==0&&count(stock,"minecraft:cobblestone")>=8)craftOffer(out,w,"minecraft:furnace",1,52,true);
     if(a.hunger<16&&count(stock,"minecraft:wheat")>=3)craftOffer(out,w,"minecraft:bread",1,118,true);
     if(!weapon(w)&&wood>0)craftOffer(out,w,"minecraft:wooden_sword",1,69,true);
     if(count(stock,"minecraft:torch")<8&&count(stock,"minecraft:coal")>0)craftOffer(out,w,"minecraft:torch",8,67,false);
     if(chestRole(w)!=null&&count(stock,"minecraft:chest")==0&&wood>=4)craftOffer(out,w,"minecraft:chest",1,65,true);
   }
   // Place owned infrastructure on visible, free, supported shoulders, not the walked corridor.
   for(var d:Direction.Plane.HORIZONTAL){
     var p=a.blockPosition().relative(d,2);
     if(!placeable(w,p)||w.group.traffic.getOrDefault(p,0)>0)continue;
     if(canBuild(w,"furnace")&&count(stock,"minecraft:furnace")>0)offer(out,w,WorkDirector.Kind.FACILITY,"furnace:"+p.toShortString(),p,"minecraft:furnace",1,80,0,null,null,true);
     if(canBuild(w,"table")&&count(stock,"minecraft:crafting_table")>0)offer(out,w,WorkDirector.Kind.FACILITY,"table:"+p.toShortString(),p,"minecraft:crafting_table",1,100,0,null,null,true);
     if(count(stock,"minecraft:chest")>0&&chestRole(w)!=null&&chestClear(w,p)){
       for(String type:List.of("materials","minerals","food"))if(canBuild(w,type)){
         offer(out,w,WorkDirector.Kind.FACILITY,type+":"+p.toShortString(),p,"minecraft:chest",1,60,0,null,null,true);break;
       }
     }
     if(count(stock,"minecraft:torch")>0){
       boolean adjacent=false;for(var q:Direction.Plane.HORIZONTAL){var floor=p.relative(q).below();if(known(w,floor)&&(w.level.getBlockState(floor).is(Blocks.COBBLESTONE)||w.group.traffic.getOrDefault(p.relative(q),0)>=2))adjacent=true;}
       var c=new InfrastructureAdvisor.Cell(p.toShortString(),0,true,false,false,false,true,w.level.getBrightness(LightLayer.BLOCK,p),adjacent);
       for(var o:InfrastructureAdvisor.evaluate(List.of(c)))offer(out,w,o.kind(),o.target(),p,"minecraft:torch",1,o.benefit(),0,null,null,true);
     }
   }
   if(count(stock,"minecraft:cobblestone")>8){
     for(var e:w.group.traffic.entrySet()){
       var floor=e.getKey().below();if(e.getKey().distSqr(a.blockPosition())>8||!land(w,floor)||!reach(w,floor,false))continue;
       var state=w.level.getBlockState(floor);
       var c=new InfrastructureAdvisor.Cell(floor.toShortString(),e.getValue(),stand(w,e.getKey()),false,state.is(Blocks.COBBLESTONE),state.is(Blocks.GRASS_BLOCK)||state.is(Blocks.DIRT),false,0,false);
       for(var o:InfrastructureAdvisor.evaluate(List.of(c)))offer(out,w,o.kind(),o.target(),floor,"minecraft:cobblestone",1,o.benefit(),0,null,null,true);
     }
   }
   if(w.furnace!=null&&count(stock,"minecraft:raw_iron")>0&&count(stock,"minecraft:coal")>0)
     offer(out,w,WorkDirector.Kind.PRODUCE,"smelt:iron",w.furnace,"minecraft:iron_ingot",Math.min(8,count(stock,"minecraft:raw_iron")),59,reach(w,w.furnace,false)?0:2,null,null,true);
   w.warehouses.entrySet().removeIf(e->!warehouseLive(w,e.getValue()));
   for(var storage:w.warehouses.values()){
     // Last confirmed stock is advisory; current chest contents must be rechecked at arrival.
     for(var entry:storage.observed().entrySet()){
       int have=count(stock,entry.getKey());boolean food=storage.category().equals("food");
       if(entry.getValue()>0&&have<(food?1:4)&&(food?a.hunger<16:true))
         offer(out,w,WorkDirector.Kind.HAUL,"take:"+storage.category()+":"+entry.getKey(),storage.pos(),entry.getKey(),Math.min(4,entry.getValue()),food?110:62,reach(w,storage.pos(),false)?0:2,null,null,true);
     }
   }
   for(int i=0;i<inv.getContainerSize();i++){
     var s=inv.getItem(i);if(s.isEmpty()||!s.getComponentsPatch().isEmpty())continue;
     String type=category(w,s);if(type==null)continue;
     var storage=w.warehouses.get(type);int surplus=InfrastructureAdvisor.surplus(count(stock,item(s)),reserve(w,s),8);
     if(storage!=null&&surplus>0)offer(out,w,WorkDirector.Kind.HAUL,type+":"+item(s),storage.pos(),item(s),surplus,55,reach(w,storage.pos(),false)?0:2,null,null,true);
   }
   // Scout scores are bounded by 24; no need to raycast 108 fallback cells when better work exists.
   if(WorkDirector.choose(out.stream().map(Candidate::offer).toList(),w.cooldown.keySet()).map(WorkDirector.Decision::score).orElse(0.0)<=24){
     for(int radius:new int[]{5,3,1})for(int dx:new int[]{-radius,0,radius})for(int dz:new int[]{-radius,0,radius}){
       if(dx==0&&dz==0)continue;
       for(int dy:new int[]{0,1,-1}){
         var p=a.blockPosition().offset(dx,dy,dz);if(!walkStand(w,p)||!move.destinationAvailable(a,p)||!walkSight(w,p)||!MoveSession.supported(a.blockPosition(),p))continue;
         int visits=w.group.traffic.getOrDefault(p,0);double val=18.0/(1+visits)+Math.min(6,Math.sqrt(a.blockPosition().distSqr(p)));
         offer(out,w,WorkDirector.Kind.SCOUT,p.toShortString(),p,null,0,val,0,null,null,false);break;
       }
     }
   }
   commitBest(w,out);
 }
 private void commitBest(Worker w,List<Candidate> out){
   var a=w.actor;var now=w.level.getGameTime();
   var decision=WorkDirector.choose(out.stream().map(Candidate::offer).toList(),w.cooldown.keySet());
   if(decision.isEmpty()){if(now-w.lastBlocked>=60){w.lastBlocked=now;report(w,"BLOCKED","no current admissible work offer (observed="+w.resources.size()+", candidates="+out.size()+")");}return;}
   var o=decision.get().offer();var c=out.stream().filter(x->x.offer().equals(o)).findFirst().orElseThrow();
   String role=constructionRole(w,c);
   if(role!=null&&!w.group.board.reserve(role,a.getUUID(),now,now+300))return;
   var task=ledger.start(a.getUUID(),o,c.claim(),now);
   if(task.isEmpty()){if(role!=null)w.group.board.release(role,a.getUUID());return;}
   w.buildRole=role;w.task=task.get();w.selected=c;w.phase="START";report(w,"DECISION","kind="+o.kind()+" target="+o.target()+" score="+decision.get().score()+" site="+(c.pos()==null?"none":c.pos().asLong()));advance(w);
 }
 private static boolean placeable(Worker w,BlockPos p){
   return land(w,p)&&reach(w,p,true)&&stand(w,p)&&!w.actor.getBoundingBox().intersects(new AABB(p))&&w.level.getEntities(w.actor,new AABB(p)).isEmpty();
 }
 private static boolean chestClear(Worker w,BlockPos p){
   for(var d:Direction.Plane.HORIZONTAL){var q=p.relative(d);if(!known(w,q)||w.level.getBlockState(q).is(Blocks.CHEST))return false;}return true;
 }
 private static boolean warehouseLive(Worker w,Warehouse c){
   return land(w,c.pos())&&w.level.getBlockEntity(c.pos())==c.identity()&&!c.identity().isRemoved()&&w.level.getBlockState(c.pos()).is(Blocks.CHEST);
 }
 private boolean approach(Worker w,BlockPos target){
   BlockPos best=null;double cost=Double.POSITIVE_INFINITY;
   for(var d:Direction.Plane.HORIZONTAL)for(int dy=-1;dy<=1;dy++){
     var p=target.relative(d).offset(0,dy,0);
     if(!walkStand(w,p)||!move.destinationAvailable(w.actor,p)||!walkSight(w,p)||!MoveSession.supported(w.actor.blockPosition(),p)||p.equals(w.actor.blockPosition()))continue;
     double score=w.actor.blockPosition().distSqr(p);if(score<cost){cost=score;best=p;}
   }
   if(best==null){
     var origin=w.actor.blockPosition();double old=origin.distSqr(target);double closest=old;
     for(int dx=-5;dx<=5;dx+=2)for(int dz=-5;dz<=5;dz+=2)for(int dy=-1;dy<=1;dy++){
       var q=origin.offset(dx,dy,dz);double d=q.distSqr(target);
       if(d<closest&&walkStand(w,q)&&move.destinationAvailable(w.actor,q)&&walkSight(w,q)&&MoveSession.supported(origin,q)){closest=d;best=q;}
     }
   }
   if(best==null)return false;move.assign(w.actor,best);return move.active(w.actor);
 }
 private void finish(Worker w,boolean ok,String outcome){
   report(w,ok?"EFFECT_OBSERVED":"TASK_BLOCKED",outcome+" kind="+w.selected.offer().kind()+" target="+w.selected.offer().target());
   if(w.buildRole!=null){if(!ok||w.selected.offer().kind()==WorkDirector.Kind.FACILITY)w.group.board.release(w.buildRole,w.actor.getUUID());else w.group.board.reserve(w.buildRole,w.actor.getUUID(),w.level.getGameTime(),w.level.getGameTime()+300);w.buildRole=null;}
   w.cooldown.put(w.selected.offer().identity(),w.level.getGameTime()+(ok?30:180));
   if(w.cooldown.size()>1024)w.cooldown.clear();
   if(!ok&&w.actor.visualAction()==ActionPresentation.EAT)w.actor.clearPresentation(ActionPresentation.EAT);halt(w);ledger.finish(w.task);w.task=null;w.selected=null;w.phase="IDLE";w.food=null;w.expected=null;w.priorDrops.clear();w.ready=0;
   if(outcome.contains("UNCONFIRMED")||outcome.contains("UNKNOWN")||outcome.startsWith("EXCEPTION_"))revoke(w.actor);
 }
 private boolean freeHand(Worker w){
   var s=w.actor.getMainHandItem();if(s.isEmpty())return true;
   var inv=w.actor.inventory().stage();if(!inv.addItem(s.copy()).isEmpty())return false;
   w.actor.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);w.actor.inventory().commit(inv);return true;
 }
 private void advance(Worker w){
   var a=w.actor;var c=w.selected;long now=w.level.getGameTime();
   if(!ledger.current(a.getUUID()).filter(w.task::equals).isPresent()){revoke(a);return;}
   if(now-w.task.issued()>2400){finish(w,false,"TASK_TIMEOUT");return;}
   if(w.phase.equals("APPROACH")){
     if(move.active(a))return;
     if(!move.status(a).equals("ARRIVED")){finish(w,false,"APPROACH_"+move.status(a));return;}
     w.phase="START";
   }
   if(w.phase.equals("SCOUT")||w.phase.equals("EVADE")){
     if(move.active(a))return;finish(w,move.status(a).equals("ARRIVED"),move.status(a));return;
   }
   if(w.phase.equals("COMBAT_APPROACH")){
     if(move.active(a))return;
     if(c.enemy()==null||!c.enemy().isAlive()||!a.hasLineOfSight(c.enemy())){finish(w,false,"CONTACT_LOST");return;}
     if(a.isWithinMeleeAttackRange(c.enemy())&&combat.assign(a,c.enemy())){w.phase="COMBAT";return;}
     if(move.status(a).equals("ARRIVED")&&now-w.task.issued()<240&&move.assignApproach(a,c.enemy()))return;
     if(move.assignRetreat(a)){w.phase="EVADE";return;}finish(w,false,"COMBAT_APPROACH_FAILED");return;
   }
   if(w.phase.equals("COMBAT")){
     if(combat.busy(a))return;
     // Defeat/loss is not equivalent to kill attribution.
     report(w,"COMBAT_REPORT",combat.evidenceStatus(a)+" status="+combat.status(a));finish(w,false,"COMBAT_"+combat.status(a));return;
   }
   if(w.phase.equals("MINING")){
     if(mine.active(a))return;
     if(!mine.status(a).equals("BLOCK_REMOVED_LOOT_UNVERIFIED")){finish(w,false,mine.status(a));return;}
     report(w,"BLOCK_OBSERVED","removed="+c.pos()+" loot_unverified");
     w.resources.remove(c.pos());w.group.resources.remove(c.pos());MiningAuthority.revoke(a.getUUID());
     pickup.assignScoped(a,c.item(),1,e->land(w,e.blockPosition())&&!w.priorDrops.contains(e.getUUID())&&e.blockPosition().distSqr(c.pos())<=9);
     w.phase="PICKUP";return;
   }
   if(w.phase.equals("PICKUP")){
     if(pickup.active(a))return;
     finish(w,pickup.status(a).equals("COMPLETED"),pickup.status(a));return;
   }
   if(w.phase.equals("SMELT")){
     if(smelt.active(a))return;
     finish(w,smelt.status(a).equals("COMPLETE"),smelt.status(a));return;
   }
   if(w.phase.equals("CRAFT")){
     if(production.active(a))return;
     finish(w,production.status(a).equals("COMPLETED"),production.status(a));return;
   }
   if(w.phase.equals("EAT")){
     if(!FoodExecution.valid(a,w.food)){a.clearPresentation(ActionPresentation.EAT);finish(w,false,"FOOD_STALE");return;}
     if(now<w.ready){a.present(ActionPresentation.EAT,w.food.expected(),null,Math.min(200,(int)(w.ready-now)+3),false);return;}
     String result=FoodExecution.finish(a,w.level,w.food);finish(w,result.equals("NUTRITION_OBSERVED"),result);return;
   }
   switch(c.offer().kind()){
     case DEFEND -> {if(combat.assign(a,c.enemy()))w.phase="COMBAT";else if(!a.isWithinMeleeAttackRange(c.enemy())&&move.assignApproach(a,c.enemy()))w.phase="COMBAT_APPROACH";else if(move.assignRetreat(a))w.phase="EVADE";else finish(w,false,"DEFENSE_UNAVAILABLE");}
     case EVADE -> {if(move.assignRetreat(a))w.phase="EVADE";else finish(w,false,"RETREAT_UNAVAILABLE");}
     case EAT -> {w.food=FoodExecution.choose(a,16).orElse(null);if(w.food==null)finish(w,false,"FOOD_STALE");else{w.ready=now+w.food.duration();w.phase="EAT";a.present(ActionPresentation.EAT,w.food.expected(),null,w.food.duration(),false);}}
     case SCOUT -> {move.assign(a,c.pos());if(move.active(a))w.phase="SCOUT";else finish(w,false,"SCOUT_NO_ROUTE");}
     case ACQUIRE_FOOD -> {
       if(c.drop()!=null){pickup.assignScoped(a,c.item(),1,e->land(w,e.blockPosition())&&e.getUUID().equals(c.drop()));w.phase="PICKUP";return;}
       if(!reach(w,c.pos(),false)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"FOOD_APPROACH_FAILED");return;}
       String result=harvestBerries(w,c.pos());finish(w,result.equals("RENEWAL_OBSERVED"),result);
     }
     case ACQUIRE -> {
       var seen=w.group.resources.get(c.pos());
       if(seen==null||!land(w,c.pos())||!w.level.getBlockState(c.pos()).equals(seen.state())){finish(w,false,"RESOURCE_STALE");return;}
       if(!reach(w,c.pos(),false)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"NO_RESOURCE_APPROACH");return;}
       w.priorDrops.clear();
       for(var e:w.level.getEntitiesOfClass(ItemEntity.class,new AABB(c.pos()).inflate(3),x->x.isAlive()))w.priorDrops.add(e.getUUID());
       if(!freeHand(w)||!MiningAuthority.grant(a,w.level,c.pos(),c.pos())||!mine.assign(a,c.pos())){finish(w,false,"MINING_DENIED");return;}w.phase="MINING";
     }
     case PRODUCE -> {
       if(c.offer().target().equals("smelt:iron")){
         if(!reach(w,c.pos(),false)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"FURNACE_APPROACH_FAILED");return;}
         if(smelt.assign(a,c.pos(),c.quantity()))w.phase="SMELT";else finish(w,false,"SMELT_DENIED");return;
       }
       if(c.pos()!=null&&(!land(w,c.pos())||!CraftBackend.station(a,w.level,c.pos()))){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"STATION_APPROACH_FAILED");return;}
       if(production.assign(a,c.pos(),c.item(),c.quantity()))w.phase="CRAFT";else finish(w,false,"CRAFT_DENIED");
     }
     case FACILITY,LIGHT,ROAD -> {
       String result=build(w,c);finish(w,result.equals("PLACED"),result);
     }
     case HAUL -> {
       if(!reach(w,c.pos(),false)){if(approach(w,c.pos()))w.phase="APPROACH";else finish(w,false,"WAREHOUSE_APPROACH_FAILED");return;}
       String result=transfer(w,c);finish(w,result.equals("TRANSFER_OBSERVED"),result);
     }
   }
 }
 /** L4 native block state and inventory change; source debit first, no retry on ambiguous effect. */
 private String build(Worker w,Candidate c){
   var p=c.pos();var l=w.level;boolean road=c.offer().kind()==WorkDirector.Kind.ROAD;
   if(!live(w)||!land(w,p)||!reach(w,p,!road))return "PLACEMENT_DENIED";
   if(road){var old=l.getBlockState(p);if(!(old.is(Blocks.DIRT)||old.is(Blocks.GRASS_BLOCK))||!stand(w,p.above()))return "ROAD_STALE";}
   else if(!placeable(w,p))return "PLACEMENT_STALE";
   var block=road?Blocks.COBBLESTONE:c.item().equals("minecraft:torch")?Blocks.TORCH:c.item().equals("minecraft:chest")?Blocks.CHEST:c.item().equals("minecraft:furnace")?Blocks.FURNACE:Blocks.CRAFTING_TABLE;
   if(block==Blocks.CHEST&&!chestClear(w,p))return "CHEST_SPACING";
   if(c.offer().kind()==WorkDirector.Kind.FACILITY&&(w.buildRole==null||!w.group.board.reserve(w.buildRole,w.actor.getUUID(),l.getGameTime(),l.getGameTime()+300)))return "FACILITY_ALREADY_AVAILABLE";
   var state=block.defaultBlockState();if(!state.canSurvive(l,p))return "SUPPORT_INVALID";
   var staged=w.actor.inventory().stage();boolean found=false;ItemStack shown=ItemStack.EMPTY;
   for(int i=0;i<staged.getContainerSize();i++){var s=staged.getItem(i);if(!s.isEmpty()&&s.getComponentsPatch().isEmpty()&&item(s).equals(c.item())){shown=s.copyWithCount(1);s.shrink(1);found=true;break;}}
   if(!found)return "INPUT_MISSING";
   w.actor.inventory().commit(staged);
   if(!l.setBlock(p,state,Block.UPDATE_ALL)||!l.getBlockState(p).is(block))return "PLACEMENT_UNCONFIRMED_INPUT_CONSUMED";
   w.actor.present(ActionPresentation.PLACE,shown,p,12,true);
   if(c.offer().kind()==WorkDirector.Kind.FACILITY){if(!w.group.board.confirm(w.buildRole,w.actor.getUUID(),p.immutable(),l.getGameTime()))return "FACILITY_REGISTRATION_UNCONFIRMED";report(w,"FACILITY_SHARED","group="+w.group.id+" role="+w.buildRole+" site="+p.toShortString());}
   if(block==Blocks.CRAFTING_TABLE)w.station=p.immutable();
   if(block==Blocks.FURNACE)w.furnace=p.immutable();
   if(block==Blocks.CHEST&&l.getBlockEntity(p) instanceof ChestBlockEntity chest){
     String category=c.offer().target().split(":",2)[0];var shared=new Warehouse(p.immutable(),chest,category,new HashMap<>());w.group.warehouses.put(category,shared);w.warehouses.put(category,shared);
   }
   return "PLACED";
 }
 private String harvestBerries(Worker w,BlockPos p){
   var l=w.level;var a=w.actor;
   if(!live(w)||!land(w,p)||!reach(w,p,false))return "FOOD_DENIED";
   var old=l.getBlockState(p);
   if(!old.is(Blocks.SWEET_BERRY_BUSH)||old.getValue(SweetBerryBushBlock.AGE)<2)return "FOOD_STALE";
   var before=a.inventory().stage();var staged=a.inventory().stage();
   var drops=Block.getDrops(old,l,p,null,a,ItemStack.EMPTY);int berries=0;
   for(var drop:drops){
     if(drop.isEmpty())continue;
     if(!drop.is(Items.SWEET_BERRIES)||!drop.getComponentsPatch().isEmpty())return "UNSUPPORTED_BERRY_LOOT";
     berries+=drop.getCount();if(!staged.addItem(drop.copy()).isEmpty())return "FOOD_INVENTORY_FULL";
   }
   if(berries<1)return "NO_NATIVE_BERRY_LOOT";
   var young=old.setValue(SweetBerryBushBlock.AGE,1);
   if(!young.canSurvive(l,p)||!land(w,p)||!l.getBlockState(p).equals(old)||!StorageExecution.same(before,a.inventory().stage()))return "FOOD_STALE";
   if(!l.setBlock(p,young,Block.UPDATE_ALL)||!l.getBlockState(p).equals(young))return "HARVEST_UNCONFIRMED";
   a.inventory().commit(staged);w.resources.remove(p);w.group.resources.remove(p);
   if(StorageExecution.same(staged,a.inventory().stage()))a.present(ActionPresentation.HARVEST,a.inventory().presentationStack("minecraft:sweet_berries"),p,12,true);
   return StorageExecution.same(staged,a.inventory().stage())?"RENEWAL_OBSERVED":"HARVEST_UNCONFIRMED";
 }
 private String transfer(Worker w,Candidate c){
   boolean take=c.offer().target().startsWith("take:");String type=c.offer().target().split(":",take?3:2)[take?1:0];var dest=w.warehouses.get(type);
   if(dest==null||!dest.pos().equals(c.pos())||!warehouseLive(w,dest)||StorageExecution.visible(w.actor,w.level,c.pos()).orElse(null)!=dest.identity())return "WAREHOUSE_STALE";
   var before=w.actor.inventory().stage();var local=w.actor.inventory().stage();var chestBefore=StorageExecution.snapshot(dest.identity());var chest=StorageExecution.snapshot(dest.identity());
   int total=CraftBackend.plainStock(local).getOrDefault(c.item(),0);
   var src=take?chest:local;var dst=take?local:chest;
   for(int i=0;i<src.getContainerSize();i++){
     var s=src.getItem(i);if(s.isEmpty()||!item(s).equals(c.item())||!s.getComponentsPatch().isEmpty())continue;
     int n=Math.min(s.getCount(),take?c.quantity():InfrastructureAdvisor.surplus(total,reserve(w,s),c.quantity()));if(n==0)return "NO_SURPLUS";
     var shown=s.copyWithCount(1);var remainder=dst.addItem(s.copyWithCount(n));int moved=n-remainder.getCount();if(moved<=0)return "WAREHOUSE_FULL";
     s.shrink(moved);
     if(!warehouseLive(w,dest)||!StorageExecution.same(before,w.actor.inventory().stage())||!StorageExecution.same(chestBefore,StorageExecution.snapshot(dest.identity())))return "STALE_TRANSFER";
     if(take){
       StorageExecution.write(dest.identity(),chest);if(!StorageExecution.same(chest,StorageExecution.snapshot(dest.identity())))return "TRANSFER_UNCONFIRMED";w.actor.inventory().commit(local);
     }else{
       w.actor.inventory().commit(local);if(!StorageExecution.same(local,w.actor.inventory().stage()))return "TRANSFER_UNCONFIRMED";StorageExecution.write(dest.identity(),chest);
     }
     if(!StorageExecution.same(chest,StorageExecution.snapshot(dest.identity()))||!StorageExecution.same(local,w.actor.inventory().stage()))return "TRANSFER_UNCONFIRMED";
     dest.observed().clear();dest.observed().putAll(CraftBackend.plainStock(chest));w.actor.present(ActionPresentation.TRANSFER,shown,c.pos(),14,true);return "TRANSFER_OBSERVED";
   }dest.observed().clear();dest.observed().putAll(CraftBackend.plainStock(chest));return "NO_STOCK";
 }
 boolean infrastructureAt(ServerLevel l,BlockPos p){
   for(var w:workers.values())if(w.level==l&&(p.equals(w.station)||p.equals(w.furnace)||w.warehouses.values().stream().anyMatch(c->p.equals(c.pos()))))return true;return false;
 }
}
