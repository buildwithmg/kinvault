@file:OptIn(ExperimentalMaterial3Api::class)

package com.kinvault.app

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import android.content.Intent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.rotate
import kotlinx.coroutines.delay
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.saveable.rememberSaveable

sealed interface Route {
    data class Person(val id: Long) : Route
    data class Vehicle(val id: Long) : Route
    data object Expiry : Route
    data object Settings : Route
    data object Insights : Route
    data object Logs : Route
}

internal enum class Tab(val label: String, val icon: ImageVector, val slot: Int) {
    Home("Home", Icons.Filled.Home, 0), Docs("Docs", Icons.Filled.Folder, 1),
    Money("Money", Icons.Filled.AccountBalanceWallet, 3), Vehicles("Vehicles", Icons.Filled.DirectionsCar, 4),
}

internal enum class AddKind(val row: String, val icon: ImageVector, val color: Color) {
    DOC("Add document", Icons.Filled.Description, Sky), FOLDER("New folder", Icons.Filled.CreateNewFolder, Lilac),
    PURCHASE("Add purchase", Icons.Filled.ShoppingBag, Blush), FUEL("Log fuel", Icons.Filled.LocalGasStation, Butter),
    BILL("Recurring / upcoming bill", Icons.Filled.Event, Peach), CHEQUE("Security cheque / deposit", Icons.Filled.RequestQuote, Mint),
    ACCOUNT("Account or card", Icons.Filled.AccountBalance, Lilac), NOTE("Add note", Icons.Filled.EditNote, Olive),
    VEHICLE("Add vehicle", Icons.Filled.DirectionsCar, Sky), V_EXPENSE("Vehicle expense", Icons.Filled.Receipt, Blush),
    SERVICE("Service reminder", Icons.Filled.Build, Peach), CARWASH("Car wash plan", Icons.Filled.LocalCarWash, Mint),
    BATTERY("Battery details", Icons.Filled.BatteryChargingFull, Butter), TYRE("Tyre details", Icons.Filled.TireRepair, Sky),
}

private val BAR_HEIGHT = 64.dp
private val BAR_OVERHANG = 40.dp

/** One continuous contour: a raised shoulder becomes the panel's receiving notch. */
internal class DockShape(private val progress: Float) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val unit = density.density
        val top = BAR_OVERHANG.value * unit
        val radius = 32f * unit
        val center = size.width / 2f
        val shoulder = 58f * unit
        val bend = (-34f + 70f * progress) * unit
        return Outline.Generic(Path().apply {
            moveTo(radius, top)
            lineTo(center - shoulder, top)
            cubicTo(center - 32f * unit, top, center - 34f * unit, top + bend, center, top + bend)
            cubicTo(center + 34f * unit, top + bend, center + 32f * unit, top, center + shoulder, top)
            lineTo(size.width - radius, top)
            quadraticTo(size.width, top, size.width, top + radius)
            quadraticTo(size.width, size.height, size.width - radius, size.height)
            lineTo(radius, size.height)
            quadraticTo(0f, size.height, 0f, top + radius)
            quadraticTo(0f, top, radius, top)
            close()
        })
    }
}

/** Panel and its lower button cradle are a single surface, not an overlapping circle. */
internal class AddPanelShape : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val u = density.density
        val r = 30f * u
        val bottom = size.height - 42f * u
        val cx = size.width / 2f
        return Outline.Generic(Path().apply {
            moveTo(r, 0f)
            lineTo(size.width - r, 0f)
            quadraticTo(size.width, 0f, size.width, r)
            lineTo(size.width, bottom - r)
            quadraticTo(size.width, bottom, size.width - r, bottom)
            lineTo(cx + 58f * u, bottom)
            cubicTo(cx + 32f * u, bottom, cx + 34f * u, size.height, cx, size.height)
            cubicTo(cx - 34f * u, size.height, cx - 32f * u, bottom, cx - 58f * u, bottom)
            lineTo(r, bottom)
            quadraticTo(0f, bottom, 0f, bottom - r)
            lineTo(0f, r)
            quadraticTo(0f, 0f, r, 0f)
            close()
        })
    }
}

