package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.CapabilityRegistry.*;
import static skylyn.minecraft.core.AdmissionPolicy.*;

public final class CapabilityRegistrySmoke {
 static final class World {
   int food=1,mana=4,health=0,nutrition=0,submissions=0;boolean visible=true;
 }
 static CapabilityRegistry.Module<World> module(String id,String target,Map<String,Integer> cost,Map<String,Integer> effect,
     Set<String> conditions,int duration,java.util.function.Predicate<World> valid,java.util.function.Function<World,Receipt> run){
   return new CapabilityRegistry.Module<>(){
     public String id(){return id;}
     public List<Binding<World>> discover(World context){
       var d=new Descriptor(id,target,cost,effect,conditions,duration,0);
       return List.of(new Binding<>(){
         public Descriptor descriptor(){return d;}
         public boolean valid(World context){return valid.test(context);}
         public Receipt execute(World context){return run.apply(context);}
       });
     }
   };
 }
 static Map<Check,State> checks(){
   var m=new EnumMap<Check,State>(Check.class);for(var c:Check.values())m.put(c,State.VERIFIED);return m;
 }
 public static void main(String[] args){
   var a=UUID.randomUUID();var task=UUID.randomUUID();var w=new World();
   var eat=module("food","self",Map.of("food",1),Map.of("nutrition",5),Set.of("alive"),32,
      x->x.food>0,x->{x.submissions++;x.food--;x.nutrition+=5;return new Receipt(Outcome.OBSERVED,"delta observed");});
   var heal=module("magic:heal","self",Map.of("mana",4),Map.of("health",8),Set.of("alive"),10,
      x->x.mana>=4,x->{x.submissions++;x.mana-=4;x.health+=8;return new Receipt(Outcome.OBSERVED,"delta observed");});
   var rest=module("magic:recover_mana","self",Map.of(),Map.of("mana",4),Set.of("safe"),40,
      x->true,x->{x.submissions++;x.mana+=4;return new Receipt(Outcome.OBSERVED,"mana observed");});
   var thrower=module("uncertain","self",Map.of(),Map.of("health",1),Set.of(),1,x->true,
      x->{x.submissions++;throw new IllegalStateException();});
   var noEffect=module("empty","self",Map.of(),Map.of("health",2),Set.of(),1,x->true,
      x->{x.submissions++;return new Receipt(Outcome.NO_OBSERVED_EFFECT,"no delta");});
   var old=new CapabilityRegistry<>(List.of(eat));
   assert candidates(old.discover(w).stream().map(Option::descriptor).toList(),"health",Map.of(),Set.of()).isEmpty();
   var registry=new CapabilityRegistry<>(List.of(eat,heal,rest,thrower,noEffect));
   var options=registry.discover(w);
   var ds=options.stream().map(Option::descriptor).toList();
   var advisory=candidates(ds,"health",Map.of("mana",0),Set.of("alive"));
   var blocked=advisory.stream().filter(x->x.action().id().equals("magic:heal")).findFirst().orElseThrow();
   assert !blocked.ready()&&blocked.missing().get("mana")==4;
   assert suppliers(ds,blocked).stream().anyMatch(x->x.id().equals("magic:recover_mana"));
   assert !candidates(ds,"health",Map.of("mana",4),Set.of()).stream().filter(x->x.action().id().equals("magic:heal")).findFirst().orElseThrow().ready();
   var choice=options.get(1);
   assert registry.bind(choice,new Grant(a,task,"magic:heal","other",10)).isEmpty();
   assert old.bind(choice,new Grant(a,task,"magic:heal","self",10)).isEmpty();
   var attempt=registry.bind(choice,new Grant(a,task,"magic:heal","self",10)).orElseThrow();
   assert registry.bind(choice,new Grant(a,task,"magic:heal","self",10)).isEmpty();
   var unknown=checks();unknown.remove(Check.OBSERVATION);
   assert registry.execute(attempt,w,a,task,1,()->true,unknown).outcome()==Outcome.REJECTED;
   assert registry.execute(attempt,w,a,UUID.randomUUID(),1,()->true,checks()).outcome()==Outcome.STALE;
   assert registry.execute(attempt,w,a,task,11,()->true,checks()).outcome()==Outcome.STALE;
   assert registry.execute(attempt,w,a,task,1,()->false,checks()).outcome()==Outcome.STALE;
   assert w.submissions==0;
   assert registry.execute(attempt,w,a,task,1,()->true,checks()).outcome()==Outcome.OBSERVED;
   assert w.health==8&&w.mana==0&&w.submissions==1;
   assert registry.execute(attempt,w,a,task,1,()->true,checks()).outcome()==Outcome.STALE;
   var fail=registry.bind(options.get(3),new Grant(a,task,"uncertain","self",10)).orElseThrow();
   assert registry.execute(fail,w,a,task,1,()->true,checks()).outcome()==Outcome.UNCONFIRMED;
   assert registry.execute(fail,w,a,task,1,()->true,checks()).outcome()==Outcome.STALE;
   var empty=registry.bind(options.get(4),new Grant(a,task,"empty","self",10)).orElseThrow();
   assert registry.execute(empty,w,a,task,1,()->true,checks()).outcome()==Outcome.NO_OBSERVED_EFFECT;
   var stale=registry.bind(options.get(0),new Grant(a,task,"food","self",10)).orElseThrow();w.food=0;
   assert registry.execute(stale,w,a,task,1,()->true,checks()).outcome()==Outcome.REJECTED;
   assert w.submissions==3;
   try{new CapabilityRegistry<>(List.of(eat,eat));throw new AssertionError();}catch(IllegalArgumentException expected){}
   System.out.println("PASS: independent module extension, effect/dependency lookup, exact grant, unknown/native-state rejection, one-shot invocation, uncertain/no-effect separation");
 }
}
