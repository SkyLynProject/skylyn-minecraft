package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** L2 bounded endpoint evidence, not a capability registry or persistent task. */
public final class WorkExperience {
 public static final int MAX=128; public static final long FRESH=1200;
 public record Key(String purpose,String kind,Cell from,Cell to){
   public Key{Objects.requireNonNull(purpose);Objects.requireNonNull(kind);Objects.requireNonNull(from);Objects.requireNonNull(to);
     if(purpose.isBlank()||purpose.length()>96||kind.isBlank()||kind.length()>32)throw new IllegalArgumentException();}
 }
 public record Sample(Key key,UUID observer,long at,int attempts,int successes,long totalTicks){
   public Sample{Objects.requireNonNull(key);Objects.requireNonNull(observer);
     if(at<0||attempts<1||attempts>16||successes<0||successes>attempts||totalTicks<attempts||totalTicks>2400L*attempts)throw new IllegalArgumentException();}
 }
 private final LinkedHashMap<Key,Sample> samples=new LinkedHashMap<>();
 private final LinkedHashSet<UUID> receipts=new LinkedHashSet<>();
 public boolean observe(UUID task,UUID actor,Key key,long now,long duration,boolean success){
   if(task==null||actor==null||key==null||now<0||duration<1||duration>2400||receipts.contains(task))return false;
   if(historical.remove(key))samples.remove(key);
   var old=recent(key,now).orElse(null);
   if(old!=null&&old.attempts()==16)old=null;
   var next=new Sample(key,actor,now,old==null?1:old.attempts()+1,(old==null?0:old.successes())+(success?1:0),(old==null?0:old.totalTicks())+duration);
   samples.remove(key);samples.put(key,next);receipts.add(task);
   while(samples.size()>MAX){var evicted=samples.keySet().iterator().next();samples.remove(evicted);historical.remove(evicted);}
   while(receipts.size()>512)receipts.remove(receipts.iterator().next());
   return true;
 }
 public Optional<Sample> recent(Key key,long now){
   var s=samples.get(key);return s==null||now<s.at()||now-s.at()>FRESH?Optional.empty():Optional.of(s);
 }
 public List<Sample> snapshot(){return List.copyOf(samples.values());}
 /** Historic performance is retained for diagnostics, but never becomes a current
  * penalty after restart until fresh native observations have been collected. */
 public void restoreHistory(Collection<Sample> history){
   if(!samples.isEmpty()||history.size()>MAX)throw new IllegalArgumentException();
   for(var e:history)if(samples.putIfAbsent(e.key(),e)!=null)throw new IllegalArgumentException("duplicate");
   historical.addAll(samples.keySet());
 }
 private final Set<Key> historical=new HashSet<>();
 public Optional<Sample> current(Key key,long now){return historical.contains(key)?Optional.empty():recent(key,now);}
 public boolean observeCurrent(UUID task,UUID actor,Key key,long now,long duration,boolean success){
   return observe(task,actor,key,now,duration,success);
 }
}
