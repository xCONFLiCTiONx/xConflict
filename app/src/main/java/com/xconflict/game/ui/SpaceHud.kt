package com.xconflict.game.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xconflict.game.engine.GameEngine
import com.xconflict.game.engine.formatCr
import com.xconflict.game.engine.formatSec
import com.xconflict.game.model.*
import kotlin.math.hypot

@Composable
fun SpaceHud(
    state: GameState,
    engine: GameEngine,
    onResetCamera: () -> Unit
) {
    val baseDensity = LocalDensity.current
    val hudScale = state.settings.hudScale.coerceIn(0.75f, 1.75f)
    var overviewTab by remember { mutableIntStateOf(0) } // 0 = Local, 1 = Warp
    var overviewCollapsed by remember { mutableStateOf(false) }

    CompositionLocalProvider(
        LocalDensity provides Density(
            density = baseDensity.density * hudScale,
            fontScale = baseDensity.fontScale
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp)
        ) {
            // === TOP-LEFT: SYSTEM, SECURITY, WALLET & AUTOPILOT ===
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .widthIn(max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    color = XColors.CardGlass,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, XColors.BorderDark)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val secColor = Color(state.currentSystem.securityBand.colorHex)
                            Box(
                                modifier = Modifier
                                    .background(secColor.copy(alpha = 0.2f), RoundedCornerShape(5.dp))
                                    .border(1.dp, secColor, RoundedCornerShape(5.dp))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = formatSec(state.currentSystem.security),
                                    color = secColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = state.currentSystem.name,
                                color = XColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (state.conqueredSystems.containsKey(state.currentSystemId)) {
                                Text(
                                    text = "SOV",
                                    color = XColors.OrangeBright,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier
                                        .background(XColors.OrangeTint, RoundedCornerShape(4.dp))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Text(
                            text = "${state.currentSystem.region} • ${state.currentSiteName}",
                            color = XColors.TextMuted,
                            fontSize = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(3.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.clickable { engine.setOverlay(ActiveOverlay.WEALTH) }
                        ) {
                            Text(
                                text = formatCr(state.credits),
                                color = XColors.OrangeBright,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "NW ${formatCr(state.estimateNetWorth())}",
                                color = XColors.TextSubtle,
                                fontSize = 9.sp
                            )
                        }
                    }
                }

                // Autopilot quick-jump bar
                if (state.autopilotRoute.isNotEmpty()) {
                    val nextSysName = GalaxyMap.systemById[state.autopilotRoute.first()]?.name ?: "Next"
                    Surface(
                        color = XColors.OrangeTint.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, XColors.Orange)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "ROUTE: ${state.autopilotRoute.size}j -> $nextSysName",
                                color = XColors.OrangeBright,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            HudPillButton("JUMP", XColors.Orange, XColors.BgDark) {
                                engine.jumpNextAutopilotHop()
                            }
                        }
                    }
                }
            }

            // === TOP-CENTER: LOCKED TARGETS & WARP BANNER ===
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (state.flightMode == FlightMode.WARPING) {
                    Surface(
                        color = XColors.CyanTint.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, XColors.Cyan)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "WARPING -> ${state.warpTargetSiteName ?: "Destination"}",
                                color = XColors.Cyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${(state.warpProgress * 100).toInt()}%",
                                color = XColors.TextPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (state.lockedEntityIds.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        items(state.lockedEntityIds) { id ->
                            val e = state.entities.firstOrNull { it.id == id } ?: return@items
                            val selected = state.selectedEntityId == id
                            LockedTargetChip(
                                entity = e,
                                selected = selected,
                                onSelect = { engine.selectEntity(id) },
                                onUnlock = { engine.toggleLockEntity(id) }
                            )
                        }
                    }
                }
            }

            // === TOP-RIGHT: NAVIGATION DOCK & QUICK HUD ZOOM ===
            Row(
                modifier = Modifier.align(Alignment.TopEnd),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudPillButton("SCAN", XColors.CyanTint, XColors.Cyan, XColors.Cyan) {
                    engine.triggerSystemScan()
                }
                val hasDock = state.currentSystem.hasStation || state.conqueredSystems[state.currentSystemId]?.hasOutpost == true
                if (hasDock) {
                    HudPillButton("DOCK", XColors.GreenTint, XColors.Green, XColors.Green) {
                        engine.dockAtCurrentStation()
                    }
                }
                HudPillButton("MAP", XColors.CardGlass, XColors.TextPrimary, XColors.BorderDark) {
                    engine.setOverlay(ActiveOverlay.STAR_MAP)
                }
                HudPillButton("MOONS", XColors.CardGlass, XColors.TextPrimary, XColors.BorderDark) {
                    engine.setOverlay(ActiveOverlay.MOONS)
                }
                HudPillButton("SOV", XColors.CardGlass, XColors.OrangeBright, XColors.BorderDark) {
                    engine.setOverlay(ActiveOverlay.CONQUEST)
                }
                HudPillButton("SKILLS", XColors.CardGlass, XColors.TextPrimary, XColors.BorderDark) {
                    engine.setOverlay(ActiveOverlay.SKILLS)
                }
                HudPillButton("WEALTH", XColors.CardGlass, XColors.OrangeBright, XColors.BorderDark) {
                    engine.setOverlay(ActiveOverlay.WEALTH)
                }
                HudPillButton("SET", XColors.CardGlass, XColors.TextMuted, XColors.BorderDark) {
                    engine.setOverlay(ActiveOverlay.SETTINGS)
                }
            }

            // === RIGHT SIDE: OVERVIEW & WARP PANEL ===
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(top = 34.dp, bottom = 74.dp)
                    .width(if (overviewCollapsed) 42.dp else 215.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    color = XColors.CardGlass,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, XColors.BorderDark),
                    modifier = Modifier.weight(1f)
                ) {
                    if (overviewCollapsed) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable { overviewCollapsed = false },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("OVW", color = XColors.OrangeBright, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OverviewTabButton("LOCAL (${state.entities.size})", overviewTab == 0, Modifier.weight(1f)) {
                                    overviewTab = 0
                                }
                                OverviewTabButton("WARP", overviewTab == 1, Modifier.weight(1f)) {
                                    overviewTab = 1
                                }
                                Text(
                                    text = "–",
                                    color = XColors.TextMuted,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable { overviewCollapsed = true }
                                        .padding(horizontal = 4.dp)
                                )
                            }
                            Spacer(Modifier.height(4.dp))

                            if (overviewTab == 0) {
                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    items(state.entities, key = { it.id }) { entity ->
                                        val distKm = hypot(entity.x - state.shipX, entity.z - state.shipZ) * 1.6f
                                        val isSelected = state.selectedEntityId == entity.id
                                        val isLocked = entity.id in state.lockedEntityIds
                                        OverviewEntityRow(
                                            entity = entity,
                                            distKm = distKm,
                                            isSelected = isSelected,
                                            isLocked = isLocked,
                                            onClick = { engine.selectEntity(entity.id) }
                                        )
                                    }
                                }

                                // Tactical actions for selected entity
                                val sel = state.entities.firstOrNull { it.id == state.selectedEntityId }
                                if (sel != null) {
                                    HorizontalDivider(color = XColors.BorderDark, modifier = Modifier.padding(vertical = 3.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        val isLocked = sel.id in state.lockedEntityIds
                                        HudActionSmall(
                                            if (isLocked) "UNLOCK" else "LOCK",
                                            if (isLocked) XColors.OrangeTint else XColors.RaisedDark,
                                            if (isLocked) XColors.OrangeBright else XColors.TextPrimary,
                                            Modifier.weight(1f)
                                        ) { engine.toggleLockEntity(sel.id) }

                                        HudActionSmall("ORBIT", XColors.RaisedDark, XColors.TextPrimary, Modifier.weight(1f)) {
                                            engine.setFlightMode(FlightMode.ORBIT)
                                        }

                                        val ctxLabel = when (sel.type) {
                                            EntityType.WRECK -> "LOOT"
                                            EntityType.STASH -> "CRACK"
                                            EntityType.SOV_BEACON -> "CLAIM"
                                            EntityType.STATION -> "DOCK"
                                            EntityType.STARGATE -> "JUMP"
                                            EntityType.MOON_NODE -> "MOON"
                                            else -> "APPR"
                                        }
                                        HudActionSmall(ctxLabel, XColors.Orange, XColors.BgDark, Modifier.weight(1f)) {
                                            if (sel.type == EntityType.ASTEROID || sel.type == EntityType.PIRATE_RAT) {
                                                engine.setFlightMode(FlightMode.APPROACH)
                                            } else {
                                                engine.interactWithEntity(sel.id)
                                            }
                                        }
                                    }
                                }
                            } else {
                                // WARP SITES LIST
                                val visibleSites = state.warpSites.filter { it.discovered }
                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    items(visibleSites, key = { it.id }) { site ->
                                        WarpSiteRow(
                                            site = site,
                                            isCurrent = site.id == state.currentSiteId,
                                            onWarp = { engine.warpToSite(site.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // === BOTTOM-LEFT: COMPACT ACTIVITY LOG + CAMERA/CARGO ===
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .widthIn(max = 225.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    HudPillButton("CARGO ${(state.oreHoldUsedM3() / state.oreHoldCapacityM3().coerceAtLeast(1.0) * 100).toInt()}%", XColors.CardGlass, XColors.OrangeBright, XColors.BorderDark) {
                        engine.setOverlay(ActiveOverlay.CARGO)
                    }
                    HudPillButton("CAM", XColors.CardGlass, XColors.TextMuted, XColors.BorderDark) {
                        onResetCamera()
                    }
                    HudPillButton("HUD-", XColors.CardGlass, XColors.TextMuted, XColors.BorderDark) {
                        engine.updateSettings { it.copy(hudScale = (it.hudScale - 0.1f).coerceIn(0.75f, 1.75f)) }
                    }
                    HudPillButton("HUD+", XColors.CardGlass, XColors.OrangeBright, XColors.BorderDark) {
                        engine.updateSettings { it.copy(hudScale = (it.hudScale + 0.1f).coerceIn(0.75f, 1.75f)) }
                    }
                }
                Surface(
                    color = XColors.CardGlass,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, XColors.BorderDark)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)) {
                        state.logs.take(3).forEach { entry ->
                            Text(
                                text = entry.message,
                                color = Color(entry.colorHex),
                                fontSize = 8.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // === BOTTOM-CENTER: EVE-STYLE SHIP CAPACITOR & HEALTH WHEEL ===
            ShipStatusWheel(
                state = state,
                modifier = Modifier.align(Alignment.BottomCenter),
                onStop = { engine.setFlightMode(FlightMode.IDLE) }
            )

            // === BOTTOM-RIGHT: ACTIVE MODULE RACK + DRONES ===
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                if (state.activeShip.droneBandwidth > 0) {
                    ModuleButton(
                        label = "DRN",
                        sub = "${state.activeShip.droneBandwidth}",
                        active = state.dronesDeployed,
                        progress = if (state.dronesDeployed) 1f else 0f,
                        accent = XColors.Cyan,
                        onClick = { engine.toggleDrones() }
                    )
                }
                state.modules.forEach { mod ->
                    val def = GameCatalog.moduleById[mod.moduleId] ?: return@forEach
                    if (def.cycleSeconds <= 0f) return@forEach // Passive modules stay fitted silently
                    val accent = when (def.category) {
                        ModuleCategory.MINING_LASER, ModuleCategory.STRIP_MINER -> XColors.Orange
                        ModuleCategory.TURRET, ModuleCategory.MISSILE -> XColors.Red
                        ModuleCategory.SHIELD_BOOSTER -> XColors.Cyan
                        ModuleCategory.ARMOR_REPAIRER -> XColors.OrangeBright
                        ModuleCategory.CAP_BATTERY -> XColors.Green
                        else -> XColors.Purple
                    }
                    ModuleButton(
                        label = def.shortName,
                        sub = if (mod.active) "ON" else "OFF",
                        active = mod.active,
                        progress = mod.cycleProgress,
                        accent = accent,
                        onClick = { engine.toggleModule(mod.slotIndex) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ShipStatusWheel(
    state: GameState,
    modifier: Modifier = Modifier,
    onStop: () -> Unit
) {
    val shieldFrac = (state.shield / state.maxShield.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val armorFrac = (state.armor / state.maxArmor.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val hullFrac = (state.hull / state.maxHull.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val capFrac = (state.capacitor / state.maxCapacitor.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val oreFrac = (state.oreHoldUsedM3() / state.oreHoldCapacityM3().coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)

    Surface(
        color = XColors.CardGlass,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, XColors.BorderDark),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clickable { onStop() },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeW = 4.dp.toPx()
                    // Shield outer arc
                    drawArc(XColors.RaisedDark, 150f, 240f, false, style = Stroke(strokeW, cap = StrokeCap.Round))
                    drawArc(XColors.Cyan, 150f, 240f * shieldFrac, false, style = Stroke(strokeW, cap = StrokeCap.Round))

                    // Armor middle arc
                    val pad1 = 6.dp.toPx()
                    drawArc(
                        XColors.RaisedDark, 150f, 240f, false,
                        topLeft = Offset(pad1, pad1),
                        size = Size(size.width - pad1 * 2, size.height - pad1 * 2),
                        style = Stroke(strokeW, cap = StrokeCap.Round)
                    )
                    drawArc(
                        XColors.OrangeBright, 150f, 240f * armorFrac, false,
                        topLeft = Offset(pad1, pad1),
                        size = Size(size.width - pad1 * 2, size.height - pad1 * 2),
                        style = Stroke(strokeW, cap = StrokeCap.Round)
                    )

                    // Hull inner arc
                    val pad2 = 12.dp.toPx()
                    drawArc(
                        XColors.RaisedDark, 150f, 240f, false,
                        topLeft = Offset(pad2, pad2),
                        size = Size(size.width - pad2 * 2, size.height - pad2 * 2),
                        style = Stroke(strokeW, cap = StrokeCap.Round)
                    )
                    drawArc(
                        XColors.Red, 150f, 240f * hullFrac, false,
                        topLeft = Offset(pad2, pad2),
                        size = Size(size.width - pad2 * 2, size.height - pad2 * 2),
                        style = Stroke(strokeW, cap = StrokeCap.Round)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${(capFrac * 100).toInt()}%",
                        color = XColors.Orange,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "CAP",
                        color = XColors.TextSubtle,
                        fontSize = 7.sp
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = state.activeShip.name,
                    color = XColors.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${state.shipSpeedMs.toInt()} m/s • ${state.flightMode.name}",
                    color = XColors.TextMuted,
                    fontSize = 8.5.sp
                )
                // Ore hold mini progress bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("ORE", color = XColors.OrangeBright, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    Box(
                        modifier = Modifier
                            .width(68.dp)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(XColors.RaisedDark)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(oreFrac)
                                .background(if (oreFrac > 0.9f) XColors.Red else XColors.Orange)
                        )
                    }
                    Text(
                        text = "${state.oreHoldUsedM3().toInt()}/${state.oreHoldCapacityM3().toInt()}m³",
                        color = XColors.TextSubtle,
                        fontSize = 8.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ModuleButton(
    label: String,
    sub: String,
    active: Boolean,
    progress: Float,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(if (active) accent.copy(alpha = 0.22f) else XColors.CardGlass)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sw = 3.dp.toPx()
            drawCircle(
                color = if (active) accent.copy(alpha = 0.35f) else XColors.BorderDark,
                style = Stroke(sw)
            )
            if (active) {
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0.05f, 1f),
                    useCenter = false,
                    style = Stroke(sw, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                color = if (active) XColors.TextPrimary else XColors.TextMuted,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = sub,
                color = if (active) accent else XColors.TextSubtle,
                fontSize = 7.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun LockedTargetChip(
    entity: SpaceEntity,
    selected: Boolean,
    onSelect: () -> Unit,
    onUnlock: () -> Unit
) {
    Surface(
        color = if (selected) XColors.OrangeTint.copy(alpha = 0.95f) else XColors.CardGlass,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (selected) XColors.Orange else XColors.BorderDark),
        modifier = Modifier.clickable { onSelect() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Column {
                Text(
                    text = entity.name,
                    color = XColors.TextPrimary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                when (entity.type) {
                    EntityType.ASTEROID -> {
                        Text(
                            text = "${entity.remainingUnits} units",
                            color = Color(entity.oreType?.colorHex ?: 0xFFFAAD3F),
                            fontSize = 8.sp
                        )
                    }
                    EntityType.PIRATE_RAT -> {
                        val hpPct = (((entity.shield + entity.armor + entity.hull) /
                            (entity.maxShield + entity.maxArmor + entity.maxHull).coerceAtLeast(1f)) * 100).toInt()
                        Text("HP $hpPct%", color = XColors.Red, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    }
                    else -> {
                        Text("${(entity.crackProgress * 100).toInt()}%", color = XColors.Cyan, fontSize = 8.sp)
                    }
                }
            }
            Text(
                text = "✕",
                color = XColors.TextMuted,
                fontSize = 9.sp,
                modifier = Modifier.clickable { onUnlock() }.padding(2.dp)
            )
        }
    }
}

@Composable
private fun OverviewEntityRow(
    entity: SpaceEntity,
    distKm: Float,
    isSelected: Boolean,
    isLocked: Boolean,
    onClick: () -> Unit
) {
    val dotColor = when (entity.type) {
        EntityType.ASTEROID -> Color(entity.oreType?.colorHex ?: 0xFFFAAD3F)
        EntityType.PIRATE_RAT -> XColors.Red
        EntityType.WRECK -> XColors.TextMuted
        EntityType.STASH -> XColors.Cyan
        EntityType.MOON_NODE -> XColors.OrangeBright
        EntityType.SOV_BEACON -> XColors.Purple
        EntityType.STATION -> XColors.Green
        EntityType.STARGATE -> XColors.Cyan
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (isSelected) XColors.OrangeTint else XColors.RaisedDark.copy(alpha = 0.65f))
            .border(
                width = 1.dp,
                color = if (isLocked) XColors.Orange else if (isSelected) XColors.BorderHover else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dotColor))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entity.name,
                color = XColors.TextPrimary,
                fontSize = 9.5.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = when (entity.type) {
                EntityType.ASTEROID -> "${entity.remainingUnits}u • ${formatCr(entity.oreType?.basePrice ?: 0L)}/u"
                EntityType.PIRATE_RAT -> "Bounty ${formatCr(entity.bountyCr)}"
                EntityType.WRECK -> "Lootable Wreck"
                EntityType.STASH -> "Decrypt ${(entity.crackProgress * 100).toInt()}%"
                EntityType.SOV_BEACON -> "Capture ${(entity.crackProgress * 100).toInt()}%"
                else -> entity.type.name
            }
            Text(sub, color = XColors.TextSubtle, fontSize = 8.sp, maxLines = 1)
        }
        Text(
            text = "${distKm.toInt()}km",
            color = XColors.TextMuted,
            fontSize = 8.5.sp
        )
    }
}

@Composable
private fun WarpSiteRow(
    site: WarpSite,
    isCurrent: Boolean,
    onWarp: () -> Unit
) {
    val accent = when (site.type) {
        WarpSiteType.ASTEROID_BELT -> XColors.OrangeBright
        WarpSiteType.COMBAT_ANOMALY -> XColors.Red
        WarpSiteType.MOON -> XColors.Orange
        WarpSiteType.STASH_SITE -> XColors.Cyan
        WarpSiteType.SOV_CONQUEST -> XColors.Purple
        WarpSiteType.STATION -> XColors.Green
        WarpSiteType.STARGATE -> XColors.Cyan
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (isCurrent) XColors.OrangeTint else XColors.RaisedDark.copy(alpha = 0.65f))
            .clickable { onWarp() }
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(accent))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = site.name,
                color = XColors.TextPrimary,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = site.subtitle,
                color = XColors.TextSubtle,
                fontSize = 8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = if (site.type == WarpSiteType.STARGATE) "JUMP" else if (isCurrent) "HERE" else "WARP",
            color = accent,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun OverviewTabButton(text: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) XColors.OrangeTint else XColors.RaisedDark)
            .border(1.dp, if (active) XColors.Orange else XColors.BorderDark, RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (active) XColors.OrangeBright else XColors.TextMuted,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun HudPillButton(
    text: String,
    bg: Color,
    fg: Color,
    border: Color = bg,
    onClick: () -> Unit
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, border),
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun HudActionSmall(
    text: String,
    bg: Color,
    fg: Color,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .clickable { onClick() }
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
    }
}
