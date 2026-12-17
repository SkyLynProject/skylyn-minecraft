package skylyn.minecraft.core;
public class MiningSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
   var e=MiningAdvisor.estimate(new MiningAdvisor.Evidence("log",2,1,true,true));
   check(e.ticks()==60);
   check(MiningAdvisor.estimate(new MiningAdvisor.Evidence("bedrock",-1,1,true,true)).status()==MiningAdvisor.Status.UNBREAKABLE);
   check(MiningAdvisor.estimate(new MiningAdvisor.Evidence("ore",3,1,false,false)).status()==MiningAdvisor.Status.NO_HARVEST);
   var p=new MiningProgress(e.ticks());
   for(int i=0;i<59;i++)check(p.advance(true)==MiningProgress.State.ACTIVE);
   check(!p.submit());check(p.advance(true)==MiningProgress.State.READY);check(p.submit());check(!p.submit());
   var q=new MiningProgress(60);q.advance(true);q.advance(false);check(!q.submit()&&q.state()==MiningProgress.State.CANCELLED);
   System.out.println("PASS: mining estimate, unbreakable and harvest constraints, progressive timing, invalidation, single submission");
 }
}
