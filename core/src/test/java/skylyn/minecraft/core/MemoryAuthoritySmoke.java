package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.WorldMemory.*;
public class MemoryAuthoritySmoke {
 public static void main(String[] args)throws Exception{
  for(int n:new int[]{4,16}){
   var owner=UUID.randomUUID();var anchor=new Pos(0,64,0);var key=new Key(owner,"minecraft:overworld",anchor);
   var archive=new WorldMemory();var j=archive.journal(key);
   var chest=new Pos(1,64,0);var ore=new Pos(2,63,0);
   j.remember(new Hint(Kind.FACILITY,chest,"minerals",10));
   j.remember(new Hint(Kind.RESOURCE,ore,"minecraft:raw_iron",10));
   var restored=WorldMemory.decode(WorldMemory.encode(archive.snapshot()));
   var history=restored.journal(key);
   // A new session explicitly instantiates empty live authority/stock/task registries.
   var board=new SharedFacilityBoard<Pos>();var stock=new WarehouseLedger();var farm=new FarmLedger<Pos>();
   var commitments=new SettlementCommitments();var tickets=new WorkDirector.Ledger();
   assert history.size()==2&&board.snapshot().isEmpty()&&farm.snapshot().isEmpty();
   for(int i=0;i<n;i++){
    var actor=UUID.randomUUID();
    assert commitments.current(actor).isEmpty()&&tickets.current(actor).isEmpty();
    assert stock.available(UUID.randomUUID(),"minecraft:raw_iron",11,600)==0;
    assert board.site("minerals").isEmpty();
   }
   // Old observation is still only a hint; a fresh contradictory observation removes it.
   history.forget(Kind.RESOURCE,ore);assert history.at(Kind.RESOURCE,ore,11).isEmpty();
   assert board.snapshot().isEmpty()&&farm.snapshot().isEmpty();
  }
  System.out.println("MemoryAuthoritySmoke OK");
 }
}
