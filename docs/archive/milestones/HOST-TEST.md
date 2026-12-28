# Controlled host test
1. Install JDK 21 and Gradle 8.12.1. From extracted root run `powershell -ExecutionPolicy Bypass -File .\\build-host.ps1`. First build requires network access to Gradle/NeoForge repositories.
2. If build fails, preserve full console output; do not install an older JAR as a substitute.
3. On a separate Minecraft 1.21.1 / NeoForge 21.1.200 instance, remove older SkyLyn jars and install the newly built mod jar from neoforge-1.21.1/build/libs. Record SHA256 and debug.log.
4. Create disposable creative world with cheats. Run `/skylyn version`, expect M58b3. Summon `/summon skylyn_minecraft:actor ~ ~ ~`. Verify no autonomous mutation.
5. Run `/skylyn observe_block @e[type=skylyn_minecraft:actor,limit=1,sort=nearest] X Y Z` on a visible nearby block, then an occluded/distant block. Expect acceptance only for visible target within reach.
6. Before mining experiments verify no-grant rejection, human-touched cell rejection and grant revocation. Use only disposable terrain, never a real player build. Stop if any unexpected change occurs. Capture commands, coordinates, logs and actual before/after states.
