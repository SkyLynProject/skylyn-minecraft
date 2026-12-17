package skylyn.minecraft.core;
import java.util.*;
public class RestorationAdvisorSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var options=List.of(new RestorationAdvisor.Option("unknown",20,1,false),new RestorationAdvisor.Option("small",2,10,true),new RestorationAdvisor.Option("large",8,30,true),new RestorationAdvisor.Option("fit",5,20,true));
  check(RestorationAdvisor.choose(12,16,20,options).orElseThrow().id().equals("fit"));
  check(RestorationAdvisor.choose(16,16,20,options).isEmpty());
  check(RestorationAdvisor.choose(1,16,20,options).orElseThrow().id().equals("large"));
  check(RestorationAdvisor.choose(1,16,20,List.of(options.get(0))).isEmpty());
 }
}
