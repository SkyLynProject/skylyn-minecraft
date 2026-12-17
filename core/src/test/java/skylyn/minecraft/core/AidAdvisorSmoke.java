package skylyn.minecraft.core;
import java.util.*;
public class AidAdvisorSmoke{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var a=UUID.randomUUID();var b=UUID.randomUUID();
  var recipient=new AidAdvisor.Participant(a,2,10,10,true);
  var donor=new AidAdvisor.Participant(b,15,10,10,true);
  var supply=new AidAdvisor.Supply(b,"food",3,5,true);
  check(AidAdvisor.rank(recipient,List.of(donor),List.of(supply),4).get(0).benefit()==5);
  check(AidAdvisor.rank(recipient,List.of(new AidAdvisor.Participant(b,14,10,10,true)),List.of(supply),4).isEmpty());
  check(AidAdvisor.rank(recipient,List.of(donor),List.of(new AidAdvisor.Supply(b,"food",3,5,false)),4).isEmpty());
  check(AidAdvisor.rank(new AidAdvisor.Participant(a,10,10,10,true),List.of(donor),List.of(supply),4).isEmpty());
  check(AidAdvisor.rank(recipient,List.of(),List.of(supply),4).isEmpty());
 }
}
