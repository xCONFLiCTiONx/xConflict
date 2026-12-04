package com.xconflict.game.engine

import com.xconflict.game.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.*
import kotlin.random.Random

class GameEngine(private val saveManager: SaveManager) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(GameState())
    val state: StateFlow<GameState> = _state.asStateFlow()

    private var simJob: Job? = null
    private var pendingWarpSite: WarpSite? = null
    private var tickCounter = 0L
    private var lastAutoSaveMs = System.currentTimeMillis()
    private var droneAttackTimer = 0f

    init {
        val loaded = saveManager.load()
        val initial = loaded ?: GameState()
        val hydrated = hydrateShipAndSystem(initial, warpToBeltOnFreshStart = (loaded == null))
        _state.value = processOfflineProgress(hydrated)
        startLoop()
    }

    private fun hydrateShipAndSystem(base: GameState, warpToBeltOnFreshStart: Boolean): GameState {
        val ship = base.activeShip
        val fitting = base.shipFittings[ship.id] ?: ship.defaultModules
        val modules = fitting.mapIndexed { idx, modId -> FittedModuleState(idx, modId) }
        val shieldBonus = 1f + ((base.skillLevels[SkillType.SHIELD_OPS] ?: 1) - 1) * 0.08f
        val armorBonus = 1f + ((base.skillLevels[SkillType.ARMOR_OPS] ?: 1) - 1) * 0.08f
        val capBonus = 1f + ((base.skillLevels[SkillType.CAPACITOR] ?: 1) - 1) * 0.08f
        val sites = generateSitesForSystem(base.currentSystem, base.conqueredSystems[base.currentSystemId])

        // Start in Asteroid Belt 1 on fresh launch so the player immediately sees 3D space, asteroids, and mining!
        val startSite = if (warpToBeltOnFreshStart) {
            sites.firstOrNull { it.type == WarpSiteType.ASTEROID_BELT } ?: sites.first()
        } else {
            sites.firstOrNull { it.type == WarpSiteType.ASTEROID_BELT }
                ?: sites.firstOrNull { it.type == WarpSiteType.STATION }
                ?: sites.first()
        }
        val entities = generateEntitiesForSite(base.currentSystem, startSite, base.conqueredSystems[base.currentSystemId])

        return base.copy(
            modules = modules,
            maxShield = ship.maxShield * shieldBonus,
            shield = ship.maxShield * shieldBonus,
            maxArmor = ship.maxArmor * armorBonus,
            armor = ship.maxArmor * armorBonus,
            maxHull = ship.maxHull,
            hull = ship.maxHull,
            maxCapacitor = ship.maxCap * capBonus,
            capacitor = ship.maxCap * capBonus,
            warpSites = sites,
            currentSiteId = startSite.id,
            currentSiteName = startSite.name,
            entities = entities,
            flightMode = FlightMode.IDLE,
            logs = listOf(
                CombatLogEntry(
                    System.currentTimeMillis(),
                    "Welcome to xConflict. Arrived at ${startSite.name} (${base.currentSystem.name} ${formatSec(base.currentSystem.security)}).",
                    0xFFFAAD3F
                )
            )
        )
    }

    private fun processOfflineProgress(state: GameState): GameState {
        val now = System.currentTimeMillis()
        var s = state

        // 1. Offline skill training
        s.activeTraining?.let { tr ->
            if (now >= tr.endsAtMs) {
                val newSkills = s.skillLevels.toMutableMap()
                newSkills[tr.skill] = tr.targetLevel
                s = s.copy(
                    skillLevels = newSkills,
                    activeTraining = null,
                    logs = appendLog(s.logs, "Skill completed offline: ${tr.skill.displayName} Lv ${tr.targetLevel}!", 0xFF22C55E)
                )
            }
        }

        // 2. Offline moon extraction
        val moonSkill = (s.skillLevels[SkillType.MOON_HARVESTING] ?: 1)
        val updatedExtractors = s.moonExtractors.mapValues { (_, ex) ->
            val elapsedSec = ((now - ex.lastTickMs) / 1000L).coerceIn(0L, 86_400L)
            val ratePerMin = (2.2 * ex.richness * (1.0 + (ex.level - 1) * 0.45) * (1.0 + (moonSkill - 1) * 0.12))
            val gained = ((elapsedSec / 60.0) * ratePerMin).toInt()
            if (gained > 0) {
                ex.copy(
                    storedUnits = (ex.storedUnits + gained).coerceAtMost(ex.maxStorageUnits),
                    lastTickMs = now
                )
            } else ex
        }
        s = s.copy(moonExtractors = updatedExtractors)

        // 3. Offline sovereignty tax
        val sovSkill = (s.skillLevels[SkillType.SOVEREIGNTY] ?: 1)
        var taxGained = 0L
        val updatedSov = s.conqueredSystems.mapValues { (_, cs) ->
            val elapsedMin = ((now - cs.lastTaxMs) / 60_000L).coerceIn(0L, 1_440L)
            if (elapsedMin > 0L) {
                val baseTaxPerMin = 420L + cs.oreUpgradeLevel * 240L + cs.anomalyUpgradeLevel * 320L + (if (cs.hasOutpost) 350L else 0L)
                val earned = (baseTaxPerMin * elapsedMin * (1.0 + (sovSkill - 1) * 0.15)).toLong()
                taxGained += earned
                cs.copy(lastTaxMs = now)
            } else cs
        }
        if (taxGained > 0L) {
            s = s.copy(
                credits = s.credits + taxGained,
                conqueredSystems = updatedSov,
                wealth = s.wealth.copy(
                    lifetimeConquestCr = s.wealth.lifetimeConquestCr + taxGained,
                    sessionEarnedCr = s.wealth.sessionEarnedCr + taxGained
                ),
                logs = appendLog(s.logs, "Sovereignty taxes collected: +${formatCr(taxGained)}", 0xFFFAAD3F)
            )
        }

        return s
    }

    fun startLoop() {
        if (simJob?.isActive == true) return
        simJob = scope.launch {
            var lastTime = System.currentTimeMillis()
            while (isActive) {
                delay(100L) // 10 Hz battery-friendly simulation tick
                val now = System.currentTimeMillis()
                val dt = ((now - lastTime) / 1000f).coerceIn(0.01f, 0.25f)
                lastTime = now
                tick(dt, now)
            }
        }
    }

    fun pauseAndSave() {
        saveManager.save(_state.value)
    }

    fun shutdown() {
        saveManager.save(_state.value)
        simJob?.cancel()
        scope.cancel()
    }

    private fun tick(dt: Float, now: Long) {
        tickCounter++
        _state.update { current ->
            var s = current

            // Passive timers every ~5 seconds
            if (tickCounter % 50L == 0L) {
                s = processOfflineProgress(s)
            }

            // Periodic autosave every 20 seconds
            if (now - lastAutoSaveMs > 20_000L) {
                lastAutoSaveMs = now
                saveManager.save(s)
            }

            // Decay scan wave
            if (s.scanWaveProgress >= 0f) {
                val nextScan = s.scanWaveProgress + dt * 0.42f
                s = if (nextScan >= 1f) {
                    revealHiddenStashes(s).copy(scanWaveProgress = -1f)
                } else {
                    s.copy(scanWaveProgress = nextScan)
                }
            }

            // Decay VFX
            val nextBeams = s.beams.mapNotNull { b ->
                val rem = b.ttl - dt
                if (rem <= 0f) null else b.copy(ttl = rem)
            }
            val nextExplosions = s.explosions.mapNotNull { ex ->
                val age = ex.age + dt
                if (age >= ex.maxAge) null else ex.copy(age = age)
            }
            s = s.copy(beams = nextBeams, explosions = nextExplosions)

            if (s.flightMode == FlightMode.DOCKED) return@update s

            // Warp progression
            if (s.flightMode == FlightMode.WARPING) {
                val warpStep = dt * (0.28f + s.activeShip.warpSpeedAu * 0.04f)
                val nextProg = s.warpProgress + warpStep
                if (nextProg >= 1f) {
                    val dest = pendingWarpSite
                    pendingWarpSite = null
                    return@update arriveAtSite(s, dest)
                }
                return@update s.copy(warpProgress = nextProg, shipSpeedMs = 9999f)
            }

            // Capacitor recharge (EVE peak-recharge curve around 25-30% cap)
            val capFrac = (s.capacitor / s.maxCapacitor).coerceIn(0f, 1f)
            val capRechargeRate = (s.maxCapacitor / s.activeShip.capRechargeSec) * (2.5f * sqrt(capFrac.coerceAtLeast(0.04f)) * (1f - capFrac * 0.65f) + 0.35f)
            var nextCap = (s.capacitor + capRechargeRate * dt).coerceAtMost(s.maxCapacitor)

            // Passive shield regeneration
            val shieldRegen = s.maxShield * 0.008f * dt
            var nextShield = (s.shield + shieldRegen).coerceAtMost(s.maxShield)
            var nextArmor = s.armor
            var nextHull = s.hull

            // Check afterburner boost
            val abActive = s.modules.any { m ->
                m.active && GameCatalog.moduleById[m.moduleId]?.category == ModuleCategory.AFTERBURNER
            }
            val maxSpeed = s.activeShip.maxSpeedMs * (if (abActive) 1.75f else 1f)

            // Ship movement (approach / orbit / keep at range)
            var shipX = s.shipX
            var shipY = s.shipY
            var shipZ = s.shipZ
            var shipYaw = s.shipYaw
            var shipSpeed = s.shipSpeedMs
            val target = s.entities.firstOrNull { it.id == s.selectedEntityId }
                ?: s.entities.firstOrNull { it.id in s.lockedEntityIds }

            when (s.flightMode) {
                FlightMode.APPROACH -> {
                    if (target != null) {
                        val dx = target.x - shipX
                        val dz = target.z - shipZ
                        val dist = hypot(dx, dz).coerceAtLeast(0.01f)
                        val desiredStop = target.radius + 1.8f
                        if (dist > desiredStop) {
                            shipYaw = atan2(dx, dz)
                            shipSpeed = lerp(shipSpeed, maxSpeed, dt * 2.5f)
                            val move = (shipSpeed / 100f) * dt
                            shipX += (dx / dist) * move
                            shipZ += (dz / dist) * move
                        } else {
                            shipSpeed = lerp(shipSpeed, 0f, dt * 3f)
                        }
                    } else {
                        shipSpeed = lerp(shipSpeed, 0f, dt * 2f)
                    }
                }
                FlightMode.ORBIT -> {
                    if (target != null) {
                        val dx = shipX - target.x
                        val dz = shipZ - target.z
                        val dist = hypot(dx, dz).coerceAtLeast(0.1f)
                        val desiredOrbit = (s.settings.orbitRangeKm * 0.65f).coerceAtLeast(target.radius + 2.8f)
                        val radialErr = (desiredOrbit - dist).coerceIn(-3f, 3f)
                        val tx = -dz / dist
                        val tz = dx / dist
                        val rx = dx / dist
                        val rz = dz / dist
                        val vx = tx + rx * (radialErr * 0.35f)
                        val vz = tz + rz * (radialErr * 0.35f)
                        val vn = hypot(vx, vz).coerceAtLeast(0.01f)
                        shipYaw = atan2(vx, vz)
                        shipSpeed = lerp(shipSpeed, maxSpeed * 0.9f, dt * 2.5f)
                        val move = (shipSpeed / 100f) * dt
                        shipX += (vx / vn) * move
                        shipZ += (vz / vn) * move
                    } else {
                        shipSpeed = lerp(shipSpeed, 0f, dt * 2f)
                    }
                }
                FlightMode.KEEP_AT_RANGE -> {
                    if (target != null) {
                        val dx = target.x - shipX
                        val dz = target.z - shipZ
                        val dist = hypot(dx, dz).coerceAtLeast(0.01f)
                        val desired = s.settings.orbitRangeKm * 0.7f
                        val err = dist - desired
                        if (abs(err) > 0.8f) {
                            val dir = if (err > 0) 1f else -1f
                            shipYaw = atan2(dx * dir, dz * dir)
                            shipSpeed = lerp(shipSpeed, maxSpeed * 0.85f, dt * 2.5f)
                            val move = (shipSpeed / 100f) * dt
                            shipX += (dx / dist) * dir * move
                            shipZ += (dz / dist) * dir * move
                        } else {
                            shipSpeed = lerp(shipSpeed, 0f, dt * 3f)
                        }
                    }
                }
                else -> {
                    shipSpeed = lerp(shipSpeed, 0f, dt * 2.5f)
                }
            }

            // Mutable working copies for entities, beams, explosions, cargo, credits, wealth, logs
            val entities = s.entities.toMutableList()
            val beams = s.beams.toMutableList()
            val explosions = s.explosions.toMutableList()
            val oreHold = s.oreHold.toMutableMap()
            val lootHold = s.lootHold.toMutableMap()
            var credits = s.credits
            var wealth = s.wealth
            var logs = s.logs
            var lockedIds = s.lockedEntityIds.toMutableList()
            var selectedId = s.selectedEntityId
            var conqueredSystems = s.conqueredSystems

            // Skill & passive module multipliers
            val passiveMiningMult = 1f + s.modules.sumOf { m ->
                val def = GameCatalog.moduleById[m.moduleId]
                if (def?.category == ModuleCategory.MINING_UPGRADE) def.powerValue.toDouble() else 0.0
            }.toFloat()
            val passiveWeaponMult = 1f + s.modules.sumOf { m ->
                val def = GameCatalog.moduleById[m.moduleId]
                if (def?.category == ModuleCategory.WEAPON_UPGRADE) def.powerValue.toDouble() else 0.0
            }.toFloat()
            val miningSkillMult = 1f + ((s.skillLevels[SkillType.MINING] ?: 1) - 1) * 0.10f
            val stripSkillMult = 1f + ((s.skillLevels[SkillType.STRIP_MINING] ?: 1) - 1) * 0.12f
            val gunnerySkillMult = 1f + ((s.skillLevels[SkillType.GUNNERY] ?: 1) - 1) * 0.08f
            val shieldSkillMult = 1f + ((s.skillLevels[SkillType.SHIELD_OPS] ?: 1) - 1) * 0.08f
            val armorSkillMult = 1f + ((s.skillLevels[SkillType.ARMOR_OPS] ?: 1) - 1) * 0.08f
            val sovSkillMult = 1f + ((s.skillLevels[SkillType.SOVEREIGNTY] ?: 1) - 1) * 0.15f

            val updatedModules = s.modules.map { modState ->
                val def = GameCatalog.moduleById[modState.moduleId] ?: return@map modState
                if (def.cycleSeconds <= 0f || !modState.active) {
                    return@map modState.copy(cycleProgress = 0f)
                }

                // Target validation for targeted modules
                var modTarget: SpaceEntity? = null
                when (def.category) {
                    ModuleCategory.MINING_LASER, ModuleCategory.STRIP_MINER -> {
                        modTarget = entities.firstOrNull { it.id == modState.targetEntityId && it.type == EntityType.ASTEROID }
                            ?: entities.firstOrNull { it.id == selectedId && it.type == EntityType.ASTEROID && it.id in lockedIds }
                            ?: entities.firstOrNull { it.id in lockedIds && it.type == EntityType.ASTEROID }
                        if (modTarget == null) {
                            return@map modState.copy(active = false, cycleProgress = 0f, targetEntityId = null)
                        }
                        // Continuous mining laser VFX while active
                        val ore = modTarget.oreType ?: OreType.FELDSPAR
                        beams.add(
                            ActiveBeamVfx(
                                id = "mine_${modState.slotIndex}",
                                fromX = shipX, fromY = shipY, fromZ = shipZ,
                                toX = modTarget.x, toY = modTarget.y, toZ = modTarget.z,
                                r = ore.colorR, g = ore.colorG, b = ore.colorB,
                                width = if (def.category == ModuleCategory.STRIP_MINER) 2.4f else 1.4f,
                                isMining = true,
                                ttl = 0.16f
                            )
                        )
                    }
                    ModuleCategory.TURRET, ModuleCategory.MISSILE -> {
                        modTarget = entities.firstOrNull { it.id == selectedId && it.type == EntityType.PIRATE_RAT && it.id in lockedIds }
                            ?: entities.firstOrNull { it.id in lockedIds && it.type == EntityType.PIRATE_RAT }
                        if (modTarget == null) {
                            return@map modState.copy(active = false, cycleProgress = 0f)
                        }
                    }
                    ModuleCategory.STASH_ANALYZER -> {
                        modTarget = entities.firstOrNull { it.id == selectedId && it.type == EntityType.STASH }
                            ?: entities.firstOrNull { it.type == EntityType.STASH }
                        if (modTarget == null) {
                            return@map modState.copy(active = false, cycleProgress = 0f)
                        }
                    }
                    ModuleCategory.ENTOSIS_LINK -> {
                        modTarget = entities.firstOrNull { it.type == EntityType.SOV_BEACON }
                        if (modTarget == null) {
                            return@map modState.copy(active = false, cycleProgress = 0f)
                        }
                    }
                    else -> {}
                }

                // Advance cycle
                var nextProg = modState.cycleProgress + dt / def.cycleSeconds
                if (nextProg >= 1f) {
                    // Check capacitor
                    if (nextCap < def.capCost) {
                        return@map modState.copy(active = false, cycleProgress = 0f)
                    }
                    nextCap = (nextCap - def.capCost).coerceAtLeast(0f)
                    nextProg -= 1f

                    when (def.category) {
                        ModuleCategory.MINING_LASER, ModuleCategory.STRIP_MINER -> {
                            val rock = modTarget
                            if (rock != null && rock.oreType != null) {
                                val usedM3 = oreHold.entries.sumOf { (o, q) -> o.volumeM3 * q } +
                                    s.moonHold.entries.sumOf { (m, q) -> m.volumeM3 * q } +
                                    lootHold.values.sum() * 2.0
                                val freeM3 = (s.oreHoldCapacityM3() - usedM3).coerceAtLeast(0.0)
                                if (freeM3 < rock.oreType.volumeM3) {
                                    logs = appendLog(logs, "Ore Hold FULL! Return to station to sell or refine.", 0xFFFAAD3F)
                                    return@map modState.copy(active = false, cycleProgress = 0f)
                                }
                                val shipBonus = 1f + s.activeShip.miningBonusPct / 100f
                                val skMult = if (def.category == ModuleCategory.STRIP_MINER) stripSkillMult else miningSkillMult
                                val yieldM3 = def.powerValue * shipBonus * skMult * passiveMiningMult
                                val maxByHold = (freeM3 / rock.oreType.volumeM3).toInt()
                                val minedUnits = (yieldM3 / rock.oreType.volumeM3).toInt()
                                    .coerceAtLeast(1)
                                    .coerceAtMost(rock.remainingUnits)
                                    .coerceAtMost(maxByHold)
                                if (minedUnits > 0) {
                                    oreHold[rock.oreType] = (oreHold[rock.oreType] ?: 0) + minedUnits
                                    val actualM3 = minedUnits * rock.oreType.volumeM3
                                    wealth = wealth.copy(totalOreMinedM3 = wealth.totalOreMinedM3 + actualM3)
                                    val idx = entities.indexOfFirst { it.id == rock.id }
                                    if (idx >= 0) {
                                        val rem = rock.remainingUnits - minedUnits
                                        if (rem <= 0) {
                                            entities.removeAt(idx)
                                            lockedIds.remove(rock.id)
                                            explosions.add(ExplosionVfx(rock.x, rock.y, rock.z, rock.radius * 1.4f, rock.oreType.colorR, rock.oreType.colorG, rock.oreType.colorB, 0f, 0.8f))
                                            logs = appendLog(logs, "Depleted ${rock.name} (+$minedUnits ${rock.oreType.displayName}).", 0xFFFAAD3F)
                                            // Auto-lock next asteroid if enabled!
                                            if (s.settings.autoMineNext) {
                                                val nextRock = entities
                                                    .filter { it.type == EntityType.ASTEROID && it.id !in lockedIds }
                                                    .minByOrNull { hypot(it.x - shipX, it.z - shipZ) }
                                                if (nextRock != null) {
                                                    lockedIds.add(nextRock.id)
                                                    selectedId = nextRock.id
                                                }
                                            }
                                        } else {
                                            entities[idx] = rock.copy(remainingUnits = rem)
                                        }
                                    }
                                }
                            }
                        }

                        ModuleCategory.TURRET, ModuleCategory.MISSILE -> {
                            val rat = modTarget
                            if (rat != null) {
                                val distKm = hypot(rat.x - shipX, rat.z - shipZ) * 1.6f
                                val rangeFactor = if (distKm <= def.rangeKm) 1f else (def.rangeKm / distKm).coerceIn(0.25f, 1f)
                                val shipBonus = 1f + s.activeShip.combatBonusPct / 100f
                                val dmg = def.powerValue * shipBonus * gunnerySkillMult * passiveWeaponMult * rangeFactor
                                beams.add(
                                    ActiveBeamVfx(
                                        id = "wpn_${modState.slotIndex}_${tickCounter}",
                                        fromX = shipX, fromY = shipY, fromZ = shipZ,
                                        toX = rat.x, toY = rat.y, toZ = rat.z,
                                        r = if (def.category == ModuleCategory.MISSILE) 1.0f else 0.96f,
                                        g = if (def.category == ModuleCategory.MISSILE) 0.55f else 0.25f,
                                        b = if (def.category == ModuleCategory.MISSILE) 0.15f else 0.20f,
                                        width = if (def.category == ModuleCategory.MISSILE) 2.2f else 1.5f,
                                        isMining = false,
                                        ttl = 0.28f
                                    )
                                )
                                val killRes = applyDamageToRat(entities, rat.id, dmg, explosions, lockedIds)
                                if (killRes != null) {
                                    credits += killRes.bountyCr
                                    wealth = wealth.copy(
                                        lifetimeRattingCr = wealth.lifetimeRattingCr + killRes.bountyCr,
                                        sessionEarnedCr = wealth.sessionEarnedCr + killRes.bountyCr,
                                        totalRatsDestroyed = wealth.totalRatsDestroyed + 1
                                    )
                                    logs = appendLog(logs, "Destroyed ${killRes.name}! Bounty: +${formatCr(killRes.bountyCr)}", 0xFF22C55E)
                                }
                            }
                        }

                        ModuleCategory.SHIELD_BOOSTER -> {
                            nextShield = (nextShield + def.powerValue * shieldSkillMult).coerceAtMost(s.maxShield)
                        }

                        ModuleCategory.ARMOR_REPAIRER -> {
                            nextArmor = (nextArmor + def.powerValue * armorSkillMult).coerceAtMost(s.maxArmor)
                        }

                        ModuleCategory.CAP_BATTERY -> {
                            nextCap = (nextCap + def.powerValue).coerceAtMost(s.maxCapacitor)
                        }

                        ModuleCategory.STASH_ANALYZER -> {
                            val stash = modTarget
                            if (stash != null) {
                                val idx = entities.indexOfFirst { it.id == stash.id }
                                if (idx >= 0) {
                                    val boost = 0.38f * (1f + ((s.skillLevels[SkillType.EXPLORATION] ?: 1) - 1) * 0.12f)
                                    val np = (stash.crackProgress + boost).coerceAtMost(1f)
                                    if (np >= 1f) {
                                        val reward = crackStashReward(stash, s, lootHold)
                                        credits += reward.credits
                                        wealth = wealth.copy(
                                            lifetimeStashCr = wealth.lifetimeStashCr + reward.credits,
                                            sessionEarnedCr = wealth.sessionEarnedCr + reward.credits,
                                            totalStashesCracked = wealth.totalStashesCracked + 1
                                        )
                                        entities.removeAt(idx)
                                        lockedIds.remove(stash.id)
                                        logs = appendLog(logs, "Cracked ${stash.name}! ${reward.summary}", 0xFFFAAD3F)
                                    } else {
                                        entities[idx] = stash.copy(crackProgress = np)
                                    }
                                }
                            }
                        }

                        ModuleCategory.ENTOSIS_LINK -> {
                            val beacon = modTarget
                            val ratsAlive = entities.any { it.type == EntityType.PIRATE_RAT }
                            if (beacon != null && !ratsAlive) {
                                val idx = entities.indexOfFirst { it.id == beacon.id }
                                if (idx >= 0) {
                                    val step = 0.25f * sovSkillMult
                                    val np = (beacon.crackProgress + step).coerceAtMost(1f)
                                    if (np >= 1f) {
                                        entities[idx] = beacon.copy(crackProgress = 1f, name = "${s.currentSystem.name} Sovereignty [CLAIMED]")
                                        if (!conqueredSystems.containsKey(s.currentSystemId)) {
                                            conqueredSystems = conqueredSystems + (s.currentSystemId to ConqueredSystemState(s.currentSystemId))
                                            logs = appendLog(logs, "CONQUEST COMPLETE! ${s.currentSystem.name} is now under your sovereignty!", 0xFFF38020)
                                        }
                                        return@map modState.copy(active = false, cycleProgress = 0f)
                                    } else {
                                        entities[idx] = beacon.copy(crackProgress = np)
                                    }
                                }
                            }
                        }

                        else -> {}
                    }
                }
                modState.copy(cycleProgress = nextProg, targetEntityId = modTarget?.id)
            }

            // Drones assist (attack locked rats or mine locked rock every 2.2s)
            if (s.dronesDeployed && s.activeShip.droneBandwidth > 0) {
                droneAttackTimer += dt
                if (droneAttackTimer >= 2.2f) {
                    droneAttackTimer = 0f
                    val droneMult = 1f + ((s.skillLevels[SkillType.DRONE_OPS] ?: 1) - 1) * 0.10f
                    val lockedRat = entities.firstOrNull { it.id in lockedIds && it.type == EntityType.PIRATE_RAT }
                    if (lockedRat != null) {
                        val dmg = 26f * s.activeShip.droneBandwidth * droneMult
                        beams.add(
                            ActiveBeamVfx(
                                id = "drone_${tickCounter}",
                                fromX = shipX + 1.2f, fromY = shipY + 0.6f, fromZ = shipZ + 1.2f,
                                toX = lockedRat.x, toY = lockedRat.y, toZ = lockedRat.z,
                                r = 0.22f, g = 0.85f, b = 0.95f, width = 1.2f, isMining = false, ttl = 0.25f
                            )
                        )
                        val killRes = applyDamageToRat(entities, lockedRat.id, dmg, explosions, lockedIds)
                        if (killRes != null) {
                            credits += killRes.bountyCr
                            wealth = wealth.copy(
                                lifetimeRattingCr = wealth.lifetimeRattingCr + killRes.bountyCr,
                                sessionEarnedCr = wealth.sessionEarnedCr + killRes.bountyCr,
                                totalRatsDestroyed = wealth.totalRatsDestroyed + 1
                            )
                            logs = appendLog(logs, "Drones destroyed ${killRes.name}! +${formatCr(killRes.bountyCr)}", 0xFF22C55E)
                        }
                    }
                }
            }

            // Pirate Rats AI (orbit player & fire back)
            var shipDestroyed = false
            for (i in entities.indices) {
                val e = entities[i]
                if (e.type != EntityType.PIRATE_RAT) continue
                val dx = shipX - e.x
                val dz = shipZ - e.z
                val dist = hypot(dx, dz).coerceAtLeast(0.1f)
                val orbitDist = 6.5f
                val tx = -dz / dist
                val tz = dx / dist
                val rx = dx / dist
                val rz = dz / dist
                val pull = ((dist - orbitDist) * 0.3f).coerceIn(-1f, 1f)
                val move = (e.speedMs / 120f) * dt
                val nx = e.x + (tx + rx * pull) * move
                val nz = e.z + (tz + rz * pull) * move
                entities[i] = e.copy(x = nx, z = nz)

                // Pirate attacks player
                val distKm = dist * 1.6f
                if (distKm <= e.attackRangeKm + 6f) {
                    val incoming = e.dps * dt
                    if (tickCounter % 15L == (i.toLong() % 15L)) {
                        beams.add(
                            ActiveBeamVfx(
                                id = "rat_${e.id}_${tickCounter}",
                                fromX = nx, fromY = e.y, fromZ = nz,
                                toX = shipX, toY = shipY, toZ = shipZ,
                                r = 0.95f, g = 0.22f, b = 0.22f, width = 1.2f, isMining = false, ttl = 0.22f
                            )
                        )
                    }
                    var rem = incoming
                    if (nextShield > 0f) {
                        val absorbed = min(nextShield, rem)
                        nextShield -= absorbed
                        rem -= absorbed
                    }
                    if (rem > 0f && nextArmor > 0f) {
                        val absorbed = min(nextArmor, rem)
                        nextArmor -= absorbed
                        rem -= absorbed
                    }
                    if (rem > 0f) {
                        nextHull -= rem
                        if (nextHull <= 0f) {
                            shipDestroyed = true
                        }
                    }
                }
            }

            if (shipDestroyed) {
                return@update handlePodEscape(s, logs)
            }

            s.copy(
                credits = credits,
                modules = updatedModules,
                shipX = shipX,
                shipY = shipY,
                shipZ = shipZ,
                shipYaw = shipYaw,
                shipSpeedMs = shipSpeed,
                shield = nextShield,
                armor = nextArmor,
                hull = nextHull,
                capacitor = nextCap,
                entities = entities,
                beams = beams,
                explosions = explosions,
                oreHold = oreHold,
                lootHold = lootHold,
                lockedEntityIds = lockedIds,
                selectedEntityId = selectedId,
                conqueredSystems = conqueredSystems,
                wealth = wealth,
                logs = logs
            )
        }
    }

    private fun applyDamageToRat(
        entities: MutableList<SpaceEntity>,
        ratId: String,
        dmg: Float,
        explosions: MutableList<ExplosionVfx>,
        lockedIds: MutableList<String>
    ): SpaceEntity? {
        val idx = entities.indexOfFirst { it.id == ratId }
        if (idx < 0) return null
        val rat = entities[idx]
        var rem = dmg
        var sh = rat.shield
        var ar = rat.armor
        var hu = rat.hull
        if (sh > 0f) {
            val a = min(sh, rem); sh -= a; rem -= a
        }
        if (rem > 0f && ar > 0f) {
            val a = min(ar, rem); ar -= a; rem -= a
        }
        if (rem > 0f) {
            hu -= rem
        }
        if (hu <= 0f) {
            entities.removeAt(idx)
            lockedIds.remove(rat.id)
            explosions.add(ExplosionVfx(rat.x, rat.y, rat.z, rat.radius * 2.5f, 1.0f, 0.55f, 0.15f, 0f, 1.1f))
            // Spawn lootable wreck
            val loot = mutableMapOf<LootItemType, Int>()
            if (Random.nextFloat() < 0.72f) loot[LootItemType.SALVAGE_ALLOY] = Random.nextInt(1, 3)
            if (rat.bountyCr >= 25_000L && Random.nextFloat() < 0.45f) loot[LootItemType.OPTICAL_CIRCUIT] = 1
            if (rat.bountyCr >= 90_000L && Random.nextFloat() < 0.30f) loot[LootItemType.FACTION_DATACORE] = 1
            entities.add(
                SpaceEntity(
                    id = "wreck_${rat.id}",
                    name = "${rat.name} Wreck",
                    type = EntityType.WRECK,
                    x = rat.x, y = rat.y, z = rat.z, radius = 0.8f,
                    lootItems = loot,
                    lootCredits = (rat.bountyCr * 0.25).toLong().coerceAtLeast(150L)
                )
            )
            return rat
        } else {
            entities[idx] = rat.copy(shield = sh, armor = ar, hull = hu)
            return null
        }
    }

    private data class StashReward(val credits: Long, val summary: String)

    private fun crackStashReward(
        stash: SpaceEntity,
        state: GameState,
        lootHold: MutableMap<LootItemType, Int>
    ): StashReward {
        val scanBonus = 1.0 + state.activeShip.scanBonusPct / 100.0 + ((state.skillLevels[SkillType.EXPLORATION] ?: 1) - 1) * 0.12
        val cr = (stash.lootCredits * scanBonus).toLong()
        val parts = mutableListOf("+${formatCr(cr)}")
        stash.lootItems.forEach { (item, qty) ->
            lootHold[item] = (lootHold[item] ?: 0) + qty
            parts.add("+${qty}x ${item.displayName}")
        }
        return StashReward(cr, parts.joinToString(", "))
    }

    private fun handlePodEscape(s: GameState, logs: List<CombatLogEntry>): GameState {
        val penalty = (s.credits * 0.05).toLong().coerceAtMost(50_000L)
        val home = GalaxyMap.systemById["helios_prime"]!!
        val sites = generateSitesForSystem(home, s.conqueredSystems[home.id])
        val station = sites.first { it.type == WarpSiteType.STATION }
        return s.copy(
            credits = (s.credits - penalty).coerceAtLeast(0L),
            currentSystemId = home.id,
            currentSiteId = station.id,
            currentSiteName = station.name,
            warpSites = sites,
            entities = generateEntitiesForSite(home, station, null),
            flightMode = FlightMode.DOCKED,
            shield = s.maxShield,
            armor = s.maxArmor,
            hull = s.maxHull,
            capacitor = s.maxCapacitor,
            oreHold = emptyMap(),
            lootHold = emptyMap(),
            lockedEntityIds = emptyList(),
            selectedEntityId = null,
            modules = s.modules.map { it.copy(active = false, cycleProgress = 0f) },
            activeOverlay = ActiveOverlay.STATION,
            logs = appendLog(logs, "Hull breached! Escape pod returned to Helios Prime (recovery fee: ${formatCr(penalty)}).", 0xFFEF4444)
        )
    }

    // === USER ACTIONS ===

    fun selectEntity(entityId: String?) {
        _state.update { it.copy(selectedEntityId = entityId) }
    }

    fun toggleLockEntity(entityId: String) {
        _state.update { s ->
            if (entityId in s.lockedEntityIds) {
                s.copy(lockedEntityIds = s.lockedEntityIds - entityId)
            } else {
                val maxT = s.activeShip.maxTargets
                val next = if (s.lockedEntityIds.size >= maxT) {
                    s.lockedEntityIds.drop(1) + entityId
                } else {
                    s.lockedEntityIds + entityId
                }
                s.copy(lockedEntityIds = next, selectedEntityId = entityId)
            }
        }
    }

    fun setFlightMode(mode: FlightMode) {
        _state.update { s ->
            if (s.flightMode == FlightMode.DOCKED || s.flightMode == FlightMode.WARPING) return@update s
            s.copy(flightMode = mode)
        }
    }

    fun toggleModule(slotIndex: Int) {
        _state.update { s ->
            if (s.flightMode == FlightMode.DOCKED || s.flightMode == FlightMode.WARPING) return@update s
            val mod = s.modules.getOrNull(slotIndex) ?: return@update s
            val def = GameCatalog.moduleById[mod.moduleId] ?: return@update s
            if (def.cycleSeconds <= 0f) return@update s // Passive module

            val turningOn = !mod.active
            var locked = s.lockedEntityIds
            var selected = s.selectedEntityId
            var targetId: String? = null

            if (turningOn) {
                when (def.category) {
                    ModuleCategory.MINING_LASER, ModuleCategory.STRIP_MINER -> {
                        val rock = s.entities.firstOrNull { it.id == selected && it.type == EntityType.ASTEROID }
                            ?: s.entities.firstOrNull { it.id in locked && it.type == EntityType.ASTEROID }
                            ?: s.entities.filter { it.type == EntityType.ASTEROID }.minByOrNull { hypot(it.x - s.shipX, it.z - s.shipZ) }
                        if (rock == null) {
                            return@update s.copy(logs = appendLog(s.logs, "No asteroid in range. Warp to an Asteroid Belt!", 0xFFFAAD3F))
                        }
                        if (rock.id !in locked) locked = (locked + rock.id).takeLast(s.activeShip.maxTargets)
                        selected = rock.id
                        targetId = rock.id
                    }
                    ModuleCategory.TURRET, ModuleCategory.MISSILE -> {
                        val rat = s.entities.firstOrNull { it.id == selected && it.type == EntityType.PIRATE_RAT }
                            ?: s.entities.firstOrNull { it.id in locked && it.type == EntityType.PIRATE_RAT }
                            ?: s.entities.filter { it.type == EntityType.PIRATE_RAT }.minByOrNull { hypot(it.x - s.shipX, it.z - s.shipZ) }
                        if (rat == null) {
                            return@update s.copy(logs = appendLog(s.logs, "No hostile target present.", 0xFFFAAD3F))
                        }
                        if (rat.id !in locked) locked = (locked + rat.id).takeLast(s.activeShip.maxTargets)
                        selected = rat.id
                        targetId = rat.id
                    }
                    else -> {}
                }
            }

            val nextMods = s.modules.mapIndexed { i, m ->
                if (i == slotIndex) m.copy(active = turningOn, cycleProgress = 0f, targetEntityId = targetId) else m
            }
            s.copy(modules = nextMods, lockedEntityIds = locked, selectedEntityId = selected)
        }
    }

    fun toggleDrones() {
        _state.update { s ->
            if (s.activeShip.droneBandwidth <= 0) {
                return@update s.copy(logs = appendLog(s.logs, "${s.activeShip.name} has no drone bay.", 0xFFFAAD3F))
            }
            val next = !s.dronesDeployed
            s.copy(
                dronesDeployed = next,
                logs = appendLog(s.logs, if (next) "Launched ${s.activeShip.droneBandwidth} combat drones." else "Recalled drones to bay.", 0xFF38BDF8)
            )
        }
    }

    fun triggerSystemScan() {
        _state.update { s ->
            if (s.flightMode == FlightMode.DOCKED || s.flightMode == FlightMode.WARPING || s.scanWaveProgress >= 0f) return@update s
            s.copy(
                scanWaveProgress = 0.01f,
                logs = appendLog(s.logs, "Scanning ${s.currentSystem.name} for hidden stashes & moons...", 0xFF38BDF8)
            )
        }
    }

    private fun revealHiddenStashes(s: GameState): GameState {
        var foundCount = 0
        val updatedSites = s.warpSites.map { site ->
            if (!site.discovered) {
                foundCount++
                site.copy(discovered = true)
            } else site
        }
        val newlyScannedMoons = s.currentSystem.moons.map { it.id }.filter { it !in s.scannedMoonIds }
        val msg = when {
            foundCount > 0 && newlyScannedMoons.isNotEmpty() ->
                "Scan complete! Found $foundCount hidden stash(es) and surveyed ${newlyScannedMoons.size} moon(s)!"
            foundCount > 0 ->
                "Scan complete! Uncovered $foundCount hidden stash site(s) in Warp menu!"
            newlyScannedMoons.isNotEmpty() ->
                "Scan complete! Surveyed ${newlyScannedMoons.size} extractable moon(s)!"
            else ->
                "Scan complete. No new signatures in ${s.currentSystem.name}."
        }
        return s.copy(
            warpSites = updatedSites,
            scannedMoonIds = s.scannedMoonIds + newlyScannedMoons,
            logs = appendLog(s.logs, msg, 0xFF22C55E)
        )
    }

    fun interactWithEntity(entityId: String) {
        _state.update { s ->
            val entity = s.entities.firstOrNull { it.id == entityId } ?: return@update s
            when (entity.type) {
                EntityType.WRECK -> {
                    val lootHold = s.lootHold.toMutableMap()
                    entity.lootItems.forEach { (item, qty) -> lootHold[item] = (lootHold[item] ?: 0) + qty }
                    val cr = entity.lootCredits
                    val itemText = entity.lootItems.entries.joinToString(", ") { "${it.value}x ${it.key.displayName}" }
                    s.copy(
                        credits = s.credits + cr,
                        lootHold = lootHold,
                        entities = s.entities.filterNot { it.id == entityId },
                        lockedEntityIds = s.lockedEntityIds - entityId,
                        wealth = s.wealth.copy(
                            lifetimeRattingCr = s.wealth.lifetimeRattingCr + cr,
                            sessionEarnedCr = s.wealth.sessionEarnedCr + cr
                        ),
                        logs = appendLog(s.logs, "Looted wreck: +${formatCr(cr)} ${if (itemText.isNotEmpty()) "& $itemText" else ""}", 0xFFFAAD3F)
                    )
                }
                EntityType.STASH -> {
                    // Direct manual hack/crack progress (also accelerated by Stash Analyzer module)
                    val idx = s.entities.indexOfFirst { it.id == entityId }
                    if (idx < 0) return@update s
                    val step = 0.35f * (1f + ((s.skillLevels[SkillType.EXPLORATION] ?: 1) - 1) * 0.12f)
                    val np = (entity.crackProgress + step).coerceAtMost(1f)
                    if (np >= 1f) {
                        val lootHold = s.lootHold.toMutableMap()
                        val reward = crackStashReward(entity, s, lootHold)
                        s.copy(
                            credits = s.credits + reward.credits,
                            lootHold = lootHold,
                            entities = s.entities.filterNot { it.id == entityId },
                            lockedEntityIds = s.lockedEntityIds - entityId,
                            wealth = s.wealth.copy(
                                lifetimeStashCr = s.wealth.lifetimeStashCr + reward.credits,
                                sessionEarnedCr = s.wealth.sessionEarnedCr + reward.credits,
                                totalStashesCracked = s.wealth.totalStashesCracked + 1
                            ),
                            logs = appendLog(s.logs, "Cracked ${entity.name}! ${reward.summary}", 0xFFFAAD3F)
                        )
                    } else {
                        val list = s.entities.toMutableList()
                        list[idx] = entity.copy(crackProgress = np)
                        s.copy(
                            entities = list,
                            logs = appendLog(s.logs, "Decrypting ${entity.name}... ${(np * 100).toInt()}%", 0xFF38BDF8)
                        )
                    }
                }
                EntityType.SOV_BEACON -> {
                    val ratsAlive = s.entities.any { it.type == EntityType.PIRATE_RAT }
                    if (ratsAlive) {
                        return@update s.copy(logs = appendLog(s.logs, "Eliminate all Pirate Defenders before claiming Sovereignty!", 0xFFEF4444))
                    }
                    val idx = s.entities.indexOfFirst { it.id == entityId }
                    if (idx < 0) return@update s
                    val sovMult = 1f + ((s.skillLevels[SkillType.SOVEREIGNTY] ?: 1) - 1) * 0.15f
                    val np = (entity.crackProgress + 0.22f * sovMult).coerceAtMost(1f)
                    if (np >= 1f) {
                        val list = s.entities.toMutableList()
                        list[idx] = entity.copy(crackProgress = 1f, name = "${s.currentSystem.name} Sovereignty [CLAIMED]")
                        val nextConq = s.conqueredSystems + (s.currentSystemId to (s.conqueredSystems[s.currentSystemId] ?: ConqueredSystemState(s.currentSystemId)))
                        s.copy(
                            entities = list,
                            conqueredSystems = nextConq,
                            logs = appendLog(s.logs, "SOVEREIGNTY CLAIMED! ${s.currentSystem.name} is yours!", 0xFFF38020)
                        )
                    } else {
                        val list = s.entities.toMutableList()
                        list[idx] = entity.copy(crackProgress = np)
                        s.copy(
                            entities = list,
                            logs = appendLog(s.logs, "Claiming Sovereignty... ${(np * 100).toInt()}%", 0xFFF38020)
                        )
                    }
                }
                EntityType.STATION -> dockAtStation(s)
                EntityType.STARGATE -> {
                    val destId = entity.targetSystemId ?: return@update s
                    jumpToSystemInternal(s, destId)
                }
                EntityType.MOON_NODE -> {
                    s.copy(activeOverlay = ActiveOverlay.MOONS)
                }
                else -> s
            }
        }
    }

    fun warpToSite(siteId: String) {
        _state.update { s ->
            val site = s.warpSites.firstOrNull { it.id == siteId } ?: return@update s
            if (site.type == WarpSiteType.STATION && s.currentSiteId == site.id) {
                return@update dockAtStation(s)
            }
            if (site.type == WarpSiteType.STARGATE && site.targetSystemId != null) {
                return@update jumpToSystemInternal(s, site.targetSystemId)
            }
            pendingWarpSite = site
            s.copy(
                flightMode = FlightMode.WARPING,
                warpProgress = 0f,
                warpTargetSiteName = site.name,
                activeOverlay = ActiveOverlay.NONE,
                lockedEntityIds = emptyList(),
                selectedEntityId = null,
                modules = s.modules.map { it.copy(active = false, cycleProgress = 0f, targetEntityId = null) },
                logs = appendLog(s.logs, "Warp drive active -> ${site.name} (${String.format("%.1f", site.distanceAu)} AU)", 0xFF38BDF8)
            )
        }
    }

    private fun arriveAtSite(s: GameState, dest: WarpSite?): GameState {
        val site = dest ?: s.warpSites.first()
        val entities = generateEntitiesForSite(s.currentSystem, site, s.conqueredSystems[s.currentSystemId])
        return s.copy(
            currentSiteId = site.id,
            currentSiteName = site.name,
            entities = entities,
            flightMode = FlightMode.IDLE,
            shipX = 0f, shipY = 0f, shipZ = 0f, shipSpeedMs = 0f,
            warpProgress = 0f,
            warpTargetSiteName = null,
            selectedEntityId = entities.firstOrNull()?.id,
            logs = appendLog(s.logs, "Arrived at ${site.name}.", 0xFFF4F4F5)
        )
    }

    fun dockAtCurrentStation() {
        _state.update { s ->
            val hasDock = s.currentSystem.hasStation || s.conqueredSystems[s.currentSystemId]?.hasOutpost == true
            if (!hasDock) {
                return@update s.copy(logs = appendLog(s.logs, "No station in ${s.currentSystem.name}. Jump to a station system or build a Null-Sec Outpost.", 0xFFFAAD3F))
            }
            dockAtStation(s)
        }
    }

    private fun dockAtStation(s: GameState): GameState {
        // Automatically transfer ore/moon/loot hold into station hangar on dock!
        val nextHangarOres = s.hangarOres.toMutableMap()
        s.oreHold.forEach { (k, v) -> nextHangarOres[k] = (nextHangarOres[k] ?: 0) + v }
        val nextHangarMoons = s.hangarMoonOres.toMutableMap()
        s.moonHold.forEach { (k, v) -> nextHangarMoons[k] = (nextHangarMoons[k] ?: 0) + v }
        val nextHangarLoot = s.hangarLoot.toMutableMap()
        s.lootHold.forEach { (k, v) -> nextHangarLoot[k] = (nextHangarLoot[k] ?: 0) + v }

        val stationName = s.currentSystem.stationName ?: "${s.currentSystem.name} Sovereign Outpost"
        return s.copy(
            flightMode = FlightMode.DOCKED,
            currentSiteName = stationName,
            shield = s.maxShield,
            armor = s.maxArmor,
            hull = s.maxHull,
            capacitor = s.maxCapacitor,
            oreHold = emptyMap(),
            moonHold = emptyMap(),
            lootHold = emptyMap(),
            hangarOres = nextHangarOres,
            hangarMoonOres = nextHangarMoons,
            hangarLoot = nextHangarLoot,
            lockedEntityIds = emptyList(),
            selectedEntityId = null,
            dronesDeployed = false,
            modules = s.modules.map { it.copy(active = false, cycleProgress = 0f, targetEntityId = null) },
            activeOverlay = ActiveOverlay.STATION,
            logs = appendLog(s.logs, "Docked at $stationName. Ship repaired & cargo moved to Hangar.", 0xFF22C55E)
        )
    }

    fun undock() {
        _state.update { s ->
            val belt = s.warpSites.firstOrNull { it.type == WarpSiteType.ASTEROID_BELT } ?: s.warpSites.first()
            val entities = generateEntitiesForSite(s.currentSystem, belt, s.conqueredSystems[s.currentSystemId])
            s.copy(
                flightMode = FlightMode.IDLE,
                currentSiteId = belt.id,
                currentSiteName = belt.name,
                entities = entities,
                shipX = 0f, shipY = 0f, shipZ = 0f,
                activeOverlay = ActiveOverlay.NONE,
                logs = appendLog(s.logs, "Undocked into ${s.currentSystem.name} — warped to ${belt.name}.", 0xFF38BDF8)
            )
        }
    }

    fun setAutopilotDestination(targetSystemId: String) {
        _state.update { s ->
            val route = GalaxyMap.findRoute(s.currentSystemId, targetSystemId)
            if (route.isEmpty()) return@update s
            val targetName = GalaxyMap.systemById[targetSystemId]?.name ?: targetSystemId
            s.copy(
                autopilotRoute = route,
                logs = appendLog(s.logs, "Autopilot set to $targetName (${route.size} jumps).", 0xFFFAAD3F)
            )
        }
    }

    fun jumpNextAutopilotHop() {
        _state.update { s ->
            val nextId = s.autopilotRoute.firstOrNull() ?: return@update s
            jumpToSystemInternal(s, nextId).copy(autopilotRoute = s.autopilotRoute.drop(1))
        }
    }

    fun jumpToSystem(targetSystemId: String) {
        _state.update { s ->
            if (targetSystemId !in s.currentSystem.connections) {
                val route = GalaxyMap.findRoute(s.currentSystemId, targetSystemId)
                if (route.isEmpty()) return@update s
                return@update s.copy(
                    autopilotRoute = route,
                    logs = appendLog(s.logs, "Route plotted (${route.size} jumps). Tap JUMP NEXT to travel.", 0xFFFAAD3F)
                )
            }
            jumpToSystemInternal(s, targetSystemId)
        }
    }

    private fun jumpToSystemInternal(s: GameState, targetSystemId: String): GameState {
        val nextSys = GalaxyMap.systemById[targetSystemId] ?: return s
        val sites = generateSitesForSystem(nextSys, s.conqueredSystems[nextSys.id])
        val arrivalSite = sites.firstOrNull { it.type == WarpSiteType.ASTEROID_BELT } ?: sites.first()
        val entities = generateEntitiesForSite(nextSys, arrivalSite, s.conqueredSystems[nextSys.id])
        return s.copy(
            currentSystemId = nextSys.id,
            currentSiteId = arrivalSite.id,
            currentSiteName = arrivalSite.name,
            warpSites = sites,
            entities = entities,
            flightMode = FlightMode.IDLE,
            shipX = 0f, shipY = 0f, shipZ = 0f, shipSpeedMs = 0f,
            lockedEntityIds = emptyList(),
            selectedEntityId = entities.firstOrNull()?.id,
            modules = s.modules.map { it.copy(active = false, cycleProgress = 0f, targetEntityId = null) },
            activeOverlay = ActiveOverlay.NONE,
            logs = appendLog(
                s.logs,
                "Jumped to ${nextSys.name} (${formatSec(nextSys.security)} ${nextSys.securityBand.label}).",
                nextSys.securityBand.colorHex
            )
        )
    }

    // === ECONOMY, REFINING, MARKET, SHIPYARD, FITTING ===

    fun refineAllOres() {
        _state.update { s ->
            if (s.hangarOres.isEmpty()) return@update s
            val eff = 0.52 + ((s.skillLevels[SkillType.REPROCESSING] ?: 1) - 1) * 0.04
            val nextMinerals = s.hangarMinerals.toMutableMap()
            var refinedBatches = 0
            s.hangarOres.forEach { (ore, qty) ->
                val batches = qty / 100.0
                if (batches > 0.0) {
                    refinedBatches++
                    ore.refineYieldPer100.forEach { (min, per100) ->
                        val gained = (batches * per100 * eff).toInt()
                        if (gained > 0) nextMinerals[min] = (nextMinerals[min] ?: 0) + gained
                    }
                }
            }
            s.copy(
                hangarOres = emptyMap(),
                hangarMinerals = nextMinerals,
                logs = appendLog(s.logs, "Refined all ore at ${(eff * 100).toInt()}% efficiency into minerals!", 0xFF22C55E)
            )
        }
    }

    fun sellAllHangarItems() {
        _state.update { s ->
            val mult = s.currentSystem.marketPriceMultiplier
            val oreCr = s.hangarOres.entries.sumOf { (o, q) -> (o.basePrice * q * mult).toLong() }
            val minCr = s.hangarMinerals.entries.sumOf { (m, q) -> (m.basePrice * q * mult).toLong() }
            val moonCr = s.hangarMoonOres.entries.sumOf { (m, q) -> (m.basePrice * q * mult).toLong() }
            val lootCr = s.hangarLoot.entries.sumOf { (l, q) -> (l.basePrice * q * mult).toLong() }
            val total = oreCr + minCr + moonCr + lootCr
            if (total <= 0L) return@update s
            s.copy(
                credits = s.credits + total,
                hangarOres = emptyMap(),
                hangarMinerals = emptyMap(),
                hangarMoonOres = emptyMap(),
                hangarLoot = emptyMap(),
                wealth = s.wealth.copy(
                    lifetimeMiningCr = s.wealth.lifetimeMiningCr + oreCr + minCr,
                    lifetimeMoonCr = s.wealth.lifetimeMoonCr + moonCr,
                    lifetimeStashCr = s.wealth.lifetimeStashCr + lootCr,
                    sessionEarnedCr = s.wealth.sessionEarnedCr + total
                ),
                logs = appendLog(s.logs, "Sold Hangar stock for +${formatCr(total)} (${(mult * 100).toInt()}% regional rate)!", 0xFF22C55E)
            )
        }
    }

    fun buyShip(shipId: String) {
        _state.update { s ->
            val ship = GameCatalog.shipById[shipId] ?: return@update s
            if (shipId in s.ownedShipIds) return@update switchShipInternal(s, shipId)
            if (s.credits < ship.price) {
                return@update s.copy(logs = appendLog(s.logs, "Insufficient credits for ${ship.name} (need ${formatCr(ship.price)}).", 0xFFEF4444))
            }
            val next = s.copy(
                credits = s.credits - ship.price,
                ownedShipIds = s.ownedShipIds + shipId,
                shipFittings = s.shipFittings + (shipId to ship.defaultModules),
                logs = appendLog(s.logs, "Purchased ${ship.name} for ${formatCr(ship.price)}!", 0xFF22C55E)
            )
            switchShipInternal(next, shipId)
        }
    }

    fun manufactureShip(shipId: String) {
        _state.update { s ->
            val ship = GameCatalog.shipById[shipId] ?: return@update s
            if (ship.mineralBuildCost.isEmpty() || shipId in s.ownedShipIds) return@update s
            val canBuild = ship.mineralBuildCost.all { (min, req) -> (s.hangarMinerals[min] ?: 0) >= req }
            if (!canBuild) {
                return@update s.copy(logs = appendLog(s.logs, "Not enough refined minerals in Hangar to manufacture ${ship.name}.", 0xFFEF4444))
            }
            val nextMin = s.hangarMinerals.toMutableMap()
            ship.mineralBuildCost.forEach { (min, req) ->
                val rem = (nextMin[min] ?: 0) - req
                if (rem <= 0) nextMin.remove(min) else nextMin[min] = rem
            }
            val next = s.copy(
                hangarMinerals = nextMin,
                ownedShipIds = s.ownedShipIds + shipId,
                shipFittings = s.shipFittings + (shipId to ship.defaultModules),
                logs = appendLog(s.logs, "Manufactured ${ship.name} from your mined minerals!", 0xFFF38020)
            )
            switchShipInternal(next, shipId)
        }
    }

    fun switchShip(shipId: String) {
        _state.update { s -> switchShipInternal(s, shipId) }
    }

    private fun switchShipInternal(s: GameState, shipId: String): GameState {
        if (shipId !in s.ownedShipIds) return s
        val ship = GameCatalog.shipById[shipId] ?: return s
        val fitting = s.shipFittings[shipId] ?: ship.defaultModules
        val shieldBonus = 1f + ((s.skillLevels[SkillType.SHIELD_OPS] ?: 1) - 1) * 0.08f
        val armorBonus = 1f + ((s.skillLevels[SkillType.ARMOR_OPS] ?: 1) - 1) * 0.08f
        val capBonus = 1f + ((s.skillLevels[SkillType.CAPACITOR] ?: 1) - 1) * 0.08f
        return s.copy(
            activeShipId = shipId,
            modules = fitting.mapIndexed { idx, m -> FittedModuleState(idx, m) },
            maxShield = ship.maxShield * shieldBonus,
            shield = ship.maxShield * shieldBonus,
            maxArmor = ship.maxArmor * armorBonus,
            armor = ship.maxArmor * armorBonus,
            maxHull = ship.maxHull,
            hull = ship.maxHull,
            maxCapacitor = ship.maxCap * capBonus,
            capacitor = ship.maxCap * capBonus,
            logs = appendLog(s.logs, "Boarded ${ship.name} (${ship.shipClass.label}).", 0xFF38BDF8)
        )
    }

    fun buyAndFitModule(moduleId: String) {
        _state.update { s ->
            val mod = GameCatalog.moduleById[moduleId] ?: return@update s
            val ship = s.activeShip
            if (mod.requiresBarge && ship.shipClass != ShipClass.MINING_BARGE && ship.shipClass != ShipClass.EXHUMER) {
                return@update s.copy(logs = appendLog(s.logs, "${mod.name} requires a Mining Barge or Exhumer!", 0xFFEF4444))
            }
            if (s.credits < mod.price) {
                return@update s.copy(logs = appendLog(s.logs, "Need ${formatCr(mod.price)} to buy ${mod.name}.", 0xFFEF4444))
            }
            val currentFit = (s.shipFittings[ship.id] ?: ship.defaultModules).toMutableList()
            val slotCount = when (mod.slot) {
                ModuleSlotType.HIGH -> ship.highSlots
                ModuleSlotType.MID -> ship.midSlots
                ModuleSlotType.LOW -> ship.lowSlots
            }
            val existingSameSlotIndices = currentFit.mapIndexedNotNull { idx, id ->
                if (GameCatalog.moduleById[id]?.slot == mod.slot) idx else null
            }
            if (existingSameSlotIndices.size < slotCount) {
                currentFit.add(moduleId)
            } else if (existingSameSlotIndices.isNotEmpty()) {
                // Replace weakest module in that slot type
                val replaceIdx = existingSameSlotIndices.minByOrNull { GameCatalog.moduleById[currentFit[it]]?.price ?: 0L }
                    ?: existingSameSlotIndices.first()
                currentFit[replaceIdx] = moduleId
            }
            s.copy(
                credits = s.credits - mod.price,
                shipFittings = s.shipFittings + (ship.id to currentFit),
                modules = currentFit.mapIndexed { idx, id -> FittedModuleState(idx, id) },
                logs = appendLog(s.logs, "Fitted ${mod.name} to ${ship.name} (-${formatCr(mod.price)}).", 0xFF22C55E)
            )
        }
    }

    // === MOON FARMING ===

    fun deployMoonExtractor(systemId: String, moon: MoonDef) {
        _state.update { s ->
            if (s.moonExtractors.containsKey(moon.id)) return@update s
            val maxExt = s.skillLevels[SkillType.MOON_HARVESTING] ?: 1
            if (s.moonExtractors.size >= maxExt) {
                return@update s.copy(logs = appendLog(s.logs, "Max Moon Extractors reached ($maxExt). Train Moon Harvesting skill!", 0xFFFAAD3F))
            }
            val cost = 500_000L
            if (s.credits < cost) {
                return@update s.copy(logs = appendLog(s.logs, "Moon Extractor costs ${formatCr(cost)}.", 0xFFEF4444))
            }
            val ex = MoonExtractorState(
                moonId = moon.id,
                systemId = systemId,
                moonName = moon.name,
                oreType = moon.oreType,
                richness = moon.richness,
                level = 1,
                storedUnits = 10,
                maxStorageUnits = 250,
                lastTickMs = System.currentTimeMillis()
            )
            s.copy(
                credits = s.credits - cost,
                moonExtractors = s.moonExtractors + (moon.id to ex),
                scannedMoonIds = s.scannedMoonIds + moon.id,
                logs = appendLog(s.logs, "Deployed Moon Extractor on ${moon.name} (${moon.oreType.displayName})!", 0xFF22C55E)
            )
        }
    }

    fun upgradeMoonExtractor(moonId: String) {
        _state.update { s ->
            val ex = s.moonExtractors[moonId] ?: return@update s
            if (ex.level >= 5) return@update s
            val cost = 750_000L * ex.level
            if (s.credits < cost) {
                return@update s.copy(logs = appendLog(s.logs, "Upgrade costs ${formatCr(cost)}.", 0xFFEF4444))
            }
            val upgraded = ex.copy(
                level = ex.level + 1,
                maxStorageUnits = ex.maxStorageUnits + 250
            )
            s.copy(
                credits = s.credits - cost,
                moonExtractors = s.moonExtractors + (moonId to upgraded),
                logs = appendLog(s.logs, "Upgraded ${ex.moonName} Extractor to Tier ${upgraded.level}!", 0xFFFAAD3F)
            )
        }
    }

    fun collectMoonExtractor(moonId: String) {
        _state.update { s ->
            val ex = s.moonExtractors[moonId] ?: return@update s
            if (ex.storedUnits <= 0) return@update s
            val nextHangarMoons = s.hangarMoonOres.toMutableMap()
            nextHangarMoons[ex.oreType] = (nextHangarMoons[ex.oreType] ?: 0) + ex.storedUnits
            val estVal = ex.oreType.basePrice * ex.storedUnits
            s.copy(
                hangarMoonOres = nextHangarMoons,
                moonExtractors = s.moonExtractors + (moonId to ex.copy(storedUnits = 0, lastTickMs = System.currentTimeMillis())),
                logs = appendLog(s.logs, "Collected ${ex.storedUnits}x ${ex.oreType.displayName} (~${formatCr(estVal)}) to Hangar!", 0xFF22C55E)
            )
        }
    }

    // === CONQUEST UPGRADES ===

    fun upgradeConqueredSystem(systemId: String, upgradeType: String) {
        _state.update { s ->
            val cs = s.conqueredSystems[systemId] ?: return@update s
            val (cost, nextCs, label) = when (upgradeType) {
                "outpost" -> {
                    if (cs.hasOutpost) return@update s
                    Triple(12_000_000L, cs.copy(hasOutpost = true), "Sovereign Outpost Station")
                }
                "ore" -> {
                    if (cs.oreUpgradeLevel >= 3) return@update s
                    Triple(4_000_000L * (cs.oreUpgradeLevel + 1), cs.copy(oreUpgradeLevel = cs.oreUpgradeLevel + 1), "Ore Richness Array Lv ${cs.oreUpgradeLevel + 1}")
                }
                "anomaly" -> {
                    if (cs.anomalyUpgradeLevel >= 3) return@update s
                    Triple(4_500_000L * (cs.anomalyUpgradeLevel + 1), cs.copy(anomalyUpgradeLevel = cs.anomalyUpgradeLevel + 1), "Anomaly Hub Lv ${cs.anomalyUpgradeLevel + 1}")
                }
                "defense" -> {
                    if (cs.defenseLevel >= 3) return@update s
                    Triple(3_500_000L * (cs.defenseLevel + 1), cs.copy(defenseLevel = cs.defenseLevel + 1), "Defense Grid Lv ${cs.defenseLevel + 1}")
                }
                else -> return@update s
            }
            if (s.credits < cost) {
                return@update s.copy(logs = appendLog(s.logs, "Need ${formatCr(cost)} to build $label.", 0xFFEF4444))
            }
            val nextConq = s.conqueredSystems + (systemId to nextCs)
            val sites = if (s.currentSystemId == systemId) generateSitesForSystem(s.currentSystem, nextCs) else s.warpSites
            s.copy(
                credits = s.credits - cost,
                conqueredSystems = nextConq,
                warpSites = sites,
                logs = appendLog(s.logs, "Built $label in ${GalaxyMap.systemById[systemId]?.name}!", 0xFFF38020)
            )
        }
    }

    // === SKILLS & SETTINGS ===

    fun startSkillTraining(skill: SkillType) {
        _state.update { s ->
            val currentLvl = s.skillLevels[skill] ?: 1
            if (currentLvl >= 5) return@update s
            val targetLvl = currentLvl + 1
            val durationSec = skill.baseTrainSeconds * (1L shl (targetLvl - 1)) * (targetLvl - 1)
            val endsAt = System.currentTimeMillis() + durationSec * 1000L
            s.copy(
                activeTraining = SkillTrainingState(skill, targetLvl, endsAt),
                logs = appendLog(s.logs, "Training ${skill.displayName} Lv $targetLvl (${formatDuration(durationSec)}).", 0xFF38BDF8)
            )
        }
    }

    fun setOverlay(overlay: ActiveOverlay) {
        _state.update { it.copy(activeOverlay = overlay) }
    }

    fun updateSettings(transform: (GameSettings) -> GameSettings) {
        _state.update { s ->
            val next = s.copy(settings = transform(s.settings))
            saveManager.save(next)
            next
        }
    }

    // === PROCEDURAL SITE & ENTITY GENERATION ===

    private fun generateSitesForSystem(sys: StarSystemDef, sov: ConqueredSystemState?): List<WarpSite> {
        val list = mutableListOf<WarpSite>()
        if (sys.hasStation || sov?.hasOutpost == true) {
            val stName = sys.stationName ?: "${sys.name} Sovereign Outpost"
            list.add(WarpSite("station_${sys.id}", stName, WarpSiteType.STATION, "Dock, Market, Refine, Shipyard", 1.2f))
        }
        val oreNames = sys.availableOres().takeLast(3).joinToString(" / ") { it.displayName }
        for (i in 1..sys.beltCount) {
            list.add(
                WarpSite(
                    id = "belt_${sys.id}_$i",
                    name = "Asteroid Belt $i",
                    type = WarpSiteType.ASTEROID_BELT,
                    subtitle = oreNames,
                    distanceAu = 2.4f + i * 1.7f
                )
            )
        }
        val anomTiers = when (sys.securityBand) {
            SecurityBand.HIGH_SEC -> listOf("Pirate Hideout [Small]" to 1, "Pirate Refuge [Medium]" to 2)
            SecurityBand.LOW_SEC -> listOf("Cartel Rally Point [Medium]" to 3, "Syndicate Den [Large]" to 4)
            SecurityBand.NULL_SEC -> listOf("Null Raider Haven [Large]" to 5, "Dreadnought Sanctum [Elite]" to 6)
        }
        anomTiers.forEachIndexed { idx, (label, tier) ->
            val boostedTier = tier + (sov?.anomalyUpgradeLevel ?: 0)
            list.add(
                WarpSite(
                    id = "anom_${sys.id}_$idx",
                    name = label,
                    type = WarpSiteType.COMBAT_ANOMALY,
                    subtitle = "Combat Ratting • Tier $boostedTier",
                    distanceAu = 5.5f + idx * 3.1f,
                    difficultyTier = boostedTier
                )
            )
        }
        sys.moons.forEachIndexed { idx, moon ->
            list.add(
                WarpSite(
                    id = "moon_${moon.id}",
                    name = moon.name,
                    type = WarpSiteType.MOON,
                    subtitle = "Moon Mining • ${moon.oreType.displayName}",
                    distanceAu = 8.0f + idx * 2.5f,
                    moonId = moon.id
                )
            )
        }
        // Hidden stashes (2 per system — revealed via SCAN button!)
        list.add(
            WarpSite(
                id = "stash_${sys.id}_1",
                name = if (sys.security <= 0.0) "Covert Relic Vault" else "Derelict Data Cache",
                type = WarpSiteType.STASH_SITE,
                subtitle = "Hidden Signature • Loot & Salvage",
                distanceAu = 11.4f,
                difficultyTier = if (sys.security <= 0.0) 3 else if (sys.security <= 0.4) 2 else 1,
                discovered = false
            )
        )
        list.add(
            WarpSite(
                id = "stash_${sys.id}_2",
                name = if (sys.security <= -0.5) "Ancient Smuggler Stash" else "Abandoned Cargo Pocket",
                type = WarpSiteType.STASH_SITE,
                subtitle = "Hidden Signature • Rare Stash",
                distanceAu = 14.8f,
                difficultyTier = if (sys.security <= -0.5) 4 else if (sys.security <= 0.4) 2 else 1,
                discovered = false
            )
        )
        if (sys.isConquerable) {
            list.add(
                WarpSite(
                    id = "sov_${sys.id}",
                    name = if (sov != null) "Sovereignty Beacon [OWNED]" else "Sovereignty Conquest Beacon",
                    type = WarpSiteType.SOV_CONQUEST,
                    subtitle = if (sov != null) "Your Null-Sec Territory" else "Clear defenders & capture system",
                    distanceAu = 9.2f,
                    difficultyTier = if (sys.security <= -0.6) 6 else 5
                )
            )
        }
        sys.connections.forEachIndexed { idx, destId ->
            val dest = GalaxyMap.systemById[destId] ?: return@forEachIndexed
            list.add(
                WarpSite(
                    id = "gate_${sys.id}_$destId",
                    name = "Stargate -> ${dest.name}",
                    type = WarpSiteType.STARGATE,
                    subtitle = "${dest.region} (${formatSec(dest.security)})",
                    distanceAu = 16.0f + idx * 2.0f,
                    targetSystemId = destId
                )
            )
        }
        return list
    }

    private fun generateEntitiesForSite(sys: StarSystemDef, site: WarpSite, sov: ConqueredSystemState?): List<SpaceEntity> {
        val list = mutableListOf<SpaceEntity>()
        val rng = Random(site.id.hashCode() + (System.currentTimeMillis() / 60_000L).toInt())

        when (site.type) {
            WarpSiteType.STATION -> {
                list.add(
                    SpaceEntity(
                        id = "ent_${site.id}",
                        name = site.name,
                        type = EntityType.STATION,
                        x = 0f, y = 0f, z = -12f, radius = 3.2f
                    )
                )
            }
            WarpSiteType.ASTEROID_BELT -> {
                val ores = sys.availableOres()
                val rockCount = 11 + (sov?.oreUpgradeLevel ?: 0) * 2
                val sizeBoost = 1.0 + (sov?.oreUpgradeLevel ?: 0) * 0.35
                for (i in 0 until rockCount) {
                    val angle = (i.toFloat() / rockCount) * (PI * 1.4f).toFloat() - 2.2f
                    val dist = 7.5f + rng.nextFloat() * 11f
                    val ore = ores[rng.nextInt(ores.size)]
                    val baseUnits = (400..1600).random(rng)
                    val units = ((baseUnits / ore.volumeM3.coerceAtLeast(0.4)) * sizeBoost).toInt().coerceIn(35, 3500)
                    list.add(
                        SpaceEntity(
                            id = "rock_${site.id}_$i",
                            name = "${ore.displayName} Asteroid",
                            type = EntityType.ASTEROID,
                            x = cos(angle) * dist,
                            y = (rng.nextFloat() - 0.5f) * 3.5f,
                            z = sin(angle) * dist - 4f,
                            radius = 0.85f + rng.nextFloat() * 0.9f,
                            oreType = ore,
                            remainingUnits = units,
                            maxUnits = units,
                            seed = rng.nextFloat() * 100f
                        )
                    )
                }
                // Occasional belt pirate in Low-Sec / Null-Sec!
                if (sys.security <= 0.4) {
                    val beltRats = if (sys.security <= 0.0) 2 else 1
                    val tier = if (sys.security <= -0.5) 4 else if (sys.security <= 0.0) 3 else 2
                    for (r in 0 until beltRats) {
                        list.add(createPirateRat("belt_rat_${site.id}_$r", tier, -9f + r * 6f, -12f, rng))
                    }
                }
            }
            WarpSiteType.COMBAT_ANOMALY -> {
                val count = (3 + site.difficultyTier).coerceAtMost(8)
                for (i in 0 until count) {
                    val angle = (i.toFloat() / count) * (PI * 2f).toFloat()
                    val dist = 10f + rng.nextFloat() * 6f
                    val ratTier = (site.difficultyTier - (if (i > 1) 1 else 0)).coerceAtLeast(1)
                    list.add(createPirateRat("rat_${site.id}_$i", ratTier, cos(angle) * dist, sin(angle) * dist - 5f, rng))
                }
            }
            WarpSiteType.MOON -> {
                val moon = sys.moons.firstOrNull { it.id == site.moonId }
                list.add(
                    SpaceEntity(
                        id = "moon_ent_${site.moonId}",
                        name = moon?.name ?: site.name,
                        type = EntityType.MOON_NODE,
                        x = 0f, y = 1.2f, z = -15f, radius = 3.8f,
                        moonId = site.moonId
                    )
                )
            }
            WarpSiteType.STASH_SITE -> {
                val stashCount = 3
                for (i in 0 until stashCount) {
                    val angle = -1.2f + i * 1.2f
                    val dist = 8f + i * 2.5f
                    val loot = mutableMapOf<LootItemType, Int>()
                    loot[LootItemType.OPTICAL_CIRCUIT] = rng.nextInt(1, 2 + site.difficultyTier)
                    if (site.difficultyTier >= 2) loot[LootItemType.ANCIENT_CORE] = rng.nextInt(1, 2)
                    if (site.difficultyTier >= 3) loot[LootItemType.FACTION_DATACORE] = 1
                    if (site.difficultyTier >= 4) loot[LootItemType.COVERT_CHIP] = 1
                    val cr = (4_500L * site.difficultyTier * site.difficultyTier) + rng.nextLong(1_000L, 6_000L)
                    list.add(
                        SpaceEntity(
                            id = "stash_${site.id}_$i",
                            name = "${site.name} #${i + 1}",
                            type = EntityType.STASH,
                            x = cos(angle) * dist,
                            y = (rng.nextFloat() - 0.5f) * 2f,
                            z = sin(angle) * dist - 6f,
                            radius = 1.0f,
                            lootItems = loot,
                            lootCredits = cr
                        )
                    )
                }
            }
            WarpSiteType.SOV_CONQUEST -> {
                val alreadyOwned = sov != null
                list.add(
                    SpaceEntity(
                        id = "sov_beacon_${sys.id}",
                        name = if (alreadyOwned) "${sys.name} Sovereignty [CLAIMED]" else "${sys.name} Sovereignty Beacon",
                        type = EntityType.SOV_BEACON,
                        x = 0f, y = 0f, z = -11f, radius = 2.4f,
                        crackProgress = if (alreadyOwned) 1f else 0f
                    )
                )
                if (!alreadyOwned) {
                    val defenders = if (sys.security <= -0.6) 5 else 4
                    for (i in 0 until defenders) {
                        val angle = (i.toFloat() / defenders) * (PI * 2f).toFloat()
                        list.add(createPirateRat("sov_def_${sys.id}_$i", site.difficultyTier, cos(angle) * 11f, sin(angle) * 11f - 9f, rng))
                    }
                }
            }
            WarpSiteType.STARGATE -> {
                list.add(
                    SpaceEntity(
                        id = "gate_ent_${site.id}",
                        name = site.name,
                        type = EntityType.STARGATE,
                        x = 0f, y = 0f, z = -12f, radius = 2.8f,
                        targetSystemId = site.targetSystemId
                    )
                )
            }
        }
        return list
    }

    private fun createPirateRat(id: String, tier: Int, x: Float, z: Float, rng: Random): SpaceEntity {
        return when (tier.coerceIn(1, 6)) {
            1 -> SpaceEntity(
                id, "Corsair Scout", EntityType.PIRATE_RAT, x, (rng.nextFloat() - 0.5f) * 2f, z, 0.7f,
                shield = 110f, maxShield = 110f, armor = 80f, maxArmor = 80f, hull = 70f, maxHull = 70f,
                dps = 8f, attackRangeKm = 14f, bountyCr = 1_350L + rng.nextLong(400L), speedMs = 240f, shipShapeId = 3
            )
            2 -> SpaceEntity(
                id, "Raider Frigate", EntityType.PIRATE_RAT, x, (rng.nextFloat() - 0.5f) * 2f, z, 0.85f,
                shield = 280f, maxShield = 280f, armor = 220f, maxArmor = 220f, hull = 180f, maxHull = 180f,
                dps = 18f, attackRangeKm = 18f, bountyCr = 4_800L + rng.nextLong(1_200L), speedMs = 230f, shipShapeId = 3
            )
            3 -> SpaceEntity(
                id, "Syndicate Destroyer", EntityType.PIRATE_RAT, x, (rng.nextFloat() - 0.5f) * 2f, z, 1.05f,
                shield = 720f, maxShield = 720f, armor = 580f, maxArmor = 580f, hull = 460f, maxHull = 460f,
                dps = 42f, attackRangeKm = 22f, bountyCr = 16_500L + rng.nextLong(4_500L), speedMs = 195f, shipShapeId = 3
            )
            4 -> SpaceEntity(
                id, "Cartel Cruiser", EntityType.PIRATE_RAT, x, (rng.nextFloat() - 0.5f) * 2f, z, 1.3f,
                shield = 1_950f, maxShield = 1_950f, armor = 1_550f, maxArmor = 1_550f, hull = 1_200f, maxHull = 1_200f,
                dps = 95f, attackRangeKm = 28f, bountyCr = 54_000L + rng.nextLong(14_000L), speedMs = 165f, shipShapeId = 4
            )
            5 -> SpaceEntity(
                id, "Null Warlord Battlecruiser", EntityType.PIRATE_RAT, x, (rng.nextFloat() - 0.5f) * 2f, z, 1.65f,
                shield = 4_800f, maxShield = 4_800f, armor = 3_900f, maxArmor = 3_900f, hull = 3_100f, maxHull = 3_100f,
                dps = 195f, attackRangeKm = 34f, bountyCr = 165_000L + rng.nextLong(35_000L), speedMs = 140f, shipShapeId = 4
            )
            else -> SpaceEntity(
                id, "Abyssal Dreadnought", EntityType.PIRATE_RAT, x, (rng.nextFloat() - 0.5f) * 2f, z, 2.2f,
                shield = 12_500f, maxShield = 12_500f, armor = 10_200f, maxArmor = 10_200f, hull = 8_400f, maxHull = 8_400f,
                dps = 380f, attackRangeKm = 42f, bountyCr = 480_000L + rng.nextLong(95_000L), speedMs = 105f, shipShapeId = 5
            )
        }
    }

    private fun appendLog(logs: List<CombatLogEntry>, msg: String, colorHex: Long): List<CombatLogEntry> {
        return (listOf(CombatLogEntry(System.currentTimeMillis(), msg, colorHex)) + logs).take(24)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)
}

fun formatCr(amount: Long): String {
    val abs = kotlin.math.abs(amount)
    val sign = if (amount < 0) "-" else ""
    return when {
        abs >= 1_000_000_000L -> "${sign}${String.format("%.2fB CR", abs / 1_000_000_000.0)}"
        abs >= 1_000_000L -> "${sign}${String.format("%.2fM CR", abs / 1_000_000.0)}"
        abs >= 10_000L -> "${sign}${String.format("%.1fK CR", abs / 1_000.0)}"
        else -> "${sign}%,d CR".format(abs)
    }
}

fun formatSec(sec: Double): String = String.format("%+.1f", sec).replace("+0.0", "0.0")

fun formatDuration(seconds: Long): String {
    val s = seconds.coerceAtLeast(0L)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return when {
        h > 0 -> "${h}h ${m}m"
        m > 0 -> "${m}m ${sec}s"
        else -> "${sec}s"
    }
}
