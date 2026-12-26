package skylyn.minecraft.host;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Server-lifecycle-only Move grants for real player principals.
 *
 * <p>A grant is bound to an Actor UUID, an online authenticated player UUID and
 * a generation.  Generation high-water marks are kept after revocation, so a
 * later grant to the same Actor and player can never reuse an old generation.
 * This object owns no Minecraft types, tasks or effects; logout/restart clearing
 * and the online/authentication check remain Host responsibilities.</p>
 */
final class PlayerMoveAuthority {
 record Grant(UUID actor, UUID player, long generation) {
  Grant {
   Objects.requireNonNull(actor, "actor");
   Objects.requireNonNull(player, "player");
   if (generation <= 0) throw new IllegalArgumentException("generation");
  }
 }

 private final Map<UUID, Grant> active = new HashMap<>();
 private final Map<UUID, Long> highWater = new HashMap<>();
 // Opaque per-entity instance tokens, never serialized or retained as entity references.
 // A missing binding for an active grant means a confirmed temporary departure.
 private final Map<UUID, Object> bindings = new HashMap<>();

 /** Attach only a currently unbound grant (initial grant or temporary departure). */
 boolean attach(UUID actor, Object incarnation) {
  Objects.requireNonNull(incarnation, "incarnation");
  if (!active.containsKey(actor)) return false;
  return bindings.computeIfAbsent(actor, ignored -> incarnation) == incarnation;
 }

 /** Detach only the instance that actually departed temporarily. */
 void detach(UUID actor, Object incarnation) {
  if (incarnation != null && bindings.get(actor) == incarnation) bindings.remove(actor);
 }

 /** Confirmed destruction of the bound instance, even without any job. */
 Grant destroy(UUID actor, Object incarnation) {
  return incarnation != null && bindings.get(actor) == incarnation ? revoke(actor) : null;
 }

 boolean isBound(Grant grant, Object incarnation) {
  return incarnation != null && isCurrent(grant) && bindings.get(grant.actor()) == incarnation;
 }

 Grant active(UUID actor) {
  return actor == null ? null : active.get(actor);
 }

 Grant current(UUID actor, UUID player) {
  Grant grant = active(actor);
  return grant != null && grant.player().equals(player) ? grant : null;
 }

 /**
  * Grant one Actor to one player, or return the already active grant for that
  * same player.  A different player cannot take an active grant.  Revoking
  * never lowers the persisted-in-this-instance high-water mark.
  */
 Grant grant(UUID actor, UUID player, Object incarnation) {
  Objects.requireNonNull(actor, "actor");
  Objects.requireNonNull(player, "player");
  Objects.requireNonNull(incarnation, "incarnation");
  Grant held = active.get(actor);
  if (held != null) return held.player().equals(player) && attach(actor, incarnation) ? held : null;
  long previous = highWater.getOrDefault(actor, 0L);
  if (previous == Long.MAX_VALUE) return null;
  Grant next = new Grant(actor, player, previous + 1L);
  highWater.put(actor, next.generation());
  active.put(actor, next);
  bindings.put(actor, incarnation);
  return next;
 }

 /** Remove the current grant.  The Actor's high-water generation is retained. */
 Grant revoke(UUID actor) {
  if (actor == null) return null;
  bindings.remove(actor);
  return active.remove(actor);
 }

 List<Grant> revokePlayer(UUID player) {
  if (player == null) return List.of();
  List<Grant> removed = new ArrayList<>();
  active.values().removeIf(grant -> {
   boolean match = grant.player().equals(player);
   if (match) {
    removed.add(grant);
    bindings.remove(grant.actor());
   }
   return match;
  });
  return List.copyOf(removed);
 }

 /** Remove only one exact grant; a newer re-grant for the same Actor survives. */
 boolean revokeIfCurrent(Grant grant) {
  if (!isCurrent(grant)) return false;
  revoke(grant.actor());
  return true;
 }

 boolean isCurrent(Grant grant) {
  return grant != null && grant.equals(active.get(grant.actor()));
 }

 long highWater(UUID actor) {
  return actor == null ? 0L : highWater.getOrDefault(actor, 0L);
 }

 /** Only for the server stopping/restart boundary, which discards all jobs. */
 void clear() {
  active.clear();
  bindings.clear();
  highWater.clear();
 }
}
