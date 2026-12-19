package skylyn.minecraft.core;
import java.util.*;
/** L4 public facts, L0 competing context hypotheses, L2 guarded spatial view.
 * A hypothesis confers no permission. Known built-area buffers remain conservative for this lease. */
public final class ContextJournal {
 public enum Signal { TIMBER_BUILDING, ENTRY, WINDOW, FURNITURE, RESIDENT, SPAWNER, MASONRY, EXPOSED_STONE, ORE, DARK_AIR }
 public enum Kind { BUILT_AREA, POSSIBLE_SETTLEMENT, POSSIBLE_DUNGEON, POSSIBLE_CAVE, MINERAL_FRONTIER }
 public record Pos(int x,int y,int z){public long distance2(Pos p){long dx=(long)x-p.x,dy=(long)y-p.y,dz=(long)z-p.z;return dx*dx+dy*dy+dz*dz;}}
 public record Fact(Pos pos,Signal signal,UUID observer,long tick){}
 public record Opportunity(String id,Kind kind,Pos center,Set<Signal> evidence,boolean protect){public Opportunity{evidence=Set.copyOf(evidence);}}
 private record Key(Pos pos,Signal signal){}
 private final Map<Key,Fact> facts=new LinkedHashMap<>();
 private final Set<Pos> guard=new HashSet<>();
 private boolean saturated;
 private static boolean sensitive(Signal s){return s==Signal.ENTRY||s==Signal.WINDOW||s==Signal.FURNITURE||s==Signal.RESIDENT||s==Signal.SPAWNER;}
 public boolean observe(Fact f){
  Objects.requireNonNull(f);var key=new Key(f.pos(),f.signal());
  if(!facts.containsKey(key)&&facts.size()>=192){if(sensitive(f.signal())&&!guarded(f.pos()))buffer(f.pos(),2);return false;}
  var old=facts.get(key);if(old!=null&&old.tick()>f.tick())return false;
  facts.put(key,f);
  // A single fixture/resident is enough to avoid incidental mutation; it does not prove settlement.
  if(old==null&&sensitive(f.signal()))buffer(f.pos(),2);
  return old==null;
 }
 private void buffer(Pos p,int radius){
  for(int x=-radius;x<=radius;x++)for(int y=-1;y<=1;y++)for(int z=-radius;z<=radius;z++){
   if(guard.size()>=8192){saturated=true;return;}
   guard.add(new Pos(p.x()+x,p.y()+y,p.z()+z));
  }
 }
 public boolean guarded(Pos p){return saturated||guard.contains(p);}
 public boolean saturated(){return saturated;}
 public int factCount(){return facts.size();}
 public List<Opportunity> assess(long now){
  facts.values().removeIf(f->f.tick()>now||now-f.tick()>800);
  var result=new LinkedHashMap<String,Opportunity>();
  for(var f:facts.values()){
   var evidence=EnumSet.noneOf(Signal.class);
   for(var x:facts.values())if(f.pos().distance2(x.pos())<=36)evidence.add(x.signal());
   int built=0;for(var k:List.of(Signal.TIMBER_BUILDING,Signal.ENTRY,Signal.WINDOW,Signal.FURNITURE,Signal.MASONRY))if(evidence.contains(k))built++;
   Kind kind=null;boolean protect=false;
   if(evidence.contains(Signal.SPAWNER)&&(evidence.contains(Signal.FURNITURE)||evidence.contains(Signal.MASONRY))){kind=Kind.POSSIBLE_DUNGEON;protect=true;}
   else if(evidence.contains(Signal.RESIDENT)&&built>=2){kind=Kind.POSSIBLE_SETTLEMENT;protect=true;}
   else if(built>=2&&(evidence.contains(Signal.ENTRY)||evidence.contains(Signal.FURNITURE)||evidence.contains(Signal.WINDOW))){kind=Kind.BUILT_AREA;protect=true;}
   else if(evidence.contains(Signal.DARK_AIR)&&evidence.contains(Signal.EXPOSED_STONE)){kind=Kind.POSSIBLE_CAVE;}
   else if(evidence.contains(Signal.EXPOSED_STONE)&&evidence.contains(Signal.ORE)){kind=Kind.MINERAL_FRONTIER;}
   if(kind==null)continue;
   var p=f.pos();String id=kind+":"+Math.floorDiv(p.x(),6)+":"+Math.floorDiv(p.y(),4)+":"+Math.floorDiv(p.z(),6);
   if(result.size()<24&&!result.containsKey(id)){
    result.put(id,new Opportunity(id,kind,p,evidence,protect));if(protect)buffer(p,3);
   }
  }
  return List.copyOf(result.values());
 }
}
