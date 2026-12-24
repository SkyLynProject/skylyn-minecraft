package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class FacilityPreparationsSmoke{
 public static void main(String[] args){
   var a=new UUID(0,1);var b=new UUID(0,2);var p=new Cell(1,74,22);
   var table=new FacilityPreparations.Request("table","table_item",p);
   var chest=new FacilityPreparations.Request("materials","chest",p.offset(2,0,0));
   var other=new FacilityPreparations.Request("general","chest",p.offset(3,0,0));
   var f=new FacilityPreparations();
   var carrier=new FacilityPreparations.Carrier(a,Map.of("table_item",1,"chest",1),Set.of("table","materials","general"),"table");
   var empty=new FacilityPreparations.Carrier(b,Map.of(),Set.of("table","materials","general"),null);
   f.reconcile(List.of(table,chest,other),List.of(carrier,empty));
   assert f.binding("table").orElseThrow().actor().equals(a);
   assert f.binding("materials").isPresent()&&f.binding("general").isEmpty();
   var paused=new FacilityPreparations.Carrier(a,carrier.stock(),carrier.eligibleRoles(),null);
   f.reconcile(List.of(other,table,chest),List.of(empty,paused));
   assert f.binding("table").orElseThrow().actor().equals(a)&&f.binding("materials").isPresent()&&f.binding("general").isEmpty();
   // No transfer by assertion: only changed actual stocks can move custody.
   f.reconcile(List.of(table,chest,other),List.of(empty));
   assert f.snapshot().isEmpty();
   var received=new FacilityPreparations.Carrier(b,Map.of("table_item",1,"chest",2),empty.eligibleRoles(),null);
   f.reconcile(List.of(table,chest,other),List.of(received));
   assert f.snapshot().size()==3&&f.binding("table").orElseThrow().actor().equals(b);
   f.reconcile(List.of(table),List.of(new FacilityPreparations.Carrier(b,received.stock(),Set.of(),null)));
   assert f.snapshot().isEmpty();
 }
}
