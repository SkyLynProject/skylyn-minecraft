package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class ExpeditionHintsSmoke{
 public static void main(String[] args){
   var home=new Cell(0,64,0);var scout=new Cell(32,64,0);var tree=new Cell(36,64,0);var seed=new Cell(42,64,0);
   var hints=new ExpeditionHints();hints.observe(tree,scout,"materials",10);hints.observe(seed,scout,"seed",12);
   assert hints.remote(home,"materials",20,c->Math.abs(c.x())<=24).isEmpty();
   assert hints.remote(home,"materials",20,c->Math.abs(c.x())<=64).get(0).target().equals(tree);
   assert hints.remote(home,"seed",20,c->true).size()==1;
   assert hints.remote(home,"materials",9,c->true).isEmpty();
   assert hints.remote(home,"materials",2411,c->true).isEmpty();
   assert hints.remote(scout,"materials",20,c->true).isEmpty();
   for(int i=0;i<150;i++)hints.observe(new Cell(36+i,64,4),scout,"materials",21);
   assert hints.at(seed,22).isPresent();assert hints.remote(home,"materials",22,c->true).size()<=8;
   hints.invalidate(seed);assert hints.at(seed,22).isEmpty();
   System.out.println("PASS: cross-member resource leads, scope, age, invalidation and separate type capacity");
 }
}
