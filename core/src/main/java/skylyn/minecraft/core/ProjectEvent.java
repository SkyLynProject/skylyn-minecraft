package skylyn.minecraft.core;

import java.util.*;

/** Project-level coordination event consumed by L2 reporting and upstream diagnostics. */
public record ProjectEvent(
  long sequence,
  Kind kind,
  UUID projectId,
  UUID actor,
  String phase,
  Map<String,Long> outputDelta,
  String message,
  long tick
) {
 public enum Kind {
  PROJECT_CREATED, PROJECT_STARTED, PROJECT_RESUMED, WORKER_BOUND, WORKER_RELEASED,
  PLAN_SUBMITTED, DIRECTIVE_ISSUED, ACTION_AUTHORIZED, ACTION_SUBMITTED, ACTION_OBSERVED, ACTION_EFFECT_RECORDED,
  PROGRESS, PHASE_CHANGED, BLOCKED,
  SUPPORT_REQUESTED, PROJECT_PAUSED, VERIFYING, COMPLETED, ABANDONED
 }
 public ProjectEvent {
  if(sequence<1)throw new IllegalArgumentException("invalid event sequence");
  Objects.requireNonNull(kind);Objects.requireNonNull(projectId);Objects.requireNonNull(phase);
  Objects.requireNonNull(outputDelta);Objects.requireNonNull(message);if(tick<0)throw new IllegalArgumentException("invalid tick");
  outputDelta=Map.copyOf(outputDelta);
 }
}
