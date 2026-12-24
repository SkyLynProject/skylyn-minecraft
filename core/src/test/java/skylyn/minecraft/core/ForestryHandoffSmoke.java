package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
import static skylyn.minecraft.core.ForestryWorkJournalSmoke.*;

public final class ForestryHandoffSmoke {
 public static void main(String[] args){
  var journal=new ForestryWorkJournal();
  var actors=new ArrayList<UUID>();for(int i=0;i<16;i++)actors.add(UUID.randomUUID());
  String item="minecraft:oak_log";
  var base=new Cell(0,64,0);var top=base.offset(0,1,0);
  var lower=new ForestryWorkJournal.Target(base,"world:lower","oak[axis=y]");
  var upper=new ForestryWorkJournal.Target(top,"world:upper","oak[axis=y]");
  var first=journal.attach(actors.get(0),UUID.randomUUID(),UUID.randomUUID(),"home",lower,item,0).orElseThrow().binding();
  check(journal.attach(actors.get(1),UUID.randomUUID(),UUID.randomUUID(),"home",lower,item,1).isEmpty());
  var tree=new TreeWorkEvidence(base);tree.observe(top,TreeWorkEvidence.Observation.SAME_LOG);
  check(journal.removed(first,removal(first.actor(),"world:lower",1),base,"world:lower",true,false,3));
  tree.removed(base);
  var drop=UUID.randomUUID();journal.drop(first,drop,3,false);
  var one=pickup(first.actor(),item,drop,1,4);
  check(journal.pickup(first,one.snapshot(),one.transferQuantities(),false,7));
  journal.remember(first,List.of(upper));journal.stem(first,tree);
  var paused=journal.close(first,false,"mission detached",8);
  check(paused.state()==ProjectLedger.State.PAUSED&&paused.collected()==1&&paused.unresolvedDrops()==1);
  var changed=new ForestryWorkJournal.Target(top,upper.site(),"oak[axis=x]");
  check(journal.attach(actors.get(2),UUID.randomUUID(),UUID.randomUUID(),"home",changed,item,9).isEmpty());
  check(journal.attach(actors.get(2),UUID.randomUUID(),UUID.randomUUID(),"other",upper,item,9).isEmpty());
  check(journal.attach(actors.get(2),UUID.randomUUID(),UUID.randomUUID(),"home",upper,item,1300).isEmpty());
  var resumed=journal.attach(actors.get(1),UUID.randomUUID(),UUID.randomUUID(),"home",upper,item,10).orElseThrow();
  var second=resumed.binding();check(resumed.resumed()&&second.project().equals(first.project())&&!second.grant().equals(first.grant()));
  check(journal.outstandingLogs(second).equals(Map.of(drop,2)));
  check(journal.attach(actors.get(2),UUID.randomUUID(),UUID.randomUUID(),"home",upper,item,11).isEmpty());
  try{journal.outstandingLogs(first);throw new AssertionError();}catch(IllegalStateException expected){}
  var rest=pickup(second.actor(),item,drop,2,11);
  check(journal.pickup(second,rest.snapshot(),rest.transferQuantities(),false,14));
  var newer=new TreeWorkEvidence(top);newer.observe(newer.next(),TreeWorkEvidence.Observation.NON_LOG);
  check(journal.removed(second,removal(second.actor(),"world:upper",14),top,"world:upper",true,false,16));
  newer.removed(top);journal.stem(second,newer);
  var result=journal.close(second,true,"finished observed stem",17);
  check(result.state()==ProjectLedger.State.COMPLETED&&result.logsRemoved()==2&&result.collected()==3);
  check(journal.checkpoint().projects().size()==1);
  // Unknown effects are never quietly reopened by a new worker or fresh same-state read.
  var unknown=journal.attach(actors.get(2),UUID.randomUUID(),UUID.randomUUID(),"home",lower,item,18).orElseThrow().binding();
  journal.remember(unknown,List.of(lower));journal.uncertain(unknown);journal.close(unknown,false,"unknown",19);
  check(journal.attach(actors.get(3),UUID.randomUUID(),UUID.randomUUID(),"home",lower,item,20).isEmpty());
  for(int i=3;i<16;i++){
   var target=new ForestryWorkJournal.Target(new Cell(i*4,64,0),"world:site"+i,"oak");
   var binding=journal.attach(actors.get(i),UUID.randomUUID(),UUID.randomUUID(),"home",target,item,20).orElseThrow().binding();
   check(journal.close(binding,false,"unrelated",21).state()==ProjectLedger.State.PAUSED);
  }
  System.out.println("ForestryHandoffSmoke OK: 16 identities; fresh exact target, old grant revoked, inherited debt and credit, unknown/stale isolation");
 }
}
