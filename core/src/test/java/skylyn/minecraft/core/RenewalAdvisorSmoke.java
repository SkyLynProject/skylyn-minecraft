package skylyn.minecraft.core;
import java.util.*;
public class RenewalAdvisorSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var r=RenewalAdvisor.partition(Map.of("seed",2,"food",3),Map.of("seed",1));
  check(r.renewable()&&r.surplus().equals(Map.of("seed",1,"food",3)));
  var same=RenewalAdvisor.partition(Map.of("food",3),Map.of("food",1));
  check(same.renewable()&&same.surplus().equals(Map.of("food",2)));
  check(RenewalAdvisor.partition(Map.of("food",1),Map.of("food",1)).surplus().isEmpty());
  var missing=RenewalAdvisor.partition(Map.of("food",5),Map.of("seed",1));
  check(!missing.renewable()&&missing.surplus().isEmpty()&&missing.missing().equals(Map.of("seed",1)));
  check(!RenewalAdvisor.partition(Map.of("a",1),Map.of("a",1,"b",1)).renewable());
 }
}
