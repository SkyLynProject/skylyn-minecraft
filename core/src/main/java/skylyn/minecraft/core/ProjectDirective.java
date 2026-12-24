package skylyn.minecraft.core;

import java.util.*;

/** An explicit L2 constraint. It is not an L3 plan and cannot contain actions. */
public record ProjectDirective(
  UUID id,
  UUID projectId,
  Type type,
  String value,
  int priority,
  long issuedAt,
  long expiresAt
) {
 public enum Type { TARGET, ROUTE, TOOL, MATERIAL, CONSTRAINT, PRIORITY, PAUSE, RESUME, CANCEL }
 public ProjectDirective {
  Objects.requireNonNull(id);Objects.requireNonNull(projectId);Objects.requireNonNull(type);Objects.requireNonNull(value);
  if(value.isBlank()||priority<0||issuedAt<0||expiresAt<issuedAt)throw new IllegalArgumentException("invalid directive");
 }
 public boolean activeAt(long now){return now>=issuedAt&&now<=expiresAt;}
}
