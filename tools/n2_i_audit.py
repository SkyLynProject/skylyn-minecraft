"""Read-only N2-I audit. Measurement coverage is not a safety or S01 verdict."""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import re

from stone_flow_audit import WORK, fields

CODES = re.compile(r"(?:CELL|CUT|SURFACE)_[A-Z_]+")
SURFACE_CODES = re.compile(r"(?:CUT|SURFACE)_[A-Z_]+")
TIMELINE = {
    "L2_MINE_PLANNED", "MINE_PROJECT_EXTENDED", "MINE_PROJECT_REDIRECTED",
    "MINE_PROJECT_TERMINAL", "MINE_CELL_REMOVED", "MINE_GEOMETRY_OBSERVED",
    "MINE_RETURN_GEOMETRY", "BASE_LAYOUT",
}

def audit(raw, c):
    if hashlib.sha256(raw).hexdigest() != c["sha256"]:
        raise ValueError("log/review SHA256 mismatch")
    if c["evidence_error_count"] != 0:
        raise ValueError("field-review evidence errors")
    m = c["measurement"]
    if m["world_clock_mismatch_count"] != 0:
        raise ValueError("clock mismatch")
    if m["server_end"] - m["server_start"] != 24000:
        raise ValueError("not 24k measurement")
    lines = raw.decode("utf-8").splitlines()
    lo, hi = m["baseline_line"], m["final_perf_line"]
    if not 1 <= lo < hi <= len(lines):
        raise ValueError("invalid measurement lines")
    ids = {h[2] for l in lines[:lo] if (h := WORK.search(l)) and h[5] == "REGISTER"}
    if len(ids) != 16:
        raise ValueError("baseline identity count != 16")
    for n,t in ((lo,m["server_start"]),(hi,m["server_end"])):
        if f"SKYLYN_PERF tick={t} actors=16 " not in lines[n-1]:
            raise ValueError("measurement boundary mismatch")
    condition, gate, timeline, invalid = [], [], [], []
    for n in range(lo+1, hi+1):
        h=WORK.search(lines[n-1])
        if not h or h[2] not in ids:
            continue
        tick, actor, task, mission, ev, detail=h.groups()
        f=fields(detail)
        if ev not in TIMELINE | {"MINE_CONDITION_BLOCKED", "MINE_OFFER_GATE"}:
            continue
        site=re.search(r"\bsite=(-?\d+),\s*(-?\d+),\s*(-?\d+)",detail)
        r=dict(line=n,tick=int(tick),actor=actor,task=task,event=ev,
               project=f.get("project"),site=list(map(int,site.groups())) if site else None,
               fields=f,raw=detail)
        if ev=="MINE_CONDITION_BLOCKED" or (
            ev=="MINE_OFFER_GATE" and f.get("gate")=="cell_unsafe"
        ):
            code=f.get("actual_denial","")
            if f.get("n2i")!="1" or not CODES.fullmatch(code) or not r["project"] or r["site"] is None:
                invalid.append({"line":n,"error":"missing or invalid actual denial/context"})
            if ev=="MINE_CONDITION_BLOCKED":
                recheck=f.get("legacy_surface_recheck","")
                allowed=recheck in {"ALLOW","NOT_EVALUATED"} or SURFACE_CODES.fullmatch(recheck)
                if not allowed or ((f.get("reason")=="protected_surface") != bool(SURFACE_CODES.fullmatch(recheck))):
                    invalid.append({"line":n,"error":"legacy recheck inconsistent"})
                condition.append(r)
            else:
                gate.append(r)
        elif ev=="MINE_OFFER_GATE":
            if "actual_denial" in f or "n2i" in f:
                invalid.append({"line":n,"error":"unexpected stale denial on non-unsafe gate"})
        else:
            timeline.append(r)

    def summary(rows):
        counts=Counter(r["fields"].get("actual_denial","UNKNOWN") for r in rows)
        distinct={}
        for r in rows:
            code=r["fields"].get("actual_denial","UNKNOWN")
            if r["project"] and r["site"] is not None:
                distinct.setdefault(code,set()).add((r["project"],tuple(r["site"])))
        return dict(events=len(rows),by_first_denial=dict(counts),
                    unique_project_sites_by_denial={k:len(v) for k,v in distinct.items()})
    return dict(
        log_sha256=c["sha256"],
        status="INVALID" if invalid else "MEASURED" if condition or gate else "NO_OPPORTUNITY",
        coverage_errors=invalid,
        condition_summary=summary(condition),
        unsafe_gate_summary=summary(gate),
        legacy_surface_recheck_counts=dict(Counter(r["fields"].get("legacy_surface_recheck","UNKNOWN") for r in condition)),
        condition=condition,unsafe_gate=gate,engineering_timeline=timeline,
    )

def main():
    p=argparse.ArgumentParser(description=__doc__)
    for name in ("log","review","output"):
        p.add_argument("--"+name,required=True,type=Path)
    a=p.parse_args()
    c=json.loads(a.review.read_text(encoding="utf-8"))["candidate"]
    result=audit(a.log.read_bytes(),c)
    with a.output.open("x",encoding="utf-8") as f:
        json.dump(result,f,ensure_ascii=False,indent=2)
    print(json.dumps({k:v for k,v in result.items() if k not in {"condition","unsafe_gate","engineering_timeline"}},indent=2))
    return 2 if result["status"]=="INVALID" else 3 if result["status"]=="NO_OPPORTUNITY" else 0

if __name__=="__main__":
    raise SystemExit(main())
