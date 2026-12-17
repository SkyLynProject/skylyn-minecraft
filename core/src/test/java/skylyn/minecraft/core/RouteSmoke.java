package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.Terrain.Cell;
public class RouteSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
   var cells=new HashSet<Cell>();
   for(int x=0;x<5;x++)for(int z=0;z<5;z++)if(x!=2||z==4)cells.add(new Cell(x,z));
   var terrain=new Terrain(0,0,5,5,cells);cells.clear();
   var a=RouteSearch.find(terrain,new Cell(0,0),new Cell(4,0),100);
   check(a.status()==RouteSearch.Status.FOUND&&a.path().size()==13);
   for(int i=1;i<a.path().size();i++){var p=a.path().get(i-1);var q=a.path().get(i);check(terrain.allows(q)&&Math.abs(p.x()-q.x())+Math.abs(p.z()-q.z())==1);}
   check(RouteSearch.find(terrain,new Cell(0,0),new Cell(4,0),1).status()==RouteSearch.Status.BUDGET_EXHAUSTED);
   check(RouteSearch.find(terrain,new Cell(0,0),new Cell(2,0),100).status()==RouteSearch.Status.INSUFFICIENT_EVIDENCE);
   var disconnected=new Terrain(0,0,5,5,Set.of(new Cell(0,0),new Cell(4,0)));
   check(RouteSearch.find(disconnected,new Cell(0,0),new Cell(4,0),100).status()==RouteSearch.Status.NOT_FOUND);
   var lease=new Runtime.Lease(UUID.randomUUID(),1,1,UUID.randomUUID());
   var i=MovePlanner.plan(new Runtime.Observation(lease,1,0,64,0,true,4,64,0,terrain));
   check(i.dx()==1||i.dz()==1);check(i.originX()==0&&i.originZ()==0);
   System.out.println("PASS: obstacle detour, immutable terrain, bounded search, unknown and disconnected terrain, origin-bound intent");
 }
}
