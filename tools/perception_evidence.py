"""AR3-01 diagnostic view/hearing counters, never an autonomy gate."""
import re
PATTERN=re.compile(r"SKYLYN_PERCEPTION actor=([0-9a-f-]+) tick=(\d+) frames=(\d+) rays=(\d+) rejected=(\d+) samples=(\d+) heard=(\d+) objects=\{([^}]*)\} cue=(\S+)")
SURFACES={"TRUNK","CANOPY","ROCK","ORE","WATER","FOOD","SEED","STRUCTURE","SOIL"}
CUES={"HOSTILE","NEUTRAL","FOOTSTEP","WATER","COMBAT","BLOCK","OTHER"}
def analyze(lines,registered=None):
    actors={};errors=0
    expected=set(registered) if registered is not None else None
    for line in lines:
        if "SKYLYN_PERCEPTION " not in line:continue
        m=PATTERN.search(line)
        if not m:errors+=1;continue
        actor=m[1]
        if expected is not None and actor not in expected:continue
        tick,frames,rays,rejected,samples,heard=map(int,m.groups()[1:7])
        try:
            if rays+rejected!=24*frames or samples>36*frames:raise ValueError("budget")
            objects={}
            if m[8]:
                for pair in m[8].split(", "):
                    key,val=pair.split("=");val=int(val)
                    if key not in SURFACES or key in objects or not 1<=val<=36:raise ValueError("object")
                    objects[key]=val
            if sum(objects.values())>36:raise ValueError("frame objects")
            cue=m[9]
            if cue!="none":
                kind,sector,band=cue.split(":")
                if kind not in CUES or not 0<=int(sector)<8 or band not in {"NEAR","MIDDLE","FAR"}:raise ValueError("cue")
            row={"tick":tick,"frames":frames,"rays":rays,"rejected":rejected,"samples":samples,"heard":heard,"objects":objects,"cue":cue}
            old=actors.get(actor)
            if old:
                prev=old["last"]
                if tick<=prev["tick"] or any(row[k]<prev[k] for k in ("frames","rays","rejected","samples","heard")):raise ValueError("identity/counter reset")
                old["last"]=row;old["reports"]+=1
            else:actors[actor]={"first":row,"last":row,"reports":1}
        except (TypeError,ValueError):errors+=1
    result={}
    for actor,v in actors.items():
        keys=("frames","rays","rejected","samples","heard")
        result[actor]={"reports":v["reports"],"last":v["last"],
                       "between_reports":{k:v["last"][k]-v["first"][k] for k in keys} if v["reports"]>=2 else None}
    missing=sorted(expected-set(actors)) if expected is not None else None
    return {"status":"INCOMPLETE" if errors or missing else "OBSERVED" if actors else "UNMEASURED",
            "actors":result,"missing_actors":missing,"errors":errors,
            "note":"Cumulative session counters; between-report deltas are not whole-window coverage. Objects are visible surface patches, not distinct world objects. Heard cues are admitted approximate notifications. No native correctness or autonomy claim."}
