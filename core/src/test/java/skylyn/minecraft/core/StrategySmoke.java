package skylyn.minecraft.core;
import java.util.UUID;
import static skylyn.minecraft.core.StrategicGoal.*;
public class StrategySmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var intent=new Intent(UUID.randomUUID(),"alpha","minecraft:overworld",1,2,3);
  var g=new StrategicGoal(intent);var a=UUID.randomUUID();var b=UUID.randomUUID();
  g.blocked();check(g.state()==State.PAUSED);check(g.resume());check(g.admit(a));check(!g.admit(b));
  check(!g.observe(b,"ARRIVAL_OBSERVED"));check(g.observe(a,"PAUSED_BLOCKED"));check(g.state()==State.PAUSED);
  check(g.resume());check(g.intent().equals(intent));check(g.admit(b));check(!g.observe(a,"ARRIVAL_OBSERVED"));
  check(g.observe(b,"ARRIVAL_OBSERVED"));check(g.state()==State.ACCEPTED);check(!g.resume());
  var h=new StrategicGoal(intent);h.admit(a);h.revoke();check(!h.observe(a,"ARRIVAL_OBSERVED"));
  System.out.println("StrategySmoke OK (15 checks)");
 }
}
