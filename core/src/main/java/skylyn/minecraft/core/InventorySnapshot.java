package skylyn.minecraft.core;
import java.util.*;
/** Read-only inventory evidence; item keys do not imply stack compatibility. */
public record InventorySnapshot(List<Slot> slots) {
 public record Slot(int index,String itemKey,int count,int maxCount){
   public Slot{Objects.requireNonNull(itemKey);if(index<0||count<1||maxCount<1||count>maxCount)throw new IllegalArgumentException();}
 }
 public InventorySnapshot{slots=List.copyOf(slots);var seen=new HashSet<Integer>();for(var s:slots)if(!seen.add(s.index()))throw new IllegalArgumentException("duplicate slot");}
 public long count(String key){return slots.stream().filter(s->s.itemKey().equals(key)).mapToLong(Slot::count).sum();}
}
