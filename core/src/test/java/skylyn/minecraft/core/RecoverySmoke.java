package skylyn.minecraft.core;
import java.util.*;
import java.nio.file.*;
public class RecoverySmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  var s=new Knowledge.Scope("r","w",UUID.randomUUID(),1);
  var d=new StrategicDecision(UUID.randomUUID(),1,s,"supply","actor",Map.of("food",2),Set.of(),"produce",Set.of(),Map.of(),Map.of(),1,Map.of(),30,StrategicDecision.Acceptance.CURRENT_STATE);
  var reg=new DecisionRegister();reg.submit(d);var l=new CommitmentLedger(reg);
  var id=UUID.randomUUID();var actor=UUID.randomUUID();var effect=UUID.randomUUID();
  check(l.commit(id,d,Set.of("chest"),Set.of(actor),s,1)&&l.activate(id,s,1));
  check(l.recordEffect(id,1,actor,effect,Map.of("food",1L),s,2));
  var dir=Files.createTempDirectory("skylyn-recovery");var path=dir.resolve("tasks.bin");
  try{
   CommitmentStore.save(path,l.checkpoint());var cp=CommitmentStore.load(path);check(cp.equals(l.checkpoint()));
   var fresh=new DecisionRegister();var r=CommitmentLedger.recover(fresh,cp);
   check(r.get(id).orElseThrow().status()==CommitmentLedger.Status.PAUSED);
   fresh.submit(d);check(!r.activate(id,s,2));
   var s2=new Knowledge.Scope("r","w",s.observer(),2);
   var d2=new StrategicDecision(d.id(),2,s2,d.purpose(),d.object(),d.desiredStock(),d.desiredConditions(),d.direction(),d.alternatives(),d.fixed(),d.delegated(),d.priority(),d.limits(),30,d.acceptance());
   fresh.submit(d2);check(r.rebindRecovered(id,d2,s2,3)&&r.activate(id,s2,3));
   long gen=r.get(id).orElseThrow().generation();check(gen==4&&r.get(id).orElseThrow().progress().get("food")==1);
   check(!r.recordEffect(id,1,actor,UUID.randomUUID(),Map.of("food",1L),s2,3));
   check(!r.recordEffect(id,gen,actor,effect,Map.of("food",1L),s2,3));
   byte[] bytes=Files.readAllBytes(path);bytes[9]^=1;Files.write(path,bytes);
   try{CommitmentStore.load(path);throw new AssertionError("corruption accepted");}catch(java.io.IOException expected){}
  }finally{Files.deleteIfExists(path);Files.deleteIfExists(dir);}
  System.out.println("RecoverySmoke OK");
 }
}
