#!/usr/bin/env python3
"""AR3-07f diagnostic audit: no raw effect/qualified window => no capability verdict."""
import argparse,collections,json,pathlib,re,sys
from state_evidence import parse,stock,integer
from playability_evidence import analyze_folder,window_lines
from server_research import EVENT,experiment_gate

LABELS={"SHELTER_PLANNED","SHELTER_BLOCK_OBSERVED","SHELTER_CONSTRUCTION_OBSERVED",
        "LIGHTING_PLANNED","LIGHTING_BLOCK_OBSERVED","ENGINEERING_PLACED",
        "MINE_CELL_REMOVED","MINE_GEOMETRY_OBSERVED","DIRECTED_LEAD_DEFERRED",
        "DROP_RETRY_DEFERRED","TREE_CLEARANCE_BEGIN","TREE_CLEARANCE_OBSERVED",
        "L2_FACILITY_SITE_RELEASED","MATERIAL_RECEIPT_OBSERVED","L3_HEAT_PLAN_ADVANCED"}
def snapshot_checks(row):
    c=collections.Counter()
    actors={a["id"]:a for a in row["actors"]}
    for g in row["groups"]:
        if "oa_assets" in g:
            c["oa_group_samples"]+=1
            assets=g["oa_assets"]
            if not isinstance(assets,list) or len(assets)>128:raise ValueError("OA assets")
            ids=set()
            for a in assets:
                ident=a["actor"]
                if ident in ids or not isinstance(ident,str) or not ident or not a["generation"]:raise ValueError("OA identity")
                ids.add(ident)
                if a["freshness"] not in ("CURRENT","STALE","HISTORICAL") or not integer(a["observed_at"]):raise ValueError("OA freshness")
                slots=a["slots"];locations=set();holdings=collections.Counter();plain=collections.Counter()
                if not isinstance(slots,list) or len(slots)>48:raise ValueError("OA slots")
                for t in slots:
                    loc=t["location"];item=t["item"];n=t["count"]
                    if not isinstance(loc,str) or not loc or loc in locations or not isinstance(item,str) or not item or not integer(n) or n==0:raise ValueError("OA slot identity")
                    if t["component_detail"] not in ("PLAIN","ENCODED","OMITTED","UNAVAILABLE"):raise ValueError("OA detail")
                    if not integer(t["damage"]) or not integer(t["max_damage"]):raise ValueError("OA damage")
                    locations.add(loc);holdings[item]+=n
                    if loc.startswith("inventory:") and t["component_detail"]=="PLAIN":plain[item]+=n
                if not stock(a["holdings"]) or dict(holdings)!=a["holdings"]:raise ValueError("OA holdings mismatch")
                if not stock(a["transferable"]) or any(n>holdings[k] for k,n in a["transferable"].items()):raise ValueError("OA transferable exceeds observed holdings")
                actor=actors.get(ident)
                if a["freshness"]=="CURRENT":
                    if actor is None or actor["group"]!=g["id"]:raise ValueError("OA current member mismatch")
                    if a["observed_at"]>actor["world_tick"]:raise ValueError("OA future observation")
                    if a["observed_at"]==actor["world_tick"]:
                        # Same-tick sample comparison, not temporal transaction proof.
                        c["oa_same_tick_comparisons"]+=1
                        if dict(plain)!=actor["plain_stock"]:c["oa_same_tick_differences"]+=1
                c["oa_asset_samples"]+=1
        if "lighting" in g:
            e=g["lighting"]
            if not all(integer(e.get(k)) for k in ("total","placed","intact","changed","unknown")) or not 1<=e["total"]<=3 or e["placed"]>e["total"] or e["intact"]+e["changed"]+e["unknown"]!=e["placed"]:raise ValueError("lighting geometry")
            c["lighting_samples"]+=1
            c["lighting_intact_sample_sum"]+=e["intact"]
        if "mine_route" in g:
            e=g["mine_route"]
            if not all(integer(e.get(k)) for k in ("completed_stands","checked","passable","removed","geometry_progress")) or not 1<=e["completed_stands"]<=4 or not 0<=e["passable"]<=e["checked"]<=e["completed_stands"] or not 0<=e["removed"]<=e["geometry_progress"]<=9:raise ValueError("mine geometry")
            c["mine_route_samples"]+=1
            if e["checked"]<e["completed_stands"]:c["mine_route_incomplete_samples"]+=1
            elif e["passable"]<e["checked"]:c["mine_route_blocked_samples"]+=1
            else:c["mine_route_passable_samples"]+=1
    return c
def audit(lines,qualified=False):
    labels=collections.Counter();samples=collections.Counter();errors=[];seen=set();raw=0
    for line in lines:
        m=EVENT.search(line)
        if m and m[5] in LABELS:labels[m[5]]+=1
        if "SKYLYN_STATE " not in line:continue
        raw+=1
        try:
            row=parse(line)
            if row["server_tick"] in seen:raise ValueError("duplicate sample")
            seen.add(row["server_tick"]);samples.update(snapshot_checks(row))
        except (ValueError,KeyError,TypeError,AttributeError) as ex:
            errors.append(str(ex))
    return {"status":"REVIEW_REQUIRED" if qualified and raw and not errors else "UNMEASURED" if not qualified or not raw else "INCOMPLETE",
            "raw_state_records":raw,"reported_labels":dict(labels),"state_checks":dict(samples) if raw else None,
            "errors":errors[:30],"error_count":len(errors),"autonomy_pass":None,
            "note":"Labels and repeated samples are not distinct successes. Same-tick OA mismatch is a diagnostic, not an inventory mutation proof."}
def main():
    p=argparse.ArgumentParser(description=__doc__);g=p.add_mutually_exclusive_group(required=True)
    g.add_argument("--historical-log",type=pathlib.Path);g.add_argument("--run-dir",type=pathlib.Path)
    a=p.parse_args()
    if a.historical_log:
        print(json.dumps(audit(a.historical_log.read_text(encoding="utf-8",errors="replace").splitlines()),indent=2));return 0
    r=analyze_folder(a.run_dir);e=r["evidence"]
    qualified=bool(e.get("runtime_qualified") and r["longitudinal"].get("qualified_for_comparison") and all(e.get(k)==0 for k in ("invalid_records","duplicate_records","missing_task_boundaries","repeated_terminal_records")))
    lines=(a.run_dir/"measurement.log").read_text(encoding="utf-8").splitlines()
    m=r["manifest"];summary=json.loads((a.run_dir/"summary.json").read_text(encoding="utf-8"))
    gate=experiment_gate(lines,m["actors"],m["profile"],m["planned_ticks"],summary["reason"],summary["exit_code"],summary["startup_observed"])
    start,end=gate.get("start_server_tick"),gate.get("end_server_tick")
    if qualified and start is not None and end is not None:
        result=audit(list(window_lines(lines,start,end)),True)
    else:result=audit(lines,False)
    result["effect_counts"]=e["counts"] if qualified else None
    print(json.dumps(result,indent=2));return 0 if result["status"]=="REVIEW_REQUIRED" else 2
if __name__=="__main__":sys.exit(main())
