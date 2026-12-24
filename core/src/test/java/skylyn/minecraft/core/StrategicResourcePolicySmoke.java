package skylyn.minecraft.core;
import java.util.*;
public final class StrategicResourcePolicySmoke {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 static UUID id(){return UUID.randomUUID();}
 static RelayAdvisor.Proposal p(UUID a,UUID b){return new RelayAdvisor.Proposal(a,b,"materials","minecraft:oak_log",8);}
 public static void main(String[] args){
  var actors=new ArrayList<UUID>();for(int i=0;i<16;i++)actors.add(id());
  var a=id();var b=id();var c=id();var d=id();var e=id();var f=id();
  // A greedy first edge (b,c) blocks two compatible alternatives. Exact bounded matching returns 2.
  var options=List.of(p(b,c),p(a,b),p(c,d));
  check(MinecraftKnowledge.relayOpportunities(new MinecraftKnowledge.RelayOpportunities(options,Set.of(),2))==2);
  check(MinecraftKnowledge.relayOpportunities(new MinecraftKnowledge.RelayOpportunities(options,Set.of(a,b),2))==1);
  check(MinecraftKnowledge.relayOpportunities(new MinecraftKnowledge.RelayOpportunities(options,Set.of(a,b,c,d),2))==0);
  var policy=new StrategicContinuity.RelayPolicy(2,8);var pool=new RelayReservations(2);
  check(policy.admissionLimit(16,0,0)==0);
  pool.setAdmissionLimit(policy.admissionLimit(16,0,2));check(pool.admissionLimit()==2);
  var x=pool.reserve(actors.get(0),a,b,0,100).orElseThrow();
  var y=pool.reserve(actors.get(1),c,d,0,100).orElseThrow();
  var cargo=new HaulTicket(actors.get(0),a,b,"minecraft:oak_log",8,100);check(cargo.pickup(1,true,8,8));
  // Explicit zero-new-work policy does not revoke already valid leases or cargo.
  pool.setAdmissionLimit(new StrategicContinuity.RelayPolicy(0,8).admissionLimit(16,2,0));
  check(pool.valid(x,2)&&pool.valid(y,2)&&pool.retains(x,cargo,2));
  for(int i=2;i<16;i++)check(pool.reserve(actors.get(i),e,f,2,100).isEmpty());
  check(cargo.deliver(3,true,8,8));pool.release(x);check(pool.valid(y,3));
  pool.release(y);check(pool.active(3).isEmpty());
  pool.setAdmissionLimit(policy.admissionLimit(16,0,1));
  var z=pool.reserve(actors.get(2),e,f,4,100).orElseThrow();
  check(pool.valid(z,4)&&pool.reserve(actors.get(3),a,b,4,100).isEmpty());
  // Captured direct-recipe alternatives. Do not assert either station is
  // mandatory when the outputs can be supplied by alternative stations.
  var in=new RuleCatalog.Ingredient(Set.of("fixture:input"),1);
  var tableRecipe=new RuleCatalog.Recipe("fixture:table",List.of(in),"fixture:table_output",1,"table");
  var heatRecipe=new RuleCatalog.Recipe("fixture:heat",List.of(in),"fixture:heat_output",1,"furnace");
  var personalRecipe=new RuleCatalog.Recipe("fixture:personal",List.of(in),"fixture:personal_output",1,"table");
  var idx=new RecipeNeedAdvisor.Index(new RuleCatalog("rules",List.of(tableRecipe,personalRecipe)),new RuleCatalog("rules",List.of(personalRecipe)),List.of(heatRecipe));
  check(BottleneckAdvisor.unavoidableStations(idx,List.of("fixture:table_output"),false,false).equals(Set.of("FACILITY:table")));
  check(BottleneckAdvisor.unavoidableStations(idx,List.of("fixture:heat_output"),false,false).equals(Set.of("FACILITY:furnace")));
  check(BottleneckAdvisor.unavoidableStations(idx,List.of("fixture:table_output","fixture:heat_output"),false,false).isEmpty());
  check(BottleneckAdvisor.unavoidableStations(idx,List.of("fixture:table_output","fixture:personal_output"),false,false).isEmpty());
  check(BottleneckAdvisor.unavoidableStations(idx,List.of("fixture:unknown"),false,false).isEmpty());
  check(BottleneckAdvisor.unavoidableStations(idx,List.of("fixture:table_output"),true,false).isEmpty());
  System.out.println("StrategicResourcePolicySmoke OK: 16 identities, endpoint matching, zero admissions, non-preemptive shrink, alternate native station compatibility");
 }
}
