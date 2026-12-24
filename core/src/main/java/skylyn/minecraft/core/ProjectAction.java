package skylyn.minecraft.core;

import java.util.*;

/**
 * One L3-proposed world action.  This is an intent, not proof that Minecraft
 * has already changed; L4 must validate current delegation and native admission, then report observed effects.
 */
public record ProjectAction(
  UUID id,
  UUID planId,
  UUID projectId,
  UUID actor,
  long projectGeneration,
  String phase,
  Kind kind,
  String target,
  String item,
  String tool,
  int quantity,
  long createdAt
) {
 public enum Kind { MOVE, BREAK, PLACE, PICKUP, EQUIP, CRAFT, DEPOSIT, WAIT }

 public ProjectAction {
  Objects.requireNonNull(id); Objects.requireNonNull(planId); Objects.requireNonNull(projectId);
  Objects.requireNonNull(actor); Objects.requireNonNull(phase); Objects.requireNonNull(kind);
  Objects.requireNonNull(target); Objects.requireNonNull(item); Objects.requireNonNull(tool);
  if(projectGeneration<0||phase.isBlank()||target.isBlank()||item.isBlank()||tool.isBlank()||quantity<1||createdAt<0)
   throw new IllegalArgumentException("invalid project action");
 }
}
