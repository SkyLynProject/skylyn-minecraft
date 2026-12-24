package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class Recovery07Smoke {
 public static void main(String[] args){
   var entry=new Cell(0,64,0);var m=new MineSitePlan(entry,1,0,true);
   assert m.descending()&&m.cells().size()==9&&m.service().equals(entry);
   assert m.sectionStand().equals(new Cell(1,63,0));
   assert m.next().orElseThrow().equals(new Cell(1,65,0));
   assert !m.observedAir(UUID.randomUUID(),m.next().orElseThrow(),true);
   assert !m.observedAir(m.id(),m.next().orElseThrow(),false);
   assert m.observedAir(m.id(),m.next().orElseThrow(),true)&&m.removed()==0;
   assert m.observedAir(m.id(),m.next().orElseThrow(),true)&&m.removed()==0;
   assert m.observed(m.id(),m.next().orElseThrow(),true)&&m.removed()==1;
   assert m.service().equals(new Cell(1,63,0))&&m.sectionStand().equals(new Cell(2,62,0));
   assert !m.observed(m.id(),m.cells().get(2),true);
   m.block();assert m.terminal()&&!m.observedAir(m.id(),m.cells().get(3),true);
   var p=new FacilitySitePlan<Cell>();var site=new Cell(2,64,0);var replacement=new Cell(3,64,0);
   assert p.assign("chest",site);
   assert !p.releaseUnbuilt("chest",site,10,false,false,false);
   assert !p.releaseUnbuilt("chest",site,10,true,true,false);
   assert !p.releaseUnbuilt("chest",site,10,true,false,true);
   assert !p.releaseUnbuilt("chest",replacement,10,true,false,false);
   assert p.releaseUnbuilt("chest",site,10,true,false,false);
   assert p.site("chest").isEmpty()&&!p.mayRetry("chest",site,409)&&p.mayRetry("chest",site,410);
   assert p.assign("chest",replacement);
   var board=new SharedFacilityBoard<Cell>();var actor=UUID.randomUUID();
   assert board.reserve("chest",actor,10,20)&&board.reserved("chest",20)&&!board.reserved("chest",21);
   System.out.println("PASS: descending geometry, observed air vs actual removal, exact empty-site invalidation and bounded retry");
 }
}
