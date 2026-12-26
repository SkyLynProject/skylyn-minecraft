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

 boolean begin(UUID operationId, UUID actor, String dimension, String target,
               UUID player, long generation, long acceptedTick) {
  if (byId.containsKey(operationId)) return false;
  Entry entry = new Entry(operationId, actor, dimension, target, player, generation, acceptedTick);
  byId.put(operationId, entry);
  byActor.computeIfAbsent(actor, ignored -> new ArrayDeque<>()).addLast(operationId);
  trimActor(actor);
  trimGlobal();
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
  trimActor(entry.actor);
  trimGlobal();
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

 private void trimActor(UUID actor) {
  Deque<UUID> ids = byActor.get(actor);
  if (ids == null) return;
  while (ids.size() > PER_ACTOR_LIMIT) {
   UUID oldest = ids.peekFirst();
   Entry entry = byId.get(oldest);
   if (entry != null && !entry.ended) break;
   ids.removeFirst();
   byId.remove(oldest);
  }
  if (ids.isEmpty()) byActor.remove(actor);
 }

 private void trimGlobal() {
  while (byId.size() > GLOBAL_LIMIT) {
   UUID victim = null;
   for (Map.Entry<UUID, Entry> item : byId.entrySet()) {
    if (item.getValue().ended) {
     victim = item.getKey();
     break;
    }
   }
   if (victim == null) return; // active operations are never evicted
   Entry removed = byId.remove(victim);
   Deque<UUID> ids = byActor.get(removed.actor);
   if (ids != null) {
    ids.remove(victim);
    if (ids.isEmpty()) byActor.remove(removed.actor);
   }
  }
 }

 // Test diagnostics only; production queries use the bounded views above.
 int size() { return byId.size(); }
 int actorSize(UUID actor) {
  Deque<UUID> ids = byActor.get(actor);
  return ids == null ? 0 : ids.size();
 }
}
