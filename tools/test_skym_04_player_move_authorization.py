"""SKYM-04-I local fixtures for player Move authorization and operation access.

These tests compile and execute the pure production host classes.  They are not
a Minecraft server/client test and do not claim real-player acceptance.
"""
from __future__ import annotations

import pathlib
import subprocess
import tempfile
import textwrap
import unittest


ROOT = pathlib.Path(__file__).resolve().parents[1]
HOST = ROOT / "neoforge-1.21.1" / "src" / "main" / "java" / "skylyn" / "minecraft" / "host"


JAVA_PROBE = r"""
package skylyn.minecraft.host;

import skylyn.minecraft.host.MoveOperationHistory;
import skylyn.minecraft.host.PlayerMoveAuthority;
import java.util.UUID;

public final class SkyM04Probe {
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        UUID actor = UUID.randomUUID();
        UUID actorB = UUID.randomUUID();
        UUID actorC = UUID.randomUUID();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        PlayerMoveAuthority authority = new PlayerMoveAuthority();
        check(authority.active(actor) == null, "no initial grant");
        var g1 = authority.grant(actor, p1);
        check(g1.generation() == 1, "first generation");
        check(authority.grant(actor, p1) == g1, "same active grant is idempotent");
        check(authority.grant(actor, p2) == null, "another player cannot take an active grant");
        check(authority.current(actor, p2) == null, "conflicting player has no current grant");
        check(authority.isCurrent(g1), "g1 is current");
        authority.revoke(actor);
        check(authority.revoke(actor) == null, "repeat revoke has no grant");
        var g2 = authority.grant(actor, p1);
        check(g2.generation() == 2, "same actor/player regrant must not reuse generation");
        check(!g2.equals(g1), "old and new grants are distinct");
        authority.revoke(actor);
        var g3 = authority.grant(actor, p1);
        check(g3.generation() == 3, "second regrant is generation three, removing stale grants never resets high-water");

        var gb = authority.grant(actorB, p1);
        var gc = authority.grant(actorC, p2);
        var removed = authority.revokePlayer(p1);
        check(removed.size() == 2, "logout removes every current grant of that player");
        check(authority.active(actor) == null && authority.active(actorB) == null, "logged-out player grants are removed");
        check(authority.isCurrent(gc), "another player's grant survives");
        var g4 = authority.grant(actor, p1);
        check(g4.generation() == 4, "relogin requires a fresh grant and next generation");
        check(!authority.revokeIfCurrent(g3), "older exact grant cannot be revoked through a newer grant");
        check(authority.isCurrent(g4), "new regrant survives stale revokeIfCurrent");
        check(authority.revokeIfCurrent(g4), "current exact grant can be removed");
        check(!authority.isCurrent(g4), "revoked grant is not current");
        check(authority.highWater(actor) == 4, "revoke retains high-water generation");
        authority.clear();
        check(authority.grant(actor, p1).generation() == 1, "only server lifecycle clear resets memory");

        MoveOperationHistory history = new MoveOperationHistory();
        UUID op1 = UUID.randomUUID();
        UUID missing = UUID.randomUUID();
        check(history.begin(op1, actor, "minecraft:overworld", "24, 200, 0", p1, 3, 100), "begin operation");
        check(!history.begin(op1, actor, "minecraft:overworld", "24, 200, 0", p1, 3, 101), "operation ID collision is refused");
        var running = history.playerView(p1, op1);
        check(running != null && !running.ended() && running.status().equals("ACTIVE"), "owner sees running operation");
        check(history.playerView(p2, op1) == null, "other player cannot read a known operation UUID");
        check(history.playerView(p1, missing) == null, "unknown operation also yields the same unavailable result");
        check(history.adminView(op1) != null, "admin view exists behind admin command");
        check(history.finish(op1, "AUTHORITY_REVOKED", "GRANT_REVOKED", 140), "first terminal transition wins");
        check(!history.finish(op1, "ARRIVED", null, 141), "terminal result cannot be overwritten");
        var ended = history.playerView(p1, op1);
        check(ended.ended() && ended.status().equals("AUTHORITY_REVOKED") && ended.cause().equals("GRANT_REVOKED"), "old operation remains queryable by source after revocation");
        check(history.playerView(p2, op1) == null, "ended operation remains inaccessible to another player");
        check(history.finish(missing, "ARRIVED", null, 142) == false, "missing parent cannot be finished");

        UUID retentionActor = UUID.randomUUID();
        UUID[] ids = new UUID[10];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = UUID.randomUUID();
            check(history.begin(ids[i], retentionActor, "minecraft:overworld", i + ", 64, 0", p1, 9, 1000 + i), "retention begin " + i);
            check(history.finish(ids[i], "BLOCKED", "TEST", 2000 + i), "retention finish " + i);
        }
        check(history.actorSize(retentionActor) == MoveOperationHistory.PER_ACTOR_LIMIT, "per-actor history is bounded");
        check(history.adminView(ids[0]) == null && history.adminView(ids[1]) == null, "oldest per-actor records were evicted");
        check(history.playerView(p1, ids[2]) != null && history.playerView(p1, ids[9]) != null, "newest records remain queryable");
        check(history.playerView(p2, ids[9]) == null, "evicted/unauthorized share the unavailable path");

        MoveOperationHistory global = new MoveOperationHistory();
        UUID[] globalIds = new UUID[130];
        UUID[] actors = new UUID[130];
        for (int i = 0; i < globalIds.length; i++) {
            actors[i] = UUID.randomUUID();
            globalIds[i] = UUID.randomUUID();
            check(global.begin(globalIds[i], actors[i], "minecraft:overworld", "0, 64, 0", p1, 1, i), "global begin " + i);
            check(global.finish(globalIds[i], "BLOCKED", "TEST", 1000 + i), "global finish " + i);
        }
        check(global.size() == MoveOperationHistory.GLOBAL_LIMIT, "global history is bounded even after active-safe trimming");
        check(global.adminView(globalIds[0]) == null && global.playerView(p1, globalIds[0]) == null, "global oldest record was evicted");
        check(global.adminView(globalIds[129]) != null, "global newest record remains queryable");
        UUID activeActor = UUID.randomUUID();
        UUID activeOp = UUID.randomUUID();
        check(global.begin(activeOp, activeActor, "minecraft:overworld", "1, 64, 0", p1, 1, 5000), "begin active op at cap");
        check(global.size() == MoveOperationHistory.GLOBAL_LIMIT, "terminal record is evicted to admit active op");
        check(global.adminView(activeOp) != null, "active operation is retained");
        System.out.println("SKYM04_PROBE_PASS");
    }
}
"""