class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()
    private val nav = NavState()
    private val dispatcher by lazy { IntentDispatcher(KinService(this), nav) { authenticate() } }

    /** Deep links, App Actions (Gemini), launcher shortcuts and notifications all arrive here as a VIEW intent. */
    private fun handleIntent(i: Intent?) {
        val parsed = i?.data?.let { IntentParser.parse(it) } ?: return
        lifecycleScope.launch { dispatcher.dispatch(parsed, Origin.EXTERNAL) }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handleIntent(intent) }

    override fun onStop() { super.onStop(); syncSoon(this); DeckWidget.refreshAll(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashRecorder(this)
        enableEdgeToEdge()
        scheduleReminders(this)
        scheduleBackup(this)
        setContent {
            KinTheme {
                val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
                LaunchedEffect(Unit) {
                    if (BackupPrefs.uri(this@MainActivity) != null && BackupPrefs.auto(this@MainActivity)) Sync.sync(this@MainActivity)
                    if (Build.VERSION.SDK_INT >= 33) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                var showSplash by rememberSaveable { mutableStateOf(true) }
                var tab by nav::tab
                var moneyTab by nav::moneyTab
                var menuOpen by nav::menuOpen
                var add by nav::add
                val stack = nav.stack
                val allPersons by vm.persons.collectAsState()
                val allVehicles by vm.vehicles.collectAsState()
                LaunchedEffect(allPersons, allVehicles) { publishShortcuts(this@MainActivity, allPersons, allVehicles) }
                val persons by vm.persons.collectAsState()
                val vehicles by vm.vehicles.collectAsState()
                BackHandler(!menuOpen && stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }
                BackHandler(!menuOpen && stack.isEmpty() && tab != Tab.Home) { tab = Tab.Home }
                val back = { stack.removeAt(stack.lastIndex); Unit }
                val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

                val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
                val top = stack.lastOrNull()
                val barVisible = top == null || top is Route.Person || top is Route.Vehicle || top == Route.Logs
                // The + button is app-aware: what it offers depends on where you are.
                val personId = (top as? Route.Person)?.id
                val vehicleId = (top as? Route.Vehicle)?.id
                val (menuTitle, kinds) = when {
                    top is Route.Person -> (persons.firstOrNull { it.id == top.id }?.name ?: "Folder") to listOf(AddKind.DOC)
                    top is Route.Vehicle -> (vehicles.firstOrNull { it.id == top.id }?.name ?: "Vehicle") to
                        listOf(AddKind.FUEL, AddKind.V_EXPENSE, AddKind.SERVICE, AddKind.CARWASH, AddKind.BATTERY, AddKind.TYRE)
                    top == Route.Logs -> "Logs" to listOf(AddKind.NOTE)
                    tab == Tab.Docs -> "Documents" to listOf(AddKind.DOC, AddKind.FOLDER)
                    tab == Tab.Vehicles -> "Vehicles" to listOf(AddKind.VEHICLE, AddKind.FUEL, AddKind.BILL)
                    tab == Tab.Money -> "Money" to when (moneyTab) {
                        1 -> listOf(AddKind.ACCOUNT); 2 -> listOf(AddKind.PURCHASE); 3 -> listOf(AddKind.BILL); 4 -> listOf(AddKind.CHEQUE)
                        else -> listOf(AddKind.PURCHASE, AddKind.BILL, AddKind.CHEQUE, AddKind.ACCOUNT)
                    }
                    else -> "Quick add" to listOf(AddKind.DOC, AddKind.PURCHASE, AddKind.FUEL, AddKind.BILL, AddKind.CHEQUE, AddKind.ACCOUNT, AddKind.NOTE, AddKind.VEHICLE)
                }
                BackHandler(menuOpen) { if (add != null && kinds.size > 1) add = null else menuOpen = false }
                LaunchedEffect(barVisible) { if (!barVisible) menuOpen = false }

                Box(Modifier.fillMaxSize().background(Paper)) {
                    AnimatedContent(
                        targetState = top to tab,
                        modifier = Modifier.padding(bottom = if (barVisible) navInset + 10.dp + BAR_HEIGHT + 6.dp else 0.dp)
                            .then(if (top == null && !menuOpen && !showSplash) Modifier.pointerInput(tab, layoutDirection) {
                                var distance = 0f
                                val threshold = 56.dp.toPx()
                                detectHorizontalDragGestures(
                                    onDragStart = { distance = 0f },
                                    onDragEnd = {
                                        val step = when {
                                            distance <= -threshold -> 1
                                            distance >= threshold -> -1
                                            else -> 0
                                        }
                                        val direction = if (layoutDirection == LayoutDirection.Rtl) -step else step
                                        Tab.entries.getOrNull(tab.ordinal + direction)?.let { tab = it }
                                    },
                                ) { _, delta -> distance += delta }
                            } else Modifier),
                        label = "nav",
                        transitionSpec = {
                            val push = initialState.first == null && targetState.first != null
                            val pop = initialState.first != null && targetState.first == null
                            when {
                                push -> (slideInHorizontally(tween(KinMotion.Transition, easing = KinMotion.Ease)) { it / 24 } + fadeIn(tween(KinMotion.Transition))) togetherWith fadeOut(tween(120))
                                pop -> (slideInHorizontally(tween(KinMotion.Transition, easing = KinMotion.Ease)) { -it / 24 } + fadeIn(tween(KinMotion.Transition))) togetherWith fadeOut(tween(120))
                                else -> fadeIn(tween(180, 60)) togetherWith fadeOut(tween(120))
                            }
                        },
                    ) { (r, t) ->
                        when (r) {
                            is Route.Person -> PersonScreen(vm, r.id, back)
                            is Route.Vehicle -> VehicleDetailScreen(vm, r.id, back)
                            Route.Expiry -> ExpiryScreen(vm, back)
                            Route.Settings -> SettingsScreen(back)
                            Route.Insights -> InsightsScreen(vm, back) { stack += Route.Expiry }
                            Route.Logs -> LogsScreen(vm, back)
                            null -> when (t) {
                                Tab.Home -> HomeScreen(vm, { stack += Route.Logs }, { stack += Route.Insights }, { moneyTab = 3; tab = Tab.Money }, { stack += Route.Expiry }, { stack += Route.Settings })
                                Tab.Docs -> DocsScreen(vm, { stack += Route.Person(it) }, { stack += Route.Expiry }, nav.docsQuery)
                                Tab.Money -> MoneyScreen(vm, moneyTab) { moneyTab = it }
                                Tab.Vehicles -> VehiclesScreen(vm) { stack += Route.Vehicle(it) }
                            }
                        }
                    }

                    if (barVisible) {
                        AnimatedVisibility(menuOpen, enter = fadeIn(tween(220)), exit = fadeOut(tween(180))) {
                            Box(Modifier.fillMaxSize().background(Ink.copy(alpha = .38f)).clickable(remember { MutableInteractionSource() }, null) { menuOpen = false })
                        }
                        val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
                        // Keep panel, button and bar in the same coordinate system, including with the IME.
                        val dockBottom = maxOf(navInset, ime) + 10.dp
                        val panelBottom = dockBottom + BAR_HEIGHT - 28.dp
                        val maxPanel = (LocalConfiguration.current.screenHeightDp.dp - panelBottom - 56.dp).coerceAtLeast(120.dp)
                        val dockProgress by animateFloatAsState(if (menuOpen) 1f else 0f, tween(KinMotion.Surface, easing = FastOutSlowInEasing), label = "dock contour")
                        val panelShape = remember { AddPanelShape() }
                        AnimatedVisibility(
                            menuOpen, Modifier.align(Alignment.BottomCenter).padding(bottom = panelBottom).padding(horizontal = 18.dp),
                            enter = fadeIn(tween(240, 80)) + expandVertically(tween(KinMotion.Surface, easing = KinMotion.Ease), expandFrom = Alignment.Bottom, clip = false),
                            exit = fadeOut(tween(160)) + shrinkVertically(tween(KinMotion.Surface, easing = KinMotion.Ease), shrinkTowards = Alignment.Bottom, clip = false),
                        ) {
                            CompositionLocalProvider(LocalInlinePanel provides true, LocalPanelMaxHeight provides maxPanel) {
                                Column(
                                    Modifier.fillMaxWidth().heightIn(max = maxPanel).shadow(18.dp, panelShape).clip(panelShape)
                                        .background(PanelBrush).clickable(remember { MutableInteractionSource() }, null) { }
                                        .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 56.dp)
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    AnimatedContent(
                                        targetState = add, label = "panel",
                                        transitionSpec = {
                                            fadeIn(tween(180, 60)) togetherWith fadeOut(tween(100)) using
                                                SizeTransform(clip = true) { _, _ -> tween(KinMotion.Surface, easing = KinMotion.Ease) }
                                        },
                                    ) { k ->
                                        if (k == null) AddMenu(menuTitle, kinds) { add = it }
                                        else AddHost(vm, k, personId, vehicleId) { menuOpen = false }
                                    }
                                }
                            }
                        }
                        BottomBar(tab, { tab = it; stack.clear(); menuOpen = false }, menuOpen, dockProgress, {
                            if (menuOpen) menuOpen = false
                            else { add = if (kinds.size == 1) kinds[0] else null; menuOpen = true }
                        }, Modifier.align(Alignment.BottomCenter).padding(bottom = dockBottom))
                    }

                    nav.answer?.let { text ->
                        AlertDialog(
                            onDismissRequest = { nav.answer = null }, containerColor = Color.White, shape = RoundedCornerShape(28.dp),
                            title = { Text("Kinvault", fontWeight = FontWeight.ExtraBold) }, text = { Text(text) },
                            confirmButton = { TextButton({ nav.answer = null }) { Text("OK", color = Ink) } },
                        )
                    }
                    if (showSplash) Splash { showSplash = false }
                }
            }
        }
        if (savedInstanceState == null) handleIntent(intent)
    }
}

