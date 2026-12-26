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
 Grant grant(UUID actor, UUID player) {
  Objects.requireNonNull(actor, "actor");
  Objects.requireNonNull(player, "player");
  Grant held = active.get(actor);
  if (held != null) return held.player().equals(player) ? held : null;
  long previous = highWater.getOrDefault(actor, 0L);
  if (previous == Long.MAX_VALUE) return null;
  Grant next = new Grant(actor, player, previous + 1L);
  highWater.put(actor, next.generation());
  active.put(actor, next);
  return next;
 }

 /** Remove the current grant.  The Actor's high-water generation is retained. */
 Grant revoke(UUID actor) {
  return actor == null ? null : active.remove(actor);
 }

 List<Grant> revokePlayer(UUID player) {
  if (player == null) return List.of();
  List<Grant> removed = new ArrayList<>();
  active.values().removeIf(grant -> {
   boolean match = grant.player().equals(player);
   if (match) removed.add(grant);
   return match;
  });
  return List.copyOf(removed);
 }

 /** Remove only one exact grant; a newer re-grant for the same Actor survives. */
 boolean revokeIfCurrent(Grant grant) {
  return grant != null && active.remove(grant.actor(), grant);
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
  highWater.clear();
 }
}
