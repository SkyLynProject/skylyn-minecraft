package skylyn.minecraft.core;

import java.util.*;

/** L3-owned local plan. L2 may observe it, but does not construct its actions. */
public record ProjectPlan(
  UUID id,
  UUID projectId,
  UUID actor,
  ProjectDelegation delegation,
  long projectGeneration,
  String phase,
  String objective,
  String chosenTool,
  String chosenMaterial,
  String route,
  Set<String> constraints,
  Set<ProjectAction.Kind> allowedActions,
  long createdAt
) {
 public ProjectPlan {
  Objects.requireNonNull(id);Objects.requireNonNull(projectId);Objects.requireNonNull(actor);
  Objects.requireNonNull(delegation);
  if(!delegation.projectId().equals(projectId)||!delegation.actor().equals(actor))throw new IllegalArgumentException("wrong delegation");
  Objects.requireNonNull(phase);Objects.requireNonNull(objective);Objects.requireNonNull(chosenTool);
  Objects.requireNonNull(chosenMaterial);Objects.requireNonNull(route);Objects.requireNonNull(constraints);
  Objects.requireNonNull(allowedActions);
  if(phase.isBlank()||objective.isBlank()||chosenTool.isBlank()||chosenMaterial.isBlank()||route.isBlank()||createdAt<0)
   throw new IllegalArgumentException("invalid L3 plan");
  constraints=Set.copyOf(constraints);
  allowedActions=Set.copyOf(allowedActions);
  if(allowedActions.isEmpty())throw new IllegalArgumentException("L3 plan has no allowed actions");
 }
}
