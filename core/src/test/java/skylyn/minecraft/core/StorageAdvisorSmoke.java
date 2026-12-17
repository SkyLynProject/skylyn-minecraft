package skylyn.minecraft.core;
import java.util.*;
public class StorageAdvisorSmoke{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var o=List.of(new StorageAdvisor.Option("food",5,3,2,true));
  check(StorageAdvisor.choose(o,5,10,true,true).orElseThrow().direction()==StorageAdvisor.Direction.WITHDRAW);
  check(StorageAdvisor.choose(o,15,10,true,true).orElseThrow().direction()==StorageAdvisor.Direction.DEPOSIT);
  check(StorageAdvisor.choose(o,14,10,true,true).isEmpty());
  check(StorageAdvisor.choose(o,5,10,false,true).isEmpty());
  check(StorageAdvisor.choose(o,15,10,true,false).isEmpty());
  check(StorageAdvisor.choose(List.of(new StorageAdvisor.Option("food",5,3,2,false)),5,10,true,true).isEmpty());
 }
}
