package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;

/** Bounded exhaustive oracle: for one item and small plans, aggregate observed
 * capacity is exactly the acquisition feasibility condition. */
public final class SourceRepairAllocationTest {
 public static void main(String[] args){
  var index=new Index(new RuleCatalog("rev",List.of()),new RuleCatalog("rev",List.of()));
  int tested=0,feasible=0,blocked=0,prefixes=0;
  for(int a=1;a<=4;a++)for(int b=1;b<=4;b++)for(int c=1;c<=4;c++){
   int need=a+b+c;
   var root=new Root("SUPPLY:fixture","fixture:item",need,20);
   var input=new Advice("rev",root,Status.FOUND,List.of(
      new Step(Mode.ACQUIRE,root.item(),a,"s0",false),
      new Step(Mode.ACQUIRE,root.item(),b,"s1",false),
      new Step(Mode.ACQUIRE,root.item(),c,"missing",false)),Set.of(),0,Map.of());
   for(int x=0;x<=4;x++)for(int y=0;y<=4;y++)for(int z=0;z<=4;z++){
    var sources=new ArrayList<Source>();
    if(x>0)sources.add(new Source("s0",root.item(),x));
    if(y>0)sources.add(new Source("s1",root.item(),y));
    if(z>0)sources.add(new Source("replacement",root.item(),z));
    // Unrelated visible stock must never pay this item requirement.
    sources.add(new Source("unrelated","fixture:other",64));
    var repaired=repairSources(index,input,Map.of(),sources,false,false);
    assert repaired.isPresent()==(x+y+z>=need) : "need="+need+" sources="+sources;
    if(repaired.isPresent()){
     var r=repaired.orElseThrow();
     assert r.root().equals(root)&&r.status()==Status.FOUND&&r.steps().size()<=64;
     assert r.steps().stream().mapToInt(Step::quantity).sum()==need;
     assert r.steps().stream().allMatch(s->s.mode()==Mode.ACQUIRE&&s.item().equals(root.item()));
     assert revalidate(index,r,Map.of(),sources,false,false).isPresent();
     assert repairSources(index,input,Map.of(),sources,false,false).equals(repaired) : "deterministic repair";
     feasible++;
    }else blocked++;
    var prefix=readyPrefix(index,input,Map.of(),sources,false,false);
    assert prefix.isPresent()==(x+y+z>0);
    if(prefix.isPresent()){
     var p=prefix.orElseThrow();var step=p.first().orElseThrow();
     assert p.status()==Status.PARTIAL&&p.steps().size()==1;
     assert step.quantity()<=a&&step.quantity()>0;
     assert revalidate(index,p,Map.of(),sources,false,false).isPresent();
     assert step.quantity()==a||Math.max(x,Math.max(y,z))<a;
     prefixes++;
    }
    tested++;
   }
  }
  assert tested==8000&&feasible>0&&blocked>0&&prefixes>0;
  System.out.println("PASS: "+tested+" cases, "+feasible+" complete repairs, "+blocked+" correctly blocked, "+prefixes+" valid single prefixes");
 }
}
