package skylyn.minecraft.host;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import skylyn.minecraft.core.GuardPolicy;
final class GuardSession {
 private static final int LIMIT=128;
 private record Entry(SkyLynMod.Actor actor,GuardPolicy.State state,long observedTick){}
 private final LinkedHashMap<UUID,Entry> entries=new LinkedHashMap<>();
 private final MoveSession movement;
 private final Predicate<SkyLynMod.Actor> busy;
 private long tick;
 GuardSession(MoveSession movement,Predicate<SkyLynMod.Actor> busy){this.movement=movement;this.busy=busy;}
 boolean delegate(SkyLynMod.Actor a){
  if(!live(a))return false;
  if(entries.containsKey(a.getUUID()))return true;
  if(entries.size()>=LIMIT)return false;
  entries.put(a.getUUID(),new Entry(a,GuardPolicy.State.UNKNOWN,-1));return true;
 }
 void revoke(SkyLynMod.Actor a){entries.remove(a.getUUID());}
 boolean controls(SkyLynMod.Actor a){var e=entries.get(a.getUUID());return e!=null&&e.actor()==a;}
 private boolean live(SkyLynMod.Actor a){return a.isAlive()&&!a.isRemoved()&&a.level() instanceof ServerLevel l&&l.getEntity(a.getUUID())==a;}
 void tick(){
  tick++;
  if(entries.isEmpty())return;
  var it=entries.entrySet().iterator();var e=it.next().getValue();it.remove();
  var a=e.actor();if(!live(a))return;
  GuardPolicy.State state;
  if(busy.test(a))state=GuardPolicy.State.SUSPENDED;
  else {
   var enemies=movement.visibleThreats(a,null);var shots=movement.incomingProjectiles(a);
   state=GuardPolicy.assess(true,true,false,enemies.count(),shots.count(),enemies.saturated()||shots.saturated());
  }
  entries.put(a.getUUID(),new Entry(a,state,tick));
 }
 String status(SkyLynMod.Actor a){
  var e=entries.get(a.getUUID());
  if(e==null||e.actor()!=a)return "UNAUTHORIZED";
  if(!live(a))return "UNAVAILABLE";
  if(busy.test(a))return "SUSPENDED";
  return e.state()+" observed_tick="+e.observedTick()+" age_ticks="+(e.observedTick()<0?-1:tick-e.observedTick());
 }
 void close(){entries.clear();}
}
