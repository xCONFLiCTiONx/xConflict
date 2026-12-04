package com.xconflict.game.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

    if (state.activeOverlay == ActiveOverlay.STATION) {
        // Docked Citadel view leaves the left 28% open to showcase the 3D Citadel & ship!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x4406080D))
                .displayCutoutPadding()
                .padding(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Left 3D Citadel Showcase Callout
                Box(
                    modifier = Modifier
                        .weight(0.28f)
                        .fillMaxHeight()
                        .padding(4.dp)
                ) {
                    Surface(
                        color = XColors.CardGlass,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, XColors.Green.copy(alpha = 0.65f)),
                        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(XColors.Green))
                                Text("CITADEL SANCTUARY", color = XColors.Green, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            Text(state.activeShip.name, color = XColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                            Text("Hull, Armor & Shields 100% Repaired", color = XColors.TextMuted, fontSize = 9.sp)
                            Text(
                                "Warp Stability: +${state.playerWarpStability()} • Align: ${state.activeShip.alignTimeSec}s",
                                color = XColors.Cyan,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(2.dp))
                            Button(
                                onClick = { engine.undock() },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = XColors.Orange, contentColor = XColors.BgDark),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.FlightTakeoff, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("UNDOCK INTO TETHER", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }

                // Right Citadel Services Panel
                Surface(
                    color = XColors.GlassDeep,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, XColors.BorderDark),
                    modifier = Modifier.weight(0.72f).fillMaxHeight()
                ) {
                    StationOverlay(state, engine)
                }
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC406080D))
            .displayCutoutPadding()
            .padding(8.dp)
    ) {
        Surface(
            color = XColors.BgDark.copy(alpha = 0.96f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, XColors.BorderDark),
            modifier = Modifier.fillMaxSize()
        ) {
            when (state.activeOverlay) {
                ActiveOverlay.STAR_MAP -> StarMapOverlay(state, engine)
                ActiveOverlay.MOONS -> MoonFarmingOverlay(state, engine)
                ActiveOverlay.CONQUEST -> ConquestOverlay(state, engine)
                ActiveOverlay.SKILLS -> SkillsOverlay(state, engine)
                ActiveOverlay.WEALTH -> WealthOverlay(state, engine)
                ActiveOverlay.CARGO -> CargoOverlay(state, engine)
                ActiveOverlay.SETTINGS -> SettingsOverlay(state, engine)
                else -> {}
            }
        }
    }
}

