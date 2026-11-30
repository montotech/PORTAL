package games.androidports.app.ui

import android.content.Context
import games.androidports.core.Catalog
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * The counts at the top of Home ("248 ports charted · 1,204 reports logged", plus what's new since the last visit).
 * The visit before this one is read once per app run and remembered, so "new" means new since you last opened the app.
 */
object HomeGreeting {
    private const val PREFS = "ui_prefs"
    private const val LAST_VISIT = "last_visit_ms"

    /** When the app was opened before this run (null on the very first run). Read once, then today's time is saved. */
    private var previousVisit: Long? = null
    private var visitRead = false

    fun previousVisit(context: Context): Long? {
        if (!visitRead) {
            visitRead = true
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            previousVisit = p.getLong(LAST_VISIT, 0L).takeIf { it > 0 }
            p.edit().putLong(LAST_VISIT, System.currentTimeMillis()).apply()
        }
        return previousVisit
    }

    /** The main counts line: how many ports and compatibility reports there are. */
    fun totals(catalog: Catalog): String {
        val fmt = java.text.NumberFormat.getIntegerInstance()
        val ports = catalog.games.count { !it.flags.delisted }
        val reports = catalog.reports.size
        return "${fmt.format(ports)} " + (if (ports == 1) "port" else "ports") + " · ${fmt.format(reports)} " + (if (reports == 1) "report" else "reports")
    }

    /** What's new: ports added since the last visit and updates for installed ports, or null when there's nothing. */
    fun news(context: Context, catalog: Catalog, updates: Int): String? {
        val since = previousVisit(context)
        val fresh = if (since == null) 0 else catalog.games.count { g -> !g.flags.delisted && (addedMillis(g.dates.added) ?: 0L) > since }
        return if (fresh > 0) (if (fresh == 1) "1 new port detected" else "$fresh new ports detected") else null
    }

    private fun addedMillis(iso: String?): Long? {
        val s = iso?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDate.parse(s.take(10)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
    }
}
