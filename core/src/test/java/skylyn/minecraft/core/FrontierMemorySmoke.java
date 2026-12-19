package skylyn.minecraft.core;
import java.util.*;
public final class FrontierMemorySmoke {
 static FrontierMemory.Candidate<String> c(String key,int y,boolean visible,boolean hazard){return new FrontierMemory.Candidate<>(key,4,y,visible,true,true,hazard,0,0);}
 public static void main(String[] args){
  var mem=new FrontierMemory<String>(4);
  mem.arrived("used",0);mem.arrived("used",1);
  var sites=List.of(c("used",0,true,false),c("lower",-3,true,false),c("hidden",0,false,false),c("lava",0,true,true));
  var rank=mem.rank(sites,10,4);assert rank.size()==2&&rank.get(0).site().equals("lower");
  mem.blocked("lower",10);assert !mem.retry("lower",169)&&mem.retry("lower",170);
  assert mem.rank(sites,100,4).get(0).site().equals("used");
  mem.blocked("lower",170);assert !mem.retry("lower",489)&&mem.retry("lower",490);
  mem.arrived("lower",491);assert mem.retry("lower",491)&&mem.visits("lower")==1;
  for(int i=0;i<10;i++)mem.arrived("site"+i,500+i);assert mem.size()==4;
  System.out.println("FrontierMemorySmoke OK — bounded shared novelty, visible safe candidates and failure backoff");
 }
}
