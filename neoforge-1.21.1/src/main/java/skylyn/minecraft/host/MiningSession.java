package skylyn.minecraft.host;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.tags.BlockTags;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.BlockHitResult;
import skylyn.minecraft.core.MiningAdvisor;
import skylyn.minecraft.core.MinecraftKnowledge;
import skylyn.minecraft.core.MiningProgress;
import skylyn.minecraft.core.CapabilityProcess;
/** Operator-only vanilla log experiment. No player proxy or automatic loot insertion. */
final class MiningSession implements AutoCloseable {
 private record Job(SkyLynMod.Actor actor,ServerLevel level,BlockPos pos,BlockState original,Future<MiningAdvisor.Estimate> estimate,skylyn.minecraft.core.ResourceClaims.Claim claim,int slot,net.minecraft.world.item.ItemStack tool,skylyn.minecraft.core.ActionGate.Ticket ticket,boolean support,boolean clearance,boolean excavation,boolean plannedMineRock,boolean geometryOnly,java.util.function.BooleanSupplier permitted,CapabilityProcess process){}
 private final Map<UUID,Job> jobs=new LinkedHashMap<>();
 private final Map<UUID,MiningProgress> progress=new HashMap<>();
 private final Map<UUID,Integer> crackStages=new HashMap<>();
 private final Map<UUID,String> statuses=new HashMap<>();
 private final Map<UUID,Set<UUID>> dropReceipts=new HashMap<>();private final Map<UUID,Map<UUID,Integer>> dropQuantities=new HashMap<>();
 private final Map<UUID,CapabilityProcess> dropReceiptProcesses=new HashMap<>();
 Set<UUID> observedDrops(SkyLynMod.Actor a){return dropReceipts.getOrDefault(a.getUUID(),Set.of());}
 Set<UUID> observedDrops(SkyLynMod.Actor a,CapabilityProcess process){return process!=null&&dropReceiptProcesses.get(a.getUUID())==process?observedDrops(a):Set.of();}
 boolean hasDropObservation(SkyLynMod.Actor a,CapabilityProcess process){
   return process!=null&&dropReceiptProcesses.get(a.getUUID())==process;
 }
 Map<UUID,Integer> observedDropQuantities(SkyLynMod.Actor a,CapabilityProcess process){
   return process!=null&&dropReceiptProcesses.get(a.getUUID())==process?dropQuantities.getOrDefault(a.getUUID(),Map.of()):Map.of();
 }
 private Optional<Set<UUID>> nearbyDrops(ServerLevel level,BlockPos p){
   var ids=new HashSet<UUID>();
   for(var e:level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new net.minecraft.world.phys.AABB(p).inflate(2),x->x.isAlive())){
     if(ids.size()>=64)return Optional.empty(); // saturation is not an attributable receipt
     ids.add(e.getUUID());
   }
   return Optional.of(Set.copyOf(ids));
 }
 private final ExecutorService worker;
 private final skylyn.minecraft.core.ResourceClaims claims=new skylyn.minecraft.core.ResourceClaims();
 private long tick;
 private final skylyn.minecraft.core.ActionGate gate=new skylyn.minecraft.core.ActionGate();
 MiningSession(ExecutorService worker){this.worker=Objects.requireNonNull(worker);}
 private boolean valid(SkyLynMod.Actor a,ServerLevel l,BlockPos p,BlockState original,boolean support,boolean clearance,boolean excavation,boolean plannedMineRock,java.util.function.BooleanSupplier permitted){
   if(!permitted.getAsBoolean()||!a.isAlive()||a.isRemoved()||a.level()!=l||l.getEntity(a.getUUID())!=a||!a.onGround()||a.isInWater()||!a.getMainHandItem().isEmpty()||!a.getActiveEffects().isEmpty())return false;
   if(!l.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING)||!l.hasChunkAt(p)||!l.getWorldBorder().isWithinBounds(p)||a.getEyePosition().distanceToSqr(Vec3.atCenterOf(p))>9)return false;
   if(!MiningAuthority.allowed(a,l,p)||!support&&TemporarySupportSession.protects(l,p))return false;
   if(!l.getBlockState(p).equals(original)||!(support?TemporarySupportSession.material(original):clearance?MiningResources.clearance(original):plannedMineRock?MiningResources.plannedRockOutput(original)!=null:excavation?MiningResources.excavation(original):MiningResources.allowed(original)))return false;
   if(!BuiltInRegistries.BLOCK.getKey(original.getBlock()).getNamespace().equals("minecraft"))return false;
   var hit=l.clip(new ClipContext(a.getEyePosition(),Vec3.atCenterOf(p),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,a));
   return hit.getType()==HitResult.Type.BLOCK&&hit instanceof BlockHitResult b&&b.getBlockPos().equals(p);
 }
 boolean assign(SkyLynMod.Actor a,BlockPos p){return assign(a,p,skylyn.minecraft.core.ToolAdvisor.Policy.delegated());}
 boolean assign(SkyLynMod.Actor a,BlockPos p,skylyn.minecraft.core.ToolAdvisor.Policy policy){
   return assign(a,p,policy,false,false,false,false,false,()->true);
 }
 boolean assignScoped(SkyLynMod.Actor a,BlockPos p,skylyn.minecraft.core.ToolAdvisor.Policy policy,java.util.function.BooleanSupplier permitted){
   return assign(a,p,policy,false,false,false,false,false,permitted);
 }
 boolean assignSupport(SkyLynMod.Actor a,BlockPos p,skylyn.minecraft.core.ToolAdvisor.Policy policy,java.util.function.BooleanSupplier permitted){
   return assign(a,p,policy,true,false,false,false,false,permitted);
 }
 boolean assignClearance(SkyLynMod.Actor a,BlockPos p,skylyn.minecraft.core.ToolAdvisor.Policy policy,java.util.function.BooleanSupplier permitted){
   return assign(a,p,policy,false,true,false,false,false,permitted);
 }
 boolean assignExcavation(SkyLynMod.Actor a,BlockPos p,skylyn.minecraft.core.ToolAdvisor.Policy policy,java.util.function.BooleanSupplier permitted){
   return assign(a,p,policy,false,false,true,false,false,permitted);
 }
 /** Only SettlementSession's exact planned-cell permit may use this mode. */
 boolean assignPlannedMineRock(SkyLynMod.Actor a,BlockPos p,skylyn.minecraft.core.ToolAdvisor.Policy policy,java.util.function.BooleanSupplier permitted){
   return assign(a,p,policy,false,false,false,true,false,permitted);
 }
 boolean assignEscapeGeometry(SkyLynMod.Actor a,BlockPos p,java.util.function.BooleanSupplier permitted){
   return assign(a,p,skylyn.minecraft.core.ToolAdvisor.Policy.delegated(),false,false,true,false,true,permitted);
 }
 static boolean supportedTool(net.minecraft.world.item.ItemStack stack){
   return !stack.isEmpty()&&skylyn.minecraft.core.ToolAdvisor.supportedVanillaTool(
     BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals("minecraft"),
     stack.isEnchanted(),stack.getCount(),stack.isDamageableItem(),stack.getMaxDamage()-stack.getDamageValue());
 }
 private boolean assign(SkyLynMod.Actor a,BlockPos p,skylyn.minecraft.core.ToolAdvisor.Policy policy,boolean support,boolean clearance,boolean excavation,boolean plannedMineRock,boolean geometryOnly,java.util.function.BooleanSupplier permitted){
   stop(a);
   if(!(a.level() instanceof ServerLevel l)||!l.hasChunkAt(p))return false;
   var state=l.getBlockState(p);
   if(!valid(a,l,p,state,support,clearance,excavation,plannedMineRock,permitted))return false;
   if(geometryOnly&&!MiningResources.escapeRock(state))return false;
   int slot=-1;
   var tool=net.minecraft.world.item.ItemStack.EMPTY;
   if(!geometryOnly){
     if(a.autonomous&&a.technologyDelegated&&policy.requiredSlot().isEmpty()&&a.getMainHandItem().is(net.minecraft.world.item.Items.IRON_PICKAXE)&&!a.inventory().stowIronPick(a))return false;
     var candidates=new ArrayList<skylyn.minecraft.core.ToolAdvisor.Tool>();
     for(int i=0;i<36;i++){
       var stack=a.inventory().toolAt(i);
       if(!supportedTool(stack))continue;
       if(!state.requiresCorrectToolForDrops()&&stack.getDestroySpeed(state)<=1)continue;
       candidates.add(new skylyn.minecraft.core.ToolAdvisor.Tool(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),i,stack.getDestroySpeed(state),!state.requiresCorrectToolForDrops()||stack.isCorrectToolForDrops(state),stack.getMaxDamage()-stack.getDamageValue(),true));
     }
     var selected=MinecraftKnowledge.choose(candidates,state.getDestroySpeed(l,p),policy);
     if(selected.isEmpty()&&(state.requiresCorrectToolForDrops()||policy.requiredSlot().isPresent()))return false;
     if(selected.isPresent()){slot=selected.get().slot();tool=a.inventory().toolAt(slot);}
   }
   var evidence=new MiningAdvisor.Evidence(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(),state.getDestroySpeed(l,p),slot<0?1:tool.getDestroySpeed(state),!geometryOnly,true);
   var claim=claims.acquire(l.dimension().location()+":"+p.asLong(),a.getUUID(),UUID.randomUUID(),tick,1200);
   if(claim.isEmpty())return false;
   try{
     var future=CompletableFuture.completedFuture(geometryOnly?MinecraftKnowledge.emptyHandGeometry(evidence.block(),evidence.hardness()):MinecraftKnowledge.estimate(evidence));
     jobs.put(a.getUUID(),new Job(a,l,p.immutable(),state,future,claim.get(),slot,tool,gate.issue(a.getUUID(),claim.get().task(),claim.get().epoch(),tick+1200),support,clearance,excavation,plannedMineRock,geometryOnly,permitted,new CapabilityProcess(a.getUUID(),"skylyn:break_block",l.dimension().location()+":"+p.toShortString(),tick)));statuses.put(a.getUUID(),"PLANNING");return true;
   }catch(RejectedExecutionException ex){claims.release(claim.get());return false;}
 }
 void stop(SkyLynMod.Actor a){
   var id=a.getUUID();dropReceipts.remove(id);dropQuantities.remove(id);dropReceiptProcesses.remove(id);gate.revoke(id);var j=jobs.remove(id);if(j!=null){j.process.cancel(tick,"STOPPED");j.estimate.cancel(true);claims.release(j.claim);clearCracks(j);a.clearPresentation(skylyn.minecraft.core.ActionPresentation.MINE);}
   var p=progress.remove(id);if(p!=null)p.cancel();statuses.put(id,"STOPPED");
 }
 private void clearCracks(Job j){
   if(crackStages.remove(j.actor.getUUID())!=null)j.level.destroyBlockProgress(j.actor.getId(),j.pos,-1);
 }
 boolean active(SkyLynMod.Actor a){return jobs.containsKey(a.getUUID());}
 CapabilityProcess process(SkyLynMod.Actor a){var j=jobs.get(a.getUUID());return j==null?null:j.process;}
 boolean ownsProcess(SkyLynMod.Actor a,CapabilityProcess p){return p!=null&&process(a)==p;}
 private void terminal(Job j,CapabilityProcess.State state,String reason){
   if(jobs.get(j.actor.getUUID())!=j)return;
   j.process.finish(tick,state,state==CapabilityProcess.State.OBSERVED?1:0,reason);
   stop(j.actor);statuses.put(j.actor.getUUID(),reason);
 }

 String status(SkyLynMod.Actor a){return statuses.getOrDefault(a.getUUID(),"IDLE");}
 void tick(){
   tick++;claims.expire(tick);
   for(var j:List.copyOf(jobs.values())){
     var id=j.actor.getUUID();
     if((j.slot>=0&&!j.actor.inventory().sameTool(j.slot,j.tool))||!claims.valid(j.claim,tick)||!valid(j.actor,j.level,j.pos,j.original,j.support,j.clearance,j.excavation,j.plannedMineRock,j.permitted)){terminal(j,CapabilityProcess.State.BLOCKED,"INVALIDATED");continue;}
     var p=progress.get(id);
     if(p==null){
       if(!j.estimate.isDone())continue;
       try{
         var e=j.estimate.get();
         if(e.status()!=MiningAdvisor.Status.SUPPORTED){terminal(j,CapabilityProcess.State.BLOCKED,e.status().name());continue;}
         p=new MiningProgress(e.ticks());progress.put(id,p);
       }catch(InterruptedException ex){Thread.currentThread().interrupt();return;}
        catch(ExecutionException|CancellationException ex){terminal(j,CapabilityProcess.State.BLOCKED,"PLANNER_ERROR");continue;}
     }
     var state=p.advance(true);
     // The arm, displayed inventory tool and crack overlay reflect real admitted progress.
     j.actor.present(skylyn.minecraft.core.ActionPresentation.MINE,j.tool,j.pos,8,p.elapsed()==1||p.elapsed()%6==0);
     int stage=p.crackStage();
     var old=crackStages.put(id,stage);
     if(old==null||old!=stage)j.level.destroyBlockProgress(j.actor.getId(),j.pos,stage);
     if(state==MiningProgress.State.READY&&p.submit()){
       // Native block destruction and loot context, not player break-event parity.
       if(!gate.admit(j.ticket,j.claim.epoch(),tick)){terminal(j,CapabilityProcess.State.BLOCKED,"ADMISSION_REJECTED");continue;}
       // Explicit tool loot context for the restricted vanilla stone backend.
       // Capture drops before mutation; emit only after confirmed removal.
       try {
       var beforeDrops=nearbyDrops(j.level,j.pos);
       var trace=TechChainTrace.capture(j.actor);
       var lootTrace=StoneFlowTrace.enabled()&&j.slot>=0&&StoneFlowTrace.stoneItem(MiningResources.mineral(j.original))?new StoneLootTrace():null;
       var result=MiningExecution.run(j.actor,j.level,j.pos,j.original,
         ()->claims.valid(j.claim,tick)&&valid(j.actor,j.level,j.pos,j.original,j.support,j.clearance,j.excavation,j.plannedMineRock,j.permitted)&&(j.slot<0||j.actor.inventory().sameTool(j.slot,j.tool))
           &&(j.geometryOnly||!j.original.requiresCorrectToolForDrops()||j.slot>=0&&j.tool.isCorrectToolForDrops(j.original)),
         ()->{
           var drops=j.slot<0?java.util.List.<net.minecraft.world.item.ItemStack>of():net.minecraft.world.level.block.Block.getDrops(j.original,j.level,j.pos,null,j.actor,j.tool);
           if(lootTrace!=null)traceLootPlan(lootTrace,drops);
           boolean accepted=j.level.destroyBlock(j.pos,j.slot<0&&!j.geometryOnly,j.actor);
           if(accepted&&j.level.getBlockState(j.pos).isAir()&&j.slot>=0){
             j.actor.inventory().wearTool(j.slot,j.tool);
             for(var stack:drops)net.minecraft.world.level.block.Block.popResource(j.level,j.pos,stack);
             if(lootTrace!=null)lootTrace.popCalls=drops.size();
           }
           return accepted;
         });
       clearCracks(j);
       if(result.equals("BLOCK_REMOVED_LOOT_UNVERIFIED")){
         var afterDrops=nearbyDrops(j.level,j.pos);
         if(beforeDrops.isPresent()&&afterDrops.isPresent()){
           var fresh=new HashSet<>(afterDrops.get());fresh.removeAll(beforeDrops.get());dropReceipts.put(id,Set.copyOf(fresh));dropReceiptProcesses.put(id,j.process);
           var amounts=new HashMap<UUID,Integer>();
           for(var drop:fresh)if(j.level.getEntity(drop) instanceof net.minecraft.world.entity.item.ItemEntity e&&e.isAlive())amounts.put(drop,e.getItem().getCount());
           dropQuantities.put(id,Map.copyOf(amounts));
         }
       }
       var outcome=result.equals("BLOCK_REMOVED_LOOT_UNVERIFIED")?CapabilityProcess.State.OBSERVED:
         result.contains("UNKNOWN")||result.contains("UNCONFIRMED")||result.contains("UNVERIFIED")?CapabilityProcess.State.UNCONFIRMED:CapabilityProcess.State.BLOCKED;
       if(TechChainTrace.enabled()&&outcome==CapabilityProcess.State.OBSERVED)try{
         var drops=new ArrayList<Map<String,Object>>();
         var ids=observedDrops(j.actor,j.process);var quantities=observedDropQuantities(j.actor,j.process);
         boolean complete=hasDropObservation(j.actor,j.process)&&ids.equals(quantities.keySet());
         for(var drop:ids){
           if(j.level.getEntity(drop) instanceof net.minecraft.world.entity.item.ItemEntity ent&&ent.isAlive()
              &&Objects.equals(quantities.get(drop),ent.getItem().getCount()))
             drops.add(Map.of("id",drop.toString(),"item",TechChainTrace.item(ent.getItem()),"count",ent.getItem().getCount()));
           else complete=false;
         }
         TechChainTrace.emit(j.actor,"BREAK",trace,"site",TechChainTrace.site(j.pos),"block_before",BuiltInRegistries.BLOCK.getKey(j.original.getBlock()).toString(),
           "block_after",BuiltInRegistries.BLOCK.getKey(j.level.getBlockState(j.pos).getBlock()).toString(),
           "tool",TechChainTrace.item(j.tool),"tool_slot",j.slot,"tool_before",TechChainTrace.stack(j.tool),
           "correct_tool",!j.original.requiresCorrectToolForDrops()||j.slot>=0&&j.tool.isCorrectToolForDrops(j.original),
           "geometry_only",j.geometryOnly,"drops_complete",complete,"drops",drops);
       }catch(RuntimeException ex){SkyLynMod.LOG.warn("SKYLYN_RG4_TRACE_ERROR break",ex);}
       j.process.finish(tick,outcome,outcome==CapabilityProcess.State.OBSERVED?1:0,result);
       jobs.remove(id);progress.remove(id);claims.release(j.claim);statuses.put(id,result);
       // A diagnostic failure must not change the completed native receipt.
       if(Boolean.getBoolean("skylyn.research.snapshot"))try{
         String toolKey=j.slot<0?"hand":BuiltInRegistries.ITEM.getKey(j.tool.getItem()).toString();
         var afterTool=j.slot<0?net.minecraft.world.item.ItemStack.EMPTY:j.actor.inventory().toolAt(j.slot);
         int remainingBefore=j.slot<0?0:j.tool.getMaxDamage()-j.tool.getDamageValue();
         int remainingAfter=afterTool.isEmpty()?0:Math.max(0,afterTool.getMaxDamage()-afterTool.getDamageValue());
         SkyLynMod.LOG.info("SKYLYN_MINE_RESULT actor="+id+" process="+j.process.snapshot().id()+" site="+j.pos.toShortString()
           +" block="+BuiltInRegistries.BLOCK.getKey(j.original.getBlock())+" tool="+toolKey+" durability_before="+remainingBefore
           +" durability_after="+remainingAfter+" elapsed="+p.elapsed()+" outcome="+outcome+" detail="+result
           +" drop_observed="+hasDropObservation(j.actor,j.process));
         if(outcome==CapabilityProcess.State.OBSERVED&&StoneFlowTrace.stoneItem(MiningResources.mineral(j.original)))
           traceStoneRemoval(j,beforeDrops,lootTrace);
       }catch(RuntimeException ignored){/* diagnostics only */}
       }catch(RuntimeException ex){terminal(j,CapabilityProcess.State.UNCONFIRMED,"EXECUTION_ERROR_EFFECT_UNKNOWN");}
     }else statuses.put(id,"MINING ticks="+p.elapsed());
   }
 }
 private static final class StoneLootTrace{
   Map<String,Integer> plan;Integer popCalls;
 }
 private void traceLootPlan(StoneLootTrace trace,List<net.minecraft.world.item.ItemStack> stacks){
   try{
     var plan=new LinkedHashMap<String,Integer>();
     for(var stack:stacks)if(!stack.isEmpty())plan.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),stack.getCount(),Integer::sum);
     trace.plan=plan;
   }catch(RuntimeException ex){StoneFlowTrace.error("LOOT_PLAN",ex);}
 }
 /** Diagnostic only. This is a new-UUID snapshot, never proof of exact loot. */
 private void traceStoneRemoval(Job j,Optional<Set<UUID>> before,StoneLootTrace loot){
   if(!StoneFlowTrace.enabled())return;
   try{
     boolean available=hasDropObservation(j.actor,j.process);
     var ids=observedDrops(j.actor,j.process);
     var quantities=observedDropQuantities(j.actor,j.process);
     var drops=new ArrayList<Map<String,Object>>();
     boolean complete=available&&before.isPresent()&&ids.equals(quantities.keySet());
     for(var id:ids.stream().sorted().toList()){
       var row=new LinkedHashMap<String,Object>();row.put("uuid",id.toString());
       Integer quantity=quantities.get(id);row.put("quantity",quantity);
       String item=null;
       if(j.level.getEntity(id) instanceof net.minecraft.world.entity.item.ItemEntity e&&e.isAlive()
          &&quantity!=null&&quantity>0&&e.getItem().getCount()==quantity)
         item=BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).toString();
       else complete=false;
       row.put("item",item);drops.add(row);
     }
     StoneFlowTrace.emit(j.actor,"MINE","process",j.process.snapshot().id(),"site",List.of(j.pos.getX(),j.pos.getY(),j.pos.getZ()),
       "block",BuiltInRegistries.BLOCK.getKey(j.original.getBlock()).toString(),"expected_item",MiningResources.mineral(j.original),
       "removal_confirmed",true,"geometry_only",j.geometryOnly,"support",j.support,"clearance",j.clearance,"excavation",j.excavation,
       "capture_status",complete?"COMPLETE_FRESH_DIFF":available?"PARTIAL_FRESH_DIFF":"UNKNOWN_CAPTURE",
       "before_count",before.isPresent()?before.get().size():null,"fresh_count",available?ids.size():null,"drops",available?drops:null,
       "explicit_loot_plan",loot==null?null:loot.plan,"pop_resource_calls_returned",loot==null?null:loot.popCalls);
   }catch(RuntimeException ex){StoneFlowTrace.error("MINE",ex);}
 }
 @Override public void close(){for(var j:List.copyOf(jobs.values()))stop(j.actor);statuses.clear();dropReceipts.clear();dropQuantities.clear();dropReceiptProcesses.clear();}
}
