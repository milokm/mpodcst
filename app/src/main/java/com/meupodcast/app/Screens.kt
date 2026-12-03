@file:OptIn(ExperimentalMaterial3Api::class)

package com.meupodcast.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.ImeAction
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val dateFmt = SimpleDateFormat("dd 'de' MMMM 'de' yyyy", Locale("pt", "BR"))

private fun dateStr(ms: Long): String = if (ms <= 0) "" else dateFmt.format(Date(ms))

private fun timeStr(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

@Composable
fun Cover(url: String, modifier: Modifier, desc: String? = null) {
    AsyncImage(
        model = url.ifBlank { null },
        contentDescription = desc,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@Composable
fun Root() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val ps by PlayerController.state.collectAsState()

    Scaffold(
        bottomBar = {
            Column {
                if (ps.mediaId != null) {
                    PlayerBar(ps) {
                        Repo.episodeIndex[ps.mediaId]?.let { nav.navigate("episode/${it.podcastId}/${it.id}") }
                    }
                }
                if (route == "library" || route == "search") {
                    NavigationBar {
                        NavigationBarItem(
                            selected = route == "library",
                            onClick = {
                                nav.navigate("library") {
                                    popUpTo("library") { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                            icon = { Icon(Icons.Filled.LibraryMusic, null) },
                            label = { Text("Biblioteca") },
                        )
                        NavigationBarItem(
                            selected = route == "search",
                            onClick = {
                                nav.navigate("search") {
                                    popUpTo("library")
                                    launchSingleTop = true
                                }
                            },
                            icon = { Icon(Icons.Filled.Search, null) },
                            label = { Text("Buscar") },
                        )
                    }
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = "library", modifier = Modifier.padding(pad)) {
            composable("library") { LibraryScreen(nav) }
            composable("search") { SearchScreen(nav) }
            composable("podcast/{pid}") { PodcastScreen(nav, it.arguments?.getString("pid") ?: "") }
            composable("episode/{pid}/{eid}") { EpisodeScreen(nav, it.arguments?.getString("eid") ?: "") }
        }
    }
}

// ---------------------------------------------------------------- Biblioteca

@Composable
fun LibraryScreen(nav: NavController) {
    val subs by Repo.subscriptions.collectAsState()
    Column(Modifier.fillMaxSize()) {
        Text(
            "Biblioteca",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(16.dp),
        )
        if (subs.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Você ainda não se inscreveu em nenhum podcast.\nUse a aba Buscar para encontrar.",
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(110.dp),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(subs, key = { it.id }) { p ->
                    Column(Modifier.clickable { nav.navigate("podcast/${p.id}") }) {
                        Cover(p.artwork, Modifier.fillMaxWidth().aspectRatio(1f), p.title)
                        Text(
                            p.title,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Busca

@Composable
fun SearchScreen(nav: NavController) {
    var q by rememberSaveable { mutableStateOf(Repo.lastQuery) }
    var results by remember { mutableStateOf(Repo.lastResults) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun run() {
        if (q.isBlank()) return
        loading = true
        error = null
        scope.launch {
            try {
                results = Repo.search(q.trim())
                if (results.isEmpty()) error = "Nenhum podcast encontrado."
            } catch (e: Exception) {
                error = "Erro na busca: ${e.message}"
            }
            loading = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = q,
            onValueChange = { q = it },
            singleLine = true,
            placeholder = { Text("Buscar podcasts") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { run() }),
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        if (loading) {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        error?.let { Text(it, modifier = Modifier.padding(horizontal = 16.dp)) }
        LazyColumn(Modifier.fillMaxSize()) {
            items(results, key = { it.id }) { p ->
                ListItem(
                    headlineContent = { Text(p.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(p.author, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingContent = { Cover(p.artwork, Modifier.size(56.dp), p.title) },
                    modifier = Modifier.clickable { nav.navigate("podcast/${p.id}") },
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Podcast

@Composable
fun PodcastScreen(nav: NavController, pid: String) {
    val p = Repo.podcasts[pid]
    if (p == null) {
        Text("Podcast não encontrado.", modifier = Modifier.padding(16.dp))
        return
    }
    var eps by remember { mutableStateOf(Repo.feedCache[pid]) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pid) {
        if (eps == null) {
            try {
                eps = Repo.loadEpisodes(p)
            } catch (e: Exception) {
                error = "Não foi possível carregar o feed: ${e.message}"
            }
        }
    }
    val subs by Repo.subscriptions.collectAsState()
    val subscribed = subs.any { it.id == pid }
    val dls by Repo.downloads.collectAsState()

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(p.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = { nav.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
                }
            },
        )
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(p.artwork, Modifier.size(110.dp), p.title)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(p.title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(p.author, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        if (subscribed) {
                            FilledTonalButton(onClick = { Repo.unsubscribe(p) }) { Text("Inscrito ✓") }
                        } else {
                            Button(onClick = { Repo.subscribe(p) }) { Text("Inscrever-se") }
                        }
                    }
                }
                HorizontalDivider()
            }
            if (eps == null && error == null) {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            error?.let { msg -> item { Text(msg, modifier = Modifier.padding(16.dp)) } }
            items(eps.orEmpty(), key = { it.id }) { e ->
                ListItem(
                    headlineContent = { Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(dateStr(e.pubDate)) },
                    trailingContent = {
                        if (dls.containsKey(e.id)) Icon(Icons.Filled.DownloadDone, "Baixado")
                    },
                    modifier = Modifier.clickable { nav.navigate("episode/$pid/${e.id}") },
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Episódio

@Composable
fun EpisodeScreen(nav: NavController, eid: String) {
    val e = Repo.episodeIndex[eid]
    if (e == null) {
        Text("Episódio não encontrado.", modifier = Modifier.padding(16.dp))
        return
    }
    val dls by Repo.downloads.collectAsState()
    val prog by Repo.progress.collectAsState()
    val ps by PlayerController.state.collectAsState()
    val playingThis = ps.mediaId == eid && ps.playing

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(e.podcastTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = { nav.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
                }
            },
        )
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Cover(e.image, Modifier.fillMaxWidth(0.7f).aspectRatio(1f), e.title)
            Spacer(Modifier.height(16.dp))
            Column(Modifier.fillMaxWidth()) {
                Text(e.title, style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(4.dp))
                val meta = listOf(
                    dateStr(e.pubDate).takeIf { it.isNotEmpty() }?.let { "Publicado em $it" },
                    e.duration.takeIf { it.isNotBlank() }?.let { "Duração: $it" },
                ).filterNotNull().joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(meta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { PlayerController.play(e) }) {
                        Icon(if (playingThis) Icons.Filled.Pause else Icons.Filled.PlayArrow, null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (playingThis) "Pausar" else "Reproduzir")
                    }
                    val p = prog[e.id]
                    when {
                        dls.containsKey(e.id) -> OutlinedButton(onClick = { Repo.deleteDownload(e) }) {
                            Icon(Icons.Filled.Delete, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Remover download")
                        }
                        p != null -> OutlinedButton(onClick = {}, enabled = false) {
                            Text("Baixando ${(p * 100).toInt()}%")
                        }
                        else -> OutlinedButton(onClick = { Repo.startDownload(e) }) {
                            Icon(Icons.Filled.Download, null)
                            Spacer(Modifier.width(4.dp))
                            Text("Baixar")
                        }
                    }
                }
                prog[e.id]?.let {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))
                Text(
                    e.description.ifBlank { "Sem descrição." },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Player

private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)

private fun speedLabel(s: Float): String =
    (if (s == s.toInt().toFloat()) s.toInt().toString() else s.toString()) + "x"

@Composable
fun PlayerBar(ps: PState, onOpen: () -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    var menu by remember { mutableStateOf(false) }
    val frac = if (ps.dur > 0) (ps.pos.toFloat() / ps.dur).coerceIn(0f, 1f) else 0f

    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(ps.art, Modifier.size(44.dp).clickable { onOpen() })
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).clickable { onOpen() }) {
                    Text(ps.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text(ps.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { PlayerController.back() }) { Icon(Icons.Filled.Replay10, "Voltar 10s") }
                IconButton(onClick = { PlayerController.toggle() }) {
                    Icon(if (ps.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (ps.playing) "Pausar" else "Tocar")
                }
                IconButton(onClick = { PlayerController.forward() }) { Icon(Icons.Filled.Forward30, "Avançar 30s") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(timeStr(ps.pos), style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = drag ?: frac,
                    onValueChange = { drag = it },
                    onValueChangeFinished = {
                        drag?.let { PlayerController.seekTo((it * ps.dur).toLong()) }
                        drag = null
                    },
                    enabled = ps.dur > 0,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                Text(timeStr(ps.dur), style = MaterialTheme.typography.labelSmall)
                Box {
                    TextButton(onClick = { menu = true }) { Text(speedLabel(ps.speed)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        speeds.forEach { s ->
                            DropdownMenuItem(
                                text = { Text(speedLabel(s)) },
                                onClick = {
                                    PlayerController.setSpeed(s)
                                    menu = false
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
