package com.xconflict.game.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xconflict.game.engine.GameEngine
import com.xconflict.game.engine.formatCr
import com.xconflict.game.engine.formatDuration
import com.xconflict.game.engine.formatSec
import com.xconflict.game.model.*
import kotlin.math.hypot

@Composable
fun OverlayHost(state: GameState, engine: GameEngine) {
    if (state.activeOverlay == ActiveOverlay.NONE) return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xCC0A0A0D))
            .padding(14.dp)
    ) {
        Surface(
            color = XColors.BgDark,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, XColors.BorderDark),
            modifier = Modifier.fillMaxSize()
        ) {
            when (state.activeOverlay) {
                ActiveOverlay.STATION -> StationOverlay(state, engine)
                ActiveOverlay.STAR_MAP -> StarMapOverlay(state, engine)
                ActiveOverlay.MOONS -> MoonFarmingOverlay(state, engine)
                ActiveOverlay.CONQUEST -> ConquestOverlay(state, engine)
                ActiveOverlay.SKILLS -> SkillsOverlay(state, engine)
                ActiveOverlay.WEALTH -> WealthOverlay(state, engine)
                ActiveOverlay.CARGO -> CargoOverlay(state, engine)
                ActiveOverlay.SETTINGS -> SettingsOverlay(state, engine)
                ActiveOverlay.NONE -> {}
            }
        }
    }
}

