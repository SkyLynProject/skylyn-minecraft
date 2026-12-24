package skylyn.minecraft.core;

import java.util.*;

/** L2 owns a finite in-flight facility obligation. Time opens inspection, never proves production. */
public final class HeatWork {
 public enum State { WAITING, READY, COLLECTED, UNKNOWN, ABANDONED }
 public record Spec(String recipe,String input,String fuel,String output,int quantity,int cookTicks) {
  public Spec {Objects.requireNonNull(recipe);Objects.requireNonNull(input);Objects.requireNonNull(fuel);Objects.requireNonNull(output);
   if(quantity<1||quantity>8||cookTicks<1||cookTicks>2000||(long)quantity*cookTicks>2000)throw new IllegalArgumentException();}
 }
 private final UUID id=UUID.randomUUID(),actor,mission;private final Spec spec;private final long earliest,deadline;
 private long nextCheck;private State state=State.WAITING;
 public HeatWork(UUID actor,UUID mission,Spec spec,long now){
  this.actor=Objects.requireNonNull(actor);this.mission=mission;this.spec=Objects.requireNonNull(spec);
  earliest=now+(long)spec.quantity()*spec.cookTicks();deadline=earliest+2400;nextCheck=earliest;
 }
 public UUID id(){return id;}public UUID actor(){return actor;}public UUID mission(){return mission;}public Spec spec(){return spec;}public State state(){return state;}
 public long deadline(){return deadline;}
 public boolean due(long now){return (state==State.WAITING||state==State.READY)&&now>=nextCheck&&now<=deadline;}
 /** Admission to an inspection attempt, not permission to credit output. */
 public boolean mayInspect(UUID operator,UUID parent,long now){
  return actor.equals(operator)&&Objects.equals(mission,parent)&&due(now);
 }
 public void expire(long now){if((state==State.WAITING||state==State.READY)&&now>deadline)state=State.ABANDONED;}
 public State inspect(UUID operator,boolean sameFacility,int inputCount,int outputCount,int remainingFuel,long now){
  expire(now);if(!actor.equals(operator)||!due(now))return state;
  if(!sameFacility||inputCount<0||outputCount<0||remainingFuel<0||remainingFuel>1||inputCount+outputCount!=spec.quantity())return state=State.UNKNOWN;
  if(inputCount==0&&outputCount==spec.quantity())return state=State.READY;
  nextCheck=now+80;return state=State.WAITING;
 }
 public boolean collect(UUID operator,int outputGain,int outputRemoved){
  if(!actor.equals(operator)||state!=State.READY)return false;
  state=outputGain==spec.quantity()&&outputRemoved==spec.quantity()?State.COLLECTED:State.UNKNOWN;
  return state==State.COLLECTED;
 }
 public void abandon(){if(state==State.WAITING||state==State.READY)state=State.ABANDONED;}
}
