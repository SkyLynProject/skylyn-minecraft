package skylyn.minecraft.core;
import java.util.UUID;
public class TeamSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var l=new TeamLedger();var a=UUID.randomUUID();
  check(l.begin(a,"x").isEmpty());check(l.join(a,"red"));check(!l.join(a,"blue"));
  var t=l.begin(a,"x").orElseThrow();check(l.begin(a,"y").isEmpty());check(!l.leave(a));
  check(!l.finish(a,UUID.randomUUID(),"ARRIVED"));check(l.finish(a,t.id(),"PAUSED"));
  check(l.latest(a).orElseThrow().state().equals("PAUSED"));
  var next=l.begin(a,"y").orElseThrow();check(!l.finish(a,t.id(),"ARRIVED"));
  check(l.finish(a,next.id(),"REVOKED"));check(l.leave(a));check(l.join(a,"blue"));
  System.out.println("TeamSmoke OK (12 checks)");
 }
}
