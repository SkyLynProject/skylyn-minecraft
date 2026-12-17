package skylyn.minecraft.core;
public final class GuardPolicy {
 private GuardPolicy(){}
 public enum State { UNAUTHORIZED, UNAVAILABLE, SUSPENDED, WATCHING, ALERT, UNKNOWN }
 public static State assess(boolean delegated,boolean live,boolean busy,int enemies,int projectiles,boolean saturated){
  if(!delegated)return State.UNAUTHORIZED;
  if(!live)return State.UNAVAILABLE;
  if(busy)return State.SUSPENDED;
  if(saturated||enemies<0||projectiles<0)return State.UNKNOWN;
  return enemies>0||projectiles>0?State.ALERT:State.WATCHING;
 }
}
