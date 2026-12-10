package com.example.studio3d.feature.editor.panel

import com.example.studio3d.core.math.*
import com.example.studio3d.core.engine.*
import com.example.studio3d.core.scene.*
import com.example.studio3d.core.history.*
import com.example.studio3d.core.preferences.*
import com.example.studio3d.core.project.*
import com.example.studio3d.feature.editor.bar.*
import com.example.studio3d.feature.editor.panel.*
import com.example.studio3d.feature.editor.viewport.*
import com.example.studio3d.feature.editor.screen.*
import com.example.studio3d.feature.editor.tools.select.*


import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GroupWork
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.studio3d.core.scene.SceneNode
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.SelectionHighlight
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated

@Composable
fun OutlinerSheet(
    nodes: List<SceneNode>,
    selectedNodeId: String?,
    onSelectNode: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onDeleteSelected: () -> Unit,
    onDuplicateSelected: () -> Unit,
    onGroupSelected: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onRenameNode: (String, String) -> Unit = { _, _ -> },
    onToggleLock: (String) -> Unit = {},
    onFocusNode: (String) -> Unit = {},
    onReorderNode: (String, String, Boolean, Boolean) -> Unit = { _, _, _, _ -> },
    // Collapsed state di-hoist ke ViewModel (bukan remember lokal): sebelumnya
    // state ini hilang setiap kali sheet ditutup DAN setiap kali seleksi
    // berubah (StudioScreen membungkus sheet dengan key(selectedNode)).
    collapsedGroups: Set<String> = emptySet(),
    onToggleExpand: (String) -> Unit = {},
    @Suppress("UNUSED_PARAMETER") sceneRevision: Int = 0
) {
    var searchQuery by remember { mutableStateOf("") }
    var renamingNode by remember { mutableStateOf<SceneNode?>(null) }
    var renameText by remember { mutableStateOf("") }
    var draggingNodeId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableStateOf(0f) }
    // Indikator drop saat drag: baris target yang akan menerima node.
    var dropTargetId by remember { mutableStateOf<String?>(null) }
    var dropPlaceAfter by remember { mutableStateOf(false) }
    // Target drop yang masih PREVIEW (belum di-commit): commit reorder
    // hanya SEKALI saat onDragEnd. Dulu onDragDelta memanggil
    // onReorderNode tiap step -> rebuild scene + history + render GL
    // berkali-kali selama satu drag.
    var pendingDropTargetId by remember { mutableStateOf<String?>(null) }
    var pendingDropAfter by remember { mutableStateOf(false) }
    var pendingIntoGroup by remember { mutableStateOf(false) }
    // Jumlah baris yang digeser dari posisi awal di urutan preview.
    var dragPreviewSteps by remember { mutableStateOf(0) }
    var measuredItemHeightPx by remember { mutableStateOf(0f) }

    fun resetDragState() {
        draggingNodeId = null
        dragOffsetY = 0f
        dropTargetId = null
        dropPlaceAfter = false
        pendingDropTargetId = null
        pendingDropAfter = false
        pendingIntoGroup = false
        dragPreviewSteps = 0
    }
    val density = LocalDensity.current
    val gapPx = with(density) { 4.dp.toPx() }
    val fallbackItemHeightPx = with(density) { 32.dp.toPx() }

    StudioBoxPanel(
        modifier = modifier
            .width(310.dp)
            .heightIn(max = 420.dp)
            .testTag("outliner_sheet")
    ) {
            // 1. Search bar
            androidx.compose.material3.OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Cari objek...", fontSize = 11.sp, color = Color.Gray) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.Gray) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, color = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
            )

            // 2. Tree list of nodes (di atas, mengembang ke atas sesuai jumlah item)
            // Saat search: tampilkan hasil + rantai ancestor-nya (supaya konteks
            // hierarchy tetap kelihatan), SEMUA di-expand tanpa peduli
            // collapsedGroups. Sebelumnya: child hasil search hilang kalau
            // parent-nya collapsed, dan child yang cocok tampil sebagai root.
            val isSearching = searchQuery.isNotBlank()
            // Lookup id -> node O(1): dulu tiap langkah rantai ancestor
            // pakai nodes.firstOrNull (O(n) per langkah -> O(n^2)).
            val nodeById = remember(nodes) { nodes.associateBy { it.id } }
            val displayNodes: List<SceneNode>
            val rootNodes: List<SceneNode>
            if (isSearching) {
                val matchIds = nodes.filter { it.name.contains(searchQuery, ignoreCase = true) }
                    .map { it.id }.toSet()
                val visibleIds = mutableSetOf<String>()
                for (id in matchIds) {
                    var cur: SceneNode? = nodeById[id]
                    var guard = 0
                    while (cur != null && guard++ < 128) {
                        visibleIds.add(cur.id)
                        cur = cur.parentId?.let { pid -> nodeById[pid] }
                    }
                }
                displayNodes = nodes.filter { it.id in visibleIds }
                rootNodes = displayNodes.filter { it.parentId == null || it.parentId !in visibleIds }
            } else {
                displayNodes = nodes
                rootNodes = nodes.filter { it.parentId == null }
            }

            // Map parentId -> children dibangun SEKALI per recomposisi
            // (groupBy O(n)). Dulu collectEntries memanggil
            // displayNodes.filter { parentId == n.id } untuk SETIAP node,
            // dan NodeTreeItem mengulang filter yang sama per baris (O(n^2)).
            val childrenByParent = remember(displayNodes) {
                displayNodes.groupBy { it.parentId }
            }

            val visibleEntries = mutableListOf<Pair<SceneNode, Int>>()
            fun collectEntries(list: List<SceneNode>, d: Int) {
                if (d > 64) return // guard rantai parent yang rusak / cycle
                for (n in list) {
                    visibleEntries.add(n to d)
                    if (isSearching || n.id !in collapsedGroups) {
                        collectEntries(childrenByParent[n.id].orEmpty(), d + 1)
                    }
                }
            }
            collectEntries(rootNodes, 0)

            // Snapshot terbaru untuk drag handler: handler drag jalan di
            // dalam pointerInput dan bisa memakai list dari komposisi lama
            // (stale) kalau reorder baru saja mengubah urutan.
            val visibleEntriesSnapshot = rememberUpdatedState(visibleEntries)

            LazyColumn(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(visibleEntries, key = { it.first.id }) { (node, depth) ->
                    val isDraggingThis = draggingNodeId == node.id
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDraggingThis) 10f else 0f)
                            // TANPA animateItem(): animasi layout tiap baris
                            // saat reorder memicu re-layout + re-draw semua
                            // baris di HP low-end (frame spike). Urutan
                            // tetap benar karena LazyColumn pakai key=id.
                            .onGloballyPositioned { coords ->
                                if (coords.size.height > 0 && measuredItemHeightPx == 0f) {
                                    measuredItemHeightPx = coords.size.height.toFloat()
                                }
                            }
                    ) {
                        NodeTreeItem(
                            node = node,
                            allNodes = displayNodes,
                            childrenByParent = childrenByParent,
                            selectedNodeId = selectedNodeId,
                            depth = depth,
                            collapsedGroups = collapsedGroups,
                            draggingNodeId = draggingNodeId,
                            dragOffsetY = dragOffsetY,
                            isDropTarget = dropTargetId == node.id,
                            dropPlaceAfter = dropPlaceAfter,
                            renderChildren = false,
                            onToggleExpand = onToggleExpand,
                            onSelectNode = onSelectNode,
                            onToggleVisibility = onToggleVisibility,
                            onToggleLock = onToggleLock,
                            onFocusNode = onFocusNode,
                            onStartRename = {
                                renamingNode = it
                                renameText = it.name
                            },
                            onDragStart = { id ->
                                resetDragState()
                                draggingNodeId = id
                                dragOffsetY = 0f
                            },
                            onDragDelta = { dy ->
                                dragOffsetY += dy
                                val rowStepPx = (if (measuredItemHeightPx > 0f) measuredItemHeightPx else fallbackItemHeightPx) + gapPx
                                val threshold = rowStepPx * 0.55f
                                val step = when {
                                    dragOffsetY >= threshold -> 1
                                    dragOffsetY <= -threshold -> -1
                                    else -> 0
                                }
                                if (step != 0) {
                                    val id = draggingNodeId ?: return@NodeTreeItem
                                    // Pakai snapshot terbaru, bukan list saat drag mulai.
                                    // HANYA preview: geser target di urutan preview,
                                    // jangan commit reorder di sini.
                                    val entries = visibleEntriesSnapshot.value
                                    val fromIdx = entries.indexOfFirst { it.first.id == id }
                                    if (fromIdx >= 0) {
                                        // Terima langkah hanya kalau posisi preview
                                        // benar-benar pindah; kalau sudah mentok
                                        // di ujung list, jangan akumulasi langkah
                                        // (nanti balik arah butuh gerakan ekstra).
                                        val curPreviewIdx = (fromIdx + dragPreviewSteps).coerceIn(0, entries.lastIndex)
                                        val candidateIdx = (fromIdx + dragPreviewSteps + step).coerceIn(0, entries.lastIndex)
                                        if (candidateIdx != curPreviewIdx) {
                                            dragPreviewSteps += step
                                            dragOffsetY -= step * rowStepPx
                                            val toIdx = candidateIdx
                                            if (toIdx != fromIdx) {
                                                val targetNode = entries[toIdx].first
                                                val isTargetExpandedGroup = (targetNode.meshType == "group" || childrenByParent[targetNode.id]?.isNotEmpty() == true) && targetNode.id !in collapsedGroups
                                                dropTargetId = targetNode.id
                                                dropPlaceAfter = step > 0
                                                pendingDropTargetId = targetNode.id
                                                pendingDropAfter = step > 0
                                                pendingIntoGroup = step > 0 && isTargetExpandedGroup
                                            } else {
                                                dropTargetId = null
                                                pendingDropTargetId = null
                                            }
                                        }
                                    }
                                }
                            },
                            onDragEnd = { id ->
                                // Commit SEKALI saat drop: satu ReorderCommand
                                // (satu langkah undo), satu refresh, tanpa render
                                // GL (reorder = hierarchy-only).
                                val targetId = pendingDropTargetId
                                if (targetId != null && targetId != id) {
                                    onReorderNode(id, targetId, pendingDropAfter, pendingIntoGroup)
                                }
                                resetDragState()
                            },
                            onDragCancel = { resetDragState() }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 2. Action Toolbar (Duplicate, Group, Delete) - Compact Boxy
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val isEnabled = selectedNodeId != null
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clickable(enabled = isEnabled) { onDuplicateSelected() }
                        .testTag("outliner_duplicate_button"),
                    color = if (isEnabled) StudioSurfaceElevated else Color(0xFF1E1E1E),
                    shape = RoundedCornerShape(0.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate", tint = if (isEnabled) Color.White else Color.Gray, modifier = Modifier.size(14.dp))
                    }
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clickable(enabled = isEnabled) { onGroupSelected() }
                        .testTag("outliner_group_button"),
                    color = if (isEnabled) StudioSurfaceElevated else Color(0xFF1E1E1E),
                    shape = RoundedCornerShape(0.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.GroupWork, contentDescription = "Group", tint = if (isEnabled) Color.White else Color.Gray, modifier = Modifier.size(14.dp))
                    }
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clickable(enabled = isEnabled) { onDeleteSelected() }
                        .testTag("outliner_delete_button"),
                    color = if (isEnabled) Color(0xFF4A1A1A) else Color(0xFF1E1E1E),
                    shape = RoundedCornerShape(0.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (isEnabled) Color(0xFFFF6B6B).copy(alpha = 0.5f) else StudioBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = if (isEnabled) Color(0xFFFF6B6B) else Color.Gray, modifier = Modifier.size(14.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 3. Title & Exit/Close Button di baris paling bawah agar sangat mudah dijangkau jempol
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Widgets,
                        contentDescription = "Outliner Icon",
                        tint = AccentCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Scene Hierarchy",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(30.dp)
                        .testTag("close_outliner_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.LightGray, modifier = Modifier.size(18.dp))
                }
            }
        }

    if (renamingNode != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { renamingNode = null },
            shape = RoundedCornerShape(0.dp),
            containerColor = StudioSurfaceElevated,
            title = { Text("Rename Objek", fontSize = 14.sp, color = Color.White) },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = Color.White)
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    val target = renamingNode
                    if (target != null && renameText.isNotBlank()) {
                        onRenameNode(target.id, renameText.trim())
                    }
                    renamingNode = null
                }) { Text("Simpan", color = AccentCyan, fontSize = 12.sp) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { renamingNode = null }) {
                    Text("Batal", color = Color.LightGray, fontSize = 12.sp)
                }
            }
        )
    }
}

