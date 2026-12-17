package skylyn.minecraft.core;
import java.util.*;
public class KnowledgeSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var scope=new Knowledge.Scope("r1","world",UUID.randomUUID(),1);
  var q=new Knowledge.Query(UUID.randomUUID(),scope,"object",10);
  var e=new Knowledge.Evidence("visible",Knowledge.Kind.OBSERVATION,"wood",10);
  var r=new Knowledge.Result<>(q,Knowledge.Kind.INFERENCE,Knowledge.Status.ESTIMATED,Optional.of("tree"),List.of(e),List.of("partial view"),false,20);
  check(r.applicable(scope,15));check(!r.applicable(scope,21));check(!r.applicable(scope,9));
  check(!r.applicable(new Knowledge.Scope("r2","world",scope.observer(),1),15));
  check(!r.applicable(new Knowledge.Scope("r1","world",scope.observer(),2),15));
  check(!r.applicable(new Knowledge.Scope("r1","world",UUID.randomUUID(),1),15));
  try{new Knowledge.Result<>(q,Knowledge.Kind.INFERENCE,Knowledge.Status.PROVEN_INFEASIBLE,Optional.empty(),List.of(),List.of(),false,20);throw new AssertionError();}catch(IllegalArgumentException expected){}
  var a=new CapabilityKnowledge.Mechanism("mod:process",Map.of("mod:input",2),Map.of("mod:output",3),Set.of("machine"),"process");
  var b=new CapabilityKnowledge.Mechanism("mod:exchange",Map.of("coin",1),Map.of("mod:output",1),Set.of("consent"),"transfer");
  var index=new CapabilityKnowledge(List.of(a,b));
  var candidates=index.candidates("mod:output",4,Map.of("mod:input",1),Set.of("machine"));
  check(candidates.size()==2);check(candidates.get(0).repetitions()==2);
  check(candidates.get(0).missing().get("mod:input")==3L);check(candidates.get(0).unresolved().isEmpty());
  check(candidates.get(1).unresolved().contains("consent"));check(index.candidates("unknown",1,Map.of(),Set.of()).isEmpty());
  System.out.println("KnowledgeSmoke OK");
 }
}
