package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class SurveyRecoveryTest {
 public static void main(String[] args){
  var origin=new Cell(0,64,0);var peer=new Cell(3,64,3);var other=new Cell(4,64,0);
  var retry=new SurveyRetryMemory();long now=10;
  for(long delay:new long[]{200,400,800,1200,1200}){
   retry.failed(origin,now);
   for(int i=1;i<16;i++)retry.failed(peer,now+i);
   assert !retry.allowed(origin,now+delay-1)&&!retry.allowed(peer,now+delay-1);
   assert retry.allowed(other,now)&&retry.allowed(origin,now+delay);
   now+=delay;
  }
  retry.sampled(peer);retry.failed(origin,now);assert retry.allowed(peer,now+200);
  retry.failed(origin,now+3000);assert retry.allowed(origin,now+3200);
  var actor=new UUID(0,1);int combos=0;
  for(int mask=0;mask<(1<<18);mask+=31){
   var map=new ObservedWorldMap(128);var p=new Cell(6,64,0);map.stand(p,10,true);
   int i=0;for(int dx=-3;dx<=3;dx+=3)for(int dz=-3;dz<=3;dz+=3)for(int dy=0;dy<=2;dy+=2){
    if((mask&(1<<i++))!=0)map.observe(p.offset(dx,dy,dz),"air",actor,10);
   }
   int missing=18-Integer.bitCount(mask);
   var normal=map.frontiers(origin,10,24,c->true,c->true);
   var recovery=map.recoveryFrontiers(origin,10,24,c->true,c->true);
   assert normal.size()==(missing>=4?1:0);
   assert recovery.size()==(missing>=1&&missing<=3?1:0);
   assert map.recoveryFrontiers(origin,10,24,c->false,c->true).isEmpty();
   assert map.recoveryFrontiers(origin,10,24,c->true,c->false).isEmpty();
   assert map.recoveryFrontiers(origin,1211,24,c->true,c->true).isEmpty();
   combos++;
  }
  for(int missing=0;missing<=4;missing++){
   var map=new ObservedWorldMap(128);var p=new Cell(6,64,0);map.stand(p,10,true);
   int i=0;for(int dx=-3;dx<=3;dx+=3)for(int dz=-3;dz<=3;dz+=3)for(int dy=0;dy<=2;dy+=2)if(i++>=missing)map.observe(p.offset(dx,dy,dz),"air",actor,10);
   assert map.recoveryFrontiers(origin,10,24,c->true,c->true).size()==(missing>0&&missing<4?1:0);
   map.surveyed(p,10);assert map.recoveryFrontiers(origin,11,24,c->true,c->true).isEmpty();
  }
  System.out.println("SurveyRecoveryTest OK: "+combos+" map combinations; bounded backoff and sparse recovery");
 }
}
