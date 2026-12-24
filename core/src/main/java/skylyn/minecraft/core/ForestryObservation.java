package skylyn.minecraft.core;

/** Minimal world observation consumed by the forestry L3 stage planner. */
public record ForestryObservation(
  int logsRemaining,
  int leavesRemaining,
  int dropsOnGround,
  int supportBlocksRemaining,
  int logsInInventory,
  int logsStored
) {
 public ForestryObservation {
  if(logsRemaining<0||leavesRemaining<0||dropsOnGround<0||supportBlocksRemaining<0||logsInInventory<0||logsStored<0)
   throw new IllegalArgumentException("negative forestry observation");
 }
 public boolean cleanupComplete(){return leavesRemaining==0&&dropsOnGround==0&&supportBlocksRemaining==0;}
}
