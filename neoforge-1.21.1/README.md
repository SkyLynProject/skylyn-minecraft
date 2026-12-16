# M1 experimental host (NeoForge 1.21.1)
Builds and loads on a test server as of 2026-12-16. Java 21 + Gradle 8.10.2 wrapper bundled.
Build: `./gradlew build`  |  Run client: `./gradlew runClient`  |  Run server: `./gradlew runServer`.
Network note: the system proxy blocks maven.neoforged.net by hostname; a local bridge rewrites the CONNECT target to the CDN IP. Start it with `..\tools\run-test-env.ps1` (see `..\tools\README-test-env.md`) before a first build. JDK/proxy paths are pinned in gradle.properties for this machine.
Verified: BUILD SUCCESSFUL and mod loaded in server Mod List (Minecraft 1.21.1 / NeoForge 21.1.200). See `..\TEST-RESULT-1.21.1.txt`.
Creative flat test world with cheats:
`/summon skylyn_minecraft:actor ~2 ~ ~`
`/skylyn move @e[type=skylyn_minecraft:actor,limit=1,sort=nearest] ~8 ~ ~`
`/skylyn stop @e[type=skylyn_minecraft:actor,limit=1,sort=nearest]`
Use same-height loaded flat terrain, within 32 blocks. Operator-only experimental authority. No persistence of tasks, no obstacle routing, no general player ownership, no feedback display. Temporary vanilla zombie texture; independent entity is not a zombie or player.
Movement uses native MoveControl, not teleportation or synchronous pathfinding. Arrival uses block position. Not tested in game. Stop/reassign/unload/shutdown revoke pending intentions; already initiated movement may have residual momentum.
