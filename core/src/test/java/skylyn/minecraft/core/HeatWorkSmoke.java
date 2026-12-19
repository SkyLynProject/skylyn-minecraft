package skylyn.minecraft.core;
import java.util.*;
public final class HeatWorkSmoke {
 public static void main(String[] args){
  var actor=UUID.randomUUID(); var other=UUID.randomUUID();
  var spec=new HeatWork.Spec("native:smelt#3","ore","fuel","ingot",3,200);
  var batch=new HeatWork(actor,UUID.randomUUID(),spec,100);
  assert !batch.due(699)&&batch.due(700);
  assert batch.inspect(other,true,0,3,0,700)==HeatWork.State.WAITING;
  assert batch.inspect(actor,true,2,1,0,700)==HeatWork.State.WAITING;
  assert !batch.due(779)&&batch.due(780);
  assert !batch.collect(actor,3,3);
  assert batch.inspect(actor,true,0,3,0,780)==HeatWork.State.READY;
  assert !batch.collect(other,3,3);
  assert batch.collect(actor,3,3)&&batch.state()==HeatWork.State.COLLECTED;
  var tampered=new HeatWork(actor,null,spec,0);
  assert tampered.inspect(actor,true,1,1,0,600)==HeatWork.State.UNKNOWN;
  var notSame=new HeatWork(actor,null,spec,0);assert notSame.inspect(actor,false,0,3,0,600)==HeatWork.State.UNKNOWN;
  var expired=new HeatWork(actor,null,spec,0); expired.expire(3001);assert expired.state()==HeatWork.State.ABANDONED&&!expired.due(3001);
  var noGain=new HeatWork(actor,null,spec,0);noGain.inspect(actor,true,0,3,0,600);assert !noGain.collect(actor,2,3)&&noGain.state()==HeatWork.State.UNKNOWN;
  System.out.println("HeatWorkSmoke OK — deferred inspection, ownership, receipt, expiry and interference");
 }
}
