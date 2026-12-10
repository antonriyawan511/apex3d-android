package com.example.studio3d.core.scene

import com.example.studio3d.core.math.*
import com.example.studio3d.core.engine.*
import com.example.studio3d.core.scene.*
import com.example.studio3d.core.history.*
import com.example.studio3d.core.preferences.*
import com.example.studio3d.core.project.*
import com.example.studio3d.feature.editor.viewport.*
import com.example.studio3d.feature.editor.tools.select.*


import com.example.studio3d.core.math.BoundingBox
import com.example.studio3d.core.math.Matrix4
import com.example.studio3d.core.math.Ray
import com.example.studio3d.core.math.Vector3
import java.util.ArrayDeque
import java.util.UUID
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2

class SceneGraph {
    val nodes = LinkedHashMap<String, SceneNode>()
    var selectedNodeId: String? = null

    fun addNode(node: SceneNode, parentId: String? = null) {
        // Tolak parent yang tidak valid (diri sendiri, tidak ada di graph,
        // atau descendant dari node ini) agar tidak tercipta cycle / orphan.
        // Node seperti itu dipasang sebagai root, bukan hilang.
        if (parentId == null || parentId == node.id || nodes[parentId] == null ||
            isDescendant(parentId, node.id)
        ) {
            node.parentId = null
        } else {
            node.parentId = parentId
        }
        node.ensureMesh()
        nodes[node.id] = node

        node.parentId?.let { pId ->
            val parent = nodes[pId]
            if (parent != null && !parent.childrenIds.contains(node.id)) {
                parent.childrenIds.add(node.id)
            }
        }
    }

    /** Id node ini + seluruh descendant-nya (rekursif, tahan terhadap
     * childrenIds yang tidak konsisten: ikut menangkap orphan yang
     * parentId-nya menunjuk ke subtree ini). */
    fun collectSubtreeIds(id: String): List<String> {
        // Map parent -> children dibangun SEKALI (O(n)), bukan scan seluruh
        // nodes.values untuk tiap node yang dikunjungi (dulu O(n^2)).
        val byParent = nodes.values.groupBy { it.parentId }
        val result = LinkedHashSet<String>()
        val stack = ArrayDeque<String>()
        stack.add(id)
        var guard = 0
        while (stack.isNotEmpty() && guard++ < 10000) {
            val cur = stack.removeLast()
            if (!result.add(cur)) continue
            val curNode = nodes[cur] ?: continue
            for (childId in curNode.childrenIds) stack.add(childId)
            for (child in byParent[cur].orEmpty()) stack.add(child.id)
        }
        return result.toList()
    }

    fun removeNode(id: String): SceneNode? {
        val node = nodes[id] ?: return null
        // Kumpulkan dulu seluruh subtree agar selection dibersihkan dengan
        // benar, termasuk saat yang terpilih adalah descendant dari node
        // yang dihapus (bukan hanya node itu sendiri).
        val removedIds = collectSubtreeIds(id)
        if (selectedNodeId in removedIds) {
            selectedNodeId = null
        }

        // Lepas dari parent lama
        node.parentId?.let { pId ->
            nodes[pId]?.childrenIds?.remove(id)
        }

        for (rid in removedIds) {
            nodes.remove(rid)
        }

        return node
    }

    /** Nama unik dengan gaya yang sudah dipakai aplikasi ("Cube", "Cube 2",
     * "Cube 3", ...). Tidak lagi memakai `nodes.size + 1` yang tabrakan
     * setelah ada node yang dihapus. */
    fun uniqueName(base: String): String {
        val taken = nodes.values.map { it.name }.toSet()
        if (base !in taken) return base
        var n = 2
        while ("$base $n" in taken) n++
        return "$base $n"
    }

    /** Nama unik untuk hasil duplicate ("Cube Copy", "Cube Copy 2", ...).
     * Suffix " Copy" lama dihapus dulu supaya tidak jadi "Cube Copy Copy". */
    fun uniqueCopyName(name: String): String {
        val base = name.replace(Regex(" Copy( \\d+)?$"), "")
        val taken = nodes.values.map { it.name }.toSet()
        val first = "$base Copy"
        if (first !in taken) return first
        var n = 2
        while ("$base Copy $n" in taken) n++
        return "$base Copy $n"
    }

