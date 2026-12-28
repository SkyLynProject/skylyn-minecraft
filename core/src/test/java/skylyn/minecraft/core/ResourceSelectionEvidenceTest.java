package skylyn.minecraft.core;
import java.util.*;

public final class ResourceSelectionEvidenceTest {
 private record Fact(int cell,String item,long at,UUID observer){}
 private static final UUID LOCAL=new UUID(0,1),PEER=new UUID(0,2);
 private static boolean within(Fact f){return f.cell()>=0&&f.cell()<1000;}
 private static Optional<Fact> exact(Map<Integer,Fact> local,Map<Integer,Fact> shared,int key,long now){
  return ResourceSelection.recentAt(local,shared,key,now,400,Fact::at,ResourceSelectionEvidenceTest::within);
 }
 private static List<Fact> query(Map<Integer,Fact> local,Map<Integer,Fact> shared,long now){
  return ResourceSelection.recentUnion(local,shared,now,400,Fact::at,ResourceSelectionEvidenceTest::within);
 }
 public static void main(String[] args){
  var local=new LinkedHashMap<Integer,Fact>();var shared=new LinkedHashMap<Integer,Fact>();
  var f=new Fact(0,"log",100,LOCAL);
  ObservedWorldMap.rememberRecent(local,0,f,256,Fact::at);
  ObservedWorldMap.rememberRecent(shared,0,f,512,Fact::at);
  // The group's bounded cache evicts the resource while the actor's still-valid,
  // independently observed local evidence survives.
  for(int i=1;i<=512;i++)ObservedWorldMap.rememberRecent(shared,i,new Fact(i,"stone",100,PEER),512,Fact::at);
  assert !shared.containsKey(0)&&local.get(0)==f;
  assert query(local,shared,200).contains(f)&&exact(local,shared,0,200).orElseThrow()==f;
  assert exact(local,shared,0,500).isPresent()&&exact(local,shared,0,501).isEmpty();
  assert exact(local,shared,0,99).isEmpty();
  // Newest wins, including a changed output. Never fall back to stale evidence
  // simply because the newer fact is future-dated or outside current scope.
  var newer=new Fact(0,"ore",203,PEER);shared.put(0,newer);
  assert exact(local,shared,0,204).orElseThrow()==newer;
  assert query(local,shared,204).get(0)==newer;
  assert exact(local,shared,0,200).isEmpty()&&!query(local,shared,200).contains(f);
  var tie=new Fact(0,"ore",100,PEER);shared.put(0,tie);
  assert exact(local,shared,0,200).orElseThrow()==tie;
  shared.put(0,new Fact(0,"older",90,PEER));
  assert exact(local,shared,0,200).orElseThrow()==f;
  local.put(-1,new Fact(-1,"log",100,LOCAL));
  assert exact(local,shared,-1,200).isEmpty();
  assert exact(local,shared,999,200).isEmpty();
  // Stable insertion order, tie policy and freshness match the original query
  // on thousands of deterministic local/shared map cases.
  var rng=new Random(6321);
  int compared=0,lookups=0;
  for(int i=0;i<1500;i++){
   local.clear();shared.clear();
   long now=100+rng.nextInt(700);
   for(int j=0;j<20;j++){
    int p=rng.nextInt(30)-2;
    local.put(p,new Fact(p,"local"+j,rng.nextInt(1000),LOCAL));
    p=rng.nextInt(30)-2;
    shared.put(p,new Fact(p,"shared"+j,rng.nextInt(1000),PEER));
   }
   var old=new LinkedHashMap<>(local);
   shared.forEach((p,r)->old.merge(p,r,(a,b)->a.at()>b.at()?a:b));
   var expected=old.values().stream().filter(r->now>=r.at()&&now-r.at()<=400&&within(r)).toList();
   var result=query(local,shared,now);
   assert expected.equals(result);
   var expectedByCell=new HashMap<Integer,Fact>();
   result.forEach(r->expectedByCell.put(r.cell(),r));
   for(int k=-2;k<28;k++){
    assert exact(local,shared,k,now).equals(Optional.ofNullable(expectedByCell.get(k)));
    lookups++;
   }
   compared++;
  }
  System.out.println("PASS: "+compared+" original union equivalence cases, "+lookups+" exact lookup comparisons, shared eviction and freshness fences");
 }
}
