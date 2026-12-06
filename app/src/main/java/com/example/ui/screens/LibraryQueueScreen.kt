package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults.SecondaryIndicator
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.model.AudioTrack
import com.example.model.CustomPlaylist
import com.example.model.LibraryCategory
import com.example.ui.components.PermissionRequestBanner
import com.example.ui.components.TrackArtworkImage
import com.example.ui.components.formatDuration
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.StudioAmber
import kotlin.math.roundToInt

@Composable
fun LibraryQueueScreen(
    allTracks: List<AudioTrack>,
    queue: List<AudioTrack>,
    currentTrack: AudioTrack?,
    selectedCategory: LibraryCategory,
    searchQuery: String,
    customPlaylists: List<CustomPlaylist>,
    isScanning: Boolean,
    hasAudioPermission: Boolean,
    onRequestPermissions: () -> Unit,
    onRescanLibrary: () -> Unit,
    onSelectCategory: (LibraryCategory) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onEnqueueTrack: (AudioTrack) -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onCreatePlaylist: (String, Long?) -> Unit,
    onAddTrackToPlaylist: (String, Long) -> Unit,
    onRemoveTrackFromPlaylist: (String, Long) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var subTabIndex by remember { mutableStateOf(0) } // 0 = Pustaka, 1 = Antrean
    var selectedGroupName by remember { mutableStateOf<String?>(null) }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var pendingTrackForPlaylist by remember { mutableStateOf<AudioTrack?>(null) }

    val filteredTracks = remember(allTracks, searchQuery) {
        if (searchQuery.isBlank()) allTracks
        else {
            val q = searchQuery.trim().lowercase()
            allTracks.filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q) ||
                    it.folderName.lowercase().contains(q)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header + Sub-tabs (Pustaka / Antrean)
        TabRow(
            selectedTabIndex = subTabIndex,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = ElectricCyan,
            indicator = { tabPositions ->
                SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[subTabIndex]),
                    color = ElectricCyan
                )
            }
        ) {
            Tab(
                selected = subTabIndex == 0,
                onClick = { subTabIndex = 0 },
                modifier = Modifier.testTag("subtab_library"),
                text = { Text("Pustaka (${allTracks.size})") },
                icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Tab(
                selected = subTabIndex == 1,
                onClick = { subTabIndex = 1 },
                modifier = Modifier.testTag("subtab_queue"),
                text = { Text("Antrean (${queue.size})") },
                icon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
        }

        if (!hasAudioPermission) {
            Box(modifier = Modifier.padding(16.dp)) {
                PermissionRequestBanner(
                    needsAudio = true,
                    needsRecord = false,
                    onRequestPermissions = onRequestPermissions
                )
            }
        }

        if (isScanning) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = ElectricCyan
            )
        }

        if (subTabIndex == 0) {
            // Search + Refresh Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Cari judul, artis, album, folder...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Hapus Pencarian")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).testTag("library_search_input")
                )
                IconButton(
                    onClick = onRescanLibrary,
                    modifier = Modifier.testTag("rescan_library_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Pindai Ulang", tint = ElectricCyan)
                }
            }

            // Category Filter Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(LibraryCategory.entries) { cat ->
                    val selected = cat == selectedCategory
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onSelectCategory(cat)
                            selectedGroupName = null
                            selectedPlaylistId = null
                        },
                        label = { Text(cat.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = ElectricCyan
                        ),
                        modifier = Modifier.testTag("category_${cat.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Library Body
            when (selectedCategory) {
                LibraryCategory.ALL_SONGS -> {
                    TrackListContent(
                        tracks = filteredTracks,
                        currentTrack = currentTrack,
                        customPlaylists = customPlaylists,
                        onPlay = { t -> onPlayTrack(t, filteredTracks) },
                        onEnqueue = onEnqueueTrack,
                        onAddToPlaylistClick = { t -> pendingTrackForPlaylist = t }
                    )
                }

                LibraryCategory.FOLDERS -> {
                    val groups = remember(filteredTracks) {
                        filteredTracks.groupBy { it.folderName }
                    }
                    GroupedLibraryContent(
                        groups = groups,
                        selectedGroup = selectedGroupName,
                        groupIcon = Icons.Rounded.Folder,
                        currentTrack = currentTrack,
                        customPlaylists = customPlaylists,
                        onSelectGroup = { selectedGroupName = it },
                        onBack = { selectedGroupName = null },
                        onPlayTrack = onPlayTrack,
                        onEnqueueTrack = onEnqueueTrack,
                        onAddToPlaylistClick = { pendingTrackForPlaylist = it }
                    )
                }

                LibraryCategory.ARTISTS -> {
                    val groups = remember(filteredTracks) {
                        filteredTracks.groupBy { it.artist }
                    }
                    GroupedLibraryContent(
                        groups = groups,
                        selectedGroup = selectedGroupName,
                        groupIcon = Icons.Rounded.Person,
                        currentTrack = currentTrack,
                        customPlaylists = customPlaylists,
                        onSelectGroup = { selectedGroupName = it },
                        onBack = { selectedGroupName = null },
                        onPlayTrack = onPlayTrack,
                        onEnqueueTrack = onEnqueueTrack,
                        onAddToPlaylistClick = { pendingTrackForPlaylist = it }
                    )
                }

                LibraryCategory.ALBUMS -> {
                    val groups = remember(filteredTracks) {
                        filteredTracks.groupBy { it.album }
                    }
                    GroupedLibraryContent(
                        groups = groups,
                        selectedGroup = selectedGroupName,
                        groupIcon = Icons.Rounded.Album,
                        currentTrack = currentTrack,
                        customPlaylists = customPlaylists,
                        onSelectGroup = { selectedGroupName = it },
                        onBack = { selectedGroupName = null },
                        onPlayTrack = onPlayTrack,
                        onEnqueueTrack = onEnqueueTrack,
                        onAddToPlaylistClick = { pendingTrackForPlaylist = it }
                    )
                }

                LibraryCategory.PLAYLISTS -> {
                    val activePlaylist = customPlaylists.firstOrNull { it.id == selectedPlaylistId }
                    if (activePlaylist != null) {
                        val plTracks = activePlaylist.trackIds.mapNotNull { id ->
                            allTracks.firstOrNull { it.id == id }
                        }
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { selectedPlaylistId = null }) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Kembali")
                                }
                                Text(
                                    text = "${activePlaylist.name} (${plTracks.size} lagu)",
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            TrackListContent(
                                tracks = plTracks,
                                currentTrack = currentTrack,
                                customPlaylists = customPlaylists,
                                onPlay = { t -> onPlayTrack(t, plTracks) },
                                onEnqueue = onEnqueueTrack,
                                onAddToPlaylistClick = { pendingTrackForPlaylist = it },
                                onRemoveFromThisPlaylist = { t ->
                                    onRemoveTrackFromPlaylist(activePlaylist.id, t.id)
                                }
                            )
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                            OutlinedButton(
                                onClick = { showCreatePlaylistDialog = true },
                                modifier = Modifier.fillMaxWidth().testTag("create_playlist_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Buat Playlist Kustom Baru")
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            if (customPlaylists.isEmpty()) {
                                EmptyLibraryBox("Belum ada playlist kustom. Buat playlist atau tambahkan lagu dari menu lagu.")
                            } else {
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(customPlaylists, key = { it.id }) { pl ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, ObsidianOutline.copy(alpha = 0.6f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { selectedPlaylistId = pl.id }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(14.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    Icons.Rounded.PlaylistPlay,
                                                    contentDescription = null,
                                                    tint = ElectricCyan,
                                                    modifier = Modifier.size(28.dp)
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(pl.name, style = MaterialTheme.typography.titleMedium)
                                                    Text(
                                                        "${pl.trackIds.size} lagu",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                IconButton(onClick = { onDeletePlaylist(pl.id) }) {
                                                    Icon(
                                                        Icons.Rounded.DeleteOutline,
                                                        contentDescription = "Hapus Playlist",
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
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
        } else {
            // Interactive Drag-and-Drop Queue List + Up/Down controls
            QueueReorderList(
                queue = queue,
                currentTrack = currentTrack,
                onPlayIndex = onPlayQueueIndex,
                onMove = onMoveQueueItem,
                onRemove = onRemoveFromQueue
            )
        }
    }

    if (showCreatePlaylistDialog) {
        var nameInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text("Playlist Baru") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Nama Playlist") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreatePlaylist(nameInput, pendingTrackForPlaylist?.id)
                        pendingTrackForPlaylist = null
                        showCreatePlaylistDialog = false
                    }
                ) { Text("Buat") }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) { Text("Batal") }
            }
        )
    }

    if (pendingTrackForPlaylist != null && !showCreatePlaylistDialog) {
        val track = pendingTrackForPlaylist!!
        AlertDialog(
            onDismissRequest = { pendingTrackForPlaylist = null },
            title = { Text("Tambah ke Playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElectricCyan
                    )
                    if (customPlaylists.isEmpty()) {
                        Text("Belum ada playlist. Buat baru di bawah:")
                    } else {
                        customPlaylists.forEach { pl ->
                            Surface(
                                color = ObsidianSurfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onAddTrackToPlaylist(pl.id, track.id)
                                        pendingTrackForPlaylist = null
                                    }
                            ) {
                                Text(
                                    text = "${pl.name} (${pl.trackIds.size} lagu)",
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { showCreatePlaylistDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("+ Playlist Baru")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingTrackForPlaylist = null }) { Text("Tutup") }
            }
        )
    }
}

@Composable
private fun GroupedLibraryContent(
    groups: Map<String, List<AudioTrack>>,
    selectedGroup: String?,
    groupIcon: androidx.compose.ui.graphics.vector.ImageVector,
    currentTrack: AudioTrack?,
    customPlaylists: List<CustomPlaylist>,
    onSelectGroup: (String) -> Unit,
    onBack: () -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onEnqueueTrack: (AudioTrack) -> Unit,
    onAddToPlaylistClick: (AudioTrack) -> Unit
) {
    if (selectedGroup != null && groups.containsKey(selectedGroup)) {
        val groupTracks = groups[selectedGroup].orEmpty()
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Kembali")
                }
                Text(
                    text = "$selectedGroup (${groupTracks.size})",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            TrackListContent(
                tracks = groupTracks,
                currentTrack = currentTrack,
                customPlaylists = customPlaylists,
                onPlay = { t -> onPlayTrack(t, groupTracks) },
                onEnqueue = onEnqueueTrack,
                onAddToPlaylistClick = onAddToPlaylistClick
            )
        }
    } else if (groups.isEmpty()) {
        EmptyLibraryBox("Tidak ada file audio ditemukan di kategori ini.")
    } else {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(groups.keys.sorted()) { name ->
                val list = groups[name].orEmpty()
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianOutline.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectGroup(name) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = groupIcon,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${list.size} lagu",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackListContent(
    tracks: List<AudioTrack>,
    currentTrack: AudioTrack?,
    customPlaylists: List<CustomPlaylist>,
    onPlay: (AudioTrack) -> Unit,
    onEnqueue: (AudioTrack) -> Unit,
    onAddToPlaylistClick: (AudioTrack) -> Unit,
    onRemoveFromThisPlaylist: ((AudioTrack) -> Unit)? = null
) {
    if (tracks.isEmpty()) {
        EmptyLibraryBox("Pustaka kosong. Pastikan file MP3/FLAC/WAV/OGG/AAC/M4A/OPUS/AIFF tersedia di perangkat.")
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(tracks, key = { it.id }) { track ->
            val isCurrent = currentTrack?.id == track.id
            var menuExpanded by remember { mutableStateOf(false) }

            Surface(
                color = if (isCurrent) ObsidianSurfaceHigh else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (isCurrent) ElectricCyan.copy(alpha = 0.7f) else ObsidianOutline.copy(alpha = 0.5f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onPlay(track) }
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackArtworkImage(
                        track = track,
                        embeddedBitmap = null,
                        modifier = Modifier.size(50.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isCurrent) ElectricCyan else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${track.artist} • ${track.album}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = track.formatLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = SignalEmerald
                            )
                            Text(
                                text = "• ${formatDuration(track.durationMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = "Opsi Lagu",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Tambah ke Antrean") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onEnqueue(track)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Tambah ke Playlist") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onAddToPlaylistClick(track)
                                }
                            )
                            if (onRemoveFromThisPlaylist != null) {
                                DropdownMenuItem(
                                    text = { Text("Hapus dari Playlist") },
                                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onRemoveFromThisPlaylist(track)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueReorderList(
    queue: List<AudioTrack>,
    currentTrack: AudioTrack?,
    onPlayIndex: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit
) {
    if (queue.isEmpty()) {
        EmptyLibraryBox("Antrean putar kosong. Putar lagu dari tab Pustaka.")
        return
    }

    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val rowHeightPx = with(LocalDensity.current) { 78.dp.toPx() }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Tahan ikon garis (≡) lalu geser atau gunakan panah naik/turun untuk mengatur urutan antrean.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(queue, key = { index, track -> "${track.id}_$index" }) { index, track ->
                val isCurrent = currentTrack?.id == track.id
                val isBeingDragged = draggedIndex == index
                val offsetInt = if (isBeingDragged) dragOffsetY.roundToInt() else 0

                Surface(
                    color = when {
                        isBeingDragged -> ObsidianSurfaceVariant
                        isCurrent -> ObsidianSurfaceHigh
                        else -> MaterialTheme.colorScheme.surface
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        when {
                            isBeingDragged -> StudioAmber
                            isCurrent -> ElectricCyan
                            else -> ObsidianOutline.copy(alpha = 0.55f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isBeingDragged) 2f else 0f)
                        .offset { IntOffset(0, offsetInt) }
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onPlayIndex(index) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Drag Handle
                        Icon(
                            imageVector = Icons.Rounded.DragHandle,
                            contentDescription = "Geser Urutan",
                            tint = if (isBeingDragged) StudioAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(34.dp)
                                .padding(4.dp)
                                .pointerInput(index, queue.size) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggedIndex = index
                                            dragOffsetY = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount.y
                                            val curIdx = draggedIndex ?: return@detectDragGesturesAfterLongPress
                                            if (dragOffsetY > rowHeightPx * 0.7f && curIdx < queue.lastIndex) {
                                                onMove(curIdx, curIdx + 1)
                                                draggedIndex = curIdx + 1
                                                dragOffsetY -= rowHeightPx
                                            } else if (dragOffsetY < -rowHeightPx * 0.7f && curIdx > 0) {
                                                onMove(curIdx, curIdx - 1)
                                                draggedIndex = curIdx - 1
                                                dragOffsetY += rowHeightPx
                                            }
                                        },
                                        onDragEnd = {
                                            draggedIndex = null
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            draggedIndex = null
                                            dragOffsetY = 0f
                                        }
                                    )
                                }
                        )

                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${index + 1}. ${track.title}",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isCurrent) ElectricCyan else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${track.artist} • ${formatDuration(track.durationMs)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Move Up / Down Buttons
                        IconButton(
                            onClick = { onMove(index, index - 1) },
                            enabled = index > 0,
                            modifier = Modifier.size(36.dp).testTag("queue_up_$index")
                        ) {
                            Icon(
                                Icons.Rounded.ArrowUpward,
                                contentDescription = "Naik",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { onMove(index, index + 1) },
                            enabled = index < queue.lastIndex,
                            modifier = Modifier.size(36.dp).testTag("queue_down_$index")
                        ) {
                            Icon(
                                Icons.Rounded.ArrowDownward,
                                contentDescription = "Turun",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { onRemove(index) },
                            modifier = Modifier.size(36.dp).testTag("queue_remove_$index")
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Hapus dari Antrean",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyLibraryBox(message: String) {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = ElectricCyan.copy(alpha = 0.5f),
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