    /**
     * Kloning seluruh subtree (node + semua descendant, rekursif) dengan ID
     * baru. Hasilnya BELUM dimasukkan ke graph — pakai [addClonedSubtree]
     * untuk memasukkannya, atau [duplicateNode] untuk sekali jalan.
     * Root hasil kloning mendapat nama unik "… Copy"; child mempertahankan
     * namanya (standar Blender/Unity).
     */
    fun cloneSubtree(id: String): List<SceneNode>? {
        val original = nodes[id] ?: return null
        val out = mutableListOf<SceneNode>()
        fun cloneRecursive(src: SceneNode, newParentId: String?, isRoot: Boolean): SceneNode {
            val copy = src.deepCopy()
            copy.name = if (isRoot) uniqueCopyName(src.name) else src.name
            copy.parentId = newParentId
            copy.childrenIds.clear()
            out.add(copy)
            for (childId in src.childrenIds) {
                val child = nodes[childId] ?: continue
                val childCopy = cloneRecursive(child, copy.id, false)
                copy.childrenIds.add(childCopy.id)
            }
            return copy
        }
        cloneRecursive(original, original.parentId, true)
        return out
    }

    /** Memasukkan hasil [cloneSubtree] ke graph (urutan parent dulu).
     * Mengembalikan root kloning, atau null jika list kosong. */
    fun addClonedSubtree(cloned: List<SceneNode>): SceneNode? {
        if (cloned.isEmpty()) return null
        for (copy in cloned) {
            addNode(copy, copy.parentId)
        }
        return cloned.first()
    }

    fun duplicateNode(id: String): SceneNode? {
        val original = nodes[id] ?: return null
        val cloned = cloneSubtree(id) ?: return null
        val root = cloned.first()
        // Offset kecil supaya duplikat tidak menumpuk persis di atas aslinya.
        root.position = root.position + Vector3(0.5f, 0f, 0.5f)
        addClonedSubtree(cloned)
        selectedNodeId = root.id
        return root
    }

    fun groupSelected(ids: List<String>, groupName: String = "Group"): SceneNode {
        // 1. Hanya node teratas yang digrup: kalau parent dan child sama-sama
        // dipilih, child sudah ikut lewat parent-nya (standar Blender/Unity).
        val idSet = ids.toSet()
        val topIds = ids.filter { id ->
            !idSet.any { other -> other != id && isDescendant(id, other) }
        }.filter { nodes.containsKey(it) }

        // 2. Posisi grup = center dari WORLD position, bukan local position
        // (beda kalau node yang digrup bersarang di dalam grup lain).
        var center = Vector3(0f, 0f, 0f)
        var count = 0
        for (id in topIds) {
            val n = nodes[id] ?: continue
            center += n.getWorldPosition(nodes)
            count++
        }
        if (count > 0) center = center / count.toFloat()

        val group = SceneNode(
            id = UUID.randomUUID().toString(),
            name = uniqueName(groupName),
            position = center,
            meshType = "group"
        )
        addNode(group)

        // 3. Masukkan child ke grup dengan world transform dipertahankan
        // (reparent() menghitung ulang local dari world). Jangan kurangi
        // posisi lokal secara manual — itu akan menggeser objek 2x.
        for (id in topIds) {
            reparent(id, group.id)
        }

        selectedNodeId = group.id
        return group
    }

    /**
     * Pindah parent dengan world transform dipertahankan (standar Blender:
     * objek tidak melompat saat di-parent). Mengembalikan false kalau
     * ditolak: node tidak ada, parent tidak ada, parent ke diri sendiri,
     * atau parent ke descendant sendiri (cycle).
     */
    fun reparent(nodeId: String, newParentId: String?): Boolean =
        reparent(nodeId, newParentId, preserveWorldTransform = true)

