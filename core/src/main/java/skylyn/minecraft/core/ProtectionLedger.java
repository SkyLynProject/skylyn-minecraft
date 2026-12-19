package skylyn.minecraft.core;
import java.util.*;
/** Monotonic conservative human-touch evidence; bounded, fail closed on saturation. */
public final class ProtectionLedger {
 public record Cell(String world,int x,int y,int z){public Cell{Objects.requireNonNull(world);}}
 private final int capacity;
 private final Set<Cell> touched=new HashSet<>();
 private boolean saturated;
 public ProtectionLedger(int capacity){if(capacity<1)throw new IllegalArgumentException();this.capacity=capacity;}
 public void touch(Cell cell){Objects.requireNonNull(cell);if(touched.contains(cell))return;if(touched.size()>=capacity){saturated=true;return;}touched.add(cell);}
 public boolean protectedAt(Cell cell){return saturated||touched.contains(cell);}
 public boolean empty(){return !saturated&&touched.isEmpty();}
 public boolean saturated(){return saturated;}
 public Set<Cell> snapshot(){return Set.copyOf(touched);}
 public void failClosed(){saturated=true;}
}
