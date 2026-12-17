package skylyn.minecraft.core;
import java.util.*;
public class SettlementAdvisorSmoke{
 public static void main(String[] args){
  var good=new SettlementAdvisor.Site("good",true,false,true,20,1,4,8);
  var bad=new SettlementAdvisor.Site("protected",true,true,true,100,0,0,20);
  var unknown=new SettlementAdvisor.Site("unknown",false,false,true,100,0,0,20);
  var blocked=new SettlementAdvisor.Site("blocked",true,false,false,100,0,0,20);
  if(!SettlementAdvisor.rank(List.of(bad,unknown,blocked,good),10,5,4).equals(List.of(good)))throw new AssertionError();
 }
}
