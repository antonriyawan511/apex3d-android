package com.example.studio3d.core.history

import com.example.studio3d.core.math.Vector3
import com.example.studio3d.core.scene.SceneGraph

/**
 * Command undo/redo untuk operasi Scene Hierarchy (Outliner).
 *
 * Letak file di project: app/src/main/java/com/example/studio3d/core/history/HierarchyCommands.kt
 * (satu paket dengan Command.kt / CommandHistory.kt).
 *
 * Prinsip: setiap command menyimpan keadaan SEBELUM eksekusi, jadi undo
 * mengembalikan keadaan persis — bukan menebak kebalikannya.
 */

// --- Reparent: pindah node ke parent lain (world transform dipertahankan) ---
class ReparentCommand(
    private val sceneGraph: SceneGraph,
    private val nodeId: String,
    private val newParentId: String?
) : Command {
    private val nodeName = sceneGraph.getNode(nodeId)?.name ?: "Object"
    private val oldParentId = sceneGraph.getNode(nodeId)?.parentId
    private val oldPos = sceneGraph.getNode(nodeId)?.position?.copy() ?: Vector3(0f, 0f, 0f)
    private val oldRot = sceneGraph.getNode(nodeId)?.rotation?.copy() ?: Vector3(0f, 0f, 0f)
    private val oldScale = sceneGraph.getNode(nodeId)?.scale?.copy() ?: Vector3(1f, 1f, 1f)
    private var newPos: Vector3? = null
    private var newRot: Vector3? = null
    private var newScale: Vector3? = null
    private var executedOnce = false

    override val description: String = "Reparent $nodeName"

    override fun execute() {
        if (!executedOnce) {
            sceneGraph.reparent(nodeId, newParentId)
            val node = sceneGraph.getNode(nodeId)
            newPos = node?.position?.copy()
            newRot = node?.rotation?.copy()
            newScale = node?.scale?.copy()
            executedOnce = true
        } else {
            // Redo: pakai local yang sudah dihitung, jangan hitung ulang.
            sceneGraph.reparentWithLocal(
                nodeId,
                newParentId,
                newPos ?: oldPos,
                newRot ?: oldRot,
                newScale ?: oldScale
            )
        }
    }

    override fun undo() {
        sceneGraph.reparentWithLocal(nodeId, oldParentId, oldPos, oldRot, oldScale)
    }
}

// --- Rename ---
class RenameNodeCommand(
    private val sceneGraph: SceneGraph,
    private val nodeId: String,
    private val newName: String
) : Command {
    private val oldName = sceneGraph.getNode(nodeId)?.name ?: ""

    override val description: String = "Rename Object"

    override fun execute() {
        sceneGraph.renameNode(nodeId, newName)
    }

    override fun undo() {
        sceneGraph.renameNode(nodeId, oldName)
    }
}

// --- Toggle visibility: rekursif ke subtree, snapshot semua flag lama ---
class ToggleVisibilityCommand(
    private val sceneGraph: SceneGraph,
    private val nodeId: String
) : Command {
    private val oldFlags: Map<String, Boolean> =
        sceneGraph.collectSubtreeIds(nodeId)
            .associateWith { sceneGraph.getNode(it)?.isVisible ?: true }
    private var newVisible: Boolean? = null

    override val description: String = "Toggle Visibility"

    override fun execute() {
        val target = newVisible ?: !(sceneGraph.getNode(nodeId)?.isVisible ?: true)
        newVisible = target
        for (id in oldFlags.keys) {
            sceneGraph.getNode(id)?.isVisible = target
        }
    }

    override fun undo() {
        for ((id, old) in oldFlags) {
            sceneGraph.getNode(id)?.isVisible = old
        }
    }
}

