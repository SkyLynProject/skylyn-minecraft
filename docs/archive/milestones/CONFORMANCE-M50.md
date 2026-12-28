# M50 scoped conformance review
Reference: SkyLyn v1.0 INVARIANTS.md, CONTRACTS.md, CONFORMANCE.md.
C0: partial mapping — L0 advisors, L1 StrategicGoal/StrategySession, L2 TeamLedger/TeamSession, L3 sessions, L4 native calls. Operator commands are authority entry points. No unified global ownership ledger.
C1: 29 Core smoke programs PASS; OutcomeSmoke tests reserved delivery, duplicate and late rejection. This is not all C1 scenarios.
C2: UNTESTED; host build BLOCKED locally (Gradle and Minecraft dependencies absent).
E1/E2: UNTESTED.
Findings:
- TASK-01/ASYNC-02: bounded outcome cache could evict unread L1 results. Replaced with reserved mailbox for tracked tasks; Core regression PASS, host integration UNTESTED.
- ACTOR-02/AUTH-04: scattered direct-task stop lists. Centralized stopTasks; host integration UNTESTED; not a global arbiter.
- TASK-03/RES-03: unavailable member now pauses linked goal instead of treating loss as strategic revocation. Host UNTESTED.
- Build defect: duplicate dy local in MoveSession.assignApproach; fixed. Distance locals use double. Full host build remains BLOCKED.
- AUTH-02/03/05: operator-only experimental scope, no fine-grained ownership/observation policy; partial implementation.
- ACTOR-03: passive guard only; no active defense.
- EFFECT-01/02: observed arrival and damage are limited evidence; no general causal attribution.
- Persistence, comprehensive lifecycle, multi-Actor coordination and comparative evaluation incomplete.
No claim of full SkyLyn conformance.
