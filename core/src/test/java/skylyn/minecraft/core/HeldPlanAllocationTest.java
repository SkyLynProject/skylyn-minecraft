package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
/** Independent bounded material oracle for leading acquisitions followed by
 * an ordered recipe chain with intervening acquisitions. */
public final class HeldPlanAllocationTest {
 private static final String A="fixture:a", B="fixture:b", I="fixture:inter", OUT="fixture:out", REV="r";
 static RuleCatalog.Ingredient in(String item,int n){return new RuleCatalog.Ingredient(Set.of(item),n);}
 static Step acq(String item,int n,String id){return new Step(Mode.ACQUIRE,item,n,id,false);}
 static int qty(List<Step> steps,String item){return steps.stream().filter(s->s.mode()==Mode.ACQUIRE&&s.item().equals(item)).mapToInt(Step::quantity).sum();}
 public static void main(String[] args){
  int checked=0,changed=0,skipped=0;
  // Build small chains with different consumption timing; independently
  // simulate every possible leading quantity to find its true minimum.
  for(int x=1;x<=4;x++)for(int y=1;y<=4;y++)for(int later=1;later<=4;later++)for(int z=1;z<=3;z++){
   var first=new RuleCatalog.Recipe("one",List.of(in(A,x),in(B,z)),I,1,"table");
   var second=new RuleCatalog.Recipe("two",List.of(in(A,y),in(I,1)),OUT,1,"table");
   var idx=new Index(new RuleCatalog(REV,List.of(first,second)),new RuleCatalog(REV,List.of()));
   var step1=new Step(Mode.CRAFT,I,1,first.id(),true,List.of(A,B));
   var step2=new Step(Mode.CRAFT,OUT,1,second.id(),true,List.of(A,I));
   int needA=Math.max(x,x+y-later),needB=z;
   var root=new Root("FACILITY:fixture",OUT,1,1);
   for(int heldA=0;heldA<=needA+1;heldA++)for(int heldB=0;heldB<=needB+1;heldB++){
    var stock=Map.of(A,heldA,B,heldB);
    var input=new Advice(REV,root,Status.FOUND,List.of(acq(A,needA,"early"),acq(B,needB,"b"),step1,acq(A,later,"late"),step2),Set.of(),0,Map.of());
    int minA=-1,minB=-1;
    for(int a=0;a<=needA;a++)for(int b=0;b<=needB;b++){
     // Forward inventory oracle: no source or recipe simulation utilities
     // used to derive the expected acquisition quantities.
     int a1=heldA+a-x,b1=heldB+b-z;
     if(a1>=0&&b1>=0&&a1+later-y>=0){if(minA<0||a<minA)minA=a;if(minB<0||b<minB)minB=b;}
    }
    assert minA>=0&&minB>=0;
    var normalized=reconcileHeld(idx,input,stock);
    boolean expected=minA!=needA||minB!=needB;
    assert normalized.isPresent()==expected : "stock="+stock+" need="+needA+","+needB;
    var actual=normalized.orElse(input);
    assert qty(actual.steps(),A)==minA+later&&qty(actual.steps(),B)==minB;
    assert actual.steps().subList(actual.steps().size()-3,actual.steps().size()).equals(List.of(step1,acq(A,later,"late"),step2));
    assert reconcileHeld(idx,actual,stock).isEmpty();
    var sources=new ArrayList<Source>();
    if(minA>0)sources.add(new Source("early",A,minA));
    if(minB>0)sources.add(new Source("b",B,minB));
    sources.add(new Source("late",A,later));
    assert revalidate(idx,actual,stock,sources,true,false).isPresent();
    assert revalidate(idx,actual,stock,sources,false,false).isEmpty();
    if(expected)changed++;else skipped++;checked++;
   }
  }
  System.out.println("PASS: "+checked+" independent material combinations; "+changed+" reduced, "+skipped+" unchanged; idempotence, exact source and station validation");
 }
}
