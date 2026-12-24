package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.WarehouseCapacityAdvisor.*;
public final class WarehouseCapacityAdvisorSmoke {
 public static void main(String[] args){
  var partial=new Capacity(0,27,Map.of("oak",12,"birch",48));
  var empty=new Capacity(2,27,Map.of());
  var a=new Store("materials",true,partial,2,true);
  var b=new Store("materials#2",true,empty,7,true);
  assert partial.room("oak",64)==12&&partial.room("stone",64)==0;
  assert rank(List.of(a,b),"materials","oak",16,64).get(0).quantity()>0;
  assert rank(List.of(a,b),"materials","stone",16,64).get(0).store().equals(b);
  assert rank(List.of(a),"materials","oak",16,64).get(0).quantity()==12;
  assert rank(List.of(a),"minerals","oak",16,64).isEmpty();
  assert rank(List.of(new Store("materials",false,empty,0,true)),"materials","oak",16,64).isEmpty();
  assert rank(List.of(new Store("materials",true,empty,0,false)),"materials","oak",16,64).isEmpty();
  assert !mayApproachForDeposit(a,"materials","stone",16,64); // known full for this item
  assert mayApproachForDeposit(a,"materials","oak",16,64); // merging remains possible
  assert mayApproachForDeposit(b,"materials","stone",16,64);
  assert mayApproachForDeposit(new Store("materials",false,partial,2,true),"materials","stone",16,64); // inspect stale evidence
  assert !mayApproachForDeposit(new Store("materials",false,partial,2,false),"materials","stone",16,64);
  assert !mayApproachForDeposit(b,"materials","stone",0,64);
  assert !mayApproachForDeposit(b,"minerals","stone",16,64);
  assert expansion(List.of(a),"materials","stone",64).orElseThrow().equals("materials#2");
  assert expansion(List.of(a,b),"materials","stone",64).isEmpty();
  assert expansion(List.of(a),"materials","oak",64).isEmpty();
  assert expansion(List.of(a,new Store("materials#2",false,partial,2,true)),"materials","stone",64).isEmpty();
  assert expansion(List.of(a,new Store("materials#2",true,partial,2,true)),"materials","stone",64).orElseThrow().equals("materials#3");
  assert expansion(List.of(a,new Store("materials#2",true,partial,2,true),new Store("materials#3",true,partial,2,true)),"materials","stone",64).isEmpty();
  assert expansion(List.of(),"materials","stone",64).isEmpty();
  System.out.println("PASS: slot/merge capacity, fresh evidence, feasible delivery ranking, demand-specific bounded expansion");
 }
}
