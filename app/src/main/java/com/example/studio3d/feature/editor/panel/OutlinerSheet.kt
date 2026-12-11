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


import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GroupWork
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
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

/**
 * Outliner VERSI RINGAN (low-end, Redmi 9 / Helio G80).
 *
 * Drag custom DIHAPUS TOTAL setelah 4-5x perbaikan tidak ngaruh di
 * Redmi 9: tiap pixel drag memicu pointerInput + recompose + rebuild
 * list, dan item tidak pernah benar-benar menempel di jari.
 * Penggantinya: tombol naik/turun (↑ / ↓) di tiap baris.
 * 1 tap = 1 reorder lewat onReorderNode yang sudah ada (1 command =
 * 1 langkah undo). 0 recompose per pixel, 0 pointerInput, 0
 * graphicsLayer, 0 animasi layout.
 *
 * Baris juga disederhanakan: tanpa tombol Focus & Rename di baris
 * (fungsinya tetap ada di ViewModel; Rename pindah ke toolbar bawah
 * dan berlaku untuk node yang sedang dipilih), tanpa IconButton
 * berat — Eye/Lock/expand/naik/turun memakai Icon + clickable
 * tanpa ripple (lihat [RowAction]).
 */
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
    // Dipertahankan untuk kompatibilitas API (StudioScreen masih
    // mengopernya); saat ini tidak dipakai di baris. Fungsi
    // ViewModel.focusNode tetap ada dan bisa dipasang kembali
    // dengan 1 tombol kalau nanti dibutuhkan.
    onFocusNode: (String) -> Unit = {},
    onReorderNode: (String, String, Boolean, Boolean) -> Unit = { _, _, _, _ -> },
    // Collapsed state di-hoist ke ViewModel (bukan remember lokal): sebelumnya
    // state ini hilang setiap kali sheet ditutup DAN setiap kali seleksi
    // berubah (StudioScreen membungkus sheet dengan key(selectedNode)).
    collapsedGroups: Set<String> = emptySet(),
    onToggleExpand: (String) -> Unit = {},
    // Dipakai sebagai kunci remember struktur list: naik di setiap
    // refreshSceneState, jadi list dibangun ulang saat scene berubah.
    sceneRevision: Int = 0
) {
    var searchQuery by remember { mutableStateOf("") }
    var renamingNode by remember { mutableStateOf<SceneNode?>(null) }
    var renameText by remember { mutableStateOf("") }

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
            //
            // Seluruh struktur list (displayNodes, childrenByParent,
            // visibleEntries) dibangun SEKALI di dalam remember dan hanya
            // dihitung ulang saat nodes / query search / collapsed /
            // sceneRevision berubah. sceneRevision dipakai sebagai kunci karena
            // SceneNode adalah data class mutable: list dengan referensi
            // elemen yang sama bisa berubah isinya (reparent/rename) tanpa
            // mengubah equals list, sedangkan sceneRevision naik di setiap
            // refreshSceneState.
            val outlinerListData = remember(nodes, searchQuery, collapsedGroups, sceneRevision) {
                val searching = searchQuery.isNotBlank()
                val byId = nodes.associateBy { it.id }
                val displayNodes: List<SceneNode>
                val rootNodes: List<SceneNode>
                if (searching) {
                    val matchIds = nodes.filter { it.name.contains(searchQuery, ignoreCase = true) }
                        .map { it.id }.toSet()
                    val visibleIds = mutableSetOf<String>()
                    for (id in matchIds) {
                        var cur: SceneNode? = byId[id]
                        var guard = 0
                        while (cur != null && guard++ < 128) {
                            visibleIds.add(cur.id)
                            cur = cur.parentId?.let { pid -> byId[pid] }
                        }
                    }
                    displayNodes = nodes.filter { it.id in visibleIds }
                    rootNodes = displayNodes.filter { it.parentId == null || it.parentId !in visibleIds }
                } else {
                    displayNodes = nodes
                    rootNodes = nodes.filter { it.parentId == null }
                }
                val childrenByParent = displayNodes.groupBy { it.parentId }
                val entries = mutableListOf<Pair<SceneNode, Int>>()
                fun collectEntries(list: List<SceneNode>, d: Int) {
                    if (d > 64) return // guard rantai parent yang rusak / cycle
                    for (n in list) {
                        entries.add(n to d)
                        if (searching || n.id !in collapsedGroups) {
                            collectEntries(childrenByParent[n.id].orEmpty(), d + 1)
                        }
                    }
                }
                collectEntries(rootNodes, 0)
                Triple(displayNodes, childrenByParent, entries.toList())
            }
            val displayNodes = outlinerListData.first
            val childrenByParent = outlinerListData.second
            val visibleEntries: List<Pair<SceneNode, Int>> = outlinerListData.third
            val nodeById = remember(nodes) { nodes.associateBy { it.id } }

            LazyColumn(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(visibleEntries, key = { _, item -> item.first.id }) { index, (node, depth) ->
                    // Target tombol naik/turun dalam urutan FLAT yang terlihat.
                    // Naik: entri sebelumnya (tidak mungkin descendant, karena
                    // descendant selalu muncul SETELAH node-nya).
                    // Turun: entri berikutnya yang BUKAN descendant node ini —
                    // grup yang digeser ke bawah harus melompati anak-anaknya
                    // sendiri (reorder ke descendant ditolak SceneGraph).
                    val upTarget = if (index > 0) visibleEntries[index - 1].first else null
                    var downTarget: SceneNode? = null
                    for (j in index + 1..visibleEntries.lastIndex) {
                        val candidate = visibleEntries[j].first
                        if (!isDescendantOf(candidate, node.id, nodeById)) {
                            downTarget = candidate
                            break
                        }
                    }
                    NodeTreeItem(
                        node = node,
                        childrenByParent = childrenByParent,
                        selectedNodeId = selectedNodeId,
                        depth = depth,
                        collapsedGroups = collapsedGroups,
                        onToggleExpand = onToggleExpand,
                        onSelectNode = onSelectNode,
                        onToggleVisibility = onToggleVisibility,
                        onToggleLock = onToggleLock,
                        onMoveUp = {
                            val target = upTarget
                            if (target != null) onReorderNode(node.id, target.id, false, false)
                        },
                        onMoveDown = {
                            val target = downTarget
                            if (target != null) onReorderNode(node.id, target.id, true, false)
                        },
                        canMoveUp = upTarget != null,
                        canMoveDown = downTarget != null
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 2. Action Toolbar (Duplicate, Group, Rename, Delete) - Compact Boxy.
            // Rename pindah ke sini (dulu tombol di tiap baris): berlaku
            // untuk node yang sedang dipilih, supaya baris tetap ringan.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val selectedNode = selectedNodeId?.let { id -> nodes.firstOrNull { it.id == id } }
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
                        .clickable(enabled = isEnabled) {
                            val target = selectedNode
                            if (target != null) {
                                renamingNode = target
                                renameText = target.name
                            }
                        }
                        .testTag("outliner_rename_button"),
                    color = if (isEnabled) StudioSurfaceElevated else Color(0xFF1E1E1E),
                    shape = RoundedCornerShape(0.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Edit, contentDescription = "Rename", tint = if (isEnabled) Color.White else Color.Gray, modifier = Modifier.size(14.dp))
                    }
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clickable(enabled = isEnabled) {
                            val sid = selectedNodeId
                            if (sid != null) onFocusNode(sid)
                        }
                        .testTag("outliner_focus_button"),
                    color = if (isEnabled) StudioSurfaceElevated else Color(0xFF1E1E1E),
                    shape = RoundedCornerShape(0.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.CenterFocusStrong, contentDescription = "Focus", tint = if (isEnabled) Color.White else Color.Gray, modifier = Modifier.size(14.dp))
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

/** Cek apakah [node] adalah descendant dari [ancestorId] (lewat rantai parent). */
private fun isDescendantOf(node: SceneNode, ancestorId: String, byId: Map<String, SceneNode>): Boolean {
    var cur = node.parentId
    var guard = 0
    while (cur != null && guard++ < 128) {
        if (cur == ancestorId) return true
        cur = byId[cur]?.parentId
    }
    return false
}

/**
 * Aksi kecil di baris: Icon polos + clickable TANPA ripple.
 * IconButton Material3 membawa ripple + padding + InteractionSource
 * sendiri per tombol; di HP low-end, 5 IconButton x N baris itu
 * terasa. Satu RowAction = 1 Box + 1 Icon.
 */
@Composable
private fun RowAction(
    enabled: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    tint: Color,
    description: String?
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(22.dp)
            .clickable(
                enabled = enabled,
                indication = null,
                interactionSource = interactionSource,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
fun NodeTreeItem(
    node: SceneNode,
    // Map parentId -> children (dibangun sekali di OutlinerSheet).
    // Lookup O(1) — jangan filter ulang per baris.
    childrenByParent: Map<String?, List<SceneNode>>,
    selectedNodeId: String?,
    depth: Int,
    collapsedGroups: Set<String> = emptySet(),
    onToggleExpand: (String) -> Unit = {},
    onSelectNode: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onToggleLock: (String) -> Unit = {},
    onMoveUp: () -> Unit = {},
    onMoveDown: () -> Unit = {},
    canMoveUp: Boolean = true,
    canMoveDown: Boolean = true
) {
    val isSelected = (node.id == selectedNodeId)
    val isGroup = (node.meshType == "group")
    val childNodes = childrenByParent[node.id].orEmpty()
    val isCollapsed = node.id in collapsedGroups

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 14).dp)
            .clickable { onSelectNode(node.id) }
            .testTag("outliner_node_${node.id}"),
        colors = CardDefaults.cardColors(
            containerColor = when {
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
                if (isGroup || childNodes.isNotEmpty()) {
                    RowAction(
                        enabled = true,
                        onClick = { onToggleExpand(node.id) },
                        icon = if (isCollapsed) Icons.Default.KeyboardArrowRight else Icons.Default.KeyboardArrowDown,
                        tint = Color.LightGray,
                        description = if (isCollapsed) "Expand" else "Collapse"
                    )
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
                    maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }

            // Naik / turun: ganti drag. 1 tap = 1 reorder.
            RowAction(
                enabled = canMoveUp,
                onClick = onMoveUp,
                icon = Icons.Default.KeyboardArrowUp,
                tint = if (canMoveUp) Color.LightGray else Color.DarkGray,
                description = "Pindah ke atas"
            )
            RowAction(
                enabled = canMoveDown,
                onClick = onMoveDown,
                icon = Icons.Default.KeyboardArrowDown,
                tint = if (canMoveDown) Color.LightGray else Color.DarkGray,
                description = "Pindah ke bawah"
            )

            // Eye visibility toggle
            RowAction(
                enabled = true,
                onClick = { onToggleVisibility(node.id) },
                icon = if (node.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                tint = if (node.isVisible) Color(0xFF64B5F6) else Color.DarkGray,
                description = "Toggle Visibility"
            )

            // Lock toggle
            RowAction(
                enabled = true,
                onClick = { onToggleLock(node.id) },
                icon = if (node.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                tint = if (node.isLocked) AccentAmber else Color.Gray,
                description = if (node.isLocked) "Unlock" else "Lock"
            )
        }
    }
}
