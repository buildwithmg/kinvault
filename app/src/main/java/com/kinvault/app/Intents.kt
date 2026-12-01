package com.kinvault.app

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Where a request came from. External requests (Gemini, links, shortcuts) must pass authentication for sensitive actions. */
enum class Origin { INTERNAL, EXTERNAL }

/**
 * Everything the app can be asked to do, independent of who asks (Gemini, a deep link, a notification,
 * a widget, a launcher shortcut, or in-app navigation).
 */
internal sealed interface AppIntent {
    /** True when the request exposes or changes private data and needs the lock screen / biometrics first. */
    val sensitive: Boolean get() = false

    data object OpenHome : AppIntent
    data object OpenDocs : AppIntent
    data class OpenMoney(val section: Int = 0) : AppIntent { override val sensitive get() = true }
    data object OpenVehicles : AppIntent
    data object OpenInsights : AppIntent
    data object OpenExpiring : AppIntent
    data object OpenLogs : AppIntent
    data object OpenSettings : AppIntent
    data class OpenPerson(val key: String) : AppIntent { override val sensitive get() = true }
    data class OpenVehicle(val key: String) : AppIntent
    data class SearchDocs(val query: String) : AppIntent { override val sensitive get() = true }
    data class StartAdd(val kind: AddKind, val vehicleKey: String? = null, val personKey: String? = null) : AppIntent {
        override val sensitive get() = kind in setOf(AddKind.PURCHASE, AddKind.BILL, AddKind.CHEQUE, AddKind.ACCOUNT)
    }
    data class Ask(val topic: String, val key: String? = null) : AppIntent
    data class AcknowledgeDeposit(val key: String) : AppIntent { override val sensitive get() = true }
}

/** Turns a deep link / App Actions URL into an [AppIntent]. Supports kinvault://… and https://<your domain>/… */
internal object IntentParser {
    fun parse(uri: Uri): AppIntent? {
        val parts = buildList {
            if (uri.scheme == "kinvault") uri.host?.takeIf { it.isNotBlank() }?.let { add(it) }
            addAll(uri.pathSegments)
        }.map { it.lowercase() }
        val head = parts.firstOrNull() ?: return AppIntent.OpenHome
        fun q(name: String) = uri.getQueryParameter(name)?.trim()?.takeIf { it.isNotEmpty() }
        val second = parts.getOrNull(1)?.let { uri.pathSegments.getOrNull(if (uri.scheme == "kinvault") 0 else 1) }
        return when (head) {
            "home" -> AppIntent.OpenHome
            "docs", "documents" -> AppIntent.OpenDocs
            "person", "folder" -> (second ?: q("name"))?.let { AppIntent.OpenPerson(it) } ?: AppIntent.OpenDocs
            "search" -> q("q")?.let { AppIntent.SearchDocs(it) } ?: AppIntent.OpenDocs
            "money" -> AppIntent.OpenMoney(moneySection(second ?: q("tab")))
            "vehicles" -> AppIntent.OpenVehicles
            "vehicle", "car" -> (second ?: q("name"))?.let { AppIntent.OpenVehicle(it) } ?: AppIntent.OpenVehicles
            "insights" -> AppIntent.OpenInsights
            "expiring" -> AppIntent.OpenExpiring
            "logs" -> AppIntent.OpenLogs
            "settings" -> AppIntent.OpenSettings
            "add", "create" -> addKindFrom(second ?: q("kind") ?: q("thing"))?.let { AppIntent.StartAdd(it, q("vehicle"), q("person")) }
            "ask" -> (second ?: q("topic"))?.let { AppIntent.Ask(it, q("name")) }
            "deposit" -> (second ?: q("name"))?.let { AppIntent.AcknowledgeDeposit(it) }
            // App Actions "open app feature" passes free text such as "insights" or "my bills"
            "feature" -> featureFrom(q("feature") ?: q("featureParam") ?: second)
            else -> null
        }
    }

    private fun moneySection(s: String?) = when (s?.lowercase()) {
        "accounts", "cards" -> 1
        "purchases", "expenses" -> 2
        "upcoming", "bills", "recurring", "payments" -> 3
        "cheques", "cheque", "collect", "deposits" -> 4
        else -> 0
    }

    fun addKindFrom(t: String?): AddKind? {
        val s = t?.lowercase() ?: return null
        return when {
            "fuel" in s || "petrol" in s || "gas" in s -> AddKind.FUEL
            "folder" in s -> AddKind.FOLDER
            "doc" in s || "id" == s || "passport" in s || "emirates" in s -> AddKind.DOC
            "cheque" in s || "check" in s || "deposit" in s -> AddKind.CHEQUE
            "bill" in s || "rent" in s || "recurring" in s || "payment" in s || "subscription" in s -> AddKind.BILL
            "purchase" in s || "expense" in s || "spend" in s -> AddKind.PURCHASE
            "account" in s || "card" in s -> AddKind.ACCOUNT
            "note" in s || "log" in s -> AddKind.NOTE
            "vehicle" in s || "car" in s -> AddKind.VEHICLE
            "battery" in s -> AddKind.BATTERY
            "tyre" in s || "tire" in s -> AddKind.TYRE
            "service" in s -> AddKind.SERVICE
            "wash" in s -> AddKind.CARWASH
            else -> null
        }
    }

