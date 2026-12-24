package skylyn.minecraft.core;
public final class CollectiveServiceAdvisor {
 private CollectiveServiceAdvisor(){}
 /** Independent and dependent survey actions share a single admission budget.
  * The caller can keep already running actions; this is not preemption. */
 public static int surveyLimit(int members,boolean informationGap,boolean explorationOnly,int knownCells){
   if(members<1||knownCells<0)throw new IllegalArgumentException();
   if(explorationOnly)return members;
   if(!informationGap&&knownCells>=members*96)return 0;
   return informationGap?Math.max(1,(members+3)/4):1;
 }
 public static boolean maySurvey(int active,int limit){return active>=0&&limit>=0&&active<limit;}
 public static int toolDeficit(int target,int ready,int shared){
   if(target<0||ready<0||shared<0)throw new IllegalArgumentException();
   return Math.max(0,target-ready-shared);
 }
 public static int productionTarget(int held,int deficit,int inbound){
   if(held<0||deficit<0||inbound<0)throw new IllegalArgumentException();
   return deficit<=inbound||held>1?held:1+Math.min(2,deficit-inbound);
 }
}
