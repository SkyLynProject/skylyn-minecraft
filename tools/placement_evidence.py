#!/usr/bin/env python3
"""AR2-01 placement receipt audit. Log consistency is not independent C2 proof."""
import argparse, collections, json, pathlib, re, uuid

EVENT = re.compile(r"SKYLYN_WORK .*?actor=(\S+) task=(\S+) mission=(\S+) event=(HOST_PLACE_PROPOSED|HOST_PLACE_RECEIPT|HOST_PLACE_REGISTERED) ")
KV = re.compile(r"\b([a-z_]+)=([^\s]+)")
def analyze(lines):
    proposals, receipts, registrations = {}, {}, set()
    errors = []
    for line in lines:
        m = EVENT.search(line)
        if not m:
            continue
        actor, task, mission, event = m.groups()
        d = dict(KV.findall(line[m.end():]))
        op = d.get("operation")
        try:
            uuid.UUID(op or "")
            if not op or task != op:
                raise ValueError("operation not bound to lease")
            if event == "HOST_PLACE_PROPOSED":
                if op in proposals or op in receipts or not all(d.get(k) for k in ("contract","adapter","session","world","generation","epoch","rules","mission_ref","intent_ref")):
                    raise ValueError("duplicate/incomplete proposal")
                if d["mission_ref"] != mission:
                    raise ValueError("mission reference")
                if d["contract"] == "0.1.0":
                    if d["intent_ref"] != task:
                        raise ValueError("legacy lease reference")
                elif d["contract"] == "0.2.0":
                    if d["lease_ref"] != task:
                        raise ValueError("lease reference")
                    uuid.UUID(d["org_task"])
                    if len({d["org_task"],d["intent_ref"],task,mission}) != 4:
                        raise ValueError("conflated organization/intent/lease identity")
                else:
                    raise ValueError("unsupported contract")
                for k in ("session","generation","epoch","mission_ref","intent_ref"):
                    uuid.UUID(d[k])
                if d["before_block"] != "minecraft:air" or int(d["before_item"]) < 1 or int(d["before_tick"]) < 0:
                    raise ValueError("invalid before")
                proposals[op] = (actor,task,mission,d)
            elif event == "HOST_PLACE_RECEIPT":
                if op not in proposals or op in receipts:
                    raise ValueError("missing proposal/duplicate receipt")
                a,t,mi,b = proposals[op]
                if (a,t,mi) != (actor,task,mission):
                    raise ValueError("receipt identity mismatch")
                if b["contract"] == "0.2.0" and (d.get("org_task"),d.get("intent_ref")) != (b["org_task"],b["intent_ref"]):
                    raise ValueError("receipt organization/intent mismatch")
                admission,native,effect,attribution = (d[k] for k in ("admission","native","effect","attribution"))
                if admission not in ("NOT_ADMITTED","ADMITTED") or native not in ("NOT_SUBMITTED","REJECTED","APPLIED","UNKNOWN"):
                    raise ValueError("invalid native admission")
                if admission == "NOT_ADMITTED":
                    if (native,effect,attribution) != ("NOT_SUBMITTED","NOT_OBSERVED","NONE"):
                        raise ValueError("denial claims effect")
                elif effect == "CONFIRMED":
                    if (native,attribution) != ("APPLIED","EXACT_OPERATION") or d["after_block"] != "minecraft:crafting_table" or int(d["after_item"]) != int(b["before_item"])-1 or int(d["after_tick"]) < int(b["before_tick"]):
                        raise ValueError("unverified confirmation")
                elif effect == "NO_CHANGE":
                    if native not in ("REJECTED","NOT_SUBMITTED") or attribution != "NONE" or d["after_block"] != b["before_block"] or int(d["after_item"]) != int(b["before_item"]) or int(d["after_tick"]) < int(b["before_tick"]):
                        raise ValueError("unverified no-change receipt")
                elif effect != "UNKNOWN" or attribution != "UNKNOWN":
                    raise ValueError("invalid effect/attribution")
                receipts[op] = d
            else:
                if op not in receipts or op in registrations or receipts[op]["effect"] != "CONFIRMED":
                    raise ValueError("registration without unique confirmed receipt")
                a,t,mi,b = proposals[op]
                if (a,t,mi) != (actor,task,mission) or d.get("role") != "table":
                    raise ValueError("registration identity/role mismatch")
                if b["contract"] == "0.2.0" and (d.get("org_task"),d.get("intent_ref")) != (b["org_task"],b["intent_ref"]):
                    raise ValueError("registration organization/intent mismatch")
                registrations.add(op)
        except (ValueError,KeyError,TypeError) as ex:
            errors.append(f"{event} operation={op}: {ex}")
    return {"status":"OBSERVED" if proposals else "NOT_OBSERVED",
            "proposals":len(proposals), "receipts":len(receipts),
            "effects":dict(collections.Counter(r["effect"] for r in receipts.values())),
            "registrations":len(registrations),
            "missing_receipts":sorted(set(proposals)-set(receipts)),
            "confirmed_unregistered":sorted(op for op,r in receipts.items() if r["effect"]=="CONFIRMED" and op not in registrations),
            "diagnostic_errors":errors,"c2_status":"UNTESTED"}
def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log",type=pathlib.Path)
    args=parser.parse_args()
    print(json.dumps(analyze(args.log.read_text(encoding="utf-8",errors="replace").splitlines()),indent=2))
if __name__=="__main__":
    main()
