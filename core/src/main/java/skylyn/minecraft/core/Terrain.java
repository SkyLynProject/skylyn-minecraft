package skylyn.minecraft.core;
import java.util.*;
/** Immutable bounded, same-height observation. Unknown cells are never traversed. */
public record Terrain(int minX,int minZ,int width,int depth,Set<Cell> walkable) {
 public record Cell(int x,int z) {}
 public Terrain {
   if(width<1||depth<1||width>65||depth>65)throw new IllegalArgumentException("bounds");
   walkable=Set.copyOf(walkable);
   for(Cell c:walkable)if(!contains(minX,minZ,width,depth,c))throw new IllegalArgumentException("outside");
 }
 private static boolean contains(int x,int z,int w,int d,Cell c){
   return (long)c.x-x>=0&&(long)c.x-x<w&&(long)c.z-z>=0&&(long)c.z-z<d;
 }
 public boolean allows(Cell c){return contains(minX,minZ,width,depth,c)&&walkable.contains(c);}
}
