package skylyn.minecraft.core;
import java.util.*;
public final class ToolPolicySmoke {
 public static void main(String[] args){
   var stone=new ToolAdvisor.Tool("stone",1,4,true,100,true);
   var iron=new ToolAdvisor.Tool("iron",2,6,true,200,true);
   var both=List.of(stone,iron);
   assert ToolAdvisor.choose(both,3).orElseThrow().slot()==2;
   var preserve=new ToolAdvisor.Policy(OptionalInt.empty(),Set.of(2));
   assert ToolAdvisor.choose(both,3,preserve).orElseThrow().slot()==1;
   var wrong=new ToolAdvisor.Tool("stone",1,4,false,100,true);
   assert ToolAdvisor.choose(List.of(wrong,iron),3,preserve).orElseThrow().slot()==2;
   assert ToolAdvisor.choose(List.of(wrong,iron),3,new ToolAdvisor.Policy(OptionalInt.of(1),Set.of())).isEmpty();
   assert ToolAdvisor.choose(both,3,new ToolAdvisor.Policy(OptionalInt.of(2),Set.of(2))).orElseThrow().slot()==2;
   System.out.println("PASS: delegated, reserve preference, harvest validity and strict required-slot policy");
 }
}
