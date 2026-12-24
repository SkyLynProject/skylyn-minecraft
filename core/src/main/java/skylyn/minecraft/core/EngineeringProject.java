package skylyn.minecraft.core;

import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** L2 finite engineering commitment. L0 proposes cells; L3 chooses a pending cell;
 * L4 supplies exact before/after observations. No inventory or world mutation here. */
public final class EngineeringProject {
 public enum State { PENDING, PLACED, INVALIDATED, UNCONFIRMED }
 public record Work(Cell cell,String expected,String material,String result){
  public Work{Objects.requireNonNull(cell);Objects.requireNonNull(expected);Objects.requireNonNull(material);Objects.requireNonNull(result);
   if(expected.isBlank()||material.isBlank()||result.isBlank()||expected.equals(result))throw new IllegalArgumentException();}
 }
 public record Entry(Work work,State state){}
 private final UUID id=UUID.randomUUID();
 private final Map<Cell,Entry> entries=new LinkedHashMap<>();
 public EngineeringProject(Collection<Work> work){
  if(work.isEmpty()||work.size()>32)throw new IllegalArgumentException();
  for(var w:work)if(entries.putIfAbsent(w.cell(),new Entry(w,State.PENDING))!=null)throw new IllegalArgumentException("duplicate cell");
 }
 public UUID id(){return id;}
 public List<Entry> entries(){return List.copyOf(entries.values());}
 public List<Work> pending(){return entries.values().stream().filter(e->e.state()==State.PENDING).map(Entry::work).toList();}
 public Optional<Work> pending(Cell cell){var e=entries.get(cell);return e!=null&&e.state()==State.PENDING?Optional.of(e.work()):Optional.empty();}
 public int count(State state){return (int)entries.values().stream().filter(e->e.state()==state).count();}
 public boolean accepted(){return count(State.PLACED)==entries.size();}
 public boolean terminal(){return count(State.PENDING)==0;}
 /** Current observations are separate from immutable historical placement receipts.
  * Missing observation is unknown, never evidence of missing construction. */
 public record Audit(int intact,int changed,int unknown){}
 public Audit audit(Map<Cell,String> visible){
  int intact=0,changed=0,unknown=0;
  for(var e:entries.values())if(e.state()==State.PLACED){
   String actual=visible.get(e.work().cell());
   if(actual==null)unknown++;else if(actual.equals(e.work().result()))intact++;else changed++;
  }
  return new Audit(intact,changed,unknown);
 }
 /** A small delegation may place several cells without closing the
  * mission after every block. No cell is marked by this calculation. */
 public int batchQuantity(int limit){
  if(limit<1)throw new IllegalArgumentException();
  return Math.min(limit,count(State.PENDING));
 }
 public int materialTarget(String item,int limit){
  if(limit<1)throw new IllegalArgumentException();
  return Math.min(limit,materials().getOrDefault(item,0));
 }
 public Map<String,Integer> materials(){
  var out=new TreeMap<String,Integer>();for(var w:pending())out.merge(w.material(),1,Integer::sum);return Map.copyOf(out);
 }
 public boolean observed(UUID project,Cell cell,String before,String after,int debited){
  var w=pending(cell).orElse(null);
  if(!id.equals(project)||w==null||!w.expected().equals(before)||!w.result().equals(after)||debited!=1)return false;
  entries.put(cell,new Entry(w,State.PLACED));return true;
 }
 public boolean block(UUID project,Cell cell,State state){
  var w=pending(cell).orElse(null);
  if(!id.equals(project)||w==null||(state!=State.INVALIDATED&&state!=State.UNCONFIRMED))return false;
  entries.put(cell,new Entry(w,state));return true;
 }
}
