package skylyn.minecraft.core;
import java.util.*;
public class WarehouseNetworkSmoke {
 public static void main(String[] args){
  var primary=new WarehouseNetwork.Store("food",true,true);
  assert WarehouseNetwork.expansion(List.of(primary),Set.of("food")).equals(List.of("food#2"));
  assert WarehouseNetwork.expansion(List.of(primary),Set.of()).isEmpty();
  assert WarehouseNetwork.expansion(List.of(new WarehouseNetwork.Store("food",false,true)),Set.of("food")).isEmpty();
  assert WarehouseNetwork.expansion(List.of(primary,new WarehouseNetwork.Store("food#2",true,true)),Set.of("food")).isEmpty();
  assert WarehouseNetwork.categories(Set.of("food#2","table")).equals(Set.of("food#2","food","table"));
  var board=new SharedFacilityBoard<String>();var a=UUID.randomUUID();var b=UUID.randomUUID();
  assert board.reserve("food",a,0,10)&&board.confirm("food",a,"site1",0);
  assert board.reserve("food#2",b,0,10)&&!board.reserve("food#2",a,0,10)&&board.confirm("food#2",b,"site2",0);
  assert board.site("food").orElseThrow().equals("site1");
  var ledger=new WarehouseLedger();var x=UUID.randomUUID();var y=UUID.randomUUID();
  ledger.observe(x,Map.of("bread",3),0);ledger.observe(y,Map.of("bread",5),0);
  var claim=ledger.reserve(x,"bread",a,null,3,0,10,10).orElseThrow();
  assert ledger.available(x,"bread",0,10)==0&&ledger.available(y,"bread",0,10)==5;
  var second=ledger.reserve(y,"bread",b,null,4,0,10,10).orElseThrow();
  ledger.invalidate(x);assert !ledger.current(claim,1)&&ledger.current(second,1);
  assert DelegationProfile.FOOD.permits(new SettlementPolicy.Goal(SettlementPolicy.Purpose.FACILITY,"food#2",1,91,false,1));
  assert !DelegationProfile.FOOD.permits(new SettlementPolicy.Goal(SettlementPolicy.Purpose.FACILITY,"minerals#2",1,91,false,1));
  System.out.println("WarehouseNetworkSmoke OK");
 }
}