    fun reparent(nodeId: String, newParentId: String?, preserveWorldTransform: Boolean): Boolean {
        val node = nodes[nodeId] ?: return false
        if (nodeId == newParentId) return false
        if (newParentId != null && nodes[newParentId] == null) return false
        if (newParentId != null && isDescendant(newParentId, nodeId)) return false
        if (node.parentId == newParentId) return true

        val oldWorld = if (preserveWorldTransform) node.getWorldTransformMatrix(nodes) else null
        if (!reparentWithLocal(nodeId, newParentId, node.position, node.rotation, node.scale)) {
            return false
        }
        if (oldWorld != null) {
            val newParentWorld = newParentId?.let { nodes[it]?.getWorldTransformMatrix(nodes) }
                ?: Matrix4.identity()
            val invParent = Matrix4()
            if (newParentWorld.invert(invParent)) {
                val newLocal = Matrix4().copyFrom(invParent).multiply(oldWorld)
                val (pos, rot, scale) = decomposeTRS(newLocal)
                node.position = pos
                node.rotation = rot
                node.scale = scale
            }
            // Kalau parent world tidak bisa di-invert (skala 0), biarkan
            // local lama — lebih aman daripada menghasilkan NaN.
        }
        return true
    }

    /**
     * Pindah parent + set transform lokal secara eksplisit, tanpa hitung
     * ulang dari world. Dipakai undo/redo agar local kembali persis.
     */
    fun reparentWithLocal(
        nodeId: String,
        newParentId: String?,
        pos: Vector3,
        rot: Vector3,
        scale: Vector3
    ): Boolean {
        val node = nodes[nodeId] ?: return false
        if (nodeId == newParentId) return false
        if (newParentId != null && nodes[newParentId] == null) return false
        if (newParentId != null && isDescendant(newParentId, nodeId)) return false

        node.parentId?.let { oldPId ->
            nodes[oldPId]?.childrenIds?.remove(nodeId)
        }
        node.parentId = newParentId
        node.position = pos.copy()
        node.rotation = rot.copy()
        node.scale = scale.copy()
        if (newParentId != null) {
            nodes[newParentId]?.let { newParent ->
                if (!newParent.childrenIds.contains(nodeId)) {
                    newParent.childrenIds.add(nodeId)
                }
            }
        }
        return true
    }

    /**
     * Urai matriks TRS (dibuat [Matrix4.createTRS]: translate, rotate
     * Y-X-Z, scale) kembali ke posisi / rotasi Euler derajat / skala.
     * Dipakai saat reparent agar world transform tidak berubah.
     */
    fun decomposeTRS(m: Matrix4): Triple<Vector3, Vector3, Vector3> {
        val v = m.values
        val pos = Vector3(v[12], v[13], v[14])
        var sx = Vector3(v[0], v[1], v[2]).length()
        val sy = Vector3(v[4], v[5], v[6]).length()
        val sz = Vector3(v[8], v[9], v[10]).length()
        // Kolom ternormalisasi = matriks rotasi (orde Y-X-Z, seperti createTRS).
        var r00 = if (sx > 1e-6f) v[0] / sx else 0f
        var r10 = if (sx > 1e-6f) v[1] / sx else 0f
        var r20 = if (sx > 1e-6f) v[2] / sx else 0f
        val r01 = if (sy > 1e-6f) v[4] / sy else 0f
        val r11 = if (sy > 1e-6f) v[5] / sy else 0f
        val r21 = if (sy > 1e-6f) v[6] / sy else 0f
        val r02 = if (sz > 1e-6f) v[8] / sz else 0f
        val r12 = if (sz > 1e-6f) v[9] / sz else 0f
        val r22 = if (sz > 1e-6f) v[10] / sz else 0f
        // Refleksi (determinan negatif): lipat ke sumbu X agar rotasi valid.
        val det = r00 * (r11 * r22 - r12 * r21) -
            r01 * (r10 * r22 - r12 * r20) +
            r02 * (r10 * r21 - r11 * r20)
        if (det < 0f) {
            sx = -sx
            r00 = -r00
            r10 = -r10
            r20 = -r20
        }
        val scale = Vector3(sx, sy, sz)
        // R = Ry(y) * Rx(x) * Rz(z)  =>  r12 = -sin(x)
        val xRad = asin((-r12).coerceIn(-1f, 1f))
        val cosX = kotlin.math.cos(xRad)
        val (yRad, zRad) = if (kotlin.math.abs(cosX) > 1e-4f) {
            atan2(r02, r22) to atan2(r10, r11)
        } else {
            // Gimbal lock: z = 0, y dari selisih/jumlah sudut.
            val y = if (r12 < 0f) atan2(r01, r00) else atan2(-r01, r00)
            y to 0f
        }
        val toDeg = (180.0 / PI).toFloat()
        return Triple(pos, Vector3(xRad * toDeg, yRad * toDeg, zRad * toDeg), scale)
    }