@Composable
private fun OverlayHeader(
    title: String,
    subtitle: String,
    credits: Long,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(XColors.DrawerDark)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(title, color = XColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            Text(subtitle, color = XColors.Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(formatCr(credits), color = XColors.OrangeBright, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
            if (primaryActionLabel != null && onPrimaryAction != null) {
                Button(
                    onClick = onPrimaryAction,
                    colors = ButtonDefaults.buttonColors(containerColor = XColors.Orange, contentColor = XColors.BgDark),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(primaryActionLabel, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
            OutlinedButton(
                onClick = onClose,
                border = BorderStroke(1.dp, XColors.BorderHover),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text("CLOSE", color = XColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
    HorizontalDivider(color = XColors.BorderDark)
}

@Composable
private fun StationOverlay(state: GameState, engine: GameEngine) {
    var tab by remember { mutableIntStateOf(0) } // 0=Market/Refine, 1=Shipyard, 2=Fitting
    Column(modifier = Modifier.fillMaxSize()) {
        OverlayHeader(
            title = state.currentSiteName,
            subtitle = "${state.currentSystem.name} (${formatSec(state.currentSystem.security)}) • Market Rate ${(state.currentSystem.marketPriceMultiplier * 100).toInt()}%",
            credits = state.credits,
            primaryActionLabel = "UNDOCK",
            onPrimaryAction = { engine.undock() },
            onClose = {
                if (state.flightMode == FlightMode.DOCKED) engine.undock()
                else engine.setOverlay(ActiveOverlay.NONE)
            }
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(XColors.DrawerDark)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("HANGAR & REFINE", "SHIPYARD & BUILD", "FITTING & MODULES").forEachIndexed { idx, label ->
                FilterChip(
                    selected = tab == idx,
                    onClick = { tab = idx },
                    label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = XColors.OrangeTint,
                        selectedLabelColor = XColors.OrangeBright,
                        containerColor = XColors.RaisedDark,
                        labelColor = XColors.TextMuted
                    )
                )
            }
        }

        when (tab) {
            0 -> {
                Row(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Hangar Stock + Actions
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { engine.refineAllOres() },
                                enabled = state.hangarOres.isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(containerColor = XColors.OrangeTint, contentColor = XColors.OrangeBright),
                                border = BorderStroke(1.dp, XColors.Orange),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                val eff = 52 + ((state.skillLevels[SkillType.REPROCESSING] ?: 1) - 1) * 4
                                Text("REFINE ALL ORE ($eff%)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = { engine.sellAllHangarItems() },
                                enabled = state.estimateHangarValue() > 0L,
                                colors = ButtonDefaults.buttonColors(containerColor = XColors.Green, contentColor = XColors.BgDark),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                val sellTotal = (state.estimateHangarValue() * state.currentSystem.marketPriceMultiplier).toLong()
                                Text("SELL ALL (+${formatCr(sellTotal)})", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }

                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (state.hangarOres.isEmpty() && state.hangarMinerals.isEmpty() && state.hangarMoonOres.isEmpty() && state.hangarLoot.isEmpty()) {
                                item {
                                    Text(
                                        "Hangar is empty. Undock, mine asteroid belts, collect moons, or loot wrecks & stashes!",
                                        color = XColors.TextMuted,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(top = 12.dp)
                                    )
                                }
                            }
                            items(state.hangarOres.entries.toList()) { (ore, qty) ->
                                InventoryRow(ore.displayName, "Raw Ore • ${qty}u", formatCr((ore.basePrice * qty * state.currentSystem.marketPriceMultiplier).toLong()), Color(ore.colorHex))
                            }
                            items(state.hangarMinerals.entries.toList()) { (min, qty) ->
                                InventoryRow(min.displayName, "Refined Mineral • ${qty}u", formatCr((min.basePrice * qty * state.currentSystem.marketPriceMultiplier).toLong()), Color(min.colorHex))
                            }
                            items(state.hangarMoonOres.entries.toList()) { (moon, qty) ->
                                InventoryRow(moon.displayName, "Moon Material • ${qty}u", formatCr((moon.basePrice * qty * state.currentSystem.marketPriceMultiplier).toLong()), Color(moon.colorHex))
                            }
                            items(state.hangarLoot.entries.toList()) { (loot, qty) ->
                                InventoryRow(loot.displayName, "Salvage / Stash • ${qty}u", formatCr((loot.basePrice * qty * state.currentSystem.marketPriceMultiplier).toLong()), Color(loot.colorHex))
                            }
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(GameCatalog.ships) { ship ->
                        val owned = ship.id in state.ownedShipIds
                        val active = ship.id == state.activeShipId
                        val canBuild = !owned && ship.mineralBuildCost.isNotEmpty() &&
                            ship.mineralBuildCost.all { (m, req) -> (state.hangarMinerals[m] ?: 0) >= req }
                        Surface(
                            color = if (active) XColors.OrangeTint else XColors.CardDark,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (active) XColors.Orange else XColors.BorderDark)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${ship.name}  [${ship.shipClass.label}]", color = XColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(ship.description, color = XColors.TextMuted, fontSize = 10.sp)
                                    Text(
                                        "Ore Hold: ${ship.oreHoldM3.toInt()} m³ • Slots: ${ship.highSlots}H/${ship.midSlots}M/${ship.lowSlots}L • Drones: ${ship.droneBandwidth} • Mining +${ship.miningBonusPct.toInt()}%",
                                        color = XColors.OrangeBright,
                                        fontSize = 10.sp
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (!owned && ship.mineralBuildCost.isNotEmpty()) {
                                        OutlinedButton(
                                            onClick = { engine.manufactureShip(ship.id) },
                                            enabled = canBuild,
                                            border = BorderStroke(1.dp, if (canBuild) XColors.Green else XColors.BorderDark)
                                        ) {
                                            Text("BUILD", color = if (canBuild) XColors.Green else XColors.TextSubtle, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Button(
                                        onClick = { if (owned) engine.switchShip(ship.id) else engine.buyShip(ship.id) },
                                        enabled = owned || state.credits >= ship.price,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (active) XColors.RaisedDark else XColors.Orange,
                                            contentColor = if (active) XColors.OrangeBright else XColors.BgDark
                                        ),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = when {
                                                active -> "ACTIVE"
                                                owned -> "BOARD"
                                                else -> formatCr(ship.price)
                                            },
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        Text(
                            "Active Ship: ${state.activeShip.name} — Fitted: ${state.modules.joinToString { GameCatalog.moduleById[it.moduleId]?.shortName ?: "" }}",
                            color = XColors.OrangeBright,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    items(GameCatalog.modules) { mod ->
                        Surface(
                            color = XColors.CardDark,
                            shape = RoundedCornerShape(9.dp),
                            border = BorderStroke(1.dp, XColors.BorderDark)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${mod.name} [${mod.slot.name}]", color = XColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text(mod.description, color = XColors.TextMuted, fontSize = 10.sp)
                                }
                                Button(
                                    onClick = { engine.buyAndFitModule(mod.id) },
                                    enabled = state.credits >= mod.price,
                                    colors = ButtonDefaults.buttonColors(containerColor = XColors.Orange, contentColor = XColors.BgDark),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("FIT ${formatCr(mod.price)}", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StarMapOverlay(state: GameState, engine: GameEngine) {
    var selectedSysId by remember { mutableStateOf(state.currentSystemId) }
    val selectedSys = GalaxyMap.systemById[selectedSysId] ?: state.currentSystem

    Column(modifier = Modifier.fillMaxSize()) {
        OverlayHeader(
            title = "NEW SECTOR STAR MAP",
            subtitle = "24 Star Systems • High-Sec (Green) • Low-Sec (Amber) • Conquerable Null-Sec (Red)",
            credits = state.credits,
            onClose = { engine.setOverlay(ActiveOverlay.NONE) }
        )
        Row(modifier = Modifier.fillMaxSize().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // Interactive Canvas Star Map
            Box(
                modifier = Modifier
                    .weight(1.7f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0B0C10))
                    .border(1.dp, XColors.BorderDark, RoundedCornerShape(10.dp))
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val hit = GalaxyMap.systems.minByOrNull { sys ->
                                hypot(sys.mapX * w - offset.x, sys.mapY * h - offset.y)
                            }
                            if (hit != null && hypot(hit.mapX * w - offset.x, hit.mapY * h - offset.y) < 64f) {
                                selectedSysId = hit.id
                            }
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height

                    // Stargate jump lines
                    for (sys in GalaxyMap.systems) {
                        val p1 = Offset(sys.mapX * w, sys.mapY * h)
                        for (connId in sys.connections) {
                            val other = GalaxyMap.systemById[connId] ?: continue
                            if (sys.id < other.id) {
                                val p2 = Offset(other.mapX * w, other.mapY * h)
                                val inRoute = sys.id in state.autopilotRoute && connId in state.autopilotRoute
                                drawLine(
                                    color = if (inRoute) XColors.Orange else Color(0xFF2C2F3A),
                                    start = p1,
                                    end = p2,
                                    strokeWidth = if (inRoute) 4f else 2f
                                )
                            }
                        }
                    }

                    // Star system nodes
                    for (sys in GalaxyMap.systems) {
                        val pos = Offset(sys.mapX * w, sys.mapY * h)
                        val nodeCol = Color(sys.securityBand.colorHex)
                        val isCurrent = sys.id == state.currentSystemId
                        val isSelected = sys.id == selectedSysId
                        val isConquered = state.conqueredSystems.containsKey(sys.id)

                        if (isConquered) {
                            drawCircle(XColors.Orange.copy(alpha = 0.35f), radius = 22f, center = pos)
                        }
                        if (isSelected) {
                            drawCircle(Color.White.copy(alpha = 0.8f), radius = 17f, center = pos, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5f))
                        }
                        if (isCurrent) {
                            drawCircle(XColors.Cyan, radius = 13f, center = pos, style = androidx.compose.ui.graphics.drawscope.Stroke(3f))
                        }
                        drawCircle(nodeCol, radius = 8.5f, center = pos)
                    }
                }
            }

            // System details panel
            Surface(
                color = XColors.CardDark,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, XColors.BorderDark),
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(selectedSys.name, color = XColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "${selectedSys.region} • ${formatSec(selectedSys.security)} ${selectedSys.securityBand.label}",
                        color = Color(selectedSys.securityBand.colorHex),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    HorizontalDivider(color = XColors.BorderDark)
                    Text("Belts: ${selectedSys.beltCount} • Ores: ${selectedSys.availableOres().joinToString { it.displayName }}", color = XColors.TextMuted, fontSize = 10.sp)
                    Text("Moons: ${if (selectedSys.moons.isEmpty()) "None" else selectedSys.moons.joinToString { "${it.name} (${it.oreType.displayName})" }}", color = XColors.OrangeBright, fontSize = 10.sp)
                    Text("Station: ${selectedSys.stationName ?: if (state.conqueredSystems[selectedSys.id]?.hasOutpost == true) "Your Sovereign Outpost" else "None"}", color = XColors.TextMuted, fontSize = 10.sp)
                    if (selectedSys.isConquerable) {
                        val owned = state.conqueredSystems.containsKey(selectedSys.id)
                        Text(
                            if (owned) "Sovereignty: OWNED BY YOU" else "Sovereignty: Unclaimed Null-Sec (Conquerable)",
                            color = if (owned) XColors.Orange else XColors.Purple,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    val route = GalaxyMap.findRoute(state.currentSystemId, selectedSys.id)
                    if (selectedSys.id != state.currentSystemId) {
                        val isAdjacent = selectedSys.id in state.currentSystem.connections
                        Button(
                            onClick = {
                                if (isAdjacent) engine.jumpToSystem(selectedSys.id)
                                else {
                                    engine.setAutopilotDestination(selectedSys.id)
                                    engine.setOverlay(ActiveOverlay.NONE)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = XColors.Orange, contentColor = XColors.BgDark),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                if (isAdjacent) "JUMP NOW (1 HOP)" else "SET AUTOPILOT (${route.size} JUMPS)",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 11.sp
                            )
                        }
                    } else {
                        Text("You are currently in this system.", color = XColors.Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun MoonFarmingOverlay(state: GameState, engine: GameEngine) {
    val maxExt = state.skillLevels[SkillType.MOON_HARVESTING] ?: 1
    Column(modifier = Modifier.fillMaxSize()) {
        OverlayHeader(
            title = "MOON FARMING & EXTRACTION",
            subtitle = "Active Extractors: ${state.moonExtractors.size} / $maxExt • Works passively online & offline!",
            credits = state.credits,
            onClose = { engine.setOverlay(ActiveOverlay.NONE) }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text("MOONS IN ${state.currentSystem.name.uppercase()}", color = XColors.Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            if (state.currentSystem.moons.isEmpty()) {
                item {
                    Text(
                        "No extractable moons in High-Sec. Travel to Low-Sec (0.4–0.1) or Null-Sec (0.0 to -1.0) to deploy Moon Extractors!",
                        color = XColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            } else {
                items(state.currentSystem.moons) { moon ->
                    val existing = state.moonExtractors[moon.id]
                    Surface(
                        color = XColors.CardDark,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, XColors.BorderDark)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(moon.name, color = XColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "${moon.oreType.displayName} (${formatCr(moon.oreType.basePrice)}/u) • Richness ${(moon.richness * 100).toInt()}%",
                                    color = Color(moon.oreType.colorHex),
                                    fontSize = 10.sp
                                )
                            }
                            if (existing == null) {
                                Button(
                                    onClick = { engine.deployMoonExtractor(state.currentSystemId, moon) },
                                    colors = ButtonDefaults.buttonColors(containerColor = XColors.Orange, contentColor = XColors.BgDark),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("DEPLOY (500K CR)", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text("ACTIVE TIER ${existing.level}", color = XColors.Green, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (state.moonExtractors.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
                    Text("YOUR GALAXY-WIDE MOON EXTRACTORS", color = XColors.Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                items(state.moonExtractors.values.toList()) { ex ->
                    Surface(
                        color = XColors.CardDark,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, XColors.BorderDark)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${ex.moonName} [Tier ${ex.level}]", color = XColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "Stored: ${ex.storedUnits} / ${ex.maxStorageUnits} ${ex.oreType.displayName} (~${formatCr(ex.storedUnits * ex.oreType.basePrice)})",
                                    color = XColors.OrangeBright,
                                    fontSize = 10.sp
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(
                                    onClick = { engine.collectMoonExtractor(ex.moonId) },
                                    enabled = ex.storedUnits > 0,
                                    colors = ButtonDefaults.buttonColors(containerColor = XColors.Green, contentColor = XColors.BgDark),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("COLLECT", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                if (ex.level < 5) {
                                    OutlinedButton(
                                        onClick = { engine.upgradeMoonExtractor(ex.moonId) },
                                        border = BorderStroke(1.dp, XColors.Orange)
                                    ) {
                                        Text("UPG ${formatCr(750_000L * ex.level)}", color = XColors.OrangeBright, fontSize = 10.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConquestOverlay(state: GameState, engine: GameEngine) {
    Column(modifier = Modifier.fillMaxSize()) {
        OverlayHeader(
            title = "NULL-SEC CONQUEST & SOVEREIGNTY",
            subtitle = "Conquered Systems: ${state.conqueredSystems.size} / ${GalaxyMap.systems.count { it.isConquerable }}",
            credits = state.credits,
            onClose = { engine.setOverlay(ActiveOverlay.NONE) }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.conqueredSystems.isEmpty()) {
                item {
                    Text(
                        "You have not conquered any Null-Sec systems yet. Travel to any Null-Sec system (0.0 to -1.0), warp to its Sovereignty Conquest Beacon, defeat the pirate defenders, and claim sovereignty!",
                        color = XColors.TextMuted,
                        fontSize = 12.sp
                    )
                }
            }
            items(state.conqueredSystems.values.toList()) { cs ->
                val sys = GalaxyMap.systemById[cs.systemId] ?: return@items
                Surface(
                    color = XColors.CardDark,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, XColors.Orange)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${sys.name} (${formatSec(sys.security)}) — SOVEREIGN TERRITORY", color = XColors.OrangeBright, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Outpost: ${if (cs.hasOutpost) "BUILT" else "None"} • Ore Array Lv ${cs.oreUpgradeLevel}/3 • Anomaly Hub Lv ${cs.anomalyUpgradeLevel}/3 • Defense Lv ${cs.defenseLevel}/3",
                            color = XColors.TextMuted,
                            fontSize = 10.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!cs.hasOutpost) {
                                Button(
                                    onClick = { engine.upgradeConqueredSystem(cs.systemId, "outpost") },
                                    colors = ButtonDefaults.buttonColors(containerColor = XColors.Orange, contentColor = XColors.BgDark),
                                    shape = RoundedCornerShape(8.dp)
                                ) { Text("OUTPOST (12M)", fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                            }
                            if (cs.oreUpgradeLevel < 3) {
                                OutlinedButton(onClick = { engine.upgradeConqueredSystem(cs.systemId, "ore") }) {
                                    Text("ORE + (${formatCr(4_000_000L * (cs.oreUpgradeLevel + 1))})", color = XColors.OrangeBright, fontSize = 10.sp)
                                }
                            }
                            if (cs.anomalyUpgradeLevel < 3) {
                                OutlinedButton(onClick = { engine.upgradeConqueredSystem(cs.systemId, "anomaly") }) {
                                    Text("ANOM + (${formatCr(4_500_000L * (cs.anomalyUpgradeLevel + 1))})", color = XColors.Red, fontSize = 10.sp)
                                }
                            }
                            if (cs.defenseLevel < 3) {
                                OutlinedButton(onClick = { engine.upgradeConqueredSystem(cs.systemId, "defense") }) {
                                    Text("DEF + (${formatCr(3_500_000L * (cs.defenseLevel + 1))})", color = XColors.Cyan, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkillsOverlay(state: GameState, engine: GameEngine) {
    Column(modifier = Modifier.fillMaxSize()) {
        val activeText = state.activeTraining?.let { tr ->
            val remSec = ((tr.endsAtMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
            "Training: ${tr.skill.displayName} Lv ${tr.targetLevel} (${formatDuration(remSec)} left)"
        } ?: "No active training — select a skill below (trains offline too!)"

        OverlayHeader(
            title = "PILOT SKILLS",
            subtitle = activeText,
            credits = state.credits,
            onClose = { engine.setOverlay(ActiveOverlay.NONE) }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(SkillType.entries) { skill ->
                val lvl = state.skillLevels[skill] ?: 1
                val isTraining = state.activeTraining?.skill == skill
                Surface(
                    color = if (isTraining) XColors.OrangeTint else XColors.CardDark,
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, if (isTraining) XColors.Orange else XColors.BorderDark)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${skill.displayName}  —  Lv $lvl / 5", color = XColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("${skill.description} (${skill.bonusPerLevel})", color = XColors.TextMuted, fontSize = 10.sp)
                        }
                        if (lvl < 5) {
                            Button(
                                onClick = { engine.startSkillTraining(skill) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isTraining) XColors.RaisedDark else XColors.Orange,
                                    contentColor = if (isTraining) XColors.OrangeBright else XColors.BgDark
                                ),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(if (isTraining) "TRAINING..." else "TRAIN LV ${lvl + 1}", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Text("MAXED", color = XColors.Green, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WealthOverlay(state: GameState, engine: GameEngine) {
    val elapsedHours = ((System.currentTimeMillis() - state.wealth.sessionStartMs) / 3_600_000.0).coerceAtLeast(1.0 / 60.0)
    val crPerHour = (state.wealth.sessionEarnedCr / elapsedHours).toLong()
    val totalLifetime = (state.wealth.lifetimeMiningCr + state.wealth.lifetimeRattingCr +
        state.wealth.lifetimeMoonCr + state.wealth.lifetimeStashCr + state.wealth.lifetimeConquestCr).coerceAtLeast(1L)

    Column(modifier = Modifier.fillMaxSize()) {
        OverlayHeader(
            title = "WEALTH & FARMING LEDGER",
            subtitle = "100% Free-To-Play Economy • Track Every Credit Earned",
            credits = state.credits,
            onClose = { engine.setOverlay(ActiveOverlay.NONE) }
        )
        Column(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("TOTAL NET WORTH", formatCr(state.estimateNetWorth()), XColors.OrangeBright, Modifier.weight(1f))
                StatCard("LIQUID WALLET", formatCr(state.credits), XColors.Green, Modifier.weight(1f))
                StatCard("SESSION RATE", "${formatCr(crPerHour)} / hr", XColors.Cyan, Modifier.weight(1f))
                StatCard("ORE MINED", "${state.wealth.totalOreMinedM3.toInt()} m³", XColors.Orange, Modifier.weight(1f))
            }

            Surface(
                color = XColors.CardDark,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, XColors.BorderDark),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("LIFETIME EARNINGS BY SOURCE", color = XColors.Orange, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    WealthBarRow("Mining & Refining", state.wealth.lifetimeMiningCr, totalLifetime, XColors.Orange)
                    WealthBarRow("Ratting Bounties (${state.wealth.totalRatsDestroyed} kills)", state.wealth.lifetimeRattingCr, totalLifetime, XColors.Red)
                    WealthBarRow("Moon Farming", state.wealth.lifetimeMoonCr, totalLifetime, XColors.OrangeBright)
                    WealthBarRow("Exploration Stashes (${state.wealth.totalStashesCracked} cracked)", state.wealth.lifetimeStashCr, totalLifetime, XColors.Cyan)
                    WealthBarRow("Null-Sec Conquest Tax", state.wealth.lifetimeConquestCr, totalLifetime, XColors.Purple)
                }
            }
        }
    }
}

@Composable
private fun CargoOverlay(state: GameState, engine: GameEngine) {
    Column(modifier = Modifier.fillMaxSize()) {
        OverlayHeader(
            title = "SHIP ORE HOLD & CARGO",
            subtitle = "${state.oreHoldUsedM3().toInt()} / ${state.oreHoldCapacityM3().toInt()} m³ • Est. Value ${formatCr(state.estimateCargoValue())}",
            credits = state.credits,
            onClose = { engine.setOverlay(ActiveOverlay.NONE) }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (state.oreHold.isEmpty() && state.moonHold.isEmpty() && state.lootHold.isEmpty()) {
                item { Text("Your ship's Ore Hold is empty. Lock an asteroid and activate a Mining Laser!", color = XColors.TextMuted, fontSize = 12.sp) }
            }
            items(state.oreHold.entries.toList()) { (ore, qty) ->
                InventoryRow(ore.displayName, "${qty}u (${String.format("%.1f", ore.volumeM3 * qty)} m³)", formatCr(ore.basePrice * qty), Color(ore.colorHex))
            }
            items(state.moonHold.entries.toList()) { (moon, qty) ->
                InventoryRow(moon.displayName, "Moon Ore • ${qty}u", formatCr(moon.basePrice * qty), Color(moon.colorHex))
            }
            items(state.lootHold.entries.toList()) { (loot, qty) ->
                InventoryRow(loot.displayName, "Loot • ${qty}u", formatCr(loot.basePrice * qty), Color(loot.colorHex))
            }
        }
    }
}

@Composable
private fun SettingsOverlay(state: GameState, engine: GameEngine) {
    Column(modifier = Modifier.fillMaxSize()) {
        OverlayHeader(
            title = "SETTINGS — HUD ZOOM & BATTERY",
            subtitle = "Customize readability and phone battery efficiency",
            credits = state.credits,
            onClose = { engine.setOverlay(ActiveOverlay.NONE) }
        )
        Column(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // HUD ZOOM SETTING (Mandatory user request!)
            Surface(
                color = XColors.CardDark,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, XColors.Orange)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("HUD ZOOM SCALE", color = XColors.OrangeBright, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        Text("${(state.settings.hudScale * 100).toInt()}%", color = XColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = state.settings.hudScale,
                        onValueChange = { v -> engine.updateSettings { it.copy(hudScale = v) } },
                        valueRange = 0.75f..1.75f,
                        colors = SliderDefaults.colors(thumbColor = XColors.Orange, activeTrackColor = XColors.Orange)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Compact 85%" to 0.85f, "Standard 105%" to 1.05f, "Large 135%" to 1.35f, "XL 165%" to 1.65f).forEach { (lbl, scale) ->
                            OutlinedButton(
                                onClick = { engine.updateSettings { it.copy(hudScale = scale) } },
                                border = BorderStroke(1.dp, if (kotlin.math.abs(state.settings.hudScale - scale) < 0.05f) XColors.Orange else XColors.BorderDark)
                            ) {
                                Text(lbl, color = XColors.TextPrimary, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }

            // BATTERY & PERFORMANCE
            Surface(
                color = XColors.CardDark,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, XColors.BorderDark)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("BATTERY & GRAPHICS", color = XColors.Orange, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("FPS Cap:", color = XColors.TextMuted, fontSize = 11.sp)
                        listOf(30 to "30 FPS (Eco)", 45 to "45 FPS (Balanced)", 60 to "60 FPS (Smooth)").forEach { (fps, lbl) ->
                            FilterChip(
                                selected = state.settings.targetFps == fps,
                                onClick = { engine.updateSettings { it.copy(targetFps = fps) } },
                                label = { Text(lbl, fontSize = 10.sp) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Battery Saver (throttles 3D rendering in menus/station)", color = XColors.TextPrimary, fontSize = 11.sp)
                        Switch(
                            checked = state.settings.batterySaver,
                            onCheckedChange = { checked -> engine.updateSettings { it.copy(batterySaver = checked) } }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Auto-Lock Next Asteroid when rock depletes", color = XColors.TextPrimary, fontSize = 11.sp)
                        Switch(
                            checked = state.settings.autoMineNext,
                            onCheckedChange = { checked -> engine.updateSettings { it.copy(autoMineNext = checked) } }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InventoryRow(name: String, sub: String, value: String, color: Color) {
    Surface(
        color = XColors.CardDark,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, XColors.BorderDark)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(color))
                Column {
                    Text(name, color = XColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(sub, color = XColors.TextMuted, fontSize = 10.sp)
                }
            }
            Text(value, color = XColors.OrangeBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, color: Color, modifier: Modifier) {
    Surface(
        color = XColors.CardDark,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, XColors.BorderDark),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, color = XColors.TextSubtle, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(3.dp))
            Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun WealthBarRow(label: String, amount: Long, total: Long, color: Color) {
    val frac = (amount.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = XColors.TextPrimary, fontSize = 11.sp)
            Text(formatCr(amount), color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(XColors.RaisedDark)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(frac)
                    .background(color)
            )
        }
    }
}
