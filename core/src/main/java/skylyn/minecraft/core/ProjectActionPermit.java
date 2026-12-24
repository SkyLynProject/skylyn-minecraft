package skylyn.minecraft.core;

import java.util.*;

/** Single-use L4 admission issued for one current L3 action. */
public record ProjectActionPermit(UUID id, ProjectAction action, long issuedAt, long expiresAt) {
 public ProjectActionPermit {
  Objects.requireNonNull(id); Objects.requireNonNull(action);
  if(issuedAt<0||expiresAt<issuedAt)throw new IllegalArgumentException("invalid action permit");
 }
 public boolean activeAt(long tick){return tick>=issuedAt&&tick<=expiresAt;}
}
