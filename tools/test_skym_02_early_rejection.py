"""SKYM-02: generic early-rejection receipt for observe_block actor guards.

Uses the SKYM-01 test-double harness and the real ObservationExecution before
the production command handler is reached. Real Brigadier dispatch is checked
separately against the dedicated-server smoke fixture.
"""
from __future__ import annotations

import pathlib
import subprocess
import sys
import tempfile
import textwrap
import unittest


sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from test_skym_01_observation_receipt import HOST, ROOT, STUBS


HARNESS = """
    package skylyn.minecraft.host;
    import net.minecraft.server.level.ServerLevel;
    import net.minecraft.world.phys.Vec3;
    public final class EarlyRejectionHarness {
     private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
     private static SkyLynMod.Actor actor(ServerLevel level){
      return new SkyLynMod.Actor(level,new Vec3(0.5,201.62,0.5));
     }
     public static void main(String[] args){
      ServerLevel level=new ServerLevel(),other=new ServerLevel();
      switch(args[0]){
       case "non_actor" -> {
        String receipt=ObservationExecution.earlyRejectionReceipt(new Object(),level);
        check("REJECTED".equals(receipt),String.valueOf(receipt));
        check(ObservationExecution.commandResult(receipt)==0,"commandResult");
        System.out.println("PASS non_actor receipt="+receipt+" commandResult="+ObservationExecution.commandResult(receipt));
       }
       case "wrong_dimension" -> {
        String receipt=ObservationExecution.earlyRejectionReceipt(actor(other),level);
        check("REJECTED".equals(receipt),String.valueOf(receipt));
        check(ObservationExecution.commandResult(receipt)==0,"commandResult");
        System.out.println("PASS wrong_dimension receipt="+receipt+" commandResult="+ObservationExecution.commandResult(receipt));
       }
       case "eligible_actor" -> {
        SkyLynMod.Actor valid=actor(level);
        check(ObservationExecution.earlyRejectionReceipt(valid,level)==null,"valid actor");
        check(ObservationExecution.earlyRejectionReceipt(null,level).equals("REJECTED"),"null candidate");
        SkyLynMod.Actor dead=actor(level);dead.alive=false;
        check(ObservationExecution.earlyRejectionReceipt(dead,level)==null,"dead actor stays on existing path");
        System.out.println("PASS eligible_actor early=none null_candidate=REJECTED dead_actor_early=none");
       }
       default -> throw new IllegalArgumentException("unknown scenario: "+args[0]);
      }
     }
    }
"""


class EarlyRejectionTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls._tmp = tempfile.TemporaryDirectory(prefix="skym02-")
        cls.temp = pathlib.Path(cls._tmp.name)
        src = cls.temp / "src"
        classes = cls.temp / "classes"
        classes.mkdir()
        for name, content in {**STUBS, "skylyn/minecraft/host/EarlyRejectionHarness.java": HARNESS}.items():
            path = src / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(textwrap.dedent(content), encoding="utf-8")
        sources = sorted((ROOT / "core" / "src" / "main" / "java").rglob("*.java"))
        sources += [HOST / "ObservationExecution.java", HOST / "WorldObservation.java"]
        sources += sorted(src.rglob("*.java"))
        argfile = cls.temp / "sources.txt"
        argfile.write_text("\n".join(f'"{p.as_posix()}"' for p in sources) + "\n", encoding="utf-8")
        subprocess.run(
            ["javac", "--release", "21", "-encoding", "UTF-8", "-d", str(classes), "@" + str(argfile)],
            check=True,
        )
        cls.classes = classes

    @classmethod
    def tearDownClass(cls):
        cls._tmp.cleanup()

    def run_case(self, scenario):
        result = subprocess.run(
            ["java", "-ea", "-cp", str(self.classes), "skylyn.minecraft.host.EarlyRejectionHarness", scenario],
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(result.returncode, 0, f"{scenario}: stdout={result.stdout}\nstderr={result.stderr}")
        self.assertIn("PASS " + scenario, result.stdout)
        return result.stdout.strip()

    def test_non_actor_gets_generic_failure_receipt_and_zero_result(self):
        output = self.run_case("non_actor")
        self.assertIn("receipt=REJECTED commandResult=0", output)

    def test_wrong_dimension_actor_gets_generic_failure_receipt_and_zero_result(self):
        output = self.run_case("wrong_dimension")
        self.assertIn("receipt=REJECTED commandResult=0", output)

    def test_same_level_actor_still_uses_existing_admission_path(self):
        output = self.run_case("eligible_actor")
        self.assertIn("early=none null_candidate=REJECTED dead_actor_early=none", output)


if __name__ == "__main__":
    unittest.main()
