import json, pathlib, subprocess, tempfile, unittest
from build_gate import source_identity, require_clean
from recovery_audit import historical, ordered_screen
from test_playability import boundary, effect, site, perf

def event(tick,task,kind,detail=""):
    return f"SKYLYN_WORK tick={tick} actor=aa task={task} mission=m event={kind} pos=0, 64, 0 {detail}"
def records(row,task,facility=False):
    row["task"]=task
    tick=row["after"]["server_tick"]
    return [event(row["before"]["server_tick"],task,"DECISION","kind="+row["kind"]),
            *([event(tick,task,"FACILITY_SHARED","role=table")] if facility else []),
            "SKYLYN_EFFECT "+json.dumps(row),
            event(tick,task,"EFFECT_OBSERVED",row["outcome"])]
class RecoveryAuditTest(unittest.TestCase):
    def test_historical_missing_is_not_measured_zero(self):
        r=historical([event(10,"a","DECISION","kind=SCOUT"),event(10,"a","DECISION","kind=SCOUT"),
                      event(11,"b","FACILITY_SHARED","role=table"),event(12,"c","DECISION","kind=PRODUCE")])
        self.assertEqual(r["decisions"],{"SCOUT":1,"PRODUCE":1})
        self.assertEqual(r["at_or_after_table_decisions"],{"PRODUCE":1})
        self.assertIsNone(r["ordered_skill_chain"])
        self.assertEqual(ordered_screen([],["aa"],100,200,True)["status"],"UNMEASURED")
    def test_ordered_progress_and_actual_debit(self):
        log=effect("ACQUIRE","COMPLETED",boundary(101,**site("minecraft:oak_log",log=True)),
                   boundary(102,**site("minecraft:air"),stock={"minecraft:oak_log":1}),"minecraft:oak_log")
        plank=effect("PRODUCE","NATIVE_CRAFT_OBSERVED",boundary(103,stock={"minecraft:oak_log":1}),
                     boundary(104,stock={"minecraft:oak_planks":4}),"minecraft:oak_planks")
        table=effect("PRODUCE","NATIVE_CRAFT_OBSERVED",boundary(105,stock={"minecraft:oak_planks":4}),
                     boundary(106,stock={"minecraft:crafting_table":1}),"minecraft:crafting_table")
        place=effect("FACILITY","PLACED",boundary(107,**site("minecraft:air"),stock={"minecraft:crafting_table":1}),
                     boundary(108,**site("minecraft:crafting_table")),"minecraft:crafting_table")
        lines=[perf(100),*records(log,"a"),*records(plank,"b"),*records(table,"c"),*records(place,"d",True),perf(200)]
        r=ordered_screen(lines,["aa"],100,200,True)
        self.assertEqual([x["stage"] for x in r["ordered_prefix"]],["log_acquired","planks_crafted","table_crafted","table_placed"])
        self.assertEqual(r["first_unobserved_ordered_stage"],"pickaxe_crafted")
        self.assertIsNone(r["autonomy_pass"])
        self.assertEqual(ordered_screen(lines,["aa","bb"],100,200,True)["status"],"UNMEASURED")
        self.assertEqual(ordered_screen(lines,["aa"],100,200,False)["status"],"UNMEASURED")
        bad=[x for x in lines if "FACILITY_SHARED" not in x]
        self.assertEqual(ordered_screen(bad,["aa"],100,200,True)["status"],"UNMEASURED")
        self.assertEqual(ordered_screen(lines[:-1]+records(place,"d",True)+[perf(200)],["aa"],100,200,True)["status"],"UNMEASURED")
    def test_no_cross_group_or_out_of_order(self):
        p=effect("PRODUCE","NATIVE_CRAFT_OBSERVED",boundary(101,stock={"minecraft:oak_log":1}),
                 boundary(102,stock={"minecraft:oak_planks":4}),"minecraft:oak_planks")
        l=effect("ACQUIRE","COMPLETED",boundary(103,**site("minecraft:oak_log",log=True)),
                 boundary(104,**site("minecraft:air"),stock={"minecraft:oak_log":1}),"minecraft:oak_log")
        r=ordered_screen([perf(100),*records(p,"a"),*records(l,"b"),perf(200)],["aa"],100,200,True)
        self.assertEqual(r["first_unobserved_ordered_stage"],"planks_crafted")
        p["group"]="other";p["before"]["server_tick"]=105;p["after"]["server_tick"]=106
        r=ordered_screen([perf(100),*records(l,"b"),*records(p,"a"),perf(200)],["aa"],100,200,True)
        self.assertEqual(r["first_unobserved_ordered_stage"],"planks_crafted")
    def test_source_identity(self):
        with tempfile.TemporaryDirectory() as d:
            root=pathlib.Path(d)
            def git(*args):
                subprocess.run(["git","-C",d,*args],check=True,capture_output=True)
            git("init","-q")
            (root/"tracked").write_text("baseline")
            git("add","tracked")
            git("-c","user.name=Test","-c","user.email=test@example.invalid","commit","-qm","fixture")
            a=source_identity(root);require_clean(a)
            self.assertTrue(a["clean"]);self.assertEqual(len(a["tree"]),40)
            (root/"tracked").write_text("changed")
            b=source_identity(root)
            self.assertFalse(b["clean"])
            with self.assertRaises(ValueError):require_clean(b)
            git("restore","tracked")
            (root/"new").write_text("untracked")
            with self.assertRaises(ValueError):require_clean(source_identity(root))
