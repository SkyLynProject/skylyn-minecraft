package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.WorkDirector.Ledger.Task;
import static skylyn.minecraft.core.WorkDirector.Kind.*;

/** Differential test against the former scan-based reservation ledger. */
public final class WorkDirectorLedgerIndexTest {
 private static final WorkDirector.Offer OFFER=new WorkDirector.Offer(ACQUIRE,"target",10,1,true,true);
 private static final WorkDirector.Offer DENIED=new WorkDirector.Offer(ACQUIRE,"target",10,1,true,false);
 private static final class Reference {
  final Map<UUID,Task> tasks=new HashMap<>();
  final Map<String,UUID> blocks=new HashMap<>();
  final Map<String,Task> drops=new HashMap<>();
  boolean free(String k){return k==null||!blocks.containsKey(k)&&!drops.containsKey(k);}
  boolean mayStart(UUID actor,WorkDirector.Offer o,String k){return !tasks.containsKey(actor)&&o.observed()&&o.authorized()&&free(k);}
  void started(Task t){tasks.put(t.actor(),t);if(t.exclusive()!=null)blocks.put(t.exclusive(),t.actor());}
  boolean active(Task t){return t.equals(tasks.get(t.actor()));}
  boolean extend(Task t,String k){if(k==null||!active(t)||!free(k)||blocks.values().stream().filter(t.actor()::equals).count()>=8)return false;blocks.put(k,t.actor());return true;}
  boolean releaseExtra(Task t,String k){return k!=null&&!Objects.equals(t.exclusive(),k)&&active(t)&&blocks.remove(k,t.actor());}
  boolean reserveDrop(Task t,String k){if(k==null||!active(t)||!free(k)||drops.values().stream().filter(t::equals).count()>=32)return false;drops.put(k,t);return true;}
  boolean ownsDrop(Task t,String k){return active(t)&&t.equals(drops.get(k));}
  boolean releaseDrop(Task t,String k){return active(t)&&drops.remove(k,t);}
  void releaseDrops(Task t){drops.entrySet().removeIf(e->e.getValue().equals(t));}
  boolean finish(Task t){if(!active(t))return false;releaseDrops(t);tasks.remove(t.actor());blocks.values().removeIf(t.actor()::equals);return true;}
 }
 public static void main(String[] args){
  var ledger=new WorkDirector.Ledger();var ref=new Reference();var rng=new Random(71006);
  var actors=new ArrayList<UUID>();var keys=new ArrayList<String>();var history=new ArrayList<Task>();
  for(int i=0;i<16;i++)actors.add(new UUID(1,i+1));
  for(int i=0;i<96;i++)keys.add("site:"+i);
  int operations=100000;
  for(int i=0;i<operations;i++){
   var actor=actors.get(rng.nextInt(actors.size()));var key=rng.nextInt(12)==0?null:keys.get(rng.nextInt(keys.size()));
   var current=ref.tasks.get(actor);
   var t=current!=null&&rng.nextInt(4)!=0?current:history.isEmpty()?null:history.get(rng.nextInt(history.size()));
   int op=rng.nextInt(10);
   if(op<=1||t==null){
    var offer=rng.nextInt(10)==0?DENIED:OFFER;boolean expected=ref.mayStart(actor,offer,key);
    var actual=ledger.start(actor,offer,key,i);assert actual.isPresent()==expected;
    if(expected){var started=actual.orElseThrow();ref.started(started);history.add(started);}
   }else switch(op){
    case 2-> {assert ledger.extend(t,key)==ref.extend(t,key);}
    case 3-> {assert ledger.releaseExtra(t,key)==ref.releaseExtra(t,key);}
    case 4,5-> {assert ledger.reserveDrop(t,key)==ref.reserveDrop(t,key);}
    case 6-> {assert ledger.releaseDrop(t,key)==ref.releaseDrop(t,key);}
    case 7-> {ledger.releaseDrops(t);ref.releaseDrops(t);}
    case 8-> {assert ledger.finish(t)==ref.finish(t);}
    case 9-> {assert ledger.ownsDrop(t,key)==ref.ownsDrop(t,key);}
    default->throw new AssertionError();
   }
   for(UUID a:actors)assert ledger.current(a).equals(Optional.ofNullable(ref.tasks.get(a)));
   for(String k:keys)assert ledger.free(k)==ref.free(k);
   assert ledger.free(null);
  }
  // Dense 16-Actor scenario with caps, cross-category conflicts and stale identities.
  var dense=new WorkDirector.Ledger();var tasks=new ArrayList<Task>();
  for(int i=0;i<16;i++){
   var t=dense.start(actors.get(i),OFFER,"block:"+i+":0",0).orElseThrow();tasks.add(t);
   for(int j=1;j<8;j++)assert dense.extend(t,"block:"+i+":"+j);
   assert !dense.extend(t,"overflow:"+i)&&!dense.releaseExtra(t,t.exclusive());
   for(int j=0;j<32;j++)assert dense.reserveDrop(t,"drop:"+i+":"+j);
   assert !dense.reserveDrop(t,"drop-overflow:"+i)&&!dense.releaseExtra(t,"drop:"+i+":0")&&!dense.releaseDrop(t,t.exclusive());
  }
  for(int i=0;i<16;i++){
   var old=tasks.get(i);assert dense.finish(old);
   var next=dense.start(actors.get(i),OFFER,old.exclusive(),1).orElseThrow();
   assert dense.reserveDrop(next,"drop:"+i+":0");
   dense.releaseDrops(old);
   assert !dense.finish(old)&&!dense.releaseDrop(old,"drop:"+i+":0")&&!dense.extend(old,"invalid")&&dense.ownsDrop(next,"drop:"+i+":0");
   for(int j=1;j<8;j++)assert dense.free("block:"+i+":"+j);
   for(int j=1;j<32;j++)assert dense.free("drop:"+i+":"+j);
  }
  System.out.println("PASS: "+operations+" scan-ledger equivalence operations, 16 Actors / 640 claims, 8+32 caps, stale and cross-category isolation");
 }
}
