package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class VerticalAccessAdvisorSmoke {
 public static void main(String[] args){
   var base=new Cell(0,0,0);var target=new Cell(1,5,0);
   var p=VerticalAccessAdvisor.plan(base,target,1.6,3,3,3,c->true,c->true).orElseThrow();
   assert p.supports().equals(List.of(base,base.offset(0,1,0)));
   assert VerticalAccessAdvisor.plan(base,target,1.6,3,1,3,c->true,c->true).isEmpty();
   assert VerticalAccessAdvisor.plan(base,target,1.6,3,3,3,c->!c.equals(base.offset(0,4,0)),c->true).isEmpty();
   assert VerticalAccessAdvisor.plan(base,target,1.6,3,3,3,c->true,c->!c.equals(base.offset(0,1,0))).isEmpty();
   assert VerticalAccessAdvisor.plan(base,new Cell(0,5,0),1.6,3,3,3,c->true,c->true).isEmpty();
   assert VerticalAccessAdvisor.plan(base,new Cell(5,5,0),1.6,3,3,3,c->true,c->true).isEmpty();
   assert VerticalAccessAdvisor.plan(base,target,Double.NaN,3,3,3,c->true,c->true).isEmpty();
   System.out.println("PASS: vertical geometric reach, material budget, swept clearance, authorized support cells");
 }
}
