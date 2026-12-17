package skylyn.minecraft.core;
import java.util.*;
/** In-memory L1 version register, single owner thread. */
public final class DecisionRegister {
 public enum Update { ADMITTED, DUPLICATE, STALE, CONFLICT, REVOKED }
 private final Map<UUID,StrategicDecision> active=new HashMap<>();
 private final Set<UUID> revoked=new HashSet<>();
 public Update submit(StrategicDecision d){
  if(revoked.contains(d.id()))return Update.REVOKED;
  var old=active.get(d.id());
  if(old!=null){
   if(d.version()<old.version())return Update.STALE;
   if(d.version()==old.version())return old.equals(d)?Update.DUPLICATE:Update.CONFLICT;
  }
  active.put(d.id(),d);return Update.ADMITTED;
 }
 public boolean revoke(UUID id){if(active.remove(id)==null)return false;revoked.add(id);return true;}
 public boolean current(StrategicDecision d,Knowledge.Scope scope,long now){return d.equals(active.get(d.id()))&&d.current(scope,now);}
}
