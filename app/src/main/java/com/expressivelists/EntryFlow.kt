@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.expressivelists

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject
import java.time.LocalDate

private sealed interface LookupUi {
    data object Idle : LookupUi
    data object Loading : LookupUi
    data class Results(val items: List<ItemMetadata>) : LookupUi
    data class Error(val message: String) : LookupUi
}

@Composable
internal fun ColumnScope.ItemEditorForm(kind: Kind, existing: Entry?, onDismiss: () -> Unit, onSave: (Entry) -> Unit, onDelete: (Entry) -> Unit) {
    val repository = remember { MetadataRepository.shared }
    val supports = repository.supports(kind)
    var step by rememberSaveable(existing?.id) { mutableStateOf(if (existing == null) "search" else "details") }
    var query by rememberSaveable(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    var title by rememberSaveable(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    var metadataJson by rememberSaveable(existing?.id) { mutableStateOf(existing?.metadata?.let { MetadataCodec.encode(it).toString() }) }
    val metadata = remember(metadataJson) { metadataJson?.let { MetadataCodec.decode(JSONObject(it)) } }
    var notes by rememberSaveable(existing?.id) { mutableStateOf(existing?.notes.orEmpty()) }
    var status by rememberSaveable(existing?.id) { mutableStateOf(existing?.status ?: "Planned") }
    var pickedDateMillis by rememberSaveable(existing?.id) { mutableStateOf<Long?>(null) }
    var datePickerOpen by rememberSaveable(existing?.id) { mutableStateOf(false) }
    var rating by rememberSaveable(existing?.id) { mutableStateOf(existing?.rating ?: 0.0) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var readingDetail by remember { mutableStateOf(false) }
    var detailMessage by remember { mutableStateOf<String?>(null) }
    var matching by remember { mutableStateOf(false) }
    var matchMessage by remember { mutableStateOf<String?>(null) }
    var matchCandidate by remember { mutableStateOf<ItemMetadata?>(null) }
    var lookup by remember { mutableStateOf<LookupUi>(LookupUi.Idle) }
    var resultsQuery by remember { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    var focusPending by remember { mutableStateOf(step == "search") }
    val focusRequester = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val ready = LocalPanelReady.current
    val panels = LocalPanels.current
    val trimmed = query.trim()
    fun searchStep() {
        step = "search"; focusPending = true; confirmDelete = false
        readingDetail = false; detailMessage = null
    }
    fun choose(item: ItemMetadata?) {
        focus.clearFocus(); keyboard?.hide()
        title = item?.canonicalTitle ?: trimmed.take(300)
        metadataJson = item?.let { MetadataCodec.encode(it).toString() }
        readingDetail = item?.provider == "trakt"
        step = "details"
    }
    BackHandler(panels.expanded && !saving && step == "details" && existing == null) { searchStep() }
    BackHandler(panels.expanded && !saving && step == "search" && existing != null) { focus.clearFocus(); keyboard?.hide(); step = "details" }
    LaunchedEffect(step, ready, focusPending) {
        if (step == "search" && ready && focusPending) {
            listState.scrollToItem(0)
            withFrameNanos { }
            focusRequester.requestFocus(); keyboard?.show(); focusPending = false
        }
    }
    LaunchedEffect(kind, trimmed, step, retry) {
        lookup = LookupUi.Idle
        resultsQuery = trimmed
        if (step != "search" || !supports || trimmed.length < 2) return@LaunchedEffect
        lookup = LookupUi.Loading
        delay(450)
        try {
            val items = repository.search(kind, trimmed)
            ensureActive()
            lookup = LookupUi.Results(items)
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) { lookup = LookupUi.Error(if (e is LookupFailure) e.message.orEmpty() else "Couldn't connect. Check your connection and try again.") }
    }
    val selectedTraktId = metadata?.takeIf { existing == null && it.provider == "trakt" }?.providerId
    LaunchedEffect(step, selectedTraktId) {
        val snapshot = metadata ?: return@LaunchedEffect
        if (step != "details" || selectedTraktId == null) return@LaunchedEffect
        readingDetail = true
        detailMessage = null
        try {
            val detail = repository.detail(snapshot)
            ensureActive()
            metadataJson = MetadataCodec.encode(detail).toString()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            detailMessage = "Trakt details are unavailable. You can save the search result or change selection."
        } finally {
            readingDetail = false
        }
    }
    val heading = when (kind) { Kind.BOOK -> "Add a book"; Kind.FILM -> "Add a movie"; Kind.TV -> "Add a TV show"; Kind.RECIPE -> "Add a recipe"; Kind.TRAVEL -> "Add a place"; Kind.CUSTOM -> "Add an entry" }
    AnimatedContent(step, modifier = Modifier.fillMaxWidth().weight(1f, fill = existing == null), transitionSpec = {
        (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 30 }) togetherWith fadeOut(tween(120))
    }, label = "entryStep") { displayedStep ->
        Column(Modifier.fillMaxWidth().then(if (existing == null) Modifier.fillMaxHeight() else Modifier)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (existing != null) "Edit item" else heading, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                IconButton(onDismiss, enabled = !saving) { Icon(Icons.Outlined.Close, "Close entry editor") }
            }
            if (displayedStep == "search") {
                val shown = if (resultsQuery == trimmed) lookup else LookupUi.Loading
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                    item(key = "query") {
                        SoftField(query, { query = it.take(300) }, if (supports) "Title or search" else "Title", capitalization = KeyboardCapitalization.Words, modifier = Modifier.focusRequester(focusRequester))
                    }
                    item(key = "helper") {
                        Text(if (!supports) "Start with a title. You can add notes and other details next."
                            else if (trimmed.length < 2) "Type a title to find ${if (kind == Kind.BOOK) "covers and authors" else "posters and release years"}."
                            else "Choose a match, or add your own title below.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    when (shown) {
                        LookupUi.Loading -> if (supports && trimmed.length >= 2) item { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)); Text("Searching…") } }
                        is LookupUi.Results -> {
                            if (shown.items.isEmpty()) item { Text("No matches found. Try another title or add it manually.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            items(shown.items, key = { "${it.provider}:${it.mediaType}:${it.providerId}" }) { item -> MetadataPreview(item, kind, onClick = { choose(item) }) }
                            if (shown.items.isNotEmpty()) item { ProviderAttribution(shown.items.first().provider) }
                        }
                        is LookupUi.Error -> item {
                            Text(shown.message, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton({ retry++ }) { Text("Try again") }
                        }
                        else -> Unit
                    }
                }
                if (trimmed.isNotEmpty()) FilledTonalButton({ choose(null) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(18.dp)) {
                    Text(if (supports) "Add ‘$trimmed’ manually" else "Continue with ‘$trimmed’", maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            } else {
                Column(Modifier.weight(1f, fill = existing == null).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (existing != null) ItemEditorIdentity(existing, kind)
                    else if (metadata != null) MetadataPreview(metadata, kind, showProvider = false)
                    if (metadata?.provider == "trakt") {
                        if (readingDetail) Text("Loading Trakt details…", style = MaterialTheme.typography.bodySmall)
                        detailMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        if (metadata.overview.isNotBlank()) Text(metadata.overview, style = MaterialTheme.typography.bodyMedium)
                        metadata.releaseDate?.let { Text(it.displayDate(), style = MaterialTheme.typography.bodySmall) }
                        ProviderAttribution("trakt", metadata.sourceUrl)
                    }
                    if (BuildConfig.TRAKT_LOOKUP_ENABLED && existing != null && metadata?.provider == "tmdb") {
                        if (metadata.linkedTraktId != null) {
                            Text("Trakt match linked", style = MaterialTheme.typography.bodySmall)
                        } else if (repository.screenProviderName == "trakt" &&
                            (kind == Kind.FILM && metadata.mediaType == "movie" || kind == Kind.TV && metadata.mediaType == "tv")
                        ) {
                            TextButton(onClick = {
                                matching = true; matchMessage = null; matchCandidate = null
                                scope.launch {
                                    try {
                                        when (val match = repository.matchTrakt(metadata)) {
                                            is TraktMatch.Found -> matchCandidate = match.item
                                            TraktMatch.Missing -> matchMessage = "No Trakt match for this TMDB ID."
                                            TraktMatch.Ambiguous -> matchMessage = "Several Trakt titles match this ID. No link was added."
                                        }
                                    } catch (e: CancellationException) { throw e }
                                      catch (e: Exception) { matchMessage = (e as? LookupFailure)?.message ?: "Trakt matching is temporarily unavailable." }
                                    finally { matching = false }
                                }
                            }, enabled = !matching && !saving) { Text(if (matching) "Finding Trakt match…" else "Find Trakt match") }
                            matchMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            matchCandidate?.let { candidate ->
                                Text(listOfNotNull(candidate.canonicalTitle, candidate.year?.toString()).joinToString(" · "))
                                TextButton({
                                    metadataJson = MetadataCodec.encode(metadata.linkTrakt(candidate)).toString()
                                    matchCandidate = null
                                }) { Text("Link this match") }
                            }
                        }
                    }
                    if (existing == null) TextButton({ searchStep() }, enabled = !saving) { Text(if (supports) "Change selection" else "Change title") }
                    SoftField(title, { title = it.take(300) }, "Title", capitalization = KeyboardCapitalization.Words)
                    SoftField(notes, { notes = it.take(10000) }, "Notes (optional)", 2)
                    Text("Status", style = MaterialTheme.typography.labelLarge)
                    SelectionChips(status, statuses) {
                        status = it
                        if (it != COMPLETED) pickedDateMillis = null
                    }
                    if (kind.recordsCompletionDate && status == COMPLETED) {
                        val date = pickedDateMillis?.utcDate() ?: existing?.recordedCompletionDate
                            ?: LocalDate.now().takeIf { existing?.status != COMPLETED }
                        OutlinedButton({ datePickerOpen = true }, enabled = !saving) {
                            Icon(Icons.Outlined.CalendarToday, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("${kind.completionDateLabel} · ${date?.displayDate() ?: "Set date"}")
                        }
                        if (datePickerOpen) CompletionDatePicker(date, { datePickerOpen = false }) {
                            pickedDateMillis = it
                            datePickerOpen = false
                        }
                    }
                    HalfStarRating(rating) { rating = it }
                    if (existing != null) {
                        if (confirmDelete) {
                            Text("Remove ${existing.title} from this list? This cannot be undone.", color = MaterialTheme.colorScheme.error)
                            Button({ onDelete(existing) }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error), enabled = !saving) { Text("Delete item") }
                            TextButton({ confirmDelete = false }) { Text("Keep item") }
                        } else TextButton({ confirmDelete = true }) { Text("Delete item", color = MaterialTheme.colorScheme.error) }
                    }
                }
                Button(onClick = {
                    if (!saving) {
                        saving = true; focus.clearFocus(); keyboard?.hide()
                        scope.launch {
                            try {
                                val saved = if (BuildConfig.TRAKT_LOOKUP_ENABLED && existing != null) metadata
                                else metadata?.let { repository.withSavedArtwork(it) }
                                val entry = existing ?: Entry(title = title.trim(), addedAt = System.currentTimeMillis())
                                val edited = entry.copy(
                                    title = if (BuildConfig.TRAKT_LOOKUP_ENABLED && title == existing?.title) title else title.trim(),
                                    notes = if (BuildConfig.TRAKT_LOOKUP_ENABLED && notes == existing?.notes) notes else notes.trim(),
                                    rating = rating, metadata = saved,
                                )
                                onSave(if (BuildConfig.TRAKT_LOOKUP_ENABLED && status == existing?.status && pickedDateMillis == null) edited
                                    else edited.withStatus(status, kind, pickedDateMillis?.utcDate()))
                            } finally { saving = false }
                        }
                    }
                }, enabled = title.isNotBlank() && !saving && !readingDetail && !matching, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 52.dp), shape = RoundedCornerShape(18.dp)) {
                    if (saving) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)) }
                    Text(if (saving) "Saving…" else "Save item")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompletionDatePicker(date: LocalDate?, onDismiss: () -> Unit, onSelect: (Long) -> Unit) {
    val yearRange = minOf(1900, date?.year ?: 1900)..maxOf(2100, date?.year ?: 2100)
    val state = rememberDatePickerState(
        initialSelectedDateMillis = date?.utcMillis(),
        initialDisplayedMonthMillis = (date ?: LocalDate.now()).utcMillis(),
        yearRange = yearRange,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton({ state.selectedDateMillis?.let(onSelect) }, enabled = state.selectedDateMillis != null) {
                Text("Set date")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    ) { DatePicker(state, modifier = Modifier.verticalScroll(rememberScrollState())) }
}

private val artworkBitmaps = android.util.LruCache<String, android.graphics.Bitmap>(24)

@Composable
internal fun MetadataArtwork(metadata: ItemMetadata?, kind: Kind, modifier: Modifier = Modifier) {
    val bitmapKey = "${metadata?.identity}:${metadata?.artworkUrl}:${metadata?.artworkData?.hashCode()}"
    val bitmap = key(bitmapKey) {
        val loaded by produceState<android.graphics.Bitmap?>(artworkBitmaps.get(bitmapKey)) {
            if (value != null || metadata == null) return@produceState
            try {
                val bytes = MetadataRepository.shared.artwork(metadata)
                value = withContext(Dispatchers.Default) { bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
                value?.let { artworkBitmaps.put(bitmapKey, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep the placeholder when artwork is unavailable.
            }
        }
        loaded
    }
    val artworkAlpha = key(bitmapKey) {
        animateFloatAsState(if (bitmap == null) 0f else 1f, tween(durationMillis = 180), label = "Artwork fade")
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        if (artworkAlpha.value < 1f) {
            Icon(kind.icon, null, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp).graphicsLayer { alpha = 1f - artworkAlpha.value })
        }
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = artworkAlpha.value })
        }
    }
}

@Composable
internal fun MetadataPreview(item: ItemMetadata, kind: Kind, showProvider: Boolean = true, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        MetadataArtwork(item, kind, Modifier.size(width = 52.dp, height = 76.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.canonicalTitle, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (item.subtitle.isNotBlank()) Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (showProvider) Text(item.providerName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        if (onClick != null) Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun ProviderAttribution(provider: String, sourceUrl: String? = null) {
    val uri = LocalUriHandler.current
    val home = when (provider) {
        "openlibrary" -> "https://openlibrary.org"
        "trakt" -> "https://trakt.tv"
        else -> "https://www.themoviedb.org"
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (provider == "tmdb") Image(androidx.compose.ui.res.painterResource(R.drawable.tmdb_logo), "TMDB", Modifier.width(76.dp).height(12.dp))
        TextButton({ uri.openUri(sourceUrl ?: home) }, contentPadding = PaddingValues(0.dp)) {
            Text(when (provider) {
                "openlibrary" -> "Book data and covers: Open Library · Internet Archive"
                "trakt" -> if (sourceUrl == null) "Movie and TV data and images: Trakt" else "View on Trakt"
                else -> "Movie and TV data and images: TMDB"
            }, style = MaterialTheme.typography.labelMedium)
        }
        if (provider == "trakt" && sourceUrl == null) Text("Expressive Lists uses Trakt but is not endorsed or certified by Trakt.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (provider == "tmdb") Text("This product uses the TMDB API but is not endorsed or certified by TMDB.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


@Composable
internal fun ItemEditorIdentity(entry: Entry, kind: Kind) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        MetadataArtwork(entry.metadata, kind, Modifier.size(width = 52.dp, height = 76.dp).itemSharedPart(entry.id, "art", target = true))
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(entry.title, Modifier.itemSharedPart(entry.id, "title", target = true), fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(itemIdentitySubtitle(entry), Modifier.itemSharedPart(entry.id, "subtitle", target = true), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
internal fun itemIdentitySubtitle(entry: Entry) = entry.metadata?.subtitle?.takeIf { it.isNotBlank() }
    ?: (entry.status + if (entry.rating > 0) " · ${ratingLabel(entry.rating)}/5" else "")
