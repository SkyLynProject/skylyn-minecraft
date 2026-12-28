package skylyn.minecraft.core;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Ranking captures only the original keys; semantic sampling is unchanged. */
public final class ResourceSelectionOrderingTest {
 private record Fact(int id,String output,double distance,boolean eligible,boolean related){}
 private static List<ResourceSelection.Ranked<Fact>> rank(List<Fact> facts){
  return ResourceSelection.rank(facts,100,Fact::distance,Fact::eligible,Fact::related);
 }
 public static void main(String[] args){
  var random=new Random(12345);
  int count=0;
  for(int i=0;i<1200;i++){
   var input=new ArrayList<Fact>();
   int length=random.nextInt(120);
   for(int n=0;n<length;n++)input.add(new Fact(n,"kind:"+random.nextInt(10),random.nextInt(125),random.nextBoolean(),random.nextBoolean()));
   var expected=input.stream().filter(f->f.distance()<=100&&f.eligible())
      .sorted(Comparator.comparing((Fact f)->!f.related()).thenComparingDouble(Fact::distance)).toList();
   var actual=rank(input);
   assert expected.equals(actual.stream().map(ResourceSelection.Ranked::fact).toList());
   var oldSample=WorkDirector.diversePrefix(expected,Fact::output,64);
   var newSample=WorkDirector.diversePrefix(actual,r->r.fact().output(),64);
   assert newSample.stream().map(ResourceSelection.Ranked::fact).toList().equals(oldSample);
   for(var r:actual)assert r.related()==r.fact().related()&&r.distanceSquared()==r.fact().distance();
   count++;
  }
  // A bounded 768-observation snapshot, comparable to independent 256/512
  // local/shared caches. Count actual ranking key evaluations, not real TPS.
  var sample=new ArrayList<Fact>();
  for(int i=0;i<768;i++)sample.add(new Fact(i,"kind:"+(i%12),random.nextInt(101),true,(i%3)==0));
  var oldDist=new AtomicInteger();var oldRelated=new AtomicInteger();
  var old=sample.stream().filter(f->{oldDist.incrementAndGet();return f.distance()<=100&&f.eligible();})
    .sorted(Comparator.comparing((Fact f)->{oldRelated.incrementAndGet();return !f.related();})
       .thenComparingDouble(f->{oldDist.incrementAndGet();return f.distance();})).toList();
  var newDist=new AtomicInteger();var newRelated=new AtomicInteger();var checked=new AtomicInteger();
  var newer=ResourceSelection.rank(sample,100,
      f->{newDist.incrementAndGet();return f.distance();},
      f->{checked.incrementAndGet();return f.eligible();},
      f->{newRelated.incrementAndGet();return f.related();});
  assert newer.stream().map(ResourceSelection.Ranked::fact).toList().equals(old);
  assert newDist.get()==768&&newRelated.get()==768&&checked.get()==768;
  assert oldDist.get()>newDist.get()&&oldRelated.get()>newRelated.get();
  System.out.println("PASS: "+count+" ranking/sampling comparisons; 768-fact snapshot: distance "+oldDist+" -> "+newDist+", related "+oldRelated+" -> "+newRelated);
 }
}
