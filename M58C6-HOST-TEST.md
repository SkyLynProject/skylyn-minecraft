# Controlled host test (after successful build)
Use disposable world, remove older jars, confirm /skylyn version reports alpha.58.10. Summon one actor and enable nutrition autonomy. At normal 20 TPS, wait until hunger <16 (about 50 seconds from full). Drop ordinary bread near actor, wait for pickup delay to expire, keep within 1.5 blocks and line of sight. Verify without designation the actor does not collect it. Example selectors:
 /skylyn auto_enable @e[type=skylyn_minecraft:actor,sort=nearest,limit=1]
 /skylyn offer_drop @e[type=skylyn_minecraft:actor,sort=nearest,limit=1] @e[type=minecraft:item,sort=nearest,limit=1,distance=..3]
 /skylyn auto_status @e[type=skylyn_minecraft:actor,sort=nearest,limit=1]
 /skylyn inventory @e[type=skylyn_minecraft:actor,sort=nearest,limit=1]
Run commands near actor and only with intended drop present. Expected: one unit transferred, subsequent use consumes one unit, hunger increases, task accepted only from observed state. Negative tests: withdraw before deficit, revoke grant, move drop out of reach, merge stack, player collects first, two actors designated same drop (second rejected), unsupported food, full inventory. No guarantee of runtime behavior before test. Capture logs and inventory/hunger before and after. Designation is operator authorization for test, not evidence of ownership.
