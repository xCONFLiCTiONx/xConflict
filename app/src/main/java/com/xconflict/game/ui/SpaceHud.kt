package com.xconflict.game.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.xconflict.game.render.ProjectedEntity
import com.xconflict.game.render.SpaceGLRenderer
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Composable
fun SpaceHud(
    state: GameState,
    engine: GameEngine,
    rendererProvider: () -> SpaceGLRenderer?,
    onResetCamera: () -> Unit
) {
    // 1. Live 3D-Projected Tactical Brackets Layer (in raw pixel space, always behind HUD!)
    if (state.activeOverlay == ActiveOverlay.NONE && state.flightMode != FlightMode.WARPING && state.flightMode != FlightMode.JUMPING) {
        TacticalBracketsLayer(
            state = state,
            rendererProvider = rendererProvider
        )
    }

    if (state.activeOverlay != ActiveOverlay.NONE) return

    val baseDensity = LocalDensity.current
    val hudScale = state.settings.hudScale.coerceIn(0.75f, 1.75f)
    var overviewTab by remember { mutableIntStateOf(0) } // 0 = Local, 1 = Warp
    var overviewFilter by remember { mutableIntStateOf(0) } // 0=All, 1=Ore, 2=Hostiles, 3=Gates/Nav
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
                .displayCutoutPadding()
                .padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            // === TOP-LEFT: COMPACT TELEMETRY, SAFETY STATUS & 2x3 NEOCOM POD ===
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .widthIn(max = 220.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    color = XColors.CardGlass,
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, XColors.BorderDark)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                val secColor = Color(state.currentSystem.securityBand.colorHex)
                                Box(
                                    modifier = Modifier
                                        .background(secColor.copy(alpha = 0.18f), RoundedCornerShape(4.dp))
                                        .border(1.dp, secColor, RoundedCornerShape(4.dp))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = formatSec(state.currentSystem.security),
                                        color = secColor,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Text(
                                    text = state.currentSystem.name,
                                    color = XColors.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (state.conqueredSystems.containsKey(state.currentSystemId)) {
                                    Text(
                                        text = "SOV",
                                        color = XColors.OrangeBright,
                                        fontSize = 7.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier
                                            .background(XColors.OrangeTint, RoundedCornerShape(3.dp))
                                            .border(1.dp, XColors.Orange.copy(alpha = 0.6f), RoundedCornerShape(3.dp))
                                            .padding(horizontal = 3.dp, vertical = 0.5.dp)
                                    )
                                }
                            }
                            Text(
                                text = formatCr(state.credits),
                                color = XColors.OrangeBright,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.clickable { engine.setOverlay(ActiveOverlay.WEALTH) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${state.currentSystem.region} • ${state.currentSiteName}",
                                color = XColors.TextMuted,
                                fontSize = 8.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "NW ${formatCr(state.estimateNetWorth())}",
                                color = XColors.TextSubtle,
                                fontSize = 7.5.sp,
                                modifier = Modifier.clickable { engine.setOverlay(ActiveOverlay.WEALTH) }
                            )
                        }
                    }
                }

                // Live Safety / Danger / Cloak / Tether Status Pill
                val statusBadge: Triple<String, Color, Color>? = when {
                    state.dangerAlertText != null -> Triple(state.dangerAlertText, XColors.Red, XColors.RedTint)
                    state.isInCitadelTether -> Triple("CITADEL TETHER • SAFE", XColors.Green, XColors.GreenTint)
                    state.gateCloakRemainingSec > 0f -> Triple("GATE CLOAK ${ceil(state.gateCloakRemainingSec).toInt()}s", XColors.Cyan, XColors.CyanTint)
                    state.currentSystem.security >= 0.5 -> Triple("CONCORD SECURE", XColors.Cyan, XColors.CardGlass)
                    else -> null
                }
                if (statusBadge != null) {
                    Surface(
                        color = statusBadge.third.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, statusBadge.second.copy(alpha = 0.85f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(statusBadge.second)
                            )
                            Text(
                                text = statusBadge.first,
                                color = statusBadge.second,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Compact 2x3 NeoCom Pod cleanly stacked below Status Pill
                Surface(
                    color = XColors.CardGlass,
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, XColors.BorderDark)
                ) {
                    Column(
                        modifier = Modifier.padding(3.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            NeoComItem(Icons.Rounded.Public, "MAP", XColors.Cyan) {
                                engine.setOverlay(ActiveOverlay.STAR_MAP)
                            }
                            NeoComItem(Icons.Rounded.Brightness3, "MOONS", XColors.OrangeBright) {
                                engine.setOverlay(ActiveOverlay.MOONS)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            NeoComItem(Icons.Rounded.Shield, "SOV", XColors.Purple) {
                                engine.setOverlay(ActiveOverlay.CONQUEST)
                            }
                            NeoComItem(
                                icon = Icons.Rounded.School,
                                label = "SKILLS",
                                accent = if (state.activeTraining != null) XColors.Green else XColors.TextPrimary,
                                showDot = state.activeTraining != null
                            ) {
                                engine.setOverlay(ActiveOverlay.SKILLS)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            NeoComItem(Icons.Rounded.AccountBalanceWallet, "WEALTH", XColors.Orange) {
                                engine.setOverlay(ActiveOverlay.WEALTH)
                            }
                            NeoComItem(Icons.Rounded.Settings, "SET", XColors.TextMuted) {
                                engine.setOverlay(ActiveOverlay.SETTINGS)
                            }
                        }
                    }
                }
            }

            // === TOP-CENTER: AUTOPILOT ROUTE RIBBON, WARP/JUMP BANNER & LOCKED TARGETS ===
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 285.dp)
                    .padding(top = 1.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (state.autopilotRoute.isNotEmpty()) {
                    val nextSysName = GalaxyMap.systemById[state.autopilotRoute.first()]?.name ?: "Next"
                    Surface(
                        color = XColors.OrangeTint.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, XColors.Orange)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                state.autopilotRoute.take(5).forEach { hopId ->
                                    val hopSys = GalaxyMap.systemById[hopId]
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(Color(hopSys?.securityBand?.colorHex ?: 0xFFA1A1AA))
                                    )
                                }
                            }
                            Text(
                                text = "${state.autopilotRoute.size}j -> $nextSysName",
                                color = XColors.OrangeBright,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            HudPillButton(
                                text = if (state.autopilotActive) "AUTO" else "MANUAL",
                                bg = if (state.autopilotActive) XColors.Green else XColors.RaisedDark,
                                fg = if (state.autopilotActive) XColors.BgDark else XColors.TextPrimary,
                                border = if (state.autopilotActive) XColors.Green else XColors.BorderHover
                            ) { engine.toggleAutopilot() }
                            HudPillButton("JUMP", XColors.Orange, XColors.BgDark) {
                                engine.jumpNextAutopilotHop()
                            }
                            HudPillButton("✕", XColors.RaisedDark, XColors.TextMuted, XColors.BorderDark) {
                                engine.cancelAutopilot()
                            }
                        }
                    }
                }

                when (state.flightMode) {
                    FlightMode.ALIGNING -> {
                        TravelBanner(
                            title = "ALIGNING • ${(state.alignProgress * 100).toInt()}%",
                            subtitle = state.warpTargetSiteName ?: "Destination",
                            progress = state.alignProgress,
                            accent = XColors.OrangeBright,
                            bg = XColors.OrangeTint,
                            actionLabel = "ABORT",
                            onAction = { engine.cancelWarp() }
                        )
                    }
                    FlightMode.WARPING -> {
                        TravelBanner(
                            title = "WARP • ${String.format("%.1f", state.warpDistanceRemainingAu)} AU • ${String.format("%.1f", state.warpCurrentSpeedAu)} AU/s",
                            subtitle = state.warpTargetSiteName ?: "Destination",
                            progress = state.warpProgress,
                            accent = XColors.Cyan,
                            bg = XColors.CyanTint
                        )
                    }
                    FlightMode.JUMPING -> {
                        TravelBanner(
                            title = "STARGATE TRANSIT • ${(state.jumpProgress * 100).toInt()}%",
                            subtitle = state.jumpTargetSystemName ?: "System",
                            progress = state.jumpProgress,
                            accent = XColors.OrangeBright,
                            bg = XColors.CyanTint
                        )
                    }
                    else -> {}
                }

                if (state.lockedEntityIds.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.lockedEntityIds) { id ->
                            val e = state.entities.firstOrNull { it.id == id } ?: return@items
                            val selected = state.selectedEntityId == id
                            LockedTargetMedallion(
                                entity = e,
                                selected = selected,
                                onSelect = { engine.selectEntity(id) },
                                onUnlock = { engine.toggleLockEntity(id) }
                            )
                        }
                    }
                }
            }

            // === TOP-RIGHT: SCANNER & CITADEL DOCK BUTTONS ===
            Row(
                modifier = Modifier.align(Alignment.TopEnd),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudIconPillButton(
                    icon = Icons.Rounded.Radar,
                    text = if (state.scanWaveProgress >= 0f) "SCANNING" else "SCAN",
                    bg = XColors.CyanTint.copy(alpha = 0.9f),
                    fg = XColors.Cyan,
                    border = XColors.Cyan
                ) { engine.triggerSystemScan() }

                val atCitadel = state.currentSiteId.startsWith("station_")
                val disrupted = !state.isInCitadelTether && (state.warpScrambleStrength > state.playerWarpStability() || state.inWarpBubble)
                val dockBg = when {
                    disrupted -> XColors.RedTint
                    atCitadel -> XColors.GreenTint
                    else -> XColors.CyanTint
                }
                val dockFg = when {
                    disrupted -> XColors.Red
                    atCitadel -> XColors.Green
                    else -> XColors.Cyan
                }
                val dockLabel = when {
                    disrupted -> "SCRAMBLED"
                    atCitadel -> "DOCK CITADEL"
                    else -> "WARP & DOCK"
                }
                HudIconPillButton(
                    icon = Icons.Rounded.HomeWork,
                    text = dockLabel,
                    bg = dockBg.copy(alpha = 0.92f),
                    fg = dockFg,
                    border = dockFg
                ) { engine.dockAtCurrentStation() }
            }

            // === RIGHT SIDE: SLIMMER OVERVIEW & WARP PANEL ===
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(top = 30.dp, bottom = 54.dp)
                    .width(if (overviewCollapsed) 34.dp else 194.dp)
                    .fillMaxHeight()
            ) {
                Surface(
                    color = XColors.CardGlass,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, XColors.BorderDark),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (overviewCollapsed) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable { overviewCollapsed = false },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Rounded.ChevronLeft, null, tint = XColors.OrangeBright, modifier = Modifier.size(18.dp))
                                Text("OVW", color = XColors.OrangeBright, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                            }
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
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "Collapse",
                                    tint = XColors.TextMuted,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clickable { overviewCollapsed = true }
                                )
                            }

                            if (overviewTab == 0) {
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    listOf("ALL", "ORE", "HOSTILES", "NAV").forEachIndexed { idx, lbl ->
                                        val active = overviewFilter == idx
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(if (active) XColors.OrangeTint else XColors.RaisedDark)
                                                .border(1.dp, if (active) XColors.Orange else Color.Transparent, RoundedCornerShape(5.dp))
                                                .clickable { overviewFilter = idx }
                                                .padding(vertical = 2.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = lbl,
                                                color = if (active) XColors.OrangeBright else XColors.TextSubtle,
                                                fontSize = 7.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(4.dp))

                                val filteredEntities = remember(state.entities, overviewFilter) {
                                    when (overviewFilter) {
                                        1 -> state.entities.filter { it.type == EntityType.ASTEROID || it.type == EntityType.MOON_NODE }
                                        2 -> state.entities.filter { it.type == EntityType.PIRATE_RAT || it.type == EntityType.WARP_BUBBLE }
                                        3 -> state.entities.filter {
                                            it.type == EntityType.STATION || it.type == EntityType.STARGATE ||
                                                it.type == EntityType.STASH || it.type == EntityType.WRECK || it.type == EntityType.SOV_BEACON
                                        }
                                        else -> state.entities
                                    }
                                }

                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    items(filteredEntities, key = { it.id }) { entity ->
                                        val distKm = hypot(entity.x - state.shipX, entity.z - state.shipZ) * 1.6f
                                        OverviewEntityRow(
                                            entity = entity,
                                            distKm = distKm,
                                            isSelected = state.selectedEntityId == entity.id,
                                            isLocked = entity.id in state.lockedEntityIds,
                                            onClick = { engine.selectEntity(entity.id) }
                                        )
                                    }
                                }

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
                                            if (sel.type == EntityType.ASTEROID || sel.type == EntityType.PIRATE_RAT || sel.type == EntityType.WARP_BUBBLE) {
                                                engine.setFlightMode(FlightMode.APPROACH)
                                            } else {
                                                engine.interactWithEntity(sel.id)
                                            }
                                        }
                                    }
                                }
                            } else {
                                Spacer(Modifier.height(4.dp))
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

            // === BOTTOM-LEFT: COMPACT CARGO, CAM/HUD ZOOM & 2-LINE EVENT LOG ===
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .widthIn(max = 212.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    val cargoPct = (state.oreHoldUsedM3() / state.oreHoldCapacityM3().coerceAtLeast(1.0) * 100).toInt()
                    HudIconPillButton(
                        icon = Icons.Rounded.Inventory2,
                        text = "CARGO $cargoPct%",
                        bg = XColors.CardGlass,
                        fg = if (cargoPct >= 90) XColors.Red else XColors.OrangeBright,
                        border = XColors.BorderDark
                    ) { engine.setOverlay(ActiveOverlay.CARGO) }
                    HudPillButton("CAM", XColors.CardGlass, XColors.TextMuted, XColors.BorderDark) {
                        onResetCamera()
                    }
                    HudPillButton("Z-", XColors.CardGlass, XColors.TextMuted, XColors.BorderDark) {
                        engine.updateSettings { it.copy(hudScale = (it.hudScale - 0.1f).coerceIn(0.75f, 1.75f)) }
                    }
                    HudPillButton("Z+", XColors.CardGlass, XColors.OrangeBright, XColors.BorderDark) {
                        engine.updateSettings { it.copy(hudScale = (it.hudScale + 0.1f).coerceIn(0.75f, 1.75f)) }
                    }
                }
                Surface(
                    color = XColors.CardGlass,
                    shape = RoundedCornerShape(7.dp),
                    border = BorderStroke(1.dp, XColors.BorderDark)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
                        state.logs.take(2).forEach { entry ->
                            Text(
                                text = entry.message,
                                color = Color(entry.colorHex),
                                fontSize = 7.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // === BOTTOM-CENTER: ICONIC EVE RADIAL SHIP HUD ===
            ShipStatusWheel(
                state = state,
                modifier = Modifier.align(Alignment.BottomCenter),
                onStop = { engine.setFlightMode(FlightMode.IDLE) }
            )

            // === BOTTOM-RIGHT: SCROLL-SAFE HOLOGRAPHIC MODULE RACK ===
            LazyRow(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .widthIn(max = 248.dp)
                    .padding(bottom = 1.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                if (state.activeShip.droneBandwidth > 0) {
                    item(key = "drn") {
                        ModuleButton(
                            icon = Icons.Rounded.FlightTakeoff,
                            label = "DRN",
                            sub = "${state.activeShip.droneBandwidth}",
                            active = state.dronesDeployed,
                            progress = if (state.dronesDeployed) 1f else 0f,
                            accent = XColors.Cyan,
                            onClick = { engine.toggleDrones() }
                        )
                    }
                }
                items(state.modules.filter { (GameCatalog.moduleById[it.moduleId]?.cycleSeconds ?: 0f) > 0f }, key = { it.slotIndex }) { mod ->
                    val def = GameCatalog.moduleById[mod.moduleId] ?: return@items
                    val (accent, icon) = when (def.category) {
                        ModuleCategory.MINING_LASER, ModuleCategory.STRIP_MINER -> XColors.Orange to Icons.Rounded.Bolt
                        ModuleCategory.TURRET -> XColors.Red to Icons.Rounded.GpsFixed
                        ModuleCategory.MISSILE -> XColors.Red to Icons.Rounded.RocketLaunch
                        ModuleCategory.SHIELD_BOOSTER -> XColors.Cyan to Icons.Rounded.Security
                        ModuleCategory.ARMOR_REPAIRER -> XColors.OrangeBright to Icons.Rounded.Build
                        ModuleCategory.AFTERBURNER, ModuleCategory.MICROWARPDRIVE -> XColors.Cyan to Icons.Rounded.Speed
                        ModuleCategory.CAP_BATTERY -> XColors.Green to Icons.Rounded.BatteryChargingFull
                        ModuleCategory.STASH_ANALYZER -> XColors.Purple to Icons.Rounded.Memory
                        ModuleCategory.ENTOSIS_LINK -> XColors.Orange to Icons.Rounded.Flag
                        else -> XColors.Purple to Icons.Rounded.Adjust
                    }
                    ModuleButton(
                        icon = icon,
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
private fun TacticalBracketsLayer(
    state: GameState,
    rendererProvider: () -> SpaceGLRenderer?
) {
    var projected by remember { mutableStateOf<List<ProjectedEntity>>(emptyList()) }
    LaunchedEffect(rendererProvider) {
        while (true) {
            withFrameNanos {
                projected = rendererProvider()?.projectedEntities ?: emptyList()
            }
        }
    }

    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    val subPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 16f
        }
    }

    val entityMap = remember(state.entities) { state.entities.associateBy { it.id } }

    Canvas(modifier = Modifier.fillMaxSize()) {
        for (p in projected) {
            if (!p.inFront) continue
            val e = entityMap[p.id] ?: continue
            val isSelected = e.id == state.selectedEntityId
            val isLocked = e.id in state.lockedEntityIds

            val color = when (e.type) {
                EntityType.ASTEROID -> Color(e.oreType?.colorHex ?: 0xFFFAAD3F)
                EntityType.PIRATE_RAT -> XColors.Red
                EntityType.STATION -> XColors.Green
                EntityType.STARGATE -> XColors.Cyan
                EntityType.SENTRY_TURRET -> XColors.Cyan
                EntityType.WARP_BUBBLE -> XColors.BubblePink
                EntityType.STASH -> XColors.Cyan
                EntityType.MOON_NODE -> XColors.OrangeBright
                EntityType.SOV_BEACON -> XColors.Purple
                EntityType.WRECK -> XColors.TextMuted
            }

            val cx = p.screenX
            val cy = p.screenY
            val sz = if (e.type == EntityType.STATION || e.type == EntityType.STARGATE) 16f else 11f

            // Entity geometric reticle icon
            when (e.type) {
                EntityType.PIRATE_RAT -> {
                    val path = Path().apply {
                        moveTo(cx, cy - sz)
                        lineTo(cx + sz, cy + sz * 0.7f)
                        lineTo(cx, cy + sz * 0.2f)
                        lineTo(cx - sz, cy + sz * 0.7f)
                        close()
                    }
                    drawPath(path, color.copy(alpha = 0.85f), style = Stroke(2.2f))
                }
                EntityType.STATION, EntityType.STARGATE -> {
                    drawRect(
                        color = color.copy(alpha = 0.85f),
                        topLeft = Offset(cx - sz, cy - sz),
                        size = Size(sz * 2, sz * 2),
                        style = Stroke(2.5f)
                    )
                }
                else -> {
                    val path = Path().apply {
                        moveTo(cx, cy - sz)
                        lineTo(cx + sz, cy)
                        lineTo(cx, cy + sz)
                        lineTo(cx - sz, cy)
                        close()
                    }
                    drawPath(path, color.copy(alpha = 0.75f), style = Stroke(2f))
                }
            }

            // Selected corner brackets
            if (isSelected || isLocked) {
                val br = sz + 11f
                val corner = 8f
                val brCol = if (isLocked) XColors.Orange else Color.White
                val sw = if (isLocked) 3.2f else 2.2f
                // Top-left
                drawLine(brCol, Offset(cx - br, cy - br), Offset(cx - br + corner, cy - br), sw)
                drawLine(brCol, Offset(cx - br, cy - br), Offset(cx - br, cy - br + corner), sw)
                // Top-right
                drawLine(brCol, Offset(cx + br, cy - br), Offset(cx + br - corner, cy - br), sw)
                drawLine(brCol, Offset(cx + br, cy - br), Offset(cx + br, cy - br + corner), sw)
                // Bottom-left
                drawLine(brCol, Offset(cx - br, cy + br), Offset(cx - br + corner, cy + br), sw)
                drawLine(brCol, Offset(cx - br, cy + br), Offset(cx - br, cy + br - corner), sw)
                // Bottom-right
                drawLine(brCol, Offset(cx + br, cy + br), Offset(cx + br - corner, cy + br), sw)
                drawLine(brCol, Offset(cx + br, cy + br), Offset(cx + br, cy + br - corner), sw)
            }

            // Show floating label for stations, stargates, pirates, selected/locked items
            val showLabel = isSelected || isLocked ||
                e.type == EntityType.STATION || e.type == EntityType.STARGATE ||
                e.type == EntityType.PIRATE_RAT || e.type == EntityType.WARP_BUBBLE || e.type == EntityType.SOV_BEACON

            if (showLabel) {
                val distKm = (p.distWorld * 1.6f).toInt()
                val shortName = if (e.name.length > 22) e.name.take(20) + "…" else e.name
                val extra = if (e.scramStrength > 0) " • SCRAM" else ""
                val textW = labelPaint.measureText(shortName).coerceAtLeast(95f)
                val safeLeft = (size.width - 218.dp.toPx() - textW).coerceAtLeast(80f)
                val lx = (cx + sz + 12f).coerceIn(16f, safeLeft)
                val ly = cy.coerceIn(70f, size.height - 90f)

                drawRoundRect(
                    color = Color(0xA60A0C12),
                    topLeft = Offset(lx - 6f, ly - 24f),
                    size = Size(textW + 14f, 48f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f)
                )
                labelPaint.color = android.graphics.Color.argb(
                    245,
                    (color.red * 255).toInt(),
                    (color.green * 255).toInt(),
                    (color.blue * 255).toInt()
                )
                subPaint.color = android.graphics.Color.argb(220, 224, 224, 232)
                drawContext.canvas.nativeCanvas.drawText(shortName, lx, ly - 3f, labelPaint)
                drawContext.canvas.nativeCanvas.drawText("${distKm}km$extra", lx, ly + 17f, subPaint)
            }
        }
    }
}

@Composable
private fun TravelBanner(
    title: String,
    subtitle: String,
    progress: Float,
    accent: Color,
    bg: Color,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Surface(
        color = bg.copy(alpha = 0.94f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, accent),
        modifier = Modifier.widthIn(min = 210.dp, max = 305.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(subtitle, color = XColors.TextPrimary, fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (actionLabel != null && onAction != null) {
                    HudPillButton(actionLabel, XColors.RedTint, XColors.Red, XColors.Red, onAction)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(XColors.BgDark)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progress.coerceIn(0.02f, 1f))
                        .background(accent)
                )
            }
        }
    }
}

@Composable
private fun NeoComItem(
    icon: ImageVector,
    label: String,
    accent: Color,
    showDot: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box {
                Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(13.dp))
                if (showDot) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(XColors.Green)
                            .align(Alignment.TopEnd)
                    )
                }
            }
            Text(label, color = XColors.TextMuted, fontSize = 6.5.sp, fontWeight = FontWeight.Bold)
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
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clickable { onStop() },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeW = 3.5.dp.toPx()
                    drawArc(XColors.RaisedDark, 145f, 250f, false, style = Stroke(strokeW, cap = StrokeCap.Round))
                    drawArc(XColors.Cyan, 145f, 250f * shieldFrac, false, style = Stroke(strokeW, cap = StrokeCap.Round))

                    val pad1 = 5.dp.toPx()
                    drawArc(
                        XColors.RaisedDark, 145f, 250f, false,
                        topLeft = Offset(pad1, pad1),
                        size = Size(size.width - pad1 * 2, size.height - pad1 * 2),
                        style = Stroke(strokeW, cap = StrokeCap.Round)
                    )
                    drawArc(
                        XColors.OrangeBright, 145f, 250f * armorFrac, false,
                        topLeft = Offset(pad1, pad1),
                        size = Size(size.width - pad1 * 2, size.height - pad1 * 2),
                        style = Stroke(strokeW, cap = StrokeCap.Round)
                    )

                    val pad2 = 10.dp.toPx()
                    drawArc(
                        XColors.RaisedDark, 145f, 250f, false,
                        topLeft = Offset(pad2, pad2),
                        size = Size(size.width - pad2 * 2, size.height - pad2 * 2),
                        style = Stroke(strokeW, cap = StrokeCap.Round)
                    )
                    drawArc(
                        XColors.Red, 145f, 250f * hullFrac, false,
                        topLeft = Offset(pad2, pad2),
                        size = Size(size.width - pad2 * 2, size.height - pad2 * 2),
                        style = Stroke(strokeW, cap = StrokeCap.Round)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${(capFrac * 100).toInt()}%",
                        color = XColors.OrangeBright,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "STOP",
                        color = XColors.TextSubtle,
                        fontSize = 6.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = state.activeShip.name,
                    color = XColors.TextPrimary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                val speedText = if (state.flightMode == FlightMode.WARPING) {
                    "${String.format("%.1f", state.warpCurrentSpeedAu)} AU/s"
                } else {
                    "${state.shipSpeedMs.toInt()} m/s"
                }
                Text(
                    text = "$speedText • ${state.flightMode.name}",
                    color = if (state.flightMode == FlightMode.WARPING) XColors.Cyan else XColors.TextMuted,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.SemiBold
                )
                // 10-cell Capacitor energy bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text("CAP", color = XColors.Orange, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                    val litCells = (capFrac * 10f).toInt()
                    for (c in 0 until 10) {
                        Box(
                            modifier = Modifier
                                .width(5.dp)
                                .height(3.5.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(if (c < litCells) XColors.OrangeBright else XColors.RaisedDark)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("ORE", color = XColors.OrangeBright, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
                    Box(
                        modifier = Modifier
                            .width(62.dp)
                            .height(4.5.dp)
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
                        fontSize = 7.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ModuleButton(
    icon: ImageVector,
    label: String,
    sub: String,
    active: Boolean,
    progress: Float,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(41.dp)
            .clip(CircleShape)
            .background(if (active) accent.copy(alpha = 0.24f) else XColors.CardGlass)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sw = 2.5.dp.toPx()
            drawCircle(
                color = if (active) accent.copy(alpha = 0.35f) else XColors.BorderDark,
                style = Stroke(sw)
            )
            if (active) {
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0.06f, 1f),
                    useCenter = false,
                    style = Stroke(sw, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) accent else XColors.TextMuted,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                color = if (active) XColors.TextPrimary else XColors.TextSubtle,
                fontSize = 7.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun LockedTargetMedallion(
    entity: SpaceEntity,
    selected: Boolean,
    onSelect: () -> Unit,
    onUnlock: () -> Unit
) {
    Surface(
        color = if (selected) XColors.OrangeTint.copy(alpha = 0.95f) else XColors.CardGlass,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) XColors.Orange else XColors.BorderDark),
        modifier = Modifier.clickable { onSelect() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (entity.type == EntityType.PIRATE_RAT) {
                val sh = (entity.shield / entity.maxShield.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val ar = (entity.armor / entity.maxArmor.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val hu = (entity.hull / entity.maxHull.coerceAtLeast(1f)).coerceIn(0f, 1f)
                Canvas(modifier = Modifier.size(20.dp)) {
                    drawArc(XColors.Cyan, -90f, 360f * sh, false, style = Stroke(2.2f))
                    drawArc(XColors.OrangeBright, -90f, 360f * ar, false, topLeft = Offset(3f, 3f), size = Size(size.width - 6f, size.height - 6f), style = Stroke(2.2f))
                    drawArc(XColors.Red, -90f, 360f * hu, false, topLeft = Offset(6f, 6f), size = Size(size.width - 12f, size.height - 12f), style = Stroke(2.2f))
                }
            }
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
                        Text(
                            text = if (entity.scramStrength > 0) "HP $hpPct% • SCRAM" else "HP $hpPct%",
                            color = XColors.Red,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold
                        )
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
    val (dotColor, icon) = when (entity.type) {
        EntityType.ASTEROID -> Color(entity.oreType?.colorHex ?: 0xFFFAAD3F) to Icons.Rounded.Hexagon
        EntityType.PIRATE_RAT -> XColors.Red to Icons.Rounded.Warning
        EntityType.WRECK -> XColors.TextMuted to Icons.Rounded.BuildCircle
        EntityType.STASH -> XColors.Cyan to Icons.Rounded.Inventory
        EntityType.MOON_NODE -> XColors.OrangeBright to Icons.Rounded.Brightness3
        EntityType.SOV_BEACON -> XColors.Purple to Icons.Rounded.Flag
        EntityType.STATION -> XColors.Green to Icons.Rounded.HomeWork
        EntityType.STARGATE -> XColors.Cyan to Icons.Rounded.TripOrigin
        EntityType.SENTRY_TURRET -> XColors.Cyan to Icons.Rounded.Security
        EntityType.WARP_BUBBLE -> XColors.BubblePink to Icons.Rounded.BlurCircular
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
        Icon(icon, contentDescription = null, tint = dotColor, modifier = Modifier.size(13.dp))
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
                EntityType.PIRATE_RAT -> "Bounty ${formatCr(entity.bountyCr)}${if (entity.scramStrength > 0) " • SCRAM" else ""}"
                EntityType.WRECK -> "Lootable Wreck"
                EntityType.STASH -> "Decrypt ${(entity.crackProgress * 100).toInt()}%"
                EntityType.SOV_BEACON -> "Capture ${(entity.crackProgress * 100).toInt()}%"
                EntityType.STATION -> "Citadel Safe Tether"
                EntityType.WARP_BUBBLE -> "Blocks Warp (${(entity.bubbleRadius * 1.6f).toInt()}km)"
                EntityType.SENTRY_TURRET -> "Friendly Defense Turret"
                else -> entity.type.name
            }
            Text(sub, color = if (entity.scramStrength > 0 || entity.type == EntityType.WARP_BUBBLE) XColors.Red else XColors.TextSubtle, fontSize = 8.sp, maxLines = 1)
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
    val (accent, icon) = when (site.type) {
        WarpSiteType.ASTEROID_BELT -> XColors.OrangeBright to Icons.Rounded.Hexagon
        WarpSiteType.COMBAT_ANOMALY -> XColors.Red to Icons.Rounded.Warning
        WarpSiteType.MOON -> XColors.Orange to Icons.Rounded.Brightness3
        WarpSiteType.STASH_SITE -> XColors.Cyan to Icons.Rounded.Inventory
        WarpSiteType.SOV_CONQUEST -> XColors.Purple to Icons.Rounded.Flag
        WarpSiteType.STATION -> XColors.Green to Icons.Rounded.HomeWork
        WarpSiteType.STARGATE -> XColors.Cyan to Icons.Rounded.TripOrigin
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
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(13.dp))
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
                text = "${String.format("%.1f", site.distanceAu)} AU • ${site.subtitle}",
                color = XColors.TextSubtle,
                fontSize = 8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = if (isCurrent && site.type == WarpSiteType.STATION) "DOCK"
            else if (isCurrent && site.type == WarpSiteType.STARGATE) "JUMP"
            else if (isCurrent) "HERE"
            else "WARP",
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
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun HudIconPillButton(
    icon: ImageVector,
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
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp))
            Text(
                text = text,
                color = fg,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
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
