"""Analyze ended movement records; does not assert game effects or server-wide idle time."""
import argparse,collections,json,pathlib,re
MOVE=re.compile(r"SKYLYN_MOVE actor=(\S+) target=(.*?) result=(\S+) continuous=(\d+) retries=(\d+) peer_waits=(\d+) drive_ticks=(\d+) wait_ticks=(\d+) distance=([0-9.]+)")
FIELDS=("scan_ticks","search_ticks","peer_wait_ticks","other_wait_ticks","scanned_cells","cache_plans","lookahead_plans","lookahead_accepted")
def analyze(lines,actors=None):
    total=0;zero=collections.Counter();results=collections.Counter();drive=wait=0;diagnostics=collections.Counter();complete=0;invalid=0;included=0
    for line in lines:
        m=MOVE.search(line)
        if not m:continue
        actor,target,result,_,_,_,d,w,dist=m.groups()
        if actors is not None and actor not in actors:continue
        total+=1;results[result]+=1;d=int(d);w=int(w)
        if result=="ARRIVED" and d==0 and float(dist)==0:
            zero[(actor,target)]+=1;continue
        included+=1;drive+=d;wait+=w
        suffix=dict(re.findall(r"\b(\w+)=(\d+)(?=\s|$)",line[m.end():]))
        if not all(k in suffix for k in FIELDS):continue
        row={k:int(suffix[k]) for k in FIELDS}
        if sum(row[k] for k in FIELDS[:4])!=w:invalid+=1;continue
        complete+=1;diagnostics.update(row)
    return {"records":total,"results":dict(results),"zero_displacement_arrivals":sum(zero.values()),
            "repeated_noop_targets":[{"actor":a,"target":t,"count":n} for (a,t),n in zero.most_common(10) if n>1],
            "included_records":included,"drive_ticks":drive,"wait_ticks":wait,"wait_fraction":wait/(drive+wait) if drive+wait else None,
            "diagnostic_records":complete,"invalid_diagnostics":invalid,
            "wait_breakdown":dict(diagnostics) if included and complete==included else None,
            "note":"Ended movement records only; cancellations and ongoing jobs may be absent. Wait ticks are non-drive phases, not server idle. Zero-distance arrivals excluded from ratio."}
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("log",type=pathlib.Path)
    p.add_argument("--actor",action="append");a=p.parse_args()
    with a.log.open(encoding="utf-8",errors="replace") as f:print(json.dumps(analyze(f,set(a.actor) if a.actor else None),indent=2))
