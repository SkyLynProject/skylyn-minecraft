package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class ResourceBatchAdvisorSmoke {
 public static void main(String[] args){
  var start=new Cell(0,5,0);var top=start.offset(0,1,0);
  var cells=ResourceBatchAdvisor.candidates(start,start,Set.of(start),5);
  assert cells.get(0).equals(top)&&!cells.contains(start)&&cells.size()==26;
  assert !ResourceBatchAdvisor.candidates(top,start,Set.of(start),4).contains(start);
  assert ResourceBatchAdvisor.candidates(start,start,Set.of(),0).isEmpty();
  var l=new WorkDirector.Ledger();var actor=UUID.randomUUID();var peer=UUID.randomUUID();
  var o=new WorkDirector.Offer(WorkDirector.Kind.ACQUIRE,"x",1,0,true,true);
  var task=l.start(actor,o,"a",0).orElseThrow();
  assert l.extend(task,"b")&&!l.free("b")&&l.start(peer,o,"b",1).isEmpty();
  assert !l.extend(task,"b")&&l.finish(task)&&l.free("a")&&l.free("b")&&!l.extend(task,"c");
  var frontier=new FrontierMemory<String>(20);
  frontier.arrived("x",1);frontier.surveyed("x",1);frontier.arrived("x",2);
  assert !frontier.retry("x",299)&&frontier.retry("x",301);
  System.out.println("PASS: bounded related targets, exclusive extra claims, survey retry interval");
 }
}