    private fun featureFrom(t: String?): AppIntent? {
        val s = t?.lowercase() ?: return AppIntent.OpenHome
        return when {
            "insight" in s || "score" in s || "analytic" in s -> AppIntent.OpenInsights
            "expir" in s || "renew" in s -> AppIntent.OpenExpiring
            "upcoming" in s || "bill" in s || "recurring" in s || "rent" in s -> AppIntent.OpenMoney(3)
            "cheque" in s || "deposit" in s -> AppIntent.OpenMoney(4)
            "money" in s || "financ" in s || "account" in s || "spend" in s -> AppIntent.OpenMoney(0)
            "vehicle" in s || "car" in s || "fuel" in s || "tyre" in s || "tire" in s || "battery" in s -> AppIntent.OpenVehicles
            "doc" in s || "id" == s || "folder" in s || "passport" in s -> AppIntent.OpenDocs
            "log" in s || "note" in s -> AppIntent.OpenLogs
            "setting" in s || "backup" in s -> AppIntent.OpenSettings
            else -> AppIntent.OpenHome
        }
    }
}

/** Central navigation state. Every screen change from anywhere in the app (or from outside) goes through here. */
internal class NavState {
    var tab by mutableStateOf(Tab.Home)
    var moneyTab by mutableIntStateOf(0)
    val stack = mutableStateListOf<Route>()
    var menuOpen by mutableStateOf(false)
    var add by mutableStateOf<AddKind?>(null)
    var docsQuery by mutableStateOf("")
    var answer by mutableStateOf<String?>(null)

    fun goTab(t: Tab) { stack.clear(); tab = t; menuOpen = false; add = null }
    fun push(r: Route) { menuOpen = false; add = null; stack += r }
}

/**
 * One small handler per kind of request. Each can be called from Gemini, deep links, notifications,
 * widgets or buttons by dispatching the matching [AppIntent].
 */
internal class IntentDispatcher(
    private val service: KinService,
    private val nav: NavState,
    private val authenticate: suspend () -> Boolean,
) {
    suspend fun dispatch(intent: AppIntent, origin: Origin = Origin.INTERNAL) {
        if (origin == Origin.EXTERNAL && intent.sensitive && !authenticate()) {
            nav.answer = "That needs you to unlock first. Set a screen lock or fingerprint and try again."
            return
        }
        when (intent) {
            AppIntent.OpenHome -> nav.goTab(Tab.Home)
            AppIntent.OpenDocs -> nav.goTab(Tab.Docs)
            is AppIntent.OpenMoney -> { nav.moneyTab = intent.section; nav.goTab(Tab.Money) }
            AppIntent.OpenVehicles -> nav.goTab(Tab.Vehicles)
            AppIntent.OpenInsights -> { nav.goTab(Tab.Home); nav.push(Route.Insights) }
            AppIntent.OpenExpiring -> { nav.goTab(Tab.Home); nav.push(Route.Expiry) }
            AppIntent.OpenLogs -> { nav.goTab(Tab.Home); nav.push(Route.Logs) }
            AppIntent.OpenSettings -> { nav.goTab(Tab.Home); nav.push(Route.Settings) }
            is AppIntent.OpenPerson -> openPerson(intent.key)
            is AppIntent.OpenVehicle -> openVehicle(intent.key)
            is AppIntent.SearchDocs -> { nav.docsQuery = intent.query; nav.goTab(Tab.Docs) }
            is AppIntent.StartAdd -> startAdd(intent)
            is AppIntent.Ask -> nav.answer = service.answer(intent.topic, intent.key)
            is AppIntent.AcknowledgeDeposit -> nav.answer = service.acknowledgeDeposit(intent.key)
        }
    }

    private suspend fun openPerson(key: String) {
        val p = service.findPerson(key)
        if (p == null) { nav.answer = "I couldn't find a folder called \"$key\"."; return }
        nav.goTab(Tab.Docs); nav.push(Route.Person(p.id))
    }

    private suspend fun openVehicle(key: String) {
        val v = service.findVehicle(key)
        if (v == null) { nav.answer = "I couldn't find a vehicle called \"$key\"."; return }
        nav.goTab(Tab.Vehicles); nav.push(Route.Vehicle(v.id))
    }

    private suspend fun startAdd(i: AppIntent.StartAdd) {
        nav.goTab(Tab.Home)
        val vehicleKinds = setOf(AddKind.FUEL, AddKind.V_EXPENSE, AddKind.SERVICE, AddKind.CARWASH, AddKind.BATTERY, AddKind.TYRE)
        if (i.kind in vehicleKinds) {
            val v = i.vehicleKey?.let { service.findVehicle(it) }
            if (v != null) { nav.tab = Tab.Vehicles; nav.push(Route.Vehicle(v.id)) }
        }
        if (i.kind == AddKind.DOC) i.personKey?.let { service.findPerson(it) }?.let { nav.tab = Tab.Docs; nav.push(Route.Person(it.id)) }
        nav.add = i.kind
        nav.menuOpen = true
    }
}