@Composable
fun NodeTreeItem(
    node: SceneNode,
    allNodes: List<SceneNode>,
    // Map parentId -> children (dibangun sekali di OutlinerSheet).
    // Kalau null, fallback ke filter per baris (kompatibel dengan pemanggil
    // lama). Kalau ada, lookup O(1) — jangan filter ulang per baris.
    childrenByParent: Map<String?, List<SceneNode>>? = null,
    selectedNodeId: String?,
    depth: Int,
    collapsedGroups: Set<String> = emptySet(),
    draggingNodeId: String? = null,
    dragOffsetY: Float = 0f,
    isDropTarget: Boolean = false,
    dropPlaceAfter: Boolean = false,
    renderChildren: Boolean = true,
    onToggleExpand: (String) -> Unit = {},
    onSelectNode: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onToggleLock: (String) -> Unit = {},
    onFocusNode: (String) -> Unit = {},
    onStartRename: (SceneNode) -> Unit = {},
    onDragStart: (String) -> Unit = {},
    onDragDelta: (Float) -> Unit = {},
    onDragEnd: (String) -> Unit = {},
    // Default = onDragEnd (perilaku lama). OutlinerSheet mengisi ini
    // dengan reset tanpa commit, supaya drag yang dibatalkan tidak
    // ikut me-reorder.
    onDragCancel: (String) -> Unit = onDragEnd
) {
    val isSelected = (node.id == selectedNodeId)
    val isGroup = (node.meshType == "group")
    val childNodes = if (childrenByParent != null) {
        childrenByParent[node.id].orEmpty()
    } else {
        allNodes.filter { it.parentId == node.id }
    }
    val isCollapsed = node.id in collapsedGroups

    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragDelta by rememberUpdatedState(onDragDelta)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnDragCancel by rememberUpdatedState(onDragCancel)

    Column(modifier = Modifier.fillMaxWidth()) {
        val isDragging = draggingNodeId == node.id
        // Indikator drop: garis cyan di atas/bawah baris target.
        if (isDropTarget && !dropPlaceAfter) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (depth * 14).dp)
                    .height(2.dp)
                    .background(AccentCyan)
            )
        }
        // TANPA long-press di seluruh baris: drag sekarang hanya dari
        // handle di kiri (lihat di dalam Row di bawah). Tap di area lain
        // tetap seleksi biasa, tanpa jeda long-press (~400-500ms) yang
        // selama ini terasa ngelag sebelum drag mulai.
        Box(
            modifier = Modifier
                .fillMaxWidth()
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (depth * 14).dp)
                    .graphicsLayer {
                        translationY = if (isDragging) dragOffsetY else 0f
                    }
                    .clickable { onSelectNode(node.id) }
                    .testTag("outliner_node_${node.id}"),
            colors = CardDefaults.cardColors(
                containerColor = when {
                    draggingNodeId == node.id -> AccentCyan.copy(alpha = 0.25f)
                    isSelected -> SelectionHighlight.copy(alpha = 0.30f)
                    isGroup -> StudioSurfaceElevated
                    else -> Color(0xFF181C28)
                }
            ),
            shape = RoundedCornerShape(0.dp),
            border = if (isSelected) CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SelectionHighlight)) else null
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    // Handle drag: geser langsung tanpa long-press.
                    // detectDragGestures mulai setelah touch-slop,
                    // jadi tap biasa di handle tetap lolos ke clickable
                    // Card (seleksi), dan drag vertikal di sini tidak
                    // ikut men-scroll LazyColumn (sudah di-consume).
                    // Area lain di baris tetap untuk tap seleksi.
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .pointerInput(node.id) {
                                detectDragGestures(
                                    onDragStart = { currentOnDragStart(node.id) },
                                    onDragEnd = { currentOnDragEnd(node.id) },
                                    onDragCancel = { currentOnDragCancel(node.id) },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        currentOnDragDelta(dragAmount.y)
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.DragHandle,
                            contentDescription = "Drag untuk pindah urutan",
                            tint = Color.Gray,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    if (isGroup || childNodes.isNotEmpty()) {
                        IconButton(
                            onClick = { onToggleExpand(node.id) },
                            modifier = Modifier.size(18.dp)
                        ) {
                            Icon(
                                imageVector = if (isCollapsed) Icons.Default.KeyboardArrowRight else Icons.Default.KeyboardArrowDown,
                                contentDescription = if (isCollapsed) "Expand" else "Collapse",
                                tint = Color.LightGray,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = if (isGroup) Icons.Default.Folder else Icons.Default.Widgets,
                        contentDescription = "Node Type",
                        tint = if (isGroup) AccentCyan else Color(0xFF90A4AE),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = node.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isSelected) Color.White else Color(0xFFDCE2EC),
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1
                    )
                }

                // Focus camera
                IconButton(
                    onClick = { onFocusNode(node.id) },
                    modifier = Modifier.size(22.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CenterFocusStrong,
                        contentDescription = "Focus",
                        tint = Color.LightGray,
                        modifier = Modifier.size(13.dp)
                    )
                }

                // Rename
                IconButton(
                    onClick = { onStartRename(node) },
                    modifier = Modifier.size(22.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Rename",
                        tint = Color.LightGray,
                        modifier = Modifier.size(13.dp)
                    )
                }

                // Eye visibility toggle
                IconButton(
                    onClick = { onToggleVisibility(node.id) },
                    modifier = Modifier.size(22.dp)
                ) {
                    Icon(
                        imageVector = if (node.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = "Toggle Visibility",
                        tint = if (node.isVisible) Color(0xFF64B5F6) else Color.DarkGray,
                        modifier = Modifier.size(14.dp)
                    )
                }

                // Lock toggle (sebelumnya: callback onToggleLock ada tapi
                // tidak ada tombolnya di UI, jadi lock tidak bisa dipakai).
                IconButton(
                    onClick = { onToggleLock(node.id) },
                    modifier = Modifier.size(22.dp)
                ) {
                    Icon(
                        imageVector = if (node.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = if (node.isLocked) "Unlock" else "Lock",
                        tint = if (node.isLocked) AccentAmber else Color.Gray,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
        }

        // Indikator drop (bawah): garis cyan setelah baris target.
        if (isDropTarget && dropPlaceAfter) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (depth * 14).dp)
                    .height(2.dp)
                    .background(AccentCyan)
            )
        }

        // Render children indented
        if (renderChildren && !isCollapsed) {
            for (child in childNodes) {
                NodeTreeItem(
                    node = child,
                    allNodes = allNodes,
                    childrenByParent = childrenByParent,
                    selectedNodeId = selectedNodeId,
                    depth = depth + 1,
                    collapsedGroups = collapsedGroups,
                    draggingNodeId = draggingNodeId,
                    dragOffsetY = dragOffsetY,
                    onToggleExpand = onToggleExpand,
                    onSelectNode = onSelectNode,
                    onToggleVisibility = onToggleVisibility,
                    onToggleLock = onToggleLock,
                    onFocusNode = onFocusNode,
                    onStartRename = onStartRename,
                    onDragStart = onDragStart,
                    onDragDelta = onDragDelta,
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragCancel
                )
            }
        }
    }
}
