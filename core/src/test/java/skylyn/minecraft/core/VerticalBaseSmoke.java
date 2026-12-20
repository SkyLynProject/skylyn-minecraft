package skylyn.minecraft.core;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class VerticalBaseSmoke {
 public static void main(String[] args){
   var base=new Cell(0,64,0);var target=new Cell(1,72,0);
   var plan=VerticalAccessAdvisor.plan(base,target,1.62,3,5,VerticalAccessAdvisor.MAX_COLUMN,c->true,c->true);
   assert plan.isPresent()&&plan.get().supports().size()==5;
   assert VerticalAccessAdvisor.plan(base,target,1.62,3,3,5,c->true,c->true).isEmpty();
   assert VerticalAccessAdvisor.plan(base,target,1.62,3,5,5,c->c.y()<69,c->true).isEmpty();
   assert VerticalAccessAdvisor.plan(base,target,1.62,3,5,5,c->true,c->c.y()<67).isEmpty();
   var bases=VerticalAccessAdvisor.bases(base,target,1.62,3);
   assert !bases.isEmpty()&&bases.size()<=24&&!bases.contains(base);
   assert bases.stream().noneMatch(p->p.x()==target.x()&&p.z()==target.z());
   System.out.println("PASS: bounded vertical geometry, material shortage and clearance");
 }
}
