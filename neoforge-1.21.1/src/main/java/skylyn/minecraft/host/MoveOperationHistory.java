package skylyn.minecraft.host;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * I2's bounded, in-memory index of player-command Move operations.
 *
 * <p>It is intentionally not persistent and has no public schema.  A player
 * may read only an entry whose source player is that caller; unknown,
 * unauthorized and evicted all produce the same null query result.  Admin
 * access is checked by the permission-2 command boundary before calling
 * {@link #adminView(UUID)}.</p>
 */
final class MoveOperationHistory {
 static final int PER_ACTOR_LIMIT = 8;
 static final int GLOBAL_LIMIT = 128;

 record View(UUID operationId, UUID actor, String dimension, String target,
             UUID player, long generation, long acceptedTick, long updatedTick,
             boolean ended, String status, String cause) {}

 private static final class Entry {
  final UUID operationId;
  final UUID actor;
  final String dimension;
  final String target;
  final UUID player;
  final long generation;
  final long acceptedTick;
  long updatedTick;
  boolean ended;
  String status = "ACTIVE";
  String cause = "";

  Entry(UUID operationId, UUID actor, String dimension, String target, UUID player,
        long generation, long acceptedTick) {
   this.operationId = Objects.requireNonNull(operationId);
   this.actor = Objects.requireNonNull(actor);
   this.dimension = Objects.requireNonNull(dimension);
   this.target = Objects.requireNonNull(target);
   this.player = Objects.requireNonNull(player);
   if (generation <= 0 || acceptedTick < 0) throw new IllegalArgumentException();
   this.generation = generation;
   this.acceptedTick = acceptedTick;
   this.updatedTick = acceptedTick;
  }

  View view() {
   return new View(operationId, actor, dimension, target, player, generation,
       acceptedTick, updatedTick, ended, status, cause);
  }
 }

 private final LinkedHashMap<UUID, Entry> byId = new LinkedHashMap<>();
 private final Map<UUID, Deque<UUID>> byActor = new HashMap<>();

 /** Pure admission check; never evict on a refused request. Server thread only. */
 boolean canBegin(UUID actor) {
  Deque<UUID> ids = byActor.get(actor);
  if (ids != null && ids.size() >= PER_ACTOR_LIMIT && oldestEnded(ids) == null) return false;
  return byId.size() < GLOBAL_LIMIT || oldestEnded(byId.keySet()) != null;
 }

 boolean begin(UUID operationId, UUID actor, String dimension, String target,
               UUID player, long generation, long acceptedTick) {
  if (byId.containsKey(operationId) || !canBegin(actor)) return false;
  Entry entry = new Entry(operationId, actor, dimension, target, player, generation, acceptedTick);
  // Make room BEFORE insertion: both limits are hard, including all-active saturation.
  Deque<UUID> ids = byActor.get(actor);
  if (ids != null && ids.size() >= PER_ACTOR_LIMIT) evict(oldestEnded(ids));
  if (byId.size() >= GLOBAL_LIMIT) evict(oldestEnded(byId.keySet()));
  byId.put(operationId, entry);
  byActor.computeIfAbsent(actor, ignored -> new ArrayDeque<>()).addLast(operationId);
  return true;
 }

 boolean finish(UUID operationId, String result, String cause, long tick) {
  Entry entry = byId.get(operationId);
  if (entry == null || entry.ended) return false;
  if (result == null || result.isBlank() || "ACTIVE".equals(result)) return false;
  entry.status = result;
  entry.cause = cause == null ? "" : cause;
  entry.updatedTick = tick;
  entry.ended = true;
  return true;
 }

 /** Unknown, unauthorized and evicted operations share this null result. */
 View playerView(UUID caller, UUID operationId) {
  Entry entry = byId.get(operationId);
  if (entry == null || caller == null || !entry.player.equals(caller)) return null;
  return entry.view();
 }

 /** The caller must already be behind the permission-2 admin command boundary. */
 View adminView(UUID operationId) {
  Entry entry = byId.get(operationId);
  return entry == null ? null : entry.view();
 }

 static String describe(View view) {
  String common = "MoveOperation op=" + view.operationId()
      + " actor=" + view.actor() + " target=" + view.dimension() + ":" + view.target()
      + " source=player player=" + view.player() + " generation=" + view.generation()
      + " accepted_tick=" + view.acceptedTick();
  if (!view.ended()) {
   return common + " phase=RUNNING status=ACTIVE updated_tick=" + view.updatedTick();
  }
  return common + " phase=ENDED result=" + view.status()
      + " cause=" + (view.cause().isEmpty() ? "NONE" : view.cause())
      + " updated_tick=" + view.updatedTick();
 }

 private UUID oldestEnded(Iterable<UUID> ids) {
  for (UUID id : ids) {
   Entry entry = byId.get(id);
   if (entry != null && entry.ended) return id;
  }
  return null;
 }

 private void evict(UUID id) {
  Entry entry = byId.get(id);
  if (entry == null || !entry.ended) throw new IllegalStateException("Cannot evict active operation");
  byId.remove(id);
  Deque<UUID> ids = byActor.get(entry.actor);
  ids.remove(id);
  if (ids.isEmpty()) byActor.remove(entry.actor);
 }

 // Test diagnostics only; production queries use the bounded views above.
 int size() { return byId.size(); }
 int actorSize(UUID actor) {
  Deque<UUID> ids = byActor.get(actor);
  return ids == null ? 0 : ids.size();
 }
}
