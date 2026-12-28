package com.expressivelists

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal const val COMPLETED = "Completed"
internal val Kind.recordsCompletionDate: Boolean get() = this == Kind.BOOK || this == Kind.FILM
internal val Kind.completionDateLabel: String get() = if (this == Kind.BOOK) "Read date" else "Watch date"

internal fun parseCalendarDate(value: String): LocalDate? =
    runCatching { LocalDate.parse(value).takeIf { it.year in 1..9999 } }.getOrNull()

internal fun LocalDate.utcMillis(): Long = atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
internal fun Long.utcDate(): LocalDate = Instant.ofEpochMilli(this).atOffset(ZoneOffset.UTC).toLocalDate()
internal fun LocalDate.displayDate(): String = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

/** Status changes and explicit date edits share the same rules across all entry points. */
internal fun Entry.withStatus(
    nextStatus: String,
    kind: Kind,
    selectedDate: LocalDate? = null,
    clock: Clock = Clock.systemDefaultZone(),
): Entry {
    if (nextStatus != COMPLETED) return copy(status = nextStatus, completedAt = null, completionDate = null)
    if (status != COMPLETED) {
        val now = clock.instant()
        val today = now.atZone(clock.zone).toLocalDate()
        return copy(
            status = COMPLETED,
            completedAt = selectedDate?.takeIf { it != today }?.utcMillis() ?: now.toEpochMilli(),
            completionDate = if (kind.recordsCompletionDate) selectedDate ?: today else null,
        )
    }
    if (selectedDate == null || selectedDate == recordedCompletionDate) return this
    return copy(completedAt = selectedDate.utcMillis(), completionDate = selectedDate)
}

internal fun Collection.toggleEntry(id: String): Collection = copy(entries = entries.map { entry ->
    if (entry.id != id) entry else entry.withStatus(if (entry.status == COMPLETED) "Planned" else COMPLETED, kind)
})

internal fun Collection.putEntry(entry: Entry): Collection = copy(
    entries = if (entries.none { it.id == entry.id }) listOf(entry) + entries
    else entries.map { if (it.id == entry.id) entry else it }
)

internal val Collection.orderedEntries: List<Entry>
    get() = entries.sortedWith(compareBy<Entry> { it.status == COMPLETED }
        .thenByDescending { it.orderingTime }
        .thenByDescending { it.releaseOrder })

internal fun Collection.entrySections(): Pair<List<Entry>, List<Entry>> =
    if (hideCompleted) orderedEntries.partition { it.status != COMPLETED }
    else orderedEntries to emptyList()

internal fun Collection.matchingEntries(query: String): List<Entry> =
    orderedEntries.filter { it.title.contains(query, true) || it.notes.contains(query, true) }
