package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class MineRouteIntegrityTest {
 public static void main(String[] args){
   int conflicts=0,routes=0;
   var cut=new Cell(3,62,7);var points=Arrays.asList(null,cut,cut.offset(0,1,0),cut.offset(0,-1,0),cut.offset(1,0,0),cut.offset(0,2,0));
   for(var target:points)for(var step:points)for(boolean active:new boolean[]{false,true}){
     boolean expected=active&&(cut.equals(target)||cut.offset(0,1,0).equals(target)||cut.equals(step)||cut.offset(0,1,0).equals(step));
     assert ContinuousRoute.protectsCut(cut,target,step,active)==expected;conflicts++;
   }
   for(boolean descending:new boolean[]{false,true})for(int dx:new int[]{-1,0,1})for(int dz:new int[]{-1,0,1}){
     if(Math.abs(dx)+Math.abs(dz)!=1)continue;
     int stride=descending?3:2;
     for(int progress=0;progress<=stride*3;progress++){
       var p=new MineSitePlan(new Cell(0,64,0),dx,dz,descending);
       for(int i=0;i<progress;i++)assert p.observedAir(p.id(),p.next().orElseThrow(),true);
       var stands=p.completedStands();int n=stands.size();
       var reverse=new ArrayList<>(stands);Collections.reverse(reverse);
       assert p.returnTraversed(reverse)==(n>=2);
       assert !p.returnTraversed(stands);
       assert p.serviceDistance(new Cell(100,64,100))==-1;
       for(int i=0;i<n;i++){
         assert p.serviceDistance(stands.get(i))==n-1-i;
         assert p.nextServiceStand(stands.get(i)).equals(i+1<n?Optional.of(stands.get(i+1)):Optional.empty());
         assert p.nextReturnStand(stands.get(i)).equals(i>0?Optional.of(stands.get(i-1)):Optional.empty());
       }
       for(int skip=0;skip<n;skip++){
         var incomplete=new ArrayList<>(reverse);incomplete.remove(skip);assert !p.returnTraversed(incomplete);routes++;
       }
       if(n<2)continue;
       var trace=new ContinuousRoute.StepTrace(10);
       for(int i=1;i<n;i++){trace.observed(reverse.get(i-1),reverse.get(i));assert p.returnTraversed(trace.snapshot())==(i==n-1);}
       trace.observed(reverse.get(0),reverse.get(0).offset(0,3,0));assert trace.snapshot().isEmpty();
       var j=new ReturnJourney(p.entrance(),p.service());
       var t=j.mineTrace(p.id(),stands,p.service()).orElseThrow();
       for(int i=1;i<n;i++){
         assert j.mineTrace(p.id(),stands,reverse.get(i-1)).orElseThrow()==t;
         t.observed(reverse.get(i-1),reverse.get(i));
       }
       assert p.returnTraversed(t.snapshot());j.rejectPending();assert t.snapshot().isEmpty();
       assert j.mineTrace(p.id(),stands,p.entrance()).isEmpty();
       var fresh=j.mineTrace(p.id(),stands,p.service()).orElseThrow();fresh.observed(reverse.get(0),reverse.get(1));
       assert j.mineTrace(UUID.randomUUID(),stands,reverse.get(1)).isEmpty();assert fresh.snapshot().isEmpty();
       routes++;
     }
   }
   var p=new MineSitePlan(new Cell(0,64,0),1,0,true);
   while(!p.terminal())assert p.observedAir(p.id(),p.next().orElseThrow(),true);
   var before=p.completedStands();assert p.extend(p.id(),0,1,p.extension(0,1));
   while(!p.terminal())assert p.observedAir(p.id(),p.next().orElseThrow(),true);
   var old=new ArrayList<>(before);Collections.reverse(old);assert !p.returnTraversed(old);
   var route=new ArrayList<>(p.completedStands());Collections.reverse(route);assert p.returnTraversed(route);
   var j=new ReturnJourney(p.entrance(),before.get(before.size()-1));
   var oldTrace=j.mineTrace(p.id(),before,before.get(before.size()-1)).orElseThrow();oldTrace.observed(old.get(0),old.get(1));
   assert j.mineTrace(p.id(),p.completedStands(),old.get(1)).isEmpty();assert oldTrace.snapshot().isEmpty();
   var bounded=new ContinuousRoute.StepTrace(10);for(int i=0;i<100;i++)bounded.observed(new Cell(i,0,0),new Cell(i+1,0,0));assert bounded.snapshot().size()==10;
   System.out.println("PASS: "+conflicts+" movement conflict combinations; "+routes+" route cases; turn, changed geometry, identity, rejected leg and trace bound");
 }
}
