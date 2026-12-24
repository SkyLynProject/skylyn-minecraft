package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

public final class ForestryWorkJournalSmoke {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 static CapabilityProcess.Snapshot removal(UUID actor,String target,long tick){
  var p=new CapabilityProcess(actor,"skylyn:break_block",target,tick);
  p.finish(tick+1,CapabilityProcess.State.OBSERVED,1,"BLOCK_REMOVED_LOOT_UNVERIFIED");return p.snapshot();
 }
 static CapabilityProcess pickup(UUID actor,String item,UUID source,int qty,long tick){
  var p=new CapabilityProcess(actor,"skylyn:pickup",item,tick);
  check(p.transfer(tick+1,source,qty));check(p.finish(tick+2,CapabilityProcess.State.OBSERVED,qty,"COMPLETED"));return p;
 }
 public static void main(String[] args){
  var journal=new ForestryWorkJournal();var bindings=new ArrayList<ForestryWorkJournal.Binding>();
  var trees=new ArrayList<TreeWorkEvidence>();var drops=new ArrayList<UUID>();
  String item="minecraft:oak_log";
  // Fixed 16-worker organization. Each existing mission owns only its local work.
  for(int i=0;i<16;i++){
   var b=journal.begin(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"home","world:tree"+i,item,0);
   bindings.add(b);var cell=new Cell(i*4,64,0);var tree=new TreeWorkEvidence(cell);trees.add(tree);
   check(tree.observe(tree.next(),TreeWorkEvidence.Observation.NON_LOG));
   var r=removal(b.actor(),"world:"+i,1);
   check(!journal.removed(b,r,cell,"wrong-target",true,false,3));
   check(!journal.removed(b,r,cell,"world:"+i,false,false,3));
   check(journal.removed(b,r,cell,"world:"+i,true,false,3));
   check(!journal.removed(b,r,cell,"world:"+i,true,false,4));
   tree.removed(cell);journal.stem(b,tree);
   check(journal.project(b.project()).orElseThrow().observedOutput().isEmpty());
   var drop=UUID.randomUUID();drops.add(drop);journal.drop(b,drop,2,false);
   journal.supportPlaced(b,"support:"+i);journal.supportPlaced(b,"support:"+i);
  }
  for(int i=0;i<16;i++){
   var b=bindings.get(i);var drop=drops.get(i);var receipt=pickup(b.actor(),item,drop,1,5);
   check(!journal.pickup(b,receipt.snapshot(),Map.of(UUID.randomUUID(),1),false,8));
   check(journal.pickup(b,receipt.snapshot(),receipt.transferQuantities(),false,8));
   check(!journal.pickup(b,receipt.snapshot(),receipt.transferQuantities(),false,9));
   check(journal.project(b.project()).orElseThrow().observedOutput().get(item)==1);
   check(journal.project(b.project()).orElseThrow().unresolvedDrops().size()==1);
   if(i==0)continue; // one blocked worker must not stop others
   var rest=pickup(b.actor(),item,drop,1,10);
   check(journal.pickup(b,rest.snapshot(),rest.transferQuantities(),false,13));
   journal.drop(b,drop,2,false); // replay of observation must not resurrect debt
   journal.supportRemoved(b,"support:"+i);journal.supportPlaced(b,"support:"+i); // repeat snapshot
   var supportDrop=UUID.randomUUID();journal.drop(b,supportDrop,1,true);
   var reclaim=pickup(b.actor(),"minecraft:dirt",supportDrop,1,14);
   check(journal.pickup(b,reclaim.snapshot(),reclaim.transferQuantities(),true,17));
   if(i==1)journal.uncertain(b);
   var audit=journal.close(b,true,"bounded slice",18);
   check(audit.collected()==2&&audit.terrainDebts()==0&&audit.unresolvedDrops()==0);
   check(audit.state()==(i==1?ProjectLedger.State.PAUSED:ProjectLedger.State.COMPLETED));
  }
  var first=bindings.get(0);var blocked=journal.close(first,false,"revoked",20);
  check(blocked.state()==ProjectLedger.State.PAUSED&&blocked.unresolvedDrops()==1&&blocked.terrainDebts()==1&&blocked.collected()==1);
  check(journal.closed().size()==16&&journal.checkpoint().projects().size()==16);
  try{journal.drop(first,UUID.randomUUID(),1,false);throw new AssertionError("revoked");}catch(IllegalStateException expected){}
  var next=journal.begin(first.actor(),UUID.randomUUID(),UUID.randomUUID(),"home","world:new","minecraft:oak_log",21);
  check(!next.grant().equals(first.grant()));
  check(journal.close(next,true,"no observed stem",22).state()==ProjectLedger.State.PAUSED);
  System.out.println("ForestryWorkJournalSmoke OK: 16 independent project receipts, no break credit, exact partial pickup, support debt, unknown/revoked isolation");
 }
}
