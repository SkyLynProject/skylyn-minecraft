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
   var ore=new Cell(44,64,12);var stone=new Cell(44,64,20);
   hints.observe(ore,scout,"iron",23);hints.observe(stone,scout,"minerals",23);
   assert hints.remote(home,"iron",24,c->true).size()==1;
   assert hints.remote(home,"iron",24,c->true).get(0).target().equals(ore);
   assert hints.remote(home,"minerals",24,c->true).size()==2;
   hints.invalidate(ore);assert hints.remote(home,"iron",24,c->true).isEmpty();
   // A known observation pose can be reached by a detour that initially
   // moves away from the source. It remains only a geometric proposal.
   var detourHint=new ExpeditionHints.Hint(new Cell(8,64,0),new Cell(0,64,6),"minerals",24);
   var next=new Cell(0,64,3);
   assert ExpeditionHints.approachCost(next,detourHint.target())>ExpeditionHints.approachCost(home,detourHint.target());
   assert ExpeditionHints.observerProgress(home,next,detourHint);
   assert !ExpeditionHints.observerProgress(home,home,detourHint);
   assert !ExpeditionHints.observerProgress(detourHint.observer(),next,detourHint);
   System.out.println("PASS: cross-member resource leads, scope, age, invalidation and separate type capacity");
 }
}
