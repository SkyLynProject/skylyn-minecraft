package skylyn.minecraft.core;

import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** L2 live rescue notice. Not a permission, not a replacement task dispatcher.
 * A peer must observe again and obtain the usual engineering commitment. */
public final class TerrainDistress {
 public static final long TTL=600;
 public record Notice(UUID actor,Cell at,Cell anchor,Cell gap,long observedAt){
   public Notice{Objects.requireNonNull(actor);Objects.requireNonNull(at);Objects.requireNonNull(anchor);if(observedAt<0)throw new IllegalArgumentException();}
 }
 private final Map<UUID,Notice> notices=new LinkedHashMap<>();
 public boolean report(Notice n){
   var old=notices.get(n.actor());if(old!=null&&n.observedAt()<old.observedAt()||old==null&&notices.size()>=16)return false;
   notices.put(n.actor(),n);return true;
 }
 public void clear(UUID actor){notices.remove(actor);}
 public List<Notice> current(long now){
   notices.values().removeIf(n->now<n.observedAt()||now-n.observedAt()>TTL);
   return List.copyOf(notices.values());
 }
}
