package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RuleCatalog.*;
public class ResourceSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static Ingredient in(String s,int n){return new Ingredient(Set.of(s),n);}
 public static void main(String[] args){
   var rules=new RuleCatalog("r",List.of(new Recipe("plank",List.of(in("log",1)),"plank",4,"table"),new Recipe("stick",List.of(in("plank",2)),"stick",4,"table"),new Recipe("wood",List.of(in("plank",3),in("stick",2)),"wood_pick",1,"table"),new Recipe("stone",List.of(in("cobble",3),in("stick",2)),"stone_pick",1,"table")));
   var sources=List.of(new ResourcePlanner.Source("tree","log",1,""),new ResourcePlanner.Source("rock","cobble",1,"wood_pick"));
   var a=ResourcePlanner.plan(rules,sources,Map.of(),Set.of("table"),"stone_pick",1,10000);
   check(a.status().equals("FOUND"));check(a.remaining().get("stone_pick")==1);
   check(a.actions().stream().filter(x->x.rule().equals("tree")).count()==2);
   check(ResourcePlanner.plan(rules,sources,Map.of(),Set.of(),"stone_pick",1,1000).status().equals("NOT_FOUND"));
   check(ResourcePlanner.plan(rules,sources,Map.of(),Set.of("table"),"stone_pick",1,1).status().equals("BUDGET_EXHAUSTED"));
   var claims=new ResourceClaims();var actor=UUID.randomUUID();var task=UUID.randomUUID();
   var c=claims.acquire("block",actor,task,0,10).orElseThrow();check(claims.acquire("block",UUID.randomUUID(),task,1,10).isEmpty());
   var d=claims.acquire("block",actor,task,10,10).orElseThrow();check(!claims.release(c));check(claims.valid(d,11));claims.revoke(actor);check(!claims.valid(d,11));
   check(ToolAdvisor.choose(List.of(new ToolAdvisor.Tool("bad",0,9,false,100,true),new ToolAdvisor.Tool("broken",1,8,true,0,true),new ToolAdvisor.Tool("good",2,4,true,10,true)),2).orElseThrow().slot()==2);
   var gate=new ActionGate();var ticket=gate.issue(actor,task,1,20);check(!gate.admit(ticket,2,10));check(gate.admit(ticket,1,10));check(!gate.admit(ticket,1,10));var stale=gate.issue(actor,task,1,20);gate.revoke(actor);check(!gate.admit(stale,1,10));
   System.out.println("PASS: resource chain, tool prerequisites, station constraints, budget, exclusive claims, stale release, tool selection");
 }
}
