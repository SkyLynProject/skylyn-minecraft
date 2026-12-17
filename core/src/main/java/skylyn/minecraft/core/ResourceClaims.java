package skylyn.minecraft.core;
import java.util.*;
/** L2 owner-thread exclusive claims; expiry and epoch prevent stale releases. */
public final class ResourceClaims {
 public record Claim(String resource,UUID actor,UUID task,long epoch,long expires){}
 private final Thread owner=Thread.currentThread();
 private final Map<String,Claim> claims=new HashMap<>();private long epoch;
 private void check(){if(Thread.currentThread()!=owner)throw new IllegalStateException("owner only");}
 public Optional<Claim> acquire(String key,UUID actor,UUID task,long now,long ttl){
   check();if(ttl<1)throw new IllegalArgumentException();expire(now);
   if(claims.containsKey(key))return Optional.empty();
   var c=new Claim(key,actor,task,++epoch,Math.addExact(now,ttl));claims.put(key,c);return Optional.of(c);
 }
 public boolean valid(Claim c,long now){check();return now<c.expires&&c.equals(claims.get(c.resource));}
 public boolean release(Claim c){check();return claims.remove(c.resource,c);}
 public void expire(long now){check();claims.values().removeIf(c->now>=c.expires);}
 public void revoke(UUID actor){check();claims.values().removeIf(c->c.actor.equals(actor));}
}