    /** Mengembalikan urutan + parent + local sebuah node ke keadaan
     * sebelumnya (dipakai undo reorder). */
    fun restoreNodeOrder(
        nodeId: String,
        parentId: String?,
        pos: Vector3,
        rot: Vector3,
        scale: Vector3,
        order: List<String>,
        childrenByParent: Map<String, List<String>>
    ) {
        reparentWithLocal(nodeId, parentId, pos, rot, scale)
        val ordered = (order.filter { nodes.containsKey(it) } +
            nodes.keys.filter { it !in order })
        val rebuilt = LinkedHashMap<String, SceneNode>()
        for (id in ordered) {
            nodes[id]?.let { rebuilt[id] = it }
        }
        nodes.clear()
        nodes.putAll(rebuilt)
        for ((pid, childIds) in childrenByParent) {
            nodes[pid]?.let { parent ->
                parent.childrenIds.clear()
                parent.childrenIds.addAll(childIds.filter { nodes.containsKey(it) })
            }
        }
    }

    fun getNode(id: String?): SceneNode? = if (id != null) nodes[id] else null

    fun findNodeByNameOrId(query: String): SceneNode? {
        return nodes[query] ?: nodes.values.firstOrNull { it.name.equals(query, ignoreCase = true) }
    }

    fun renameNode(id: String, newName: String): Boolean {
        val node = nodes[id] ?: return false
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return false
        node.name = trimmed
        return true
    }

    private fun isDescendant(nodeId: String, possibleAncestorId: String): Boolean {
        // Guard siklus: rantai parent yang rusak tidak boleh infinite loop.
        var cur = nodes[nodeId]?.parentId
        val seen = HashSet<String>()
        var depth = 0
        while (cur != null && depth < 128 && seen.add(cur)) {
            if (cur == possibleAncestorId) return true
            cur = nodes[cur]?.parentId
            depth++
        }
        return false
    }

    /** True hanya jika node ini DAN semua ancestor-nya visible.
     * Standar Blender/Unity: menyembunyikan parent menyembunyikan seluruh
     * subtree, dan child di bawah parent yang hidden tidak bisa di-pick. */
    fun isEffectivelyVisible(id: String): Boolean {
        var cur: SceneNode? = nodes[id] ?: return false
        val seen = HashSet<String>()
        var depth = 0
        while (cur != null && depth < 128 && seen.add(cur.id)) {
            if (!cur.isVisible) return false
            cur = cur.parentId?.let { nodes[it] }
            depth++
        }
        return true
    }

    fun reorderNode(nodeId: String, targetNodeId: String, placeAfter: Boolean, intoExpandedGroup: Boolean) {
        if (nodeId == targetNodeId) return
        val node = nodes[nodeId] ?: return
        val targetNode = nodes[targetNodeId] ?: return
        if (isDescendant(targetNodeId, nodeId)) return

        val newParentId = if (intoExpandedGroup) targetNode.id else targetNode.parentId
        val oldParentId = node.parentId
        if (node.parentId != newParentId) {
            reparent(nodeId, newParentId)
        }

        val ordered = nodes.entries.toMutableList()
        val fromIdx = ordered.indexOfFirst { it.key == nodeId }
        if (fromIdx < 0) return
        val item = ordered.removeAt(fromIdx)

        val targetIdx = ordered.indexOfFirst { it.key == targetNodeId }
        if (targetIdx < 0) {
            ordered.add(item)
        } else {
            val insertIdx = if (placeAfter) (targetIdx + 1).coerceAtMost(ordered.size) else targetIdx
            ordered.add(insertIdx, item)
        }

        nodes.clear()
        for (e in ordered) {
            nodes[e.key] = e.value
        }

        // Keep childrenIds sejalan dengan urutan baru: SATU pass atas
        // urutan baru (O(n)) untuk semua parent, bukan filter per parent.
        // Parent lama yang anaknya sudah pindah semua juga dibersihkan
        // (dulu: hanya parent baru yang dibangun ulang, parent lama bisa
        // menyimpan id anak yang sudah tidak ada).
        val byParent = LinkedHashMap<String, MutableList<String>>()
        for (e in ordered) {
            val pid = e.value.parentId ?: continue
            byParent.getOrPut(pid) { mutableListOf() }.add(e.key)
        }
        for ((pid, ids) in byParent) {
            nodes[pid]?.let { parent ->
                parent.childrenIds.clear()
                parent.childrenIds.addAll(ids)
            }
        }
        if (oldParentId != null && oldParentId !in byParent) {
            nodes[oldParentId]?.childrenIds?.clear()
        }
    }

