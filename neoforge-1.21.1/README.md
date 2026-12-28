# S01-L / 0.4.0-alpha.28 source candidate

Actual Host build and field test remain unverified. See ../docs/s01/L-EXECUTOR.zh.md for the dedicated console tick sprint procedure. Earlier version notes below are historical.

# S01-K / 0.4.0-alpha.27 source candidate

Actual Host build and field test remain unverified. See ../docs/s01/K-README.zh.md; earlier version notes below are historical.

# M67 / alpha.67.0 host candidate

See ../docs/archive/milestones/M67-STATUS.md and ../docs/archive/milestones/M67-TEST-GATE.md before using. JDK 21 and Gradle 8.12.1, NeoForge 21.1.200. Host not compiled in current environment; the following old documentation is historical.

# NeoForge 1.21.1 host — alpha.42 development
Experimental host source; the current alpha.42 changes have not been compiled or game-tested here. Plugin and loader pins are provisional.
Use Java 21 and Gradle 8.10+ (or copy wrapper files from official 1.21.1 ModDevGradle MDK).
Run `gradlew.bat runClient` after wrapper setup, or `gradle runClient`.
Creative test world with cheats:
`/summon skylyn_minecraft:actor ~2 ~ ~`
`/skylyn move @e[type=skylyn_minecraft:actor,limit=1,sort=nearest] ~8 ~ ~`
`/skylyn stop @e[type=skylyn_minecraft:actor,limit=1,sort=nearest]`
Use same-height loaded flat terrain, within 32 blocks. Operator-only experimental authority. No persistence of tasks, no obstacle routing, no general player ownership, no feedback display. Temporary vanilla zombie texture; independent entity is not a zombie or player.
Movement uses native MoveControl, not teleportation or synchronous pathfinding. Arrival uses block position. Not tested in game. Stop/reassign/unload/shutdown revoke pending intentions; already initiated movement may have residual momentum.

The alpha.26 movement snapshot is limited to an 8-block radius and line-of-sight-visible cells. A bounded, task-local voxel memory supports short detours and frontier replanning; visible vanilla hazards and hostile mobs are excluded and rechecked before movement. The hostile safety radius grows from four to six blocks at 35% health. Unknown terrain is rejected, snapshots span multiple server ticks, and native movement is unverified. Preserve your working local Gradle wrapper and build pins. See the root README for project limitations and the threat model.

Operator-only melee experiment:
`/skylyn melee @e[type=skylyn_minecraft:actor,limit=1,sort=nearest] @e[type=minecraft:zombie,limit=1,sort=nearest]`
`/skylyn melee_status @e[type=skylyn_minecraft:actor,limit=1,sort=nearest]`
The target must be a visible, living vanilla `Enemy` Mob already in native melee range and in the same dimension. This task never approaches or selects another target. It stops at eight attempts, 200 ticks, 35% Actor health, or whenever visibility/range/effect checks fail. Every other action command and `/skylyn stop` cancels it. Actor attacks use the native Mob attack method and a 2.0 base attack-damage attribute; this is unarmed and does not implement player weapons, armor, shields, equipment durability, tactical retreat, or player combat-event parity. Alpha.26 host code has not been compiled or game-tested.

Alpha.27 changes the 35% health stop into a bounded best-effort retreat request. Combat hands control to the existing 3D MoveSession, which selects from a small ring of visible, supported, non-hazard landing cells outside the current hostile danger radius. Check `/skylyn move_status <actor>` after `/skylyn melee_status` reports `LOW_HEALTH_RETREATING`. The retreat can fail if no candidate or route is available, and does not guarantee escape.

Alpha.28 keeps the accepted retreat linked to the combat result. `melee_status` changes to `LOW_HEALTH_RETREAT_ARRIVED`, `LOW_HEALTH_RETREAT_FAILED_<movement status>`, or `LOW_HEALTH_RETREAT_CANCELLED` after the movement job ends or is replaced. The live movement state remains available from `move_status`. Alpha.28 has not been compiled or game-tested.

Operator-only main-hand equipment:
`/skylyn equip_weapon @e[type=skylyn_minecraft:actor,limit=1,sort=nearest] 0`
The selected custom inventory slot must contain an item tagged as a sword or axe. This swaps with the actual Mob main-hand equipment slot; if the prior item cannot fit in the Actor inventory, the operation is rejected without committing the staged inventory. The inventory command shows the equipped item. Weapon durability, armor and shields are not yet implemented. Alpha.29 has not been compiled or game-tested.

Alpha.30 applies one durability point to a damageable main-hand item after each successful native Mob melee hit. A destroyed weapon is removed by the `ItemStack.hurtAndBreak` equipment-slot overload; the melee task then reports `WEAPON_BROKE` unless that hit defeated the target. Failed attacks do not consume durability. This does not implement player durability rules. Alpha.30 has not been compiled or game-tested.

Alpha.31 automatically fills an empty main hand from the Actor inventory when explicit melee begins and after an equipped weapon breaks. It prefers the greatest remaining durability, then swords, then the lower slot. A running status includes the replacement count; exhausting replacements returns `WEAPON_BROKE_NO_REPLACEMENT`. The manual swap also now frees the selected staged slot before trying to return the old main-hand item. No attack-damage or enchantment comparison is performed. Alpha.31 has not been compiled or game-tested.

