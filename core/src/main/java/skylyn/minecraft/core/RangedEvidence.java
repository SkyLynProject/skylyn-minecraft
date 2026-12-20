package skylyn.minecraft.core;
import java.util.*;
/** One admitted Minecraft arrow. A launch, impact and observed health damage are different facts. */
public final class RangedEvidence {
 public enum State { PREPARED, IN_FLIGHT, DAMAGE_OBSERVED, NO_CONFIRMED_DAMAGE, CANCELLED }
 private final UUID projectile, target, actor;
 private final long deadline;
 private State state=State.PREPARED;
 private float damage;
 public RangedEvidence(UUID projectile,UUID target,UUID actor,long deadline){
  this.projectile=Objects.requireNonNull(projectile);this.target=Objects.requireNonNull(target);this.actor=Objects.requireNonNull(actor);this.deadline=deadline;
 }
 public boolean launched(int ammoDebit,boolean spawned){
  if(state!=State.PREPARED||ammoDebit!=1||!spawned)return false;
  state=State.IN_FLIGHT;return true;
 }
 public boolean permits(UUID arrow,UUID hit,UUID owner,long now,boolean authority){
  return state==State.IN_FLIGHT&&authority&&now<=deadline&&projectile.equals(arrow)&&target.equals(hit)&&actor.equals(owner);
 }
 public boolean damage(UUID arrow,UUID hit,UUID owner,long now,boolean authority,float amount){
  if(!permits(arrow,hit,owner,now,authority)||!Float.isFinite(amount)||amount<=0)return false;
  damage=amount;state=State.DAMAGE_OBSERVED;return true;
 }
 public void end(boolean cancelled){if(state==State.PREPARED||state==State.IN_FLIGHT)state=cancelled?State.CANCELLED:State.NO_CONFIRMED_DAMAGE;}
 public State state(){return state;}
 public float damage(){return damage;}
 public UUID projectile(){return projectile;}
 public UUID target(){return target;}
}
