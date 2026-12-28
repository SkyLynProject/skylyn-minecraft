package skylyn.minecraft.core;

import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
import static skylyn.minecraft.core.ForestryWorkJournalSmoke.*;

/** Reuse observed productive tree work without granting any new execution authority. */
public final class ForestryContinuationTest {
 public static void main(String[] args){
  String item="minecraft:birch_log";
  var journal=new ForestryWorkJournal();var actor=UUID.randomUUID();
  var base=new Cell(0,64,0);var upper=base.offset(0,1,0);var top=base.offset(0,2,0);
  var lower=new ForestryWorkJournal.Target(base,"world:base","birch[axis=y]");
  var next=new ForestryWorkJournal.Target(upper,"world:upper","birch[axis=y]");
  var high=new ForestryWorkJournal.Target(top,"world:top","birch[axis=y]");
  var b=journal.attach(actor,UUID.randomUUID(),UUID.randomUUID(),"home",lower,item,0).orElseThrow().binding();
  journal.remember(b,List.of(next,high));
  check(!journal.productiveContinuation("home",next,item,1));
  check(journal.removed(b,removal(actor,"world:base",1),base,"world:base",true,false,3));
  var tree=new TreeWorkEvidence(base);tree.observe(upper,TreeWorkEvidence.Observation.SAME_LOG);tree.observe(top,TreeWorkEvidence.Observation.SAME_LOG);tree.removed(base);
  journal.stem(b,tree);journal.close(b,true,"partial",8);
  int cases=0;
  for(String team:List.of("home","other"))for(String key:List.of(item,"minecraft:oak_log"))
   for(var t:List.of(lower,next,high,new ForestryWorkJournal.Target(upper,next.site(),"birch[axis=x]")))
    for(long tick=0;tick<=1210;tick++){
     boolean expected=team.equals("home")&&key.equals(item)&&t.equals(next)&&tick>=8&&tick<=1208;
     check(journal.productiveContinuation(team,t,key,tick)==expected);cases++;
    }
  check(journal.project(b.project()).orElseThrow().state()==ProjectLedger.State.PAUSED);
  var newActor=UUID.randomUUID();var resumed=journal.attach(newActor,UUID.randomUUID(),UUID.randomUUID(),"home",next,item,9).orElseThrow();
  check(resumed.resumed()&&resumed.binding().project().equals(b.project()));
  check(!journal.productiveContinuation("home",next,item,9));
  check(!journal.productiveContinuation("home",high,item,9));
  journal.uncertain(resumed.binding());journal.close(resumed.binding(),false,"unknown",10);
  check(!journal.productiveContinuation("home",next,item,11));
  var zero=new ForestryWorkJournal();var z=zero.attach(actor,UUID.randomUUID(),UUID.randomUUID(),"home",lower,item,0).orElseThrow().binding();
  zero.close(z,false,"no progress",1);check(!zero.productiveContinuation("home",lower,item,2));
  // A known upper target directly overhead cannot use a same-column support
  // plan; existing legal side-base geometry remains available.
  int geometry=0;
  for(int height=1;height<=7;height++){
   var stem=new TreeWorkEvidence(base);for(int i=1;i<=height;i++)check(stem.observe(base.offset(0,i,0),TreeWorkEvidence.Observation.SAME_LOG));
   var target=base.offset(0,height,0);
   for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++)for(int dy=-1;dy<=height;dy++){
    var from=base.offset(dx,dy,dz);
    check(stem.preferSideAccess(from,target)==(dx==0&&dz==0&&dy<height));geometry++;
   }
   check(!stem.preferSideAccess(base,stem.next()));
   check(stem.removed(target));check(!stem.preferSideAccess(base,target));
  }
  var highTarget=base.offset(0,5,0);
  check(VerticalAccessAdvisor.plan(base,highTarget,1.62,3,5,5,p->true,p->true).isEmpty());
  check(VerticalAccessAdvisor.bases(base,highTarget,1.62,3).stream().anyMatch(p->p.x()!=base.x()||p.z()!=base.z()));
  System.out.println("ForestryContinuationTest PASS: "+cases+" exact continuation combinations; "+geometry+" side-access geometry combinations; unknown/zero-progress isolation");
 }
}
