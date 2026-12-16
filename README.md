# SkyLyn Minecraft M1 experimental host
Java 17 shared core; Java 21 NeoForge 1.21.1; Forge 1.20.1 reserved.
Core: `powershell -ExecutionPolicy Bypass -File .\test-core.ps1`.
Host: see neoforge-1.21.1/README.md. Separate Gradle build; no wrapper bundled.
M1 adds immutable movement targets, operator move/stop commands, server lifecycle wiring, native MoveControl and provisional client renderer.
Core tests passed; host build and gameplay unverified due to unavailable DNS. No installable JAR.
TaskLedger remains independent; host uses minimal in-memory assignment map, not full L2. No complete L0/L1, evidence ledger, pathfinding, player-like inventory, or persistence.
No claim of SkyLyn v1.0 conformance. Gateway budget soft; workers cooperate on shutdown; old computations cannot submit after revocation.
