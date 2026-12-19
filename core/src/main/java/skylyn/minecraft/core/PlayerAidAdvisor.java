package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.SettlementPolicy.*;
/** Conservative L0 aid budget: only surplus above the local or shared reserve is spendable. */
public final class PlayerAidAdvisor {
 private PlayerAidAdvisor(){}
 /** A replacement request in the same category is a different strategic objective. */
 public static String subject(PlayerAidRequest r){return r.category()+"@"+r.id();}
 public static String category(String subject){int i=subject.indexOf('@');return i<0?subject:subject.substring(0,i);}
 public static Goal goal(PlayerAidRequest r){return new Goal(Purpose.PLAYER_AID,subject(r),1,84,true,1);}
 public static boolean matches(Goal g,PlayerAidRequest r){return g!=null&&r!=null&&g.purpose()==Purpose.PLAYER_AID&&g.subject().equals(subject(r));}
 public static boolean productionAllowed(DelegationProfile profile,PlayerAidRequest r){
  return r!=null&&profile.permits(goal(r))&&(profile==DelegationProfile.FULL||profile==DelegationProfile.PRODUCTION||profile==DelegationProfile.FOOD);
 }
 /** Target includes the protected output reserve, not merely the requested number. */
 public static OptionalInt target(int keep,int remaining){
  if(keep<0||remaining<=0||keep>64-remaining)return OptionalInt.empty();
  return OptionalInt.of(keep+remaining);
 }
 public static boolean canConsume(Map<String,Integer> stock,Map<String,Integer> floors,Map<String,Integer> consumed){
  return consumed.entrySet().stream().allMatch(e->e.getValue()>0&&(long)stock.getOrDefault(e.getKey(),0)-e.getValue()>=Math.max(0,floors.getOrDefault(e.getKey(),0)));
 }
 public static int personal(int have,int keep,int remaining){return Math.max(0,Math.min(remaining,Math.max(0,have-keep)));}
 /** Units may be items or nutrition points. All retained units are conservatively left at this source. */
 public static int shared(int available,int reserveUnits,int unitsPerItem,int remaining){
  if(available<0||reserveUnits<0||unitsPerItem<=0||remaining<=0)return 0;
  int retained=reserveUnits/unitsPerItem+(reserveUnits%unitsPerItem==0?0:1);
  return personal(available,retained,remaining);
 }
}
