# M1 experimental host
Uncompiled NeoForge 1.21.1 project. Network DNS unavailable in development sandbox; plugin and loader pins are provisional.
Use Java 21 and Gradle 8.10+ (or copy wrapper files from official 1.21.1 ModDevGradle MDK).
Run `gradlew.bat runClient` after wrapper setup, or `gradle runClient`.
Creative flat test world with cheats:
`/summon skylyn_minecraft:actor ~2 ~ ~`
`/skylyn move @e[type=skylyn_minecraft:actor,limit=1,sort=nearest] ~8 ~ ~`
`/skylyn stop @e[type=skylyn_minecraft:actor,limit=1,sort=nearest]`
Use same-height loaded flat terrain, within 32 blocks. Operator-only experimental authority. No persistence of tasks, no obstacle routing, no general player ownership, no feedback display. Temporary vanilla zombie texture; independent entity is not a zombie or player.
Movement uses native MoveControl, not teleportation or synchronous pathfinding. Arrival uses block position. Not tested in game. Stop/reassign/unload/shutdown revoke pending intentions; already initiated movement may have residual momentum.
