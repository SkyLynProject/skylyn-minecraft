"""Source-level contract for the movement-only one-cell boundary safety ring.

These assertions complement BoundarySafetySmoke. They guard that the hard
inside()/revocation rule is not loosened and that all main movement entry
points use the tightened planning predicate.
"""
from __future__ import annotations

import pathlib
import re
import unittest


ROOT = pathlib.Path(__file__).resolve().parents[1]
HOST = ROOT / "neoforge-1.21.1" / "src" / "main" / "java" / "skylyn" / "minecraft" / "host"
CORE = ROOT / "core" / "src" / "main" / "java" / "skylyn" / "minecraft" / "core"


class BoundaryMarginContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.move = (HOST / "MoveSession.java").read_text(encoding="utf-8")
        cls.settlement = (HOST / "SettlementSession.java").read_text(encoding="utf-8")
        cls.helper = (CORE / "BoundarySafety.java").read_text(encoding="utf-8")

    def test_hard_inside_and_boundary_revoke_are_unchanged(self):
        self.assertIn("private static final int HORIZONTAL=24,ABOVE=12,BELOW=96", self.settlement)
        m = re.search(r'private static boolean inside\(Worker w,BlockPos p\)\{([^}]*)\}', self.settlement)
        self.assertIsNotNone(m)
        body = m.group(1)
        self.assertIn("Math.abs(p.getX()-w.home.getX())<=w.group.workRadius", body)
        self.assertIn("Math.abs(p.getZ()-w.home.getZ())<=w.group.workRadius", body)
        self.assertIn("p.getY()-w.home.getY()<=ABOVE", body)
        self.assertIn("w.home.getY()-p.getY()<=BELOW", body)
        before = self.settlement[self.settlement.index("void beforeTick("):]
        m = re.search(
            r'if\(!inside\(w,w\.actor\.blockPosition\(\)\)\)\{.*?'
            r'revoke\(w\.actor,"WORK_BOUNDARY_LOST"\);continue;\s*\}',
            before,
            re.S,
        )
        self.assertIsNotNone(m)
        self.assertNotIn("insideSafe", m.group(0))

    def test_safe_ring_is_wired_to_hard_scope(self):
        self.assertIn("BoundarySafety.safe(c->inside(w,pos(c))", self.settlement)
        self.assertIn(
            "move.setBoundary(a,p->inside(w,p)&&!TemporarySupportSession.foreignColumn(l,p,a.getUUID()),p->insideSafe(w,p),w.home);",
            self.settlement,
        )
        self.assertIn("private record Boundary(java.util.function.Predicate<BlockPos> admitted,"
                      "java.util.function.Predicate<BlockPos> safe,BlockPos home){}", self.move)
        self.assertIn("private boolean safeAdmitted(", self.move)
        self.assertIn("BoundarySafety.inward(cell(anchor),cell(p),cell(b.home()))", self.move)

    def test_new_targets_paths_and_steps_use_plan_predicate(self):
        for needle in (
            'if(!newTargetAllowed(actor,target)){statuses.put(actor.getUUID(),"OUTSIDE_SCOPE");return null;}',
            "if(!(a.level() instanceof ServerLevel l)||!newTargetAllowed(a,p))return false;",
            'if(!planAllowed(j.actor,from,next)){finish(j,"OUTSIDE_SCOPE");return false;}',
            "c->planAllowed(j.actor,pos(anchor),pos(c))&&known(j.level,pos(c))",
            'if(!planAllowed(j.actor,j.actor.blockPosition(),j.step)){finish(j,"OUTSIDE_SCOPE");continue;}',
            "if(!planAllowed(j.actor,pos(start),b)||!geometry(j.level,a,b,j.actor)",
            "if(!planAllowed(j.actor,pos(from),q)||j.actor.blockPosition().distSqr(q)>",
        ):
            self.assertIn(needle, self.move)
        # These old broad admissions would let a new target / step use the outer ring again.
        self.assertNotIn("if(!admitted(actor,target)){statuses.put", self.move)
        self.assertNotIn('if(!admitted(j.actor,next)){finish(j,"OUTSIDE_SCOPE");return false;}', self.move)

    def test_boundary_near_and_trace_use_margin_without_threshold_change(self):
        self.assertIn("if(!safeAdmitted(j.actor,j.step.offset(dx,0,dz)))boundaryNear=true;", self.move)
        self.assertIn("if(!safeAdmitted(j.actor,predicted))boundaryNear=true;", self.move)
        self.assertIn('j.boundaryNearLogged=true;SkyLynMod.LOG.info("SKYLYN_MOVE_BOUNDARY_NEAR', self.move)
        self.assertIn("String boundaryTrace(SkyLynMod.Actor a)", self.move)
        self.assertIn('+" "+move.boundaryTrace(w.actor));', self.settlement)


if __name__ == "__main__":
    unittest.main()
