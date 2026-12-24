package skylyn.minecraft.core;

import java.util.*;

/** L3-owned local plan. L2 may observe it, but does not construct its actions. */
public record ProjectPlan(
  UUID id,
  UUID projectId,
  UUID actor,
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
 /** Compatibility constructor for AR4-14B callers; new L3 planners should declare the set explicitly. */
 public ProjectPlan(UUID id,UUID projectId,UUID actor,long projectGeneration,String phase,String objective,
                    String chosenTool,String chosenMaterial,String route,Set<String> constraints,long createdAt){
  this(id,projectId,actor,projectGeneration,phase,objective,chosenTool,chosenMaterial,route,constraints,
    EnumSet.allOf(ProjectAction.Kind.class),createdAt);
 }
 public ProjectPlan {
  Objects.requireNonNull(id);Objects.requireNonNull(projectId);Objects.requireNonNull(actor);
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
