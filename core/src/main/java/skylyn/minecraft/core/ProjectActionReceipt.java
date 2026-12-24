package skylyn.minecraft.core;

import java.util.*;

/** Native submission attempt, never proof of a world effect. */
public record ProjectActionReceipt(ProjectAction action,ProjectDelegation delegation,long submittedAt,Outcome outcome){
 public enum Outcome { SUBMITTED, NATIVE_REJECTED, UNCONFIRMED }
 public ProjectActionReceipt {
  Objects.requireNonNull(action);Objects.requireNonNull(delegation);Objects.requireNonNull(outcome);
  if(!action.actor().equals(delegation.actor())||!action.projectId().equals(delegation.projectId())||
     submittedAt<action.createdAt())throw new IllegalArgumentException("invalid receipt");
 }
}