class PlayerMoveAuthorizationFixtureTest(unittest.TestCase):
    def test_authority_generation_aba_and_operation_access(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            probe = root / "SkyM04Probe.java"
            probe.write_text(JAVA_PROBE, encoding="utf-8")
            sources = [
                HOST / "PlayerMoveAuthority.java",
                HOST / "MoveOperationHistory.java",
                probe,
            ]
            sources_arg = root / "sources.txt"
            sources_arg.write_text("\n".join(f'"{p.as_posix()}"' for p in sources) + "\n", encoding="utf-8")
            subprocess.run(
                ["javac", "--release", "21", "-encoding", "UTF-8", "-d", str(root), "@" + str(sources_arg)],
                check=True,
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                text=True,
            )
            run = subprocess.run(
                ["java", "-ea", "-cp", str(root), "skylyn.minecraft.host.SkyM04Probe"],
                check=True,
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                text=True,
            )
            self.assertIn("SKYM04_PROBE_PASS", run.stdout)


class PlayerMoveSourceContractTest(unittest.TestCase):
    def setUp(self):
        self.mod = (HOST / "SkyLynMod.java").read_text(encoding="utf-8")
        self.move = (HOST / "MoveSession.java").read_text(encoding="utf-8")

    def test_player_entry_is_separate_and_player_move_does_not_call_stop_tasks(self):
        self.assertIn('Commands.literal("skylyn").requires(s->s.hasPermission(2))', self.mod)
        self.assertIn('Commands.literal("skylyn_player")', self.mod)
        self.assertIn("playerMoveIdle", self.mod)
        start = self.mod.index("private int playerMove(")
        end = self.mod.index("private int playerMoveStatus(", start)
        player_body = self.mod[start:end]
        self.assertNotIn("stopTasks", player_body)
        self.assertIn("session.acceptPlayerMove(", player_body)
        self.assertIn("result.accepted()", player_body)

    def test_operation_queries_are_owner_or_admin_only_and_unavailable_is_indistinguishable(self):
        self.assertIn('Commands.literal("move_grant")', self.mod)
        self.assertIn('Commands.literal("move_revoke")', self.mod)
        self.assertIn('Commands.literal("move_op")', self.mod)
        self.assertIn('requires(s->s.hasPermission(2))', self.mod)
        start = self.mod.index("private int playerMoveStatus(")
        body = self.mod[start:self.mod.index("private int spawnCx4(", start)]
        self.assertIn("session.operationForPlayer(player.getUUID(),id)", body)
        self.assertIn('Component.literal("Move operation NOT_RETAINED")', body)
        self.assertNotIn("operationForAdmin", body)
        admin = self.mod[self.mod.index("private int moveOperation("):start]
        self.assertIn("session.operationForAdmin(id)", admin)

    def test_tick_rechecks_authority_before_deadline_and_arrival_or_drive(self):
        tick_start = self.move.index("void tick(MinecraftServer server)")
        tick = self.move[tick_start:]
        auth = tick.index("playerAuthorityFailure(j,server)")
        # The check must be in the per-job loop before the first arrival/drive
        # decision. A tick-time revocation therefore cannot be overridden by ARRIVED.
        self.assertLess(auth, tick.index('if(tick>j.deadline)'))
        self.assertLess(auth, tick.index('centered(j,j.target)'))
        self.assertLess(auth, tick.index('drive(j);continue;'))
        self.assertIn('finish(j,"AUTHORITY_REVOKED",authorityFailure);continue;', tick)
        check = self.move[self.move.index("private String playerAuthorityFailure("):tick_start]
        self.assertIn("server.usesAuthentication()", check)
        self.assertIn("moveAuthority.isCurrent(j.playerGrant)", check)
        self.assertIn("server.getPlayerList().getPlayer(j.playerGrant.player())", check)

    def test_player_admission_does_not_replace_a_job_or_bypass_current_grant(self):
        admission = self.move[self.move.index("PlayerMoveAdmission acceptPlayerMove("):self.move.index("void revokeGrant(", self.move.index("PlayerMoveAdmission acceptPlayerMove("))]
        self.assertNotIn("stop(", admission)
        self.assertNotIn("stopTasks", admission)
        self.assertIn("if(active(actor)||!playerMoveIdle.test(actor))", admission)
        self.assertIn("moveAuthority.current(actor.getUUID(),player.getUUID())", admission)
        self.assertIn("moveAuthority.isCurrent(grant)", admission)
        self.assertIn("server.usesAuthentication()", admission)
        self.assertIn("server.getPlayerList().getPlayer(player.getUUID())!=player", admission)
        self.assertLess(admission.index("moveAuthority.current("), admission.index("createJob(actor,level,target,null,grant)"))
        self.assertIn("PlayerMoveAdmission.accepted(job.operationId)", admission)


if __name__ == "__main__":
    unittest.main()
