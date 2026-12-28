package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class MineContinuationTest {
 private static MineSitePlan plan(boolean descending){return new MineSitePlan(new Cell(0,64,0),1,0,descending);}
 private static void complete(MineSitePlan p){while(!p.terminal())assert p.observedAir(p.id(),p.next().orElseThrow(),true);}
 public static void main(String[] args){
   int checked=0;
   for(boolean descending:new boolean[]{false,true}){
     for(int progress=0;progress<=(descending?9:6);progress++){
       var p=plan(descending);var id=p.id();
       for(int i=0;i<progress;i++)assert p.observed(p.id(),p.next().orElseThrow(),true);
       if(!p.terminal())p.block();
       var service=p.service();boolean possible=progress>=(descending?3:2);
       for(long age=-1;age<=1201;age++){
         boolean expected=possible&&age>=0&&age<1200;
         assert p.continuationPending(2000+age,2000)==expected:progress+" "+age;
         assert p.serviceMatches(id,service,2000+age,2000)==expected;
         assert !p.serviceMatches(new UUID(0,0),service,2000+age,2000);
         assert !p.serviceMatches(id,service.offset(0,1,0),2000+age,2000);
         checked++;
       }
       assert p.removed()==progress&&p.progress()==progress;
       p.seal();assert !p.continuationPending(2000,2000)&&!p.serviceMatches(id,service,2000,2000);
     }
     var p=plan(descending);var original=p.id();complete(p);
     assert p.continuationPending(3199,2000)&&!p.continuationPending(3200,2000);
     var dest=p.service();var ext=p.extension(1,0);assert p.extend(original,1,0,ext);
     assert p.serviceMatches(original,dest,3300,2000)&&p.removed()==0;
     complete(p);assert !p.serviceMatches(original,dest,3300,3300);
     while(p.completedStands().size()-1<MineSitePlan.MAX_SECTIONS){assert p.extend(original,1,0,p.extension(1,0));complete(p);}
     assert !p.continuationPending(4000,4000)&&!p.serviceMatches(original,p.service(),4000,4000);
     assert p.removed()==0;
   }
   System.out.println("PASS: "+checked+" continuation/time combinations, exact identity, old stand, sealed effect, section cap and zero resource credit");
 }
}
