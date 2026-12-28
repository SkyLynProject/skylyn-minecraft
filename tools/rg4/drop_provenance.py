"""RG4-A-R1F drop provenance ledger. Pure Python, no I/O.

Three quantities are kept separate:
  * observed item-entity quantity (BREAK drop count, pickup source counts);
  * source-credited quantity, preserved per ORIGINAL BREAK origin batch
    (never rewritten to a merged receiver UUID, and transferred by a
    DROP_MERGE only when the donor stack is fully transferred);
  * inventory-confirmed quantity (pickup debit/credit and destination gain).

Conservative partial-pickup rule: when an entity contains multiple origin
batches, or credited units coexist with an unexplained quantity increase, a
partial pickup cannot prove which origin supplied the picked units. Such a
pickup confirms inventory only (source UNKNOWN), and remaining provenance is
retired rather than credited to a possibly wrong origin. Only a complete
pickup (count == entity total) attributes every remaining batch exactly.
An unexplained quantity increase never becomes a source; an unexplained
decrease retires all provenance for the affected entity.
"""

def _int(v):
    return type(v) is int and v >= 0


class DropLedger:
    def __init__(self):
        self.entities = {}
        self.pickups = []
        self.merges = []
        self.incidents = []

    def _sync(self, ent):
        ent["credited_remaining"] = sum(ent["batches"].values())

    def _total(self, ent):
        return sum(ent["batches"].values()) + ent["unknown_remaining"]

    def register_drop(self, drop_id, item, count, tick, line=None, meta=None):
        if not isinstance(drop_id, str) or not drop_id:
            return False, "invalid fresh drop id"
        if drop_id in self.entities:
            return False, "duplicate fresh drop id"
        if not isinstance(item, str) or not _int(count) or count <= 0:
            return False, "invalid fresh drop count/item"
        self.entities[drop_id] = {
            "drop_id": drop_id, "item": item, "components": None, "spawned": count,
            "batches": {drop_id: count}, "credited_remaining": count,
            "unknown_remaining": 0, "observed_remaining": count, "depleted": False,
            "pickups": 0, "tick": tick, "line": line, "meta": dict(meta or {}),
        }
        return True, ""

    def merge(self, event):
        """Apply an explicit DROP_MERGE observation (full donor transfer only).

        Expected keys: source, target, item, moved, source_before, source_after,
        target_before, target_after, tick; optional source_item, target_item,
        source_components, target_components, components, line.
        A donor that is not exhausted (source_after != 0) is rejected because
        the moved subset of its origin batches cannot be proven.
        """
        def reject(reason):
            row = {"status": "REJECTED", "reason": reason, "tick": event.get("tick"), "line": event.get("line"), "source": event.get("source"), "target": event.get("target")}
            self.incidents.append({"kind": "merge_rejected", **row})
            return row
        for k in ("source", "target"):
            if not isinstance(event.get(k), str) or event.get(k) not in self.entities:
                return reject("unknown merge " + k)
        src = self.entities[event["source"]]; dst = self.entities[event["target"]]
        if src["drop_id"] == dst["drop_id"]:
            return reject("merge source and target identical")
        if src["depleted"] or dst["depleted"]:
            return reject("merge references depleted entity")
        if src["item"] != dst["item"]:
            return reject("merge item mismatch")
        if event.get("source_item", src["item"]) != src["item"] or event.get("target_item", dst["item"]) != dst["item"]:
            return reject("merge declared item mismatch")
        sc = event.get("source_components"); tc = event.get("target_components")
        if sc != tc:
            return reject("merge component mismatch")
        if sc is not None and (src["components"] is not None and src["components"] != sc or dst["components"] is not None and dst["components"] != sc):
            return reject("merge component identity mismatch")
        item = event.get("item")
        if item is not None and item != src["item"]:
            return reject("merge event item mismatch")
        moved = event.get("moved"); sb = event.get("source_before"); sa = event.get("source_after")
        tb = event.get("target_before"); ta = event.get("target_after")
        if not all(_int(v) for v in (moved, sb, sa, tb, ta)) or moved <= 0:
            return reject("invalid merge quantities")
        if sb != self._total(src) or tb != self._total(dst):
            return reject("merge pre-state does not match tracked entity quantity")
        if sb - sa != moved or ta - tb != moved:
            return reject("merge quantity does not reconcile")
        if sa != 0:
            return reject("partial merge donor not exhausted; provenance ambiguous")
        # Full donor transfer: every original origin batch keeps its identity.
        credited = dict(src["batches"])
        unknown = src["unknown_remaining"]
        for origin, qty in credited.items():
            dst["batches"][origin] = dst["batches"].get(origin, 0) + qty
        dst["unknown_remaining"] += unknown
        dst["observed_remaining"] = ta
        src["batches"] = {}; src["unknown_remaining"] = 0; src["credited_remaining"] = 0
        src["observed_remaining"] = 0; src["depleted"] = True
        self._sync(dst); self._sync(src)
        if self._total(src) != 0 or self._total(dst) != ta:
            return reject("merge ledger inconsistency")
        row = {"status": "ACCEPTED", "tick": event.get("tick"), "line": event.get("line"), "source": src["drop_id"], "target": dst["drop_id"], "item": src["item"], "moved": moved, "source_before": sb, "source_after": sa, "target_before": tb, "target_after": ta, "credited_origins": credited, "unknown_moved": unknown}
        self.merges.append(row)
        return row

    def pickup(self, drop_id, item, count, source_before, source_after, destination_before, destination_after, tick, line=None):
        """Record one pickup and evaluate conservative source vs inventory credit."""
        def finish(status, reasons, **extra):
            row = {"drop_id": drop_id, "item": item, "count": count if _int(count) else None, "tick": tick, "line": line, "status": status, "reasons": list(reasons), "source_credit": extra.pop("source_credit", 0), "source_unknown": extra.pop("source_unknown", 0), "confirmed_by_origin": extra.pop("confirmed_by_origin", {}), "inventory_credit": extra.pop("inventory_credit", 0), "inventory_confirmed": status != "REJECTED", "source_before": source_before, "source_after": source_after, "destination_before": destination_before, "destination_after": destination_after, **extra}
            self.pickups.append(row)
            if status == "REJECTED":
                self.incidents.append({"kind": "pickup_rejected", "drop_id": drop_id, "item": item, "tick": tick, "line": line, "reasons": list(reasons)})
            return row
        ent = self.entities.get(drop_id)
        if ent is None:
            return finish("REJECTED", ["unknown drop entity"])
        if item != ent["item"]:
            return finish("REJECTED", ["pickup item mismatch"])
        if ent["depleted"]:
            return finish("REJECTED", ["repeated consumption of depleted drop entity"])
        if not all(_int(v) for v in (count, source_before, source_after, destination_before, destination_after)) or count <= 0:
            return finish("REJECTED", ["invalid pickup counts"])
        if source_before - source_after != count:
            return finish("REJECTED", ["pickup source debit mismatch"])
        if destination_after - destination_before != count:
            return finish("REJECTED", ["pickup destination credit mismatch"])
        if source_after > source_before:
            return finish("REJECTED", ["pickup source increased"])
        increase = 0; decrease = 0
        if source_before > ent["observed_remaining"]:
            increase = source_before - ent["observed_remaining"]
            ent["unknown_remaining"] += increase
            self.incidents.append({"kind": "quantity_increase_unattributed", "drop_id": drop_id, "item": item, "tick": tick, "line": line, "previous_observed": ent["observed_remaining"], "observed_before": source_before, "increase": increase, "credited_remaining": ent["credited_remaining"], "unknown_remaining": ent["unknown_remaining"]})
        elif source_before < ent["observed_remaining"]:
            decrease = ent["observed_remaining"] - source_before
            # An unexplained disappearance cannot be assigned to a specific origin.
            ent["batches"] = {}; ent["unknown_remaining"] = source_before; self._sync(ent)
            self.incidents.append({"kind": "quantity_decrease_unattributed", "drop_id": drop_id, "item": item, "tick": tick, "line": line, "previous_observed": ent["observed_remaining"], "observed_before": source_before, "decrease": decrease, "retired_all_provenance": True})
        if self._total(ent) != source_before:
            return finish("REJECTED", ["entity quantity evolution does not reconcile"])
        T = source_before; n = count
        origins = {o: c for o, c in ent["batches"].items() if c > 0}
        unknown_remaining = ent["unknown_remaining"]
        confirmed = {}
        if n == T:
            # Complete pickup: every remaining origin batch is fully consumed.
            confirmed = dict(origins)
            new_batches = {}; new_unknown = 0
        elif len(origins) == 1:
            origin, b = next(iter(origins.items()))
            g = max(0, n - unknown_remaining)
            if g > 0: confirmed[origin] = g
            remaining_origin = max(0, b - n)
            new_batches = {origin: remaining_origin} if remaining_origin > 0 else {}
            new_unknown = (T - n) - remaining_origin
        else:
            # Mixed/multiple origins (or no provenance) + partial pickup: provenance is ambiguous.
            new_batches = {}; new_unknown = T - n
        if new_unknown < 0:
            return finish("REJECTED", ["conservative provenance reconciliation failed"])
        source_credit = sum(confirmed.values())
        source_unknown = n - source_credit
        ent["batches"] = new_batches; ent["unknown_remaining"] = new_unknown; self._sync(ent)
        ent["observed_remaining"] = source_after; ent["pickups"] += 1
        if source_after == 0: ent["depleted"] = True
        if self._total(ent) != source_after:
            return finish("REJECTED", ["post-pickup entity quantity mismatch"])
        status = "PARTIAL_UNKNOWN" if source_unknown > 0 else "CONFIRMED"
        return finish(status, [], source_credit=source_credit, source_unknown=source_unknown, confirmed_by_origin=confirmed, inventory_credit=n, quantity_increase_unattributed=increase, quantity_decrease_unattributed=decrease)

    def snapshot(self):
        return {"entities": [dict(v, batches=dict(v["batches"]), meta=dict(v["meta"])) for v in self.entities.values()], "pickups": [dict(v, confirmed_by_origin=dict(v["confirmed_by_origin"])) for v in self.pickups], "merges": [dict(v) for v in self.merges], "incidents": [dict(v) for v in self.incidents]}
