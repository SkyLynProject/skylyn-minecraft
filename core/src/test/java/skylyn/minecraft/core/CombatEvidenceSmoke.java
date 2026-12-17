package skylyn.minecraft.core;
import java.util.UUID;
public class CombatEvidenceSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static CombatEvidence.Snapshot snapshot(UUID actor,UUID task){
  return new CombatEvidence.Snapshot(task,actor,UUID.randomUUID(),1,2,"RETREATING",2,1,3,4,0,1,0,false,1,false);
 }
 public static void main(String[] args){
  var store=new CombatEvidence(2);var a=UUID.randomUUID();var b=UUID.randomUUID();var c=UUID.randomUUID();
  var first=UUID.randomUUID();var next=UUID.randomUUID();
  store.record(snapshot(a,first));
  check(store.update(a,first,"ARRIVED",3));
  check(store.latest(a).orElseThrow().damageDealt()==3);
  check(!store.update(a,first,"OLD",2));
  store.record(snapshot(a,next));
  check(!store.update(a,first,"STALE",4));
  check(store.latest(a).orElseThrow().task().equals(next));
  store.record(snapshot(b,UUID.randomUUID()));store.record(snapshot(c,UUID.randomUUID()));
  check(store.latest(a).isEmpty());check(store.latest(b).isPresent());
  store.clear();check(store.latest(c).isEmpty());
  System.out.println("CombatEvidenceSmoke OK (8 checks)");
 }
}
