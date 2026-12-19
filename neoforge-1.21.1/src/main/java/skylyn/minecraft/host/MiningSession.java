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
import skylyn.minecraft.core.MiningProgress;
/** Operator-only vanilla log experiment. No player proxy or automatic loot insertion. */
final class MiningSession implements AutoCloseable {
 private record Job(SkyLynMod.Actor actor,ServerLevel level,BlockPos pos,BlockState original,Future<MiningAdvisor.Estimate> estimate,skylyn.minecraft.core.ResourceClaims.Claim claim,int slot,net.minecraft.world.item.ItemStack tool,skylyn.minecraft.core.ActionGate.Ticket ticket){}
 private final Map<UUID,Job> jobs=new LinkedHashMap<>();
 private final Map<UUID,MiningProgress> progress=new HashMap<>();
 private final Map<UUID,Integer> crackStages=new HashMap<>();
 private final Map<UUID,String> statuses=new HashMap<>();
 private final ExecutorService worker;
 private final skylyn.minecraft.core.ResourceClaims claims=new skylyn.minecraft.core.ResourceClaims();
 private long tick;
 private final skylyn.minecraft.core.ActionGate gate=new skylyn.minecraft.core.ActionGate();
 MiningSession(ExecutorService worker){this.worker=Objects.requireNonNull(worker);}
 private boolean valid(SkyLynMod.Actor a,ServerLevel l,BlockPos p,BlockState original){
   if(!a.isAlive()||a.isRemoved()||a.level()!=l||l.getEntity(a.getUUID())!=a||!a.onGround()||a.isInWater()||!a.getMainHandItem().isEmpty()||!a.getActiveEffects().isEmpty())return false;
   if(!l.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING)||!l.hasChunkAt(p)||!l.getWorldBorder().isWithinBounds(p)||a.getEyePosition().distanceToSqr(Vec3.atCenterOf(p))>9)return false;
   if(!MiningAuthority.allowed(a,l,p))return false;
   if(!l.getBlockState(p).equals(original)||!(original.is(BlockTags.LOGS)||original.is(net.minecraft.world.level.block.Blocks.STONE)||original.is(net.minecraft.world.level.block.Blocks.COBBLESTONE)||original.is(net.minecraft.world.level.block.Blocks.IRON_ORE)||original.is(net.minecraft.world.level.block.Blocks.DEEPSLATE_IRON_ORE)||original.is(net.minecraft.world.level.block.Blocks.COAL_ORE)||original.is(net.minecraft.world.level.block.Blocks.DEEPSLATE_COAL_ORE))||original.hasBlockEntity())return false;
   if(!BuiltInRegistries.BLOCK.getKey(original.getBlock()).getNamespace().equals("minecraft"))return false;
   var hit=l.clip(new ClipContext(a.getEyePosition(),Vec3.atCenterOf(p),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,a));
   return hit.getType()==HitResult.Type.BLOCK&&hit instanceof BlockHitResult b&&b.getBlockPos().equals(p);
 }
 boolean assign(SkyLynMod.Actor a,BlockPos p){
   stop(a);
   if(!(a.level() instanceof ServerLevel l)||!l.hasChunkAt(p))return false;
   var state=l.getBlockState(p);
   if(!valid(a,l,p,state))return false;
   int slot=-1;
   var tool=net.minecraft.world.item.ItemStack.EMPTY;
   {
     var candidates=new ArrayList<skylyn.minecraft.core.ToolAdvisor.Tool>();
     for(int i=0;i<36;i++){
       var stack=a.inventory().toolAt(i);
       if(stack.isEmpty()||!stack.isDamageableItem())continue;
       if(!BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals("minecraft")||stack.isEnchanted()||stack.getCount()!=1)continue;
       if(!state.requiresCorrectToolForDrops()&&stack.getDestroySpeed(state)<=1)continue;
       candidates.add(new skylyn.minecraft.core.ToolAdvisor.Tool(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),i,stack.getDestroySpeed(state),!state.requiresCorrectToolForDrops()||stack.isCorrectToolForDrops(state),stack.getMaxDamage()-stack.getDamageValue(),true));
     }
     var selected=skylyn.minecraft.core.ToolAdvisor.choose(candidates,state.getDestroySpeed(l,p));
     if(selected.isEmpty()&&state.requiresCorrectToolForDrops())return false;
     if(selected.isPresent()){slot=selected.get().slot();tool=a.inventory().toolAt(slot);}
   }
   var evidence=new MiningAdvisor.Evidence(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(),state.getDestroySpeed(l,p),slot<0?1:tool.getDestroySpeed(state),true,true);
   var claim=claims.acquire(l.dimension().location()+":"+p.asLong(),a.getUUID(),UUID.randomUUID(),tick,1200);
   if(claim.isEmpty())return false;
   try{
     var future=CompletableFuture.completedFuture(MiningAdvisor.estimate(evidence));
     jobs.put(a.getUUID(),new Job(a,l,p.immutable(),state,future,claim.get(),slot,tool,gate.issue(a.getUUID(),claim.get().task(),claim.get().epoch(),tick+1200)));statuses.put(a.getUUID(),"PLANNING");return true;
   }catch(RejectedExecutionException ex){claims.release(claim.get());return false;}
 }
 void stop(SkyLynMod.Actor a){
   var id=a.getUUID();gate.revoke(id);var j=jobs.remove(id);if(j!=null){j.estimate.cancel(true);claims.release(j.claim);clearCracks(j);a.clearPresentation(skylyn.minecraft.core.ActionPresentation.MINE);}
   var p=progress.remove(id);if(p!=null)p.cancel();statuses.put(id,"STOPPED");
 }
 private void clearCracks(Job j){
   if(crackStages.remove(j.actor.getUUID())!=null)j.level.destroyBlockProgress(j.actor.getId(),j.pos,-1);
 }
 boolean active(SkyLynMod.Actor a){return jobs.containsKey(a.getUUID());}
 String status(SkyLynMod.Actor a){return statuses.getOrDefault(a.getUUID(),"IDLE");}
 void tick(){
   tick++;claims.expire(tick);
   for(var j:List.copyOf(jobs.values())){
     var id=j.actor.getUUID();
     if((j.slot>=0&&!j.actor.inventory().sameTool(j.slot,j.tool))||!claims.valid(j.claim,tick)||!valid(j.actor,j.level,j.pos,j.original)){stop(j.actor);statuses.put(id,"INVALIDATED");continue;}
     var p=progress.get(id);
     if(p==null){
       if(!j.estimate.isDone())continue;
       try{
         var e=j.estimate.get();
         if(e.status()!=MiningAdvisor.Status.SUPPORTED){stop(j.actor);statuses.put(id,e.status().name());continue;}
         p=new MiningProgress(e.ticks());progress.put(id,p);
       }catch(InterruptedException ex){Thread.currentThread().interrupt();return;}
        catch(ExecutionException|CancellationException ex){stop(j.actor);statuses.put(id,"PLANNER_ERROR");continue;}
     }
     var state=p.advance(true);
     // The arm, displayed inventory tool and crack overlay reflect real admitted progress.
     j.actor.present(skylyn.minecraft.core.ActionPresentation.MINE,j.tool,j.pos,8,p.elapsed()==1||p.elapsed()%6==0);
     int stage=p.crackStage();
     var old=crackStages.put(id,stage);
     if(old==null||old!=stage)j.level.destroyBlockProgress(j.actor.getId(),j.pos,stage);
     if(state==MiningProgress.State.READY&&p.submit()){
       // Native block destruction and loot context, not player break-event parity.
       if(!gate.admit(j.ticket,j.claim.epoch(),tick)){stop(j.actor);statuses.put(id,"ADMISSION_REJECTED");continue;}
       // Explicit tool loot context for the restricted vanilla stone backend.
       // Capture drops before mutation; emit only after confirmed removal.
       try {
       var result=MiningExecution.run(j.actor,j.level,j.pos,j.original,
         ()->claims.valid(j.claim,tick)&&valid(j.actor,j.level,j.pos,j.original)&&(j.slot<0||j.actor.inventory().sameTool(j.slot,j.tool)),
         ()->{
           var drops=j.slot<0?java.util.List.<net.minecraft.world.item.ItemStack>of():net.minecraft.world.level.block.Block.getDrops(j.original,j.level,j.pos,null,j.actor,j.tool);
           boolean accepted=j.level.destroyBlock(j.pos,j.slot<0,j.actor);
           if(accepted&&j.level.getBlockState(j.pos).isAir()&&j.slot>=0){
             j.actor.inventory().wearTool(j.slot,j.tool);
             for(var stack:drops)net.minecraft.world.level.block.Block.popResource(j.level,j.pos,stack);
           }
           return accepted;
         });
       clearCracks(j);jobs.remove(id);progress.remove(id);claims.release(j.claim);
       statuses.put(id,result);
       }catch(RuntimeException ex){stop(j.actor);statuses.put(id,"EXECUTION_ERROR_EFFECT_UNKNOWN");}
     }else statuses.put(id,"MINING ticks="+p.elapsed());
   }
 }
 @Override public void close(){for(var j:List.copyOf(jobs.values()))stop(j.actor);statuses.clear();}
}
