package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public class VoxelIntegrationSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
 var a=new Cell(0,0,0);var b=new Cell(1,1,0);var c=new Cell(2,0,0);
 var air=new HashSet<Cell>(List.of(a,a.offset(0,1,0),a.offset(0,2,0),b,b.offset(0,1,0),c,c.offset(0,1,0),c.offset(0,2,0)));
 var standing=new HashSet<Cell>(List.of(a,b,c));
 var terrain=new VoxelTerrain(air,standing);
 check(VoxelSearch.find(terrain,a,c,100).path().equals(List.of(a,b,c)));
 air.remove(a.offset(0,2,0));
 check(!new VoxelTerrain(air,standing).edge(a,b));
 check(terrain.edge(a,b));
 check(VoxelSearch.find(terrain,a,c,1).status()==RouteSearch.Status.BUDGET_EXHAUSTED);
 check(VoxelSearch.find(terrain,a,new Cell(3,0,0),100).status()==RouteSearch.Status.INSUFFICIENT_EVIDENCE);
 System.out.println("PASS: ascent/descent, head clearance, immutable evidence, budget, unknown goal");
 }
}