// --- Toggle lock: satu node ---
class ToggleLockCommand(
    private val sceneGraph: SceneGraph,
    private val nodeId: String
) : Command {
    private val oldLocked = sceneGraph.getNode(nodeId)?.isLocked ?: false
    private var newLocked: Boolean? = null

    override val description: String = "Toggle Lock"

    override fun execute() {
        val target = newLocked ?: !oldLocked
        newLocked = target
        sceneGraph.getNode(nodeId)?.isLocked = target
    }

    override fun undo() {
        sceneGraph.getNode(nodeId)?.isLocked = oldLocked
    }
}

// --- Reorder (drag di Outliner): simpan urutan + parent + local sebelum & sesudah ---
class ReorderCommand(
    private val sceneGraph: SceneGraph,
    private val nodeId: String,
    private val targetNodeId: String,
    private val placeAfter: Boolean,
    private val intoExpandedGroup: Boolean
) : Command {
    private val nodeName = sceneGraph.getNode(nodeId)?.name ?: "Object"
    private val oldParentId = sceneGraph.getNode(nodeId)?.parentId
    private val oldPos = sceneGraph.getNode(nodeId)?.position?.copy() ?: Vector3(0f, 0f, 0f)
    private val oldRot = sceneGraph.getNode(nodeId)?.rotation?.copy() ?: Vector3(0f, 0f, 0f)
    private val oldScale = sceneGraph.getNode(nodeId)?.scale?.copy() ?: Vector3(1f, 1f, 1f)
    private val oldOrder: List<String> = sceneGraph.nodes.keys.toList()
    private val oldChildren: Map<String, List<String>> =
        sceneGraph.nodes.values.associate { it.id to it.childrenIds.toList() }

    private var newParentId: String? = null
    private var newPos: Vector3? = null
    private var newRot: Vector3? = null
    private var newScale: Vector3? = null
    private var newOrder: List<String>? = null
    private var newChildren: Map<String, List<String>>? = null
    private var executedOnce = false

    override val description: String = "Reorder $nodeName"

    override fun execute() {
        if (!executedOnce) {
            sceneGraph.reorderNode(nodeId, targetNodeId, placeAfter, intoExpandedGroup)
            val node = sceneGraph.getNode(nodeId)
            newParentId = node?.parentId
            newPos = node?.position?.copy()
            newRot = node?.rotation?.copy()
            newScale = node?.scale?.copy()
            newOrder = sceneGraph.nodes.keys.toList()
            newChildren = sceneGraph.nodes.values.associate { it.id to it.childrenIds.toList() }
            executedOnce = true
        } else {
            sceneGraph.restoreNodeOrder(
                nodeId,
                newParentId,
                newPos ?: oldPos,
                newRot ?: oldRot,
                newScale ?: oldScale,
                newOrder ?: oldOrder,
                newChildren ?: oldChildren
            )
        }
    }

    override fun undo() {
        sceneGraph.restoreNodeOrder(
            nodeId,
            oldParentId,
            oldPos,
            oldRot,
            oldScale,
            oldOrder,
            oldChildren
        )
    }
}

// --- Duplicate subtree: satu langkah undo menghapus seluruh duplikat ---
class DuplicateNodesCommand(
    private val sceneGraph: SceneGraph,
    private val originalId: String
) : Command {
    private var cloned: List<com.example.studio3d.core.scene.SceneNode>? = null
    private var rootId: String? = null

    override val description: String =
        "Duplicate ${sceneGraph.getNode(originalId)?.name ?: "Object"}"

    override fun execute() {
        val existing = cloned
        if (existing == null) {
            val fresh = sceneGraph.cloneSubtree(originalId) ?: return
            // Offset kecil seperti duplicate biasa.
            fresh.first().position =
                fresh.first().position + Vector3(0.5f, 0f, 0.5f)
            cloned = fresh
            sceneGraph.addClonedSubtree(fresh)
            rootId = fresh.first().id
        } else {
            // Redo: masukkan kembali node yang sama (ID sama).
            sceneGraph.addClonedSubtree(existing)
            rootId = existing.first().id
        }
        sceneGraph.selectedNodeId = rootId
    }

    override fun undo() {
        rootId?.let { sceneGraph.removeNode(it) }
    }
}
