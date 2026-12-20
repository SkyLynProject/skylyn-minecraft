package skylyn.minecraft.host;
import java.util.*;
import java.util.function.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import skylyn.minecraft.core.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** One task-local vertical action instance. Native jump, placement, mining and gravity.
 * Reserved blocks are not general resource targets. Interruption retains the actual world blocks. */
final class TemporarySupportSession {
 enum State { CENTER,ASCEND,JUMPING,LANDING,READY,DESCEND,REMOVING,FALLING,DONE,FAILED }
 private record Placed(BlockPos pos,BlockState state){}
 private static final Map<ServerLevel,Map<BlockPos,UUID>> reserved=new IdentityHashMap<>();
 static boolean reserved(ServerLevel l,BlockPos p){return reserved.getOrDefault(l,Map.of()).containsKey(p);}
 static boolean protects(ServerLevel l,BlockPos p){return reserved(l,p)||reserved(l,p.above());}
 static boolean foreignColumn(ServerLevel l,BlockPos p,UUID actor){
   var map=reserved.getOrDefault(l,Map.of());
   for(var q:List.of(p,p.below(),p.above())){var owner=map.get(q);if(owner!=null&&!owner.equals(actor))return true;}
   return false;
 }
 static void clearReservations(){reserved.clear();}
 static boolean material(BlockState s){
   return s.is(Blocks.DIRT)||s.is(Blocks.COBBLESTONE)||s.is(BlockTags.PLANKS)||s.is(BlockTags.LOGS);
 }
 private static boolean reserve(ServerLevel l,BlockPos p,UUID actor){
   var map=reserved.computeIfAbsent(l,k->new HashMap<>());
   return map.size()<512&&map.putIfAbsent(p.immutable(),actor)==null;
 }
 private static void release(ServerLevel l,BlockPos p,UUID actor){var map=reserved.get(l);if(map!=null)map.remove(p,actor);}
 private final SkyLynMod.Actor actor;private final ServerLevel level;private final MiningSession mine;
 private final Predicate<BlockPos> land;private final BooleanSupplier authority;private final Supplier<ToolAdvisor.Policy> policy;
 private final BlockPos base,target;private final BlockState material;private final Item materialItem;
 private final List<Cell> planned;private final ArrayDeque<Placed> placed=new ArrayDeque<>();
 private final BlockState originalFloor;
 private State state=State.CENTER;private long entered;private int next;
 private CapabilityProcess removalProcess;private String failure="";private boolean recoveryAttempted;
 private final Set<UUID> debris=new HashSet<>();
 Set<UUID> debris(){return Set.copyOf(debris);}
 String materialKey(){return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(materialItem).toString();}
 private TemporarySupportSession(SkyLynMod.Actor a,ServerLevel l,MiningSession mine,Predicate<BlockPos> land,BooleanSupplier authority,Supplier<ToolAdvisor.Policy> policy,VerticalAccessAdvisor.Plan plan,BlockState material,Item materialItem){
   actor=a;level=l;this.mine=mine;this.land=land;this.authority=authority;this.policy=policy;
   base=pos(plan.base());target=pos(plan.target());planned=new ArrayList<>(plan.supports());this.material=material;this.materialItem=materialItem;
   originalFloor=l.getBlockState(base.below());entered=l.getGameTime();
 }
 private static Cell cell(BlockPos p){return new Cell(p.getX(),p.getY(),p.getZ());}
 private static BlockPos pos(Cell c){return new BlockPos(c.x(),c.y(),c.z());}
 private static boolean known(ServerLevel l,BlockPos p){return !l.isOutsideBuildHeight(p)&&l.hasChunkAt(p)&&l.getWorldBorder().isWithinBounds(p);}
 static Optional<TemporarySupportSession> start(SkyLynMod.Actor a,ServerLevel l,MiningSession mine,BlockPos target,String output,Predicate<BlockPos> land,Predicate<BlockPos> clear,BooleanSupplier authority,Supplier<ToolAdvisor.Policy> policy){
   if(!authority.getAsBoolean()||!known(l,a.blockPosition().below())||reserved(l,a.blockPosition().below())||!a.onGround()||a.isInWater()||a.isOnFire()||!a.getActiveEffects().isEmpty()||!MoveSession.stand(l,a.blockPosition())||!a.getMainHandItem().isEmpty())return Optional.empty();
   return preview(a,l,a.blockPosition(),target,land,clear).map(p->new TemporarySupportSession(a,l,mine,land,authority,policy,p.plan(),p.material(),p.item()));
 }
 private record Preview(VerticalAccessAdvisor.Plan plan,BlockState material,Item item){}
 static boolean feasibleBase(SkyLynMod.Actor a,ServerLevel l,BlockPos base,BlockPos target,Predicate<BlockPos> land,Predicate<BlockPos> clear){
   return known(l,base)&&known(l,base.above())&&known(l,base.below())&&!reserved(l,base.below())
     &&MoveSession.stand(l,base)&&preview(a,l,base,target,land,clear).isPresent();
 }
 private static Optional<Preview> preview(SkyLynMod.Actor a,ServerLevel l,BlockPos base,BlockPos target,Predicate<BlockPos> land,Predicate<BlockPos> clear){
   var inv=a.inventory().stage();var choices=new LinkedHashMap<Item,Integer>();
   for(int i=0;i<inv.getContainerSize();i++){
     var st=inv.getItem(i);
     if(st.isEmpty()||!st.getComponentsPatch().isEmpty()||!(st.getItem() instanceof BlockItem bi))continue;
     var state=bi.getBlock().defaultBlockState();
     if(!material(state)||!net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft"))continue;
     if(state.requiresCorrectToolForDrops()){
       boolean tool=false;for(int j=0;j<36;j++)if(a.inventory().toolAt(j).isCorrectToolForDrops(state)){tool=true;break;}
       if(!tool)continue;
     }
     choices.merge(st.getItem(),st.getCount(),Integer::sum);
   }
   var ordered=new ArrayList<>(choices.keySet());
   ordered.sort(Comparator.comparingInt((Item i)->{
     var b=((BlockItem)i).getBlock().defaultBlockState();
     if(b.is(Blocks.DIRT))return 0;
     if(b.is(Blocks.COBBLESTONE))return 1;
     if(b.is(BlockTags.PLANKS))return 2;
     return 3;
   }));
   for(var item:ordered){
     var state=((BlockItem)item).getBlock().defaultBlockState();
     // Preserve one building/resource item; dirt is not a production reserve in this experiment.
     int available=choices.get(item)-(state.is(Blocks.DIRT)?0:1);
     var plan=VerticalAccessAdvisor.plan(cell(base),cell(target),a.getEyePosition().y-a.getY(),3,available,VerticalAccessAdvisor.MAX_COLUMN,
       c->clear.test(pos(c)),c->land.test(pos(c))&&!reserved(l,pos(c)));
     if(plan.isPresent())return Optional.of(new Preview(plan.get(),state,item));
   }
   return Optional.empty();
 }
 State state(){return state;}
 String failure(){return failure;}
 int remaining(){return (int)placed.stream().filter(p->known(level,p.pos())&&level.getBlockState(p.pos()).equals(p.state())).count();}
 BlockPos base(){return base;}
 boolean active(){return state!=State.DONE&&state!=State.FAILED;}
 private void change(State next){state=next;entered=level.getGameTime();}
 private void halt(){actor.setSprinting(false);actor.getNavigation().stop();actor.getMoveControl().setWantedPosition(actor.getX(),actor.getY(),actor.getZ(),0);}
 private void fail(String why){failure=why;halt();mine.stop(actor);MiningAuthority.revoke(actor.getUUID());change(State.FAILED);}
 void abandon(){if(active())fail("INTERRUPTED");}
 private boolean centered(BlockPos p){
   var box=actor.getBoundingBox();
   return box.minX>=p.getX()+.01&&box.maxX<=p.getX()+.99&&box.minZ>=p.getZ()+.01&&box.maxZ<=p.getZ()+.99;
 }
 private boolean ground(BlockPos p){return actor.onGround()&&actor.blockPosition().equals(p)&&centered(p);}
 private boolean safeClear(BlockPos p){return known(level,p)&&level.getBlockState(p).isAir()&&level.getEntities(actor,new AABB(p)).isEmpty();}
 private boolean column(BlockPos p){
   if(!land.test(p)||reserved(level,p)||!known(level,p.below())||!level.getBlockState(p.below()).isFaceSturdy(level,p.below(),Direction.UP))return false;
   for(int n=0;n<=3;n++)if(!safeClear(p.above(n)))return false;
   return true;
 }
 private boolean own(Placed p){
   return actor.getUUID().equals(reserved.getOrDefault(level,Map.of()).get(p.pos()))&&land.test(p.pos())&&known(level,p.pos())&&level.getBlockState(p.pos()).equals(p.state());
 }
 private String place(BlockPos p){
   if(!authority.getAsBoolean()||!column(p)||!centered(p)||actor.getBoundingBox().minY<p.getY()+1.005||actor.getBoundingBox().intersects(new AABB(p)))return "PLACEMENT_STALE";
   var initial=actor.inventory().stage();var staged=actor.inventory().stage();boolean found=false;
   for(int i=0;i<staged.getContainerSize();i++){
     var st=staged.getItem(i);if(st.is(materialItem)&&!st.getComponentsPatch().isEmpty())continue;
     if(st.is(materialItem)&&!st.isEmpty()){st.shrink(1);found=true;break;}
   }
   if(!found||!StorageExecution.same(initial,actor.inventory().stage())||!material.canSurvive(level,p)||!reserve(level,p,actor.getUUID()))return "SUPPORT_INPUT_OR_CLAIM";
   try{
     actor.inventory().commit(staged);
     if(!StorageExecution.same(staged,actor.inventory().stage()))return "SUPPORT_DEBIT_UNCONFIRMED";
     if(!level.setBlock(p,material,Block.UPDATE_ALL)||!level.getBlockState(p).equals(material))return "SUPPORT_PLACE_UNCONFIRMED";
     placed.addLast(new Placed(p.immutable(),material));
     SkyLynMod.LOG.info("SKYLYN_SUPPORT actor="+actor.getUUID()+" event=PLACED pos="+p.toShortString()+" item="+materialKey());
     actor.present(ActionPresentation.PLACE,new ItemStack(materialItem),p,12,true);
     return "PLACED";
   }catch(RuntimeException ex){return "SUPPORT_EFFECT_UNKNOWN";}
 }
 boolean readySafe(){
   if(state!=State.READY||placed.isEmpty()||!authority.getAsBoolean()||!ground(placed.peekLast().pos().above()))return false;
   for(var p:placed)if(!own(p))return false;
   return known(level,base.below())&&level.getBlockState(base.below()).equals(originalFloor);
 }
 private boolean landingSafe(Placed p){
   var below=p.pos().below();
   if(!known(level,below)||!level.getBlockState(below).isFaceSturdy(level,below,Direction.UP)||!level.getEntities(actor,new AABB(p.pos()).expandTowards(0,2,0)).isEmpty())return false;
   if(placed.size()==1)return level.getBlockState(below).equals(originalFloor);
   var it=placed.descendingIterator();it.next();return it.hasNext()&&own(it.next());
 }
 /** Extend from the verified current top, respecting the total material and column budget. */
 boolean extendTo(BlockPos target,Predicate<BlockPos> observedClear){
   if(!readySafe()||placed.size()>=VerticalAccessAdvisor.MAX_COLUMN)return false;
   int available=0;var inv=actor.inventory().stage();
   for(int i=0;i<inv.getContainerSize();i++){
     var st=inv.getItem(i);if(st.is(materialItem)&&st.getComponentsPatch().isEmpty())available+=st.getCount();
   }
   if(!material.is(Blocks.DIRT))available--;
   var top=actor.blockPosition();
   var advice=VerticalAccessAdvisor.plan(cell(top),cell(target),actor.getEyePosition().y-actor.getY(),3,available,VerticalAccessAdvisor.MAX_COLUMN-placed.size(),
       c->observedClear.test(pos(c)),c->land.test(pos(c))&&!reserved(level,pos(c)));
   if(advice.isEmpty())return false;
   // A failed prior ascent may leave unused planned cells; discard only the unused suffix.
   while(planned.size()>next)planned.remove(planned.size()-1);
   planned.addAll(advice.get().supports());halt();change(State.ASCEND);return true;
 }
 boolean beginDescent(){
   if(!readySafe())return false;
   halt();change(State.DESCEND);return true;
 }
 /** Recover only from an unambiguous ascent failure and only on our verified top.
  * A failed removal, lost authority or unknown world mutation is never replayed. */
 boolean recoverDescent(){
   if(recoveryAttempted||state!=State.FAILED||placed.isEmpty()||!authority.getAsBoolean()
     ||!Set.of("SUPPORT_COLUMN_BLOCKED","SUPPORT_TIMEOUT_ASCEND","SUPPORT_TIMEOUT_LANDING","SUPPORT_TIMEOUT_JUMPING","SUPPORT_DRIFT").contains(failure))return false;
   if(!ground(placed.peekLast().pos().above())||!known(level,base.below())||!level.getBlockState(base.below()).equals(originalFloor))return false;
   for(var p:placed)if(!own(p))return false;
   recoveryAttempted=true;halt();change(State.DESCEND);return true;
 }
 void tick(){
   if(!active()||state==State.READY)return;
   if(!authority.getAsBoolean()||actor.isInWater()||actor.isOnFire()){fail("SUPPORT_AUTHORITY_OR_STATE_LOST");return;}
   if(level.getGameTime()-entered>(state==State.REMOVING?1200:40)){fail("SUPPORT_TIMEOUT_"+state);return;}
   switch(state){
     case CENTER -> {
       if(!actor.onGround()||!actor.blockPosition().equals(base)){fail("SUPPORT_BASE_LOST");return;}
       if(ground(base)){halt();change(State.ASCEND);}
       else actor.getMoveControl().setWantedPosition(base.getX()+.5,base.getY(),base.getZ()+.5,.70);
     }
     case ASCEND -> {
       if(next>=planned.size()){change(State.READY);return;}
       var p=pos(planned.get(next));
       if(!ground(p)||!column(p)){
         if(!placed.isEmpty()&&ground(placed.peekLast().pos().above())){fail("SUPPORT_COLUMN_BLOCKED");return;}
         fail("SUPPORT_COLUMN_BLOCKED");return;
       }
       halt();actor.getJumpControl().jump();change(State.JUMPING);
     }
     case JUMPING -> {
       var p=pos(planned.get(next));
       if(!centered(p)){fail("SUPPORT_DRIFT");return;}
       if(actor.getBoundingBox().minY>=p.getY()+1.005){
         String result=place(p);if(!result.equals("PLACED")){fail(result);return;}
         change(State.LANDING);
       }
     }
     case LANDING -> {
       var p=pos(planned.get(next));
       if(!own(placed.peekLast())){fail("SUPPORT_CHANGED");return;}
       if(ground(p.above())){halt();next++;change(next==planned.size()?State.READY:State.ASCEND);}
       else if(actor.onGround()&&actor.blockPosition().equals(p.above())){
         actor.getMoveControl().setWantedPosition(p.getX()+.5,p.getY()+1,p.getZ()+.5,.55);
       }
     }
     case DESCEND -> {
       if(placed.isEmpty()){
         if(ground(base))change(State.DONE);else fail("SUPPORT_RETURN_UNCONFIRMED");
         return;
       }
       var p=placed.peekLast();var below=p.pos().below();
       if(!own(p)||!ground(p.pos().above())||!landingSafe(p)){fail("SUPPORT_DESCENT_BLOCKED");return;}
       if(!MiningAuthority.grant(actor,level,p.pos(),p.pos())||!mine.assignSupport(actor,p.pos(),policy.get(),
           ()->authority.getAsBoolean()&&own(p)&&ground(p.pos().above())&&landingSafe(p))){fail("SUPPORT_REMOVAL_DENIED");return;}
       removalProcess=mine.process(actor);if(removalProcess==null){fail("SUPPORT_REMOVAL_HANDLE_LOST");return;}change(State.REMOVING);
     }
     case REMOVING -> {
       if(removalProcess!=null&&removalProcess.running()&&mine.ownsProcess(actor,removalProcess))return;
       var p=placed.peekLast();var receipt=removalProcess==null?null:removalProcess.snapshot();
       if(receipt==null||receipt.state()!=CapabilityProcess.State.OBSERVED||!receipt.detail().equals("BLOCK_REMOVED_LOOT_UNVERIFIED")||!known(level,p.pos())||!level.getBlockState(p.pos()).isAir()){
         fail("SUPPORT_REMOVAL_"+(receipt==null?"HANDLE_LOST":receipt.detail()));return;
       }
       debris.addAll(mine.observedDrops(actor,removalProcess));
       SkyLynMod.LOG.info("SKYLYN_SUPPORT actor="+actor.getUUID()+" event=REMOVED pos="+p.pos().toShortString()+" item="+materialKey());
       MiningAuthority.revoke(actor.getUUID());release(level,p.pos(),actor.getUUID());change(State.FALLING);
     }
     case FALLING -> {
       var p=placed.peekLast().pos();
       if(ground(p)){halt();placed.removeLast();change(State.DESCEND);}
       else if(actor.onGround()&&actor.blockPosition().equals(p))actor.getMoveControl().setWantedPosition(p.getX()+.5,p.getY(),p.getZ()+.5,.55);
     }
     default -> {}
   }
 }
}
