#!/usr/bin/env python3
"""Diagnostic-only audit of reported mission/duty continuity; never an autonomy gate."""
import argparse
import collections
import json
import pathlib
import re
from ar4_collective_audit import WORK


def field(tail, name):
    m = re.search(r'(?:^|\s)' + re.escape(name) + r'=(\S+)', tail)
    return m[1] if m else None


def audit(lines):
    assignments, bindings, closes, recovery = {}, {}, {}, {}
    events, issues = collections.Counter(), collections.Counter()
    actors = collections.defaultdict(list)
    conflicts = collections.defaultdict(set)
    raw_effects = 0
    for line in lines:
        raw_effects += 'SKYLYN_EFFECT ' in line
        match = WORK.search(line)
        if not match:
            continue
        tick, actor, _, _, event, _, tail = match.groups()
        tick = int(tick)
        if event not in {'MISSION_ASSIGNED', 'L2_WORK_DUTY_BOUND', 'L2_WORK_BATCH_CLOSED', 'L3_DUTY_RECOVERY_PENDING'}:
            continue
        events[event] += 1
        mid = field(tail, {'MISSION_ASSIGNED':'id', 'L3_DUTY_RECOVERY_PENDING':'closed_mission'}.get(event, 'mission_ref'))
        if not mid or mid == 'none':
            issues['missing_mission_identity'] += 1
            continue
        if event == 'MISSION_ASSIGNED':
            store, row = assignments, (actor, tick, field(tail, 'goal'), field(tail, 'group'))
        else:
            duty, order = field(tail, 'duty'), field(tail, 'order')
            if not duty or not order:
                issues['missing_duty_or_order'] += 1
                continue
            if event == 'L2_WORK_DUTY_BOUND':
                store, row = bindings, (actor, tick, duty, order, field(tail, 'goal'))
            elif event == 'L2_WORK_BATCH_CLOSED':
                store, row = closes, (actor, tick, duty, order, field(tail, 'state'), field(tail, 'continuation'))
            else:
                store, row = recovery, (actor, tick, duty, order)
        if mid in store:
            issues['duplicate_' + event] += 1
            if store[mid] != row:
                issues['conflicting_' + event] += 1
                conflicts[event].add(mid)
            continue
        store[mid] = row
    # A conflicting identity cannot support a lifecycle conclusion. Exact
    # duplicate records are counted separately but do not create new work.
    for event, store in [('MISSION_ASSIGNED', assignments), ('L2_WORK_DUTY_BOUND', bindings),
                         ('L2_WORK_BATCH_CLOSED', closes), ('L3_DUTY_RECOVERY_PENDING', recovery)]:
        for mid in conflicts[event]:
            store.pop(mid, None)
    valid = {}
    for mid, bound in bindings.items():
        a = assignments.get(mid)
        if a is None or a[:2] != bound[:2] or a[2] != bound[4]:
            issues['unmatched_binding'] += 1
        else:
            valid[mid] = bound
    for mid, row in assignments.items():
        actors[row[0]].append((row[1], mid, row[2], row[3]))
    totals = collections.Counter()
    per_actor = {}
    for actor, rows in actors.items():
        # Stable input order resolves ties in the same tick; ambiguous transitions
        # are excluded rather than guessed from UUID ordering.
        rows.sort(key=lambda r: r[0])
        c = collections.Counter(assignments=len(rows), bound=sum(r[1] in valid for r in rows))
        for prev, cur in zip(rows, rows[1:]):
            if prev[0] == cur[0] or prev[3] != cur[3] or not prev[3]:
                c['unclassified_transitions'] += 1
                continue
            if prev[2] and cur[2]:
                c['goal_transitions'] += 1
                c['goal_changes'] += prev[2] != cur[2]
            p, q = valid.get(prev[1]), valid.get(cur[1])
            if not p or not q:
                c['unbound_transitions'] += 1
                continue
            c['duty_transitions'] += 1
            if p[2] != q[2]:
                c['duty_changes'] += 1
                continue
            if p[3:] != q[3:]:
                issues['duty_identity_changed_order_or_goal'] += 1
                continue
            closed = closes.get(prev[1])
            if not closed or closed[0] != actor or closed[2:4] != p[2:4] or not prev[0] <= closed[1] <= cur[0] or closed[5] != 'true':
                c['unverified_same_duty_transition'] += 1
                continue
            if closed[4] == 'ACCEPTED':
                c['reported_completed_batch_continuation'] += 1
            elif closed[4] == 'PAUSED':
                r = recovery.get(prev[1])
                if r and r[0] == actor and r[2:4] == p[2:4] and closed[1] <= r[1] <= cur[0]:
                    c['reported_recovery_continuation'] += 1
                else:
                    c['unverified_same_duty_transition'] += 1
            else:
                c['unverified_same_duty_transition'] += 1
        totals.update(c)
        per_actor[actor] = dict(c)
    return {'status':'DIAGNOSTIC_ONLY', 'autonomy_pass':None, 'events':dict(events),
            'counts':dict(totals), 'actors':per_actor, 'issues':dict(issues),
            'binding_coverage':len(valid)/len(assignments) if assignments else None,
            'raw_effect_rows':raw_effects,
            'duty_change_rate':totals['duty_changes']/totals['duty_transitions'] if totals['duty_transitions'] else None,
            'goal_change_rate':totals['goal_changes']/totals['goal_transitions'] if totals['goal_transitions'] else None,
            'limitations':'Reported lifecycle only. A duty identity change is not necessarily a change of work type. No proof of action, productive time, or authorization. Missing or unbound data is not a failed duty; compare coverage and inspect raw effects. Audit one uninterrupted world/run per file.'}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('log', type=pathlib.Path)
    args = p.parse_args()
    with args.log.open(encoding='utf-8', errors='replace') as f:
        print(json.dumps(audit(f), ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