Alpha.32 adds `/skylyn equip_armor <actor> <slot>`. It resolves the stack's native equipment slot, admits only humanoid head/chest/legs/feet slots, applies the stack-sensitive `canEquip` check, and commits a staged swap only when the old armor fits back into private inventory. Inventory diagnostics include every managed equipment slot. Managed equipment is marked for guaranteed death drop, including restored non-empty slots after entity load. Automatic armor selection, repair, shields and off-hand items remain absent. Alpha.32 has not been compiled or game-tested.

Alpha.33 fills empty humanoid armor slots from valid private-inventory candidates when explicit melee begins and on each selected combat update. It never replaces occupied armor. Per-slot selection prefers remaining durability and then the lower inventory slot. `melee_status` exposes weapon replacement count, automatic armor equip count and current missing armor slots. Protection value and enchantments are not ranked. Alpha.33 has not been compiled or game-tested.

Alpha.34 adds `/skylyn equip_shield <actor> <slot>` for a transactional private-inventory to native-OFFHAND swap. Candidates must be `ShieldItem` instances, resolve to OFFHAND and pass `canEquip`; the previous off-hand item must fit back into the staged inventory. Inventory diagnostics and guaranteed death-drop restoration now include OFFHAND. Equipping does not activate blocking. Alpha.34 has not been compiled or game-tested.

Alpha.35 raises an equipped off-hand `ShieldItem` during the interval between bounded melee attacks, faces the assigned target, and releases item use before attacking, retreating or ending the task. `melee_status` distinguishes READY, RAISING and native BLOCKING states and counts accepted guard starts. Native item-use events may prevent guard admission. Blocking outcome and shield durability remain engine-owned and unobserved by CombatSession. Alpha.35 has not been compiled or game-tested.

Alpha.36 fills an empty OFFHAND from valid private-inventory `ShieldItem` candidates when explicit melee begins and on each selected combat update. It never replaces a non-empty off hand. Selection prefers remaining durability and then the lower inventory slot. `melee_status` includes automatic shield equip count. Shield disablement, enchantment value and cross-Actor reservation are not modeled. Alpha.36 has not been compiled or game-tested.

Alpha.37 accumulates observed health loss during each explicit melee job. Reaching 25% of maximum health requests the existing retreat before the 35% absolute-health threshold is reached; low health wins when both apply. Retreat lifecycle statuses retain either `LOW_HEALTH` or `DAMAGE_BUDGET` as their reason. Active status includes cumulative damage and observation count. Sampling occurs only when that Actor receives its combat update and does not attribute damage. Alpha.37 has not been compiled or game-tested.

Alpha.38 permits at most two short approaches when the already-admitted target leaves melee range, provided that target remains visible and within eight blocks. Approach planning chooses an adjacent valid standing cell and excludes only the assigned target UUID from movement threat avoidance; all other visible enemies remain hazards. Health and cumulative-damage retreat checks remain active and take priority. `melee_status` exposes `MELEE` or `PURSUING`, pursuit count and live movement state. The initial command still requires an in-range target, there is no automatic target acquisition, and the fixed approach destination does not continuously follow a moving entity. Alpha.38 has not been compiled or game-tested.

Alpha.39 observes combined target health and absorption immediately around each native melee call. Positive net loss accumulates as `damage_dealt`; two consecutive engine-success results with no net loss request the existing retreat under reason `NO_PROGRESS`. Active status adds attempt count, observed-damage hit count and consecutive no-progress count. Target death and native `NO_DAMAGE` retain priority, and native-success hits keep the existing manual durability behavior. This net observation cannot attribute changes made by mod callbacks during the same call. Alpha.39 has not been compiled or game-tested.

Alpha.40 requests retreat under reason `UNFAVORABLE_EXCHANGE` after at least two positive-damage observations when cumulative Actor loss is at least 15% of maximum health and exceeds observed target damage by a factor greater than 1.5. Low-health and 25% cumulative-damage withdrawals remain higher-priority hard limits. `melee_status` exposes the current exchange ratio. Actor loss is not attributed to the assigned target, and neither Actor healing nor target healing reverses cumulative task evidence. Alpha.40 has not been compiled or game-tested.

Alpha.41 rejects melee admission when another living `Enemy` is visible within eight blocks after excluding the explicit target UUID. During combat, a newly observed additional enemy requests `MULTIPLE_THREATS` retreat; more than 32 nearby non-target candidates fails closed as `THREAT_DENSITY`. Hard health withdrawals retain priority, and active status includes the last count and saturation flag. This uses line of sight without a view cone, does not model projectiles or hidden enemies, and does not switch targets. Alpha.41 has not been compiled or game-tested.

Alpha.42 rejects melee admission for a visible, non-self-owned `Projectile` within eight blocks whose nontrivial velocity points generally toward the Actor. Active combat requests `PROJECTILE_THREAT` retreat, while more than 32 nearby candidates fails closed as `PROJECTILE_DENSITY`. Status includes the latest count and saturation flag. This is not collision prediction or shooter attribution, and retreat destinations do not account for projectile trajectory. Alpha.42 has not been compiled or game-tested.
