package skylyn.minecraft.core;
import java.util.*;
/** Reserved result slots cannot be evicted before consumption. Owner-thread only. */
public final class OutcomeMailbox {
 private final int capacity;
 private final Map<UUID,Optional<String>> slots=new HashMap<>();
 public OutcomeMailbox(int capacity){if(capacity<1)throw new IllegalArgumentException();this.capacity=capacity;}
 public boolean reserve(UUID id){if(id==null||slots.containsKey(id)||slots.size()>=capacity)return false;slots.put(id,Optional.empty());return true;}
 public boolean publish(UUID id,String result){var slot=slots.get(id);if(slot==null||slot.isPresent()||result==null)return false;slots.put(id,Optional.of(result));return true;}
 public Optional<String> consume(UUID id){var slot=slots.get(id);if(slot==null||slot.isEmpty())return Optional.empty();slots.remove(id);return slot;}
 public void release(UUID id){slots.remove(id);}
}
