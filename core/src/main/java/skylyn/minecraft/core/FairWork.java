package skylyn.minecraft.core;
import java.util.*;
/** Bounded rotating admission; expensive cognition and cheap action polling use separate queues. */
public final class FairWork {
 private int cursor;
 public <T> List<T> slice(List<T> items,int limit){
   if(limit<1)throw new IllegalArgumentException();
   if(items.isEmpty())return List.of();
   int n=Math.min(limit,items.size()),start=Math.floorMod(cursor,items.size());var out=new ArrayList<T>(n);
   for(int i=0;i<n;i++)out.add(items.get((start+i)%items.size()));
   cursor=(start+n)%items.size();return List.copyOf(out);
 }
}