@Composable
private fun OverlayHeader(
    title: String,
    subtitle: String,
    credits: Long,
    icon: ImageVector? = null,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(XColors.DrawerDark)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(XColors.OrangeTint)
                        .border(1.dp, XColors.Orange.copy(alpha = 0.6f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = XColors.OrangeBright, modifier = Modifier.size(17.dp))
                }
            }
            Column {
                Text(title, color = XColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Text(subtitle, color = XColors.OrangeBright, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(formatCr(credits), color = XColors.OrangeBright, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
            if (primaryActionLabel != null && onPrimaryAction != null) {
                Button(
                    onClick = onPrimaryAction,
                    colors = ButtonDefaults.buttonColors(containerColor = XColors.Orange, contentColor = XColors.BgDark),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp)
                ) {
                    Text(primaryActionLabel, fontWeight = FontWeight.ExtraBold, fontSize = 10.5.sp)
                }
            }
            OutlinedButton(
                onClick = onClose,
                border = BorderStroke(1.dp, XColors.BorderHover),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text("CLOSE", color = XColors.TextPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
    HorizontalDivider(color = XColors.BorderDark)
}

@Composable
private fun StationOverlay(state: GameState, engine: GameEngine) {
    var tab by remember { mutableIntStateOf(0) } // 0=Hangar/Refine, 1=Shipyard, 2=Fitting, 3=Citadel
    val sov = state.conqueredSystems[state.currentSystemId]
    val sovMarketBonus = if (sov?.hasOutpost == true) 0.10 else 0.0
    val sovRefineBonus = if (sov?.hasOutpost == true) 8 else 0
    val marketPct = ((state.currentSystem.marketPriceMultiplier + sovMarketBonus) * 100).toInt()

    Column(modifier = Modifier.fillMaxSize()) {
        OverlayHeader(
            title = state.currentSiteName,
            subtitle = "${state.currentSystem.name} (${formatSec(state.currentSystem.security)}) • Market $marketPct%",
            credits = state.credits,
            icon = Icons.Rounded.HomeWork,
            onClose = {
                if (state.flightMode == FlightMode.DOCKED) engine.undock()
                else engine.setOverlay(ActiveOverlay.NONE)
            }
        )
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(XColors.DrawerDark)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val tabs = listOf("HANGAR & REFINE", "SHIPYARD", "FITTING & MODULES", "CITADEL & CLONE")
            items(tabs.indices.toList()) { idx ->
                FilterChip(
                    selected = tab == idx,
                    onClick = { tab = idx },
                    label = { Text(tabs[idx], fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) },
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
                Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val eff = 52 + ((state.skillLevels[SkillType.REPROCESSING] ?: 1) - 1) * 4 + sovRefineBonus
                        Button(
                            onClick = { engine.refineAllOres() },
                            enabled = state.hangarOres.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = XColors.OrangeTint, contentColor = XColors.OrangeBright),
                            border = BorderStroke(1.dp, XColors.Orange),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("REFINE ALL ORE ($eff%)", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = { engine.sellAllHangarItems() },
                            enabled = state.estimateHangarValue() > 0L,
                            colors = ButtonDefaults.buttonColors(containerColor = XColors.Green, contentColor = XColors.BgDark),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            val mult = state.currentSystem.marketPriceMultiplier + sovMarketBonus
                            val sellTotal = (state.estimateHangarValue() * mult).toLong()
                            Text("SELL ALL (+${formatCr(sellTotal)})", fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }

                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (state.hangarOres.isEmpty() && state.hangarMinerals.isEmpty() && state.hangarMoonOres.isEmpty() && state.hangarLoot.isEmpty()) {
                            item {
                                Surface(color = XColors.CardDark, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, XColors.BorderDark)) {
                                    Text(
                                        "Citadel Hangar is empty. Undock, mine asteroid belts, harvest moons, or crack stashes & pirate wrecks!",
                                        color = XColors.TextMuted,
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        }
                        val mult = state.currentSystem.marketPriceMultiplier + sovMarketBonus
                        items(state.hangarOres.entries.toList()) { (ore, qty) ->
                            InventoryRow(ore.displayName, "Raw Ore • ${qty}u", formatCr((ore.basePrice * qty * mult).toLong()), Color(ore.colorHex))
                        }
                        items(state.hangarMinerals.entries.toList()) { (min, qty) ->
                            InventoryRow(min.displayName, "Refined Mineral • ${qty}u", formatCr((min.basePrice * qty * mult).toLong()), Color(min.colorHex))
                        }
                        items(state.hangarMoonOres.entries.toList()) { (moon, qty) ->
                            InventoryRow(moon.displayName, "Moon Material • ${qty}u", formatCr((moon.basePrice * qty * mult).toLong()), Color(moon.colorHex))
                        }
                        items(state.hangarLoot.entries.toList()) { (loot, qty) ->
                            InventoryRow(loot.displayName, "Salvage / Stash • ${qty}u", formatCr((loot.basePrice * qty * mult).toLong()), Color(loot.colorHex))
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
                            Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(ship.name, color = XColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                                            Text(
                                                ship.shipClass.label.uppercase(),
                                                color = XColors.OrangeBright,
                                                fontSize = 8.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .background(XColors.RaisedDark, RoundedCornerShape(4.dp))
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                        Text(ship.description, color = XColors.TextMuted, fontSize = 9.5.sp)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (!owned && ship.mineralBuildCost.isNotEmpty()) {
                                            OutlinedButton(
                                                onClick = { engine.manufactureShip(ship.id) },
                                                enabled = canBuild,
                                                border = BorderStroke(1.dp, if (canBuild) XColors.Green else XColors.BorderDark),
                                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)
                                            ) {
                                                Text("BUILD", color = if (canBuild) XColors.Green else XColors.TextSubtle, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        Button(
                                            onClick = { if (owned) engine.switchShip(ship.id) else engine.buyShip(ship.id) },
                                            enabled = owned || state.credits >= ship.price,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (active) XColors.RaisedDark else XColors.Orange,
                                                contentColor = if (active) XColors.OrangeBright else XColors.BgDark
                                            ),
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = when {
                                                    active -> "ACTIVE"
                                                    owned -> "BOARD"
                                                    else -> formatCr(ship.price)
                                                },
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                }

                                // Visual Ship Stat Bars
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MiniStatBar("TANK", ((ship.maxShield + ship.maxArmor) / 52_000f).coerceIn(0.05f, 1f), XColors.Cyan, Modifier.weight(1f))
                                    MiniStatBar("ORE ${ship.oreHoldM3.toInt()}m³", (ship.oreHoldM3 / 95_000.0).toFloat().coerceIn(0.05f, 1f), XColors.OrangeBright, Modifier.weight(1f))
                                    MiniStatBar("ALIGN ${ship.alignTimeSec}s", (1f - (ship.alignTimeSec - 1.5f) / 5f).coerceIn(0.15f, 1f), XColors.Green, Modifier.weight(1f))
                                    MiniStatBar("SLOTS ${ship.highSlots}/${ship.midSlots}/${ship.lowSlots}", ((ship.highSlots + ship.midSlots + ship.lowSlots) / 15f).coerceIn(0.2f, 1f), XColors.Purple, Modifier.weight(1f))
                                }

                                if (!owned && ship.mineralBuildCost.isNotEmpty()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                        ship.mineralBuildCost.entries.take(4).forEach { (min, req) ->
                                            val have = state.hangarMinerals[min] ?: 0
                                            val ok = have >= req
                                            Text(
                                                text = "${min.displayName.take(4)} ${have}/${req}",
                                                color = if (ok) XColors.Green else XColors.TextSubtle,
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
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
                        Surface(
                            color = XColors.CardDark,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, XColors.Orange.copy(alpha = 0.6f))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "ACTIVE FITTING: ${state.activeShip.name} (${state.activeShip.highSlots}H / ${state.activeShip.midSlots}M / ${state.activeShip.lowSlots}L) • Warp Stab +${state.playerWarpStability()}",
                                    color = XColors.OrangeBright,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                listOf(ModuleSlotType.HIGH to "HIGH", ModuleSlotType.MID to "MID", ModuleSlotType.LOW to "LOW").forEach { (slotType, lbl) ->
                                    val fittedInSlot = state.modules.mapNotNull { GameCatalog.moduleById[it.moduleId] }.filter { it.slot == slotType }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(lbl, color = XColors.TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(34.dp))
                                        if (fittedInSlot.isEmpty()) {
                                            Text("Empty", color = XColors.TextSubtle, fontSize = 9.sp)
                                        } else {
                                            fittedInSlot.forEach { m ->
                                                Box(
                                                    modifier = Modifier
                                                        .background(XColors.RaisedDark, RoundedCornerShape(5.dp))
                                                        .border(1.dp, XColors.BorderHover, RoundedCornerShape(5.dp))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(m.shortName, color = XColors.TextPrimary, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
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
                                    Text("${mod.name} [${mod.slot.name}]", color = XColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    Text(mod.description, color = XColors.TextMuted, fontSize = 9.5.sp)
                                }
                                Button(
                                    onClick = { engine.buyAndFitModule(mod.id) },
                                    enabled = state.credits >= mod.price,
                                    colors = ButtonDefaults.buttonColors(containerColor = XColors.Orange, contentColor = XColors.BgDark),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("FIT ${formatCr(mod.price)}", fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                // Citadel & Home Clone Management
                val sys = state.currentSystem
                val isHome = state.homeCitadelSystemId == sys.id
                val tierLabel = when (sys.citadelTier) {
                    3 -> "Keepstar Citadel (Class III Imperial Hub)"
                    2 -> "Fortizar Citadel (Class II Armored Freeport)"
                    else -> "Astrahus Sanctuary (Class I Safe Anchorage)"
                }
                Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        color = XColors.CardDark,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, XColors.Green.copy(alpha = 0.7f))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(sys.stationName ?: "${sys.name} Citadel", color = XColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                            Text(tierLabel, color = XColors.Green, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "Provides full Safe Tether invulnerability within 32km outside, instant Shield/Armor/Hull restoration on dock, Refining Bay, and Regional Market ($marketPct%).",
                                color = XColors.TextMuted,
                                fontSize = 10.sp
                            )
                        }
                    }

                    Surface(
                        color = if (isHome) XColors.GreenTint else XColors.CardDark,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (isHome) XColors.Green else XColors.BorderDark)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("MEDICAL CLONE & POD RESPAWN", color = XColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                val homeName = GalaxyMap.systemById[state.homeCitadelSystemId]?.stationName ?: "Helios Prime Keepstar"
                                Text(
                                    if (isHome) "Your Clone Bay is bound to this Citadel." else "Current Home Clone: $homeName",
                                    color = if (isHome) XColors.Green else XColors.TextMuted,
                                    fontSize = 10.sp
                                )
                            }
                            Button(
                                onClick = { engine.setHomeCitadel() },
                                enabled = !isHome,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isHome) XColors.RaisedDark else XColors.Orange,
                                    contentColor = if (isHome) XColors.Green else XColors.BgDark
                                ),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(if (isHome) "HOME BOUND" else "SET HOME CLONE", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }

                    if (sys.isConquerable) {
                        Surface(
                            color = XColors.CardDark,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, XColors.BorderDark)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("SOVEREIGNTY & DEFENSE STATUS", color = XColors.OrangeBright, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        if (sov != null) "Owned by You • Outpost: ${if (sov.hasOutpost) "Active (+8% Refine, +10% Market)" else "None"} • Gate Defense Lv ${sov.defenseLevel}/3"
                                        else "Unclaimed Null-Sec System — Capture the Sovereignty Beacon to upgrade Citadel bonuses & cut gatecamp risk.",
                                        color = XColors.TextMuted,
                                        fontSize = 10.sp
                                    )
                                }
                                OutlinedButton(onClick = { engine.setOverlay(ActiveOverlay.CONQUEST) }) {
                                    Text("MANAGE SOV", color = XColors.OrangeBright, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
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

    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
    }
    val subPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 15f
            textAlign = Paint.Align.CENTER
        }
    }
    val regionPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = android.graphics.Color.argb(135, 243, 128, 32)
        }
    }

    fun mapNodePos(sys: StarSystemDef, w: Float, h: Float): Offset {
        // Compress slightly inward so all labels fit cleanly inside canvas bounds
        val nx = 0.05f + ((sys.mapX - 0.14f) / 0.82f).coerceIn(0f, 1f) * 0.88f
        val ny = 0.16f + ((sys.mapY - 0.18f) / 0.60f).coerceIn(0f, 1f) * 0.72f
        return Offset(nx * w, ny * h)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OverlayHeader(
            title = "NEW SECTOR STAR MAP",
            subtitle = "${GalaxyMap.systems.size} Systems • All Systems Feature Safe Citadels • High-Sec (Green) • Low-Sec (Amber) • Null-Sec (Red)",
            credits = state.credits,
            icon = Icons.Rounded.Public,
            onClose = { engine.setOverlay(ActiveOverlay.NONE) }
        )
        Row(modifier = Modifier.fillMaxSize().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // Interactive Canvas Star Map
            Box(
                modifier = Modifier
                    .weight(1.75f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF07090F))
                    .border(1.dp, XColors.BorderDark, RoundedCornerShape(10.dp))
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val hit = GalaxyMap.systems.minByOrNull { sys ->
                                val p = mapNodePos(sys, w, h)
                                hypot(p.x - offset.x, p.y - offset.y)
                            }
                            if (hit != null) {
                                val p = mapNodePos(hit, w, h)
                                if (hypot(p.x - offset.x, p.y - offset.y) < 70f) {
                                    selectedSysId = hit.id
                                }
                            }
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height

                    // Subtle astrogation coordinate grid
                    for (gx in 1..7) {
                        drawLine(Color(0x10FFFFFF), Offset(w * gx / 8f, 0f), Offset(w * gx / 8f, h), 1f)
                    }
                    for (gy in 1..4) {
                        drawLine(Color(0x10FFFFFF), Offset(0f, h * gy / 5f), Offset(w, h * gy / 5f), 1f)
                    }

                    // Subtle regional nebula halos
                    drawCircle(
                        brush = Brush.radialGradient(listOf(Color(0x2638BDF8), Color.Transparent), center = Offset(w * 0.18f, h * 0.50f), radius = w * 0.22f),
                        radius = w * 0.22f,
                        center = Offset(w * 0.18f, h * 0.50f)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(listOf(Color(0x24FAAD3F), Color.Transparent), center = Offset(w * 0.46f, h * 0.50f), radius = w * 0.19f),
                        radius = w * 0.19f,
                        center = Offset(w * 0.46f, h * 0.50f)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(listOf(Color(0x26A855F7), Color.Transparent), center = Offset(w * 0.71f, h * 0.50f), radius = w * 0.18f),
                        radius = w * 0.18f,
                        center = Offset(w * 0.71f, h * 0.50f)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(listOf(Color(0x2AEF4444), Color.Transparent), center = Offset(w * 0.90f, h * 0.48f), radius = w * 0.16f),
                        radius = w * 0.16f,
                        center = Offset(w * 0.90f, h * 0.48f)
                    )

                    // Region Headers
                    drawContext.canvas.nativeCanvas.drawText("AURELIA CORE", w * 0.08f, h * 0.07f, regionPaint)
                    drawContext.canvas.nativeCanvas.drawText("CINDER REACH", w * 0.39f, h * 0.07f, regionPaint)
                    drawContext.canvas.nativeCanvas.drawText("OBSIDIAN EXPANSE", w * 0.63f, h * 0.07f, regionPaint)
                    drawContext.canvas.nativeCanvas.drawText("ABYSSAL", w * 0.85f, h * 0.07f, regionPaint)

                    // Preview route or active autopilot route
                    val previewRoute = if (selectedSys.id != state.currentSystemId) {
                        listOf(state.currentSystemId) + GalaxyMap.findRoute(state.currentSystemId, selectedSys.id)
                    } else emptyList()

                    // Stargate jump lines
                    for (sys in GalaxyMap.systems) {
                        val p1 = mapNodePos(sys, w, h)
                        for (connId in sys.connections) {
                            val other = GalaxyMap.systemById[connId] ?: continue
                            if (sys.id < other.id) {
                                val p2 = mapNodePos(other, w, h)
                                val inActive = sys.id in state.autopilotRoute && connId in state.autopilotRoute
                                val inPreview = previewRoute.zipWithNext().any { (a, b) -> (a == sys.id && b == connId) || (a == connId && b == sys.id) }
                                drawLine(
                                    color = when {
                                        inActive -> XColors.Orange
                                        inPreview -> XColors.Cyan
                                        else -> Color(0xFF282D3B)
                                    },
                                    start = p1,
                                    end = p2,
                                    strokeWidth = if (inActive || inPreview) 4.5f else 2f
                                )
                            }
                        }
                    }

                    // Star system nodes + centered non-overlapping labels
                    for (sys in GalaxyMap.systems) {
                        val pos = mapNodePos(sys, w, h)
                        val nodeCol = Color(sys.securityBand.colorHex)
                        val isCurrent = sys.id == state.currentSystemId
                        val isSelected = sys.id == selectedSysId
                        val isConquered = state.conqueredSystems.containsKey(sys.id)
                        val isHome = state.homeCitadelSystemId == sys.id

                        if (isConquered) {
                            drawCircle(XColors.Orange.copy(alpha = 0.32f), radius = 21f, center = pos)
                        }
                        if (isHome) {
                            drawCircle(XColors.Green, radius = 18f, center = pos, style = Stroke(2f))
                        }
                        if (isSelected) {
                            drawCircle(Color.White.copy(alpha = 0.9f), radius = 15f, center = pos, style = Stroke(2.5f))
                        }
                        if (isCurrent) {
                            drawCircle(XColors.Cyan, radius = 12f, center = pos, style = Stroke(3f))
                        }
                        drawCircle(nodeCol, radius = 7.5f, center = pos)

                        val labelX = pos.x.coerceIn(58f, w - 58f)
                        val labelY = pos.y + 22f
                        labelPaint.color = if (isSelected || isCurrent) android.graphics.Color.WHITE else android.graphics.Color.argb(225, 224, 228, 236)
                        subPaint.color = android.graphics.Color.argb(
                            225,
                            (nodeCol.red * 255).toInt(),
                            (nodeCol.green * 255).toInt(),
                            (nodeCol.blue * 255).toInt()
                        )
                        drawContext.canvas.nativeCanvas.drawText(sys.name, labelX, labelY, labelPaint)
                        drawContext.canvas.nativeCanvas.drawText(formatSec(sys.security), labelX, labelY + 15f, subPaint)
                    }
                }
            }

            // System details & travel intel panel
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

                    val threatLabel = when {
                        selectedSys.security >= 0.5 -> "CONCORD Patrolled • Safe Stargate Travel"
                        selectedSys.security >= 0.1 -> "Low-Sec • Pirate Gatecamp & Scrambler Risk"
                        else -> "Null-Sec • Interdiction Bubbles & Heavy Gatecamps!"
                    }
                    Surface(
                        color = Color(selectedSys.securityBand.colorHex).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, Color(selectedSys.securityBand.colorHex).copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = threatLabel,
                            color = Color(selectedSys.securityBand.colorHex),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    HorizontalDivider(color = XColors.BorderDark)
                    Text("Citadel: ${selectedSys.stationName ?: "${selectedSys.name} Sanctuary"}", color = XColors.Green, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text("Belts: ${selectedSys.beltCount} • Ores: ${selectedSys.availableOres().joinToString { it.displayName }}", color = XColors.TextMuted, fontSize = 9.5.sp)
                    Text("Moons: ${if (selectedSys.moons.isEmpty()) "None" else selectedSys.moons.joinToString { "${it.name} (${it.oreType.displayName})" }}", color = XColors.OrangeBright, fontSize = 9.5.sp)
                    if (selectedSys.isConquerable) {
                        val owned = state.conqueredSystems.containsKey(selectedSys.id)
                        Text(
                            if (owned) "Sovereignty: OWNED BY YOU" else "Sovereignty: Unclaimed Null-Sec",
                            color = if (owned) XColors.Orange else XColors.Purple,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    val route = GalaxyMap.findRoute(state.currentSystemId, selectedSys.id)
                    if (selectedSys.id != state.currentSystemId) {
                        Button(
                            onClick = { engine.jumpToSystem(selectedSys.id) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = XColors.Orange, contentColor = XColors.BgDark),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (route.size <= 1) "WARP TO STARGATE & JUMP" else "ENGAGE AUTOPILOT (${route.size} JUMPS)",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 10.5.sp
                            )
                        }
                        if (route.size > 1) {
                            OutlinedButton(
                                onClick = {
                                    engine.setAutopilotDestination(selectedSys.id)
                                    engine.setOverlay(ActiveOverlay.NONE)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                border = BorderStroke(1.dp, XColors.BorderHover)
                            ) {
                                Text("PLOT ROUTE ONLY", color = XColors.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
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
            subtitle = "Active Extractors: ${state.moonExtractors.size} / $maxExt • Passively mines online & offline",
            credits = state.credits,
            icon = Icons.Rounded.Brightness3,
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
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("${ex.moonName} [Tier ${ex.level}]", color = XColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "Stored: ${ex.storedUnits} / ${ex.maxStorageUnits} ${ex.oreType.displayName} (~${formatCr(ex.storedUnits * ex.oreType.basePrice)})",
                                    color = XColors.OrangeBright,
                                    fontSize = 10.sp
                                )
                                MiniStatBar("STORAGE", (ex.storedUnits.toFloat() / ex.maxStorageUnits.coerceAtLeast(1)), XColors.OrangeBright, Modifier.fillMaxWidth(0.75f))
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
            icon = Icons.Rounded.Shield,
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
                            "Citadel Sov Hub: ${if (cs.hasOutpost) "BUILT (+8% Refine, +10% Market)" else "None"} • Ore Array Lv ${cs.oreUpgradeLevel}/3 • Anomaly Hub Lv ${cs.anomalyUpgradeLevel}/3 • Gate Defense Lv ${cs.defenseLevel}/3",
                            color = XColors.TextMuted,
                            fontSize = 10.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!cs.hasOutpost) {
                                Button(
                                    onClick = { engine.upgradeConqueredSystem(cs.systemId, "outpost") },
                                    colors = ButtonDefaults.buttonColors(containerColor = XColors.Orange, contentColor = XColors.BgDark),
                                    shape = RoundedCornerShape(8.dp)
                                ) { Text("SOV HUB (12M)", fontSize = 10.sp, fontWeight = FontWeight.Bold) }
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
            icon = Icons.Rounded.School,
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
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("${skill.displayName}  —  Lv $lvl / 5", color = XColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("${skill.description} (${skill.bonusPerLevel})", color = XColors.TextMuted, fontSize = 10.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (i in 1..5) {
                                    Box(
                                        modifier = Modifier
                                            .width(22.dp)
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(if (i <= lvl) XColors.Orange else XColors.RaisedDark)
                                    )
                                }
                            }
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
            icon = Icons.Rounded.AccountBalanceWallet,
            onClose = { engine.setOverlay(ActiveOverlay.NONE) }
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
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
            icon = Icons.Rounded.Inventory2,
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
            title = "SETTINGS — HUD ZOOM & GRAPHICS",
            subtitle = "Customize readability, framerate, and tactical automation",
            credits = state.credits,
            icon = Icons.Rounded.Settings,
            onClose = { engine.setOverlay(ActiveOverlay.NONE) }
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                        Text("Battery Saver (throttles 3D rendering in menus/docked)", color = XColors.TextPrimary, fontSize = 11.sp)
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
private fun MiniStatBar(label: String, frac: Float, color: Color, modifier: Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = XColors.TextMuted, fontSize = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(XColors.RaisedDark)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(frac.coerceIn(0f, 1f))
                    .background(color)
            )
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
