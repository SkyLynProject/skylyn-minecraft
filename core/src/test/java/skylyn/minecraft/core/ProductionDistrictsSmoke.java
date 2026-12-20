package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
import static skylyn.minecraft.core.ProductionDistricts.Kind.*;
public final class ProductionDistrictsSmoke{
 public static void main(String[] args){
   var d=new ProductionDistricts();var hub=new Cell(0,64,0);
   var table=new Cell(3,64,0);var store=new Cell(-3,64,0);var field=new Cell(0,64,5);
   assert d.establish(WORKSHOP,table,1);
   assert !d.establish(WORKSHOP,store,2)&&!d.establish(STORAGE,table,2);
   assert d.establish(STORAGE,store,2)&&d.establish(FARM,field,3);
   assert d.facilityBias("materials",new Cell(-5,64,1))>d.facilityBias("materials",new Cell(4,64,0));
   assert d.farmBias(new Cell(1,64,5))>d.farmBias(table);
   var forest=new Cell(24,64,0);var a=d.observe(FOREST,forest,10).orElseThrow();
   assert d.observe(FOREST,forest.offset(1,0,0),11).isEmpty();
   assert d.snapshot(12).stream().anyMatch(x->x.id().equals(a.id())&&x.anchor().equals(forest)&&x.observedAt()==11);
   assert d.snapshot(2412).size()==3;
   var stands=new HashSet<Cell>();for(int x=-7;x<=7;x++)for(int z=-7;z<=7;z++)stands.add(hub.offset(x,0,z));
   var planned=Map.of("table",table);
   assert !ProductionDistricts.admitsSlot(hub,stands,Map.of(),planned,Set.of(),"materials",table);
   assert ProductionDistricts.admitsSlot(hub,stands,Map.of(),planned,Set.of(),"materials",store);
   // Narrow corridor: placing a second facility across the sole path cannot strand a planned table.
   var narrow=Set.of(hub,hub.offset(1,0,0),hub.offset(2,0,0),table);
   assert !ProductionDistricts.admitsSlot(hub,narrow,Map.of(),planned,Set.of(),"materials",hub.offset(1,0,0));
   System.out.println("PASS: stable functional anchors, peripheral freshness, separation bias and prospective access");
 }
}