    fun getSelectedNode(): SceneNode? = selectedNodeId?.let { nodes[it] }

    fun getRootNodes(): List<SceneNode> = nodes.values.filter { it.parentId == null }

    /**
     * Casts a ray through the scene and returns the closest hit node using
     * precise mesh triangle intersection in local space with padded AABB culling.
     */
    fun raycast(ray: Ray): SceneNode? {
        var closestDist = Float.MAX_VALUE
        var hitNode: SceneNode? = null

        for (node in nodes.values) {
            // Pakai visibility efektif: child di bawah parent yang hidden
            // tidak boleh kena pick meski flag-nya sendiri masih true
            // (mis. setelah di-reparent ke grup yang hidden).
            if (!isEffectivelyVisible(node.id) || node.meshType == "group") continue
            node.ensureMesh()
            val mesh = node.mesh ?: continue
            val worldMatrix = node.getWorldTransformMatrix(nodes)
            val invWorld = Matrix4().copyFrom(worldMatrix).invert()
            val localOrigin = invWorld.transformPoint(ray.origin)
            val localDir = invWorld.transformDirection(ray.direction).normalized()
            val localRay = Ray(localOrigin, localDir)

            // 1. Fast local AABB cull (padded to handle zero-thickness geometry such as planes)
            val rawBox = mesh.boundingBox
            val pad = 0.08f
            val paddedAabb = BoundingBox(
                Vector3(rawBox.min.x - pad, rawBox.min.y - pad, rawBox.min.z - pad),
                Vector3(rawBox.max.x + pad, rawBox.max.y + pad, rawBox.max.z + pad)
            )
            val aabbDist = localRay.intersectAABB(paddedAabb) ?: continue

            // 2. Precise triangle intersection across all faces
            val topology = mesh.topology
            var nodeHitDist: Float? = null

            if (topology.faceCount > 0) {
                var closestTriDist = Float.MAX_VALUE
                for (f in 0 until topology.faceCount) {
                    val (i0, i1, i2) = topology.getFaceIndices(f)
                    val v0 = topology.getVertex(i0)
                    val v1 = topology.getVertex(i1)
                    val v2 = topology.getVertex(i2)
                    val t = localRay.intersectTriangle(v0, v1, v2, backfaceCull = false)
                    if (t != null && t < closestTriDist) {
                        closestTriDist = t
                    }
                }
                if (closestTriDist < Float.MAX_VALUE) {
                    val hitLocal = localRay.getPoint(closestTriDist)
                    val hitWorld = worldMatrix.transformPoint(hitLocal)
                    nodeHitDist = (hitWorld - ray.origin).length()
                }
            } else {
                // Fallback for custom or procedural meshes without indexed topology faces
                val hitLocal = localRay.getPoint(aabbDist)
                val hitWorld = worldMatrix.transformPoint(hitLocal)
                nodeHitDist = (hitWorld - ray.origin).length()
            }

            if (nodeHitDist != null && nodeHitDist < closestDist) {
                closestDist = nodeHitDist
                hitNode = node
            }
        }

        return hitNode
    }

    fun clear() {
        nodes.clear()
        selectedNodeId = null
    }
}
