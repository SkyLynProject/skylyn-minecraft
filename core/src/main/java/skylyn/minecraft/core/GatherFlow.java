package skylyn.minecraft.core;
/** Bounded local acquisition workflow. The owner supplies observed effects, never assumed success. */
public final class GatherFlow {
 public enum Phase { FIND, APPROACH, MINE, PICKUP, PRODUCE, COMPLETE, BLOCKED, CANCELLED }
 private Phase phase=Phase.FIND;
 private long revision,deadline;
 private final int target;private final long totalDeadline;
 public GatherFlow(int target,long now){if(target<1)throw new IllegalArgumentException();this.target=target;deadline=now+1200;totalDeadline=now+12000;}
 public Phase phase(){return phase;} public long revision(){return revision;}
 public boolean terminal(){return phase==Phase.COMPLETE||phase==Phase.BLOCKED||phase==Phase.CANCELLED;}
 public boolean advance(long rev,Phase next,long now){
   if(rev!=revision||terminal())return false;
   boolean allowed=switch(phase){
     case FIND -> next==Phase.APPROACH||next==Phase.MINE||next==Phase.PICKUP||next==Phase.PRODUCE;
     case APPROACH -> next==Phase.FIND||next==Phase.MINE||next==Phase.PICKUP;
     case MINE -> next==Phase.PICKUP;
     case PICKUP -> next==Phase.FIND||next==Phase.PRODUCE;
     default -> false;
   };
   if(!allowed)return false;phase=next;revision++;deadline=now+1200;return true;
 }
 public void observe(long count){if(!terminal()&&count>=target){phase=Phase.COMPLETE;revision++;}}
 public void checkTimeout(long now){if(!terminal()&&(now>deadline||now>totalDeadline))block();}
 public void block(){if(!terminal()){phase=Phase.BLOCKED;revision++;}}
 public void cancel(){if(!terminal()){phase=Phase.CANCELLED;revision++;}}
}
