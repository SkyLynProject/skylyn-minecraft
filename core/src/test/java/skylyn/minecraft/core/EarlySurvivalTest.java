package skylyn.minecraft.core;

import java.util.*;
import static skylyn.minecraft.core.WorkDirector.Kind.*;

/** Detached L0 checks: no world mutations or claims of in-game crop growth. */
public final class EarlySurvivalTest {
 private static WorkDirector.Offer offer(WorkDirector.Kind kind,double score,boolean authorized){
   return new WorkDirector.Offer(kind,kind.name(),score,0,true,authorized);
 }
 private static FoodSecurityAdvisor.Soil soil(String id,boolean wet,boolean legal,double distance){
   return new FoodSecurityAdvisor.Soil(id,true,wet,true,true,!legal,false,false,0,distance);
 }
 public static void main(String[] args){
   int plots=0,eligibility=0,surveys=0,decisions=0;
   for(int desired=0;desired<=32;desired++)for(int existing=0;existing<=32;existing++)for(int previous=0;previous<=32;previous++)
   for(boolean bucket:new boolean[]{false,true})for(boolean water:new boolean[]{false,true})for(boolean ready:new boolean[]{false,true}){
     int result=SurvivalDevelopment.earlyPlotTarget(bucket,water,desired,existing,previous,ready);
     int expected=bucket||water?Math.max(existing,desired):existing>0?Math.max(existing,Math.min(previous,desired)):ready&&desired>0?1:0;
     assert result==expected;
     assert result>=existing;
     if(!water&&!bucket&&existing==0)assert result<=1;
     plots++;
   }
   for(int mask=0;mask<64;mask++)for(int existing=0;existing<=4;existing++)for(int target=0;target<=4;target++){
     boolean full=(mask&1)!=0,bucket=(mask&2)!=0,water=(mask&4)!=0,seed=(mask&8)!=0,hoe=(mask&16)!=0,clear=(mask&32)!=0;
     assert SurvivalDevelopment.dryPilot(full,bucket,water,existing,target,seed,hoe,clear)==(full&&!bucket&&!water&&existing==0&&target>0&&seed&&hoe&&clear);
     eligibility++;
   }
   for(int h=0;h<=20;h++)for(int deficit=0;deficit<=3;deficit++)for(int held=0;held<=3;held++)for(boolean source:new boolean[]{false,true})for(int threshold:new int[]{7,12}){
     final int nutrition=held;
     assert FoodSecurityAdvisor.urgentSurveyFood(h,deficit,()->source,()->nutrition,threshold)==(h<=threshold&&deficit>0&&!source&&held==0);
     surveys++;
   }
   var wet=soil("wet",true,true,99);var dry=soil("dry",false,true,1);var protectedDry=soil("protected",false,false,0);
   assert FoodSecurityAdvisor.rank(List.of(dry,wet,protectedDry)).equals(List.of(wet));
   assert FoodSecurityAdvisor.rank(List.of(dry,wet,protectedDry),true).equals(List.of(wet,dry));
   for(int mask=0;mask<32;mask++)for(int coolingMask=0;coolingMask<32;coolingMask++){
     var types=List.of(EAT,ACQUIRE_FOOD,HAUL,DEFEND,EVADE);var options=new ArrayList<WorkDirector.Offer>();var cooling=new HashSet<String>();
     for(int i=0;i<types.size();i++){
       if((mask&(1<<i))!=0)options.add(offer(types.get(i),100+i*20,true));
       if((coolingMask&(1<<i))!=0)cooling.add(offer(types.get(i),1,true).identity());
     }
     var result=FoodSecurityAdvisor.survivalChoice(options,cooling);
     int active=mask&~coolingMask;
     if(active==0)assert result.isEmpty();
     else if((active&24)!=0)assert result.orElseThrow().offer().kind()==((active&16)!=0?EVADE:DEFEND);
     else if((active&1)!=0)assert result.orElseThrow().offer().kind()==EAT;
     else assert result.equals(WorkDirector.choose(options,cooling));
     decisions++;
   }
   assert FoodSecurityAdvisor.survivalChoice(List.of(offer(EAT,500,false),offer(ACQUIRE_FOOD,1,true)),Set.of()).orElseThrow().offer().kind()==ACQUIRE_FOOD;
   System.out.println("PASS: plot targets="+plots+", dry eligibility="+eligibility+", survey="+surveys+", survival decision="+decisions);
 }
}