// ---------- Shared dock: the same button belongs to the bar or the expanded panel ----------
@Composable
private fun BottomBar(tab: Tab, onTab: (Tab) -> Unit, open: Boolean, progress: Float, onToggle: () -> Unit, modifier: Modifier) {
    val shape = remember(progress) { DockShape(progress) }
    Box(modifier.fillMaxWidth().padding(horizontal = 14.dp).height(BAR_HEIGHT + BAR_OVERHANG)) {
        Box(
            Modifier.fillMaxSize()
                .shadow(16.dp, shape).clip(shape).background(InkBrush).glass(.07f),
        ) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(BAR_HEIGHT).padding(horizontal = 6.dp)) {
                Row(Modifier.fillMaxSize()) {
                    (0 until 5).forEach { slot ->
                        val t = Tab.entries.firstOrNull { it.slot == slot }
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            if (t != null) {
                                val sel = tab == t
                                val selection by animateFloatAsState(if (sel) 1f else 0f,
                                    tween(KinMotion.Feedback, easing = KinMotion.Ease), label = "tab selection")
                                Box(Modifier.fillMaxSize().semantics { selected = sel }
                                    .clickable(role = Role.Tab) { onTab(t) }, contentAlignment = Alignment.Center) {
                                    Box(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 9.dp)
                                        .graphicsLayer { alpha = selection }.clip(RoundedCornerShape(22.dp)).background(Lime))
                                    Icon(t.icon, t.label,
                                        tint = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = .72f), Ink, selection),
                                        modifier = Modifier.size(27.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        Box(
            Modifier.align(Alignment.TopCenter).offset(y = BAR_OVERHANG - 24.dp - 8.dp * progress).size(48.dp)
                .shadow(4.dp, CircleShape).clip(CircleShape)
                .background(androidx.compose.ui.graphics.lerp(Lime, Color.White, progress))
                .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
                .clickable(role = Role.Button, onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Add, if (open) "Close add menu" else "Open add menu", tint = Ink,
                modifier = Modifier.size(26.dp).rotate(45f * progress))
        }
    }
}

private fun AddKind.shortLabel() = when (this) {
    AddKind.DOC -> "Document"; AddKind.FOLDER -> "Folder"; AddKind.PURCHASE -> "Purchase"; AddKind.FUEL -> "Fuel up"
    AddKind.BILL -> "Bill"; AddKind.CHEQUE -> "Cheque"; AddKind.ACCOUNT -> "Account"; AddKind.NOTE -> "Note"
    AddKind.VEHICLE -> "Vehicle"; AddKind.V_EXPENSE -> "Expense"; AddKind.SERVICE -> "Service"; AddKind.CARWASH -> "Car wash"
    AddKind.BATTERY -> "Battery"; AddKind.TYRE -> "Tyres"
}

/** The + menu content: a title and a grid of round tiles (shell is provided by the panel). */
@Composable
private fun AddMenu(title: String, kinds: List<AddKind>, onPick: (AddKind) -> Unit) {
    val cols = when { kinds.size <= 4 -> kinds.size; kinds.size == 6 -> 3; else -> 4 }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(title, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, modifier = Modifier.padding(start = 6.dp), maxLines = 1)
        val rows = kinds.chunked(cols)
        rows.forEachIndexed { r, list ->
            Row(Modifier.fillMaxWidth()) {
                list.forEachIndexed { c, k -> Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { MenuTile(k, (rows.size - 1 - r) * cols + c) { onPick(k) } } }
                repeat(cols - list.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Quiet, closely staggered menu reveal. */
@Composable
private fun MenuTile(k: AddKind, order: Int, onClick: () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(order.coerceAtMost(4) * 15L); a.animateTo(1f, tween(KinMotion.Transition, easing = KinMotion.Ease)) }
    Column(
        Modifier.graphicsLayer {
            alpha = a.value; translationY = (1f - a.value) * 6.dp.toPx()
        }.pressClick(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(60.dp).clip(CircleShape).background(softBrush(k.color)).glass(.4f), contentAlignment = Alignment.Center) {
            Icon(k.icon, k.shortLabel(), tint = Ink, modifier = Modifier.size(26.dp))
        }
        Text(k.shortLabel(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp), maxLines = 1)
    }
}

/** Shows the right form (in the same panel style) on top of whatever screen is open. */
@Composable
private fun AddHost(vm: AppViewModel, kind: AddKind?, personId: Long?, vehicleId: Long?, onClose: () -> Unit) {
    val persons by vm.persons.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val vehicles by vm.vehicles.collectAsState()
    val commitments by vm.commitments.collectAsState()
    val fuel by vm.fuel.collectAsState()
    val ctx = LocalContext.current
    val ctxVehicle = vehicles.firstOrNull { it.id == vehicleId }
    when (kind) {
        AddKind.DOC -> DocEditor(Doc(personId = personId ?: persons.firstOrNull()?.id ?: 0L, type = "Emirates ID", number = ""), onClose, { vm.save(it); onClose() }, null,
            if (personId == null) persons else null)
        AddKind.FOLDER -> {
            var name by remember { mutableStateOf("") }
            EditorDialog("New folder", onClose, name.isNotBlank(), { vm.save(Person(name = name.trim(), colorIdx = persons.size)); onClose() }) {
                Field("Name (e.g. Mother)", name) { name = it }
            }
        }
        AddKind.PURCHASE -> ExpenseEditor(vm, Expense(title = "", amount = 0.0, category = EXPENSE_CATS[0], date = today()), accounts, vehicles, onDismiss = onClose)
        AddKind.ACCOUNT -> AccountEditor(vm, Account(name = "", kind = ACCOUNT_KINDS[0]), onClose)
        AddKind.BILL -> CommitmentEditor(vm, Commitment(title = "", kind = COMMIT_KINDS[0], amount = 0.0, everyMonths = 1, startDate = today()), vehicles, onClose)
        AddKind.CHEQUE -> DepositEditor(vm, Deposit(title = ""), commitments, onClose)
        AddKind.NOTE -> LogEditor(vm, LogEntry(title = "", value = ""), onClose)
        AddKind.VEHICLE -> VehicleEditor(Vehicle(name = ""), onClose) { vm.addVehicle(it); onClose() }
        AddKind.V_EXPENSE -> if (ctxVehicle != null) ExpenseEditor(vm, Expense(title = "", amount = 0.0, category = VEHICLE_EXPENSE_CATS[0], date = today(), vehicleId = ctxVehicle.id),
            accounts, vehicles, "Expense · ${ctxVehicle.name}", VEHICLE_EXPENSE_CATS, onClose)
        AddKind.SERVICE -> if (ctxVehicle != null) ServiceEditor(vm, ServiceItem(vehicleId = ctxVehicle.id, name = "", intervalKm = 10000, lastDoneKm = ctxVehicle.odometer), ctxVehicle, onClose)
        AddKind.CARWASH -> CommitmentEditor(vm, Commitment(title = "Car wash", kind = "Car wash", amount = 0.0, everyMonths = 1, startDate = today(), vehicleId = vehicleId), vehicles, onClose)
        AddKind.BATTERY -> if (ctxVehicle != null) BatteryEditor(vm, ctxVehicle, onClose)
        AddKind.TYRE -> if (ctxVehicle != null) TyreEditor(vm, ctxVehicle, onClose)
        AddKind.FUEL -> {
            var chosen by remember { mutableStateOf<Vehicle?>(null) }
            LaunchedEffect(vehicles.size, vehicleId) {
                if (vehicles.isEmpty()) { Toast.makeText(ctx, "Add a vehicle first", Toast.LENGTH_SHORT).show(); onClose() }
                else if (ctxVehicle != null) chosen = ctxVehicle
                else if (vehicles.size == 1) chosen = vehicles[0]
            }
            val v = chosen
            if (v != null) FuelDialog(v, fuel.filter { it.vehicleId == v.id }, onClose) { vm.addFuel(v, it); onClose() }
            else if (vehicles.size > 1) EditorDialog("Which vehicle?", onClose, false, {}) {
                vehicles.forEach { veh ->
                    Text(veh.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().pressClick { chosen = veh }.clip(RoundedCornerShape(18.dp)).background(Color.White).padding(14.dp))
                }
            }
        }
        null -> {}
    }
}

@Composable
private fun HomeScreen(vm: AppViewModel, onLogs: () -> Unit, onInsights: () -> Unit, onUpcoming: () -> Unit, onExpiry: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val alerts by vm.alerts.collectAsState()
    val docs by vm.docs.collectAsState()
    val persons by vm.persons.collectAsState()
    val vehicles by vm.vehicles.collectAsState()
    val fuel by vm.fuel.collectAsState()
    val attention = alerts.filter { it.inWindow }
    var order by remember { mutableStateOf(DeckPrefs.order(ctx)) }
    var off by remember { mutableStateOf(DeckPrefs.off(ctx)) }
    var editDeck by remember { mutableStateOf(false) }
    val all = buildDeck(alerts, docs.size, persons.size, vehicles, fuel)
    val cards = order.filter { it !in off }.mapNotNull { all[it] }

    Screen("Kinvault", actions = {
        IconButton(onSettings, modifier = Modifier.clip(CircleShape).background(Color.White)) { Icon(Icons.Filled.Settings, "Settings") }
    }) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                Row(Modifier.fadeInUp(0), verticalAlignment = Alignment.CenterVertically) {
                    Text("Your family's vault, in one place.", color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("Edit deck", color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { editDeck = true }.padding(horizontal = 8.dp, vertical = 4.dp))
                }
                Spacer(Modifier.height(8.dp))
                // A compact deck keeps the actions and reminders close to the header.
                // Scrolling preserves access on shorter screens without stretching the card.
                FlipDeck(cards, Modifier.fillMaxWidth().height(220.dp).fadeInUp(40))
                Row(Modifier.fillMaxWidth().padding(top = 12.dp).fadeInUp(80), horizontalArrangement = Arrangement.SpaceEvenly) {
                    QuickAction("Insights", Icons.Filled.Insights, Sky, onInsights)
                    QuickAction("Upcoming", Icons.Filled.Event, Butter, onUpcoming)
                    QuickAction("Expiring", Icons.Filled.EventBusy, Blush, onExpiry)
                    QuickAction("Logs", Icons.Filled.EditNote, Mint, onLogs)
                }
                Column(Modifier.fadeInUp(160)) {
                    SectionHeader(if (attention.isEmpty()) "Expiring soon" else "Needs attention (${attention.size})", "See all", onExpiry, wholeHeaderClickable = true)
                    WhiteCard(Modifier.padding(vertical = 0.dp)) {
                        val shown = (if (attention.isNotEmpty()) attention else alerts).take(4)
                        if (shown.isEmpty()) Text("All clear — nothing is expiring.", color = Muted)
                        // ID numbers are hidden on the home screen
                        shown.forEachIndexed { i, a -> if (i > 0) HorizontalDivider(color = Paper); AlertRow(a, showDetail = false) }
                    }
                }
            }
        }
    }

    if (editDeck) DeckEditor(order, off, { editDeck = false }) { o, f ->
        DeckPrefs.save(ctx, o, f); order = o; off = f; editDeck = false
    }
}

@Composable
private fun QuickAction(label: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.pressClick(onClick = onClick)) {
        Box(Modifier.size(54.dp).clip(CircleShape).background(softBrush(color)).glass(.4f), contentAlignment = Alignment.Center) { Icon(icon, label, tint = Ink) }
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
    }
}

// ---------- Personal logs: any key/value you want to remember ----------
private val LOG_CATS = listOf("General", "Wi-Fi / Passwords", "Membership", "Warranty", "Subscription", "Policy", "Medical", "Other")

@Composable
private fun LogsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val logs by vm.logs.collectAsState()
    var query by remember { mutableStateOf("") }
    var edit by remember { mutableStateOf<LogEntry?>(null) }
    val list = logs.filter { query.isBlank() || listOf(it.title, it.value, it.category, it.notes).any { s -> s.contains(query, true) } }

    Screen("Logs", onBack = onBack) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            SearchBar(query, { query = it }, "Search anything")
            Spacer(Modifier.height(8.dp))
            LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
                if (list.isEmpty()) item { Empty("Keep anything here: memberships, warranties, policy numbers…") }
                items(list, key = { it.id }) { l ->
                    InfoBar(Icons.Filled.Bookmark, l.title, l.value, listOf(l.category, l.notes).filter { it.isNotBlank() }.joinToString(" · "), l.expiryDate, onEdit = { edit = l })
                }
            }
        }
    }

    edit?.let { LogEditor(vm, it) { edit = null } }
}

@Composable
fun LogEditor(vm: AppViewModel, l: LogEntry, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(l.title) }
    var value by remember { mutableStateOf(l.value) }
    var cat by remember { mutableStateOf(l.category) }
    var exp by remember { mutableStateOf(l.expiryDate) }
    var notes by remember { mutableStateOf(l.notes) }
    EditorDialog(if (l.id == 0L) "Add log" else "Edit log", onDismiss, title.isNotBlank(), {
        vm.save(l.copy(title = title.trim(), value = value.trim(), category = cat, expiryDate = exp, notes = notes)); onDismiss()
    }, if (l.id != 0L) ({ vm.delete(l); onDismiss() }) else null) {
        Field("Title", title) { title = it }
        Field("Value / number", value) { value = it }
        Dropdown("Category", cat, LOG_CATS) { cat = it }
        DateField("Expiry / renewal date", exp) { exp = it }
        Field("Notes", notes, { notes = it }, lines = 2)
    }
}
