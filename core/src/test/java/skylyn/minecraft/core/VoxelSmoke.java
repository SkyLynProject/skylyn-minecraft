package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public class VoxelSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
   var a=new Cell(0,0,0);var b=new Cell(1,1,0);var c=new Cell(2,0,0);
   var air=new HashSet<Cell>();for(var p:List.of(a,b,c))for(int y=0;y<3;y++)air.add(p.offset(0,y,0));
   var t=new VoxelTerrain(air,Set.of(a,b,c));
   check(VoxelSearch.find(t,a,c,20).path().equals(List.of(a,b,c)));
   air.remove(a.offset(0,2,0));check(!new VoxelTerrain(air,Set.of(a,b,c)).edge(a,b));
   check(t.edge(a,b));check(!t.edge(a,c));
   check(VoxelSearch.find(t,a,c,1).status()==RouteSearch.Status.BUDGET_EXHAUSTED);
   var list=new ArrayList<InventorySnapshot.Slot>();list.add(new InventorySnapshot.Slot(0,"minecraft:oak_log",3,64));list.add(new InventorySnapshot.Slot(1,"minecraft:oak_log",4,64));
   var inv=new InventorySnapshot(list);list.clear();check(inv.count("minecraft:oak_log")==7);
   System.out.println("PASS: 3D ascent/descent, head clearance, immutable evidence, bounded search, inventory count");
 }
}
