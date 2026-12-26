package com.mouza.vectorizer.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.hypot

/**
 * প্লট-ভিত্তিক আলাদা আনডু/রিডু ইতিহাস।
 * দূরের বা আলাদা প্লটগুলোতে করা কাজ অক্ষত রেখে নির্দিষ্ট একটি প্লটের আগের পরিবর্তন ফেরাতে কাজ করে।
 * যদি পাশের কোনো প্লট পরে একই সাধারণ কোণা/বাহু বদলে ফেলে, তবে জাল (mesh) ছিঁড়ে যাওয়া ঠেকাতে
 * স্পষ্ট সতর্কবার্তা দিয়ে ম্যাপের সাধারণ আনডু ব্যবহারের পরামর্শ দেয়।
 */
class PerPlotHistory(private val maxPerPlot: Int = 15) {

    sealed class Result {
        data class Ok(val plots: List<Plot>, val message: String) : Result()
        data class Conflict(val reasonBn: String) : Result()
    }

    private val undoByPlot = HashMap<Int, ArrayDeque<Plot>>()
    private val redoByPlot = HashMap<Int, ArrayDeque<Plot>>()
    private val lastEditSeq = HashMap<Int, Long>()
    private var seq = 0L

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    fun clear() {
        undoByPlot.clear()
        redoByPlot.clear()
        lastEditSeq.clear()
        seq = 0L
        _version.value++
    }

    /** আগে ও পরের প্লট তালিকার পার্থক্য ধরে যে প্লটগুলো বদলেছে শুধু সেগুলোর নিজস্ব ইতিহাসে সংরক্ষণ। */
    fun recordTransition(before: List<Plot>, after: List<Plot>) {
        if (before === after || before.isEmpty() || after.isEmpty()) return
        val beforeMap = HashMap<Int, Plot>(before.size)
        for (p in before) beforeMap[p.id] = p

        var anyChanged = false
        val stepSeq = ++seq
        for (ap in after) {
            val bp = beforeMap[ap.id] ?: continue
            if (isSameContent(bp, ap)) continue
            val stack = undoByPlot.getOrPut(ap.id) { ArrayDeque() }
            stack.addLast(copyPlot(bp))
            while (stack.size > maxPerPlot) stack.removeFirst()
            redoByPlot[ap.id]?.clear()
            lastEditSeq[ap.id] = stepSeq
            anyChanged = true
        }
        if (anyChanged) _version.value++
    }

    fun canUndo(plotId: Int): Boolean = !undoByPlot[plotId].isNullOrEmpty()
    fun canRedo(plotId: Int): Boolean = !redoByPlot[plotId].isNullOrEmpty()
    fun undoCount(plotId: Int): Int = undoByPlot[plotId]?.size ?: 0
    fun redoCount(plotId: Int): Int = redoByPlot[plotId]?.size ?: 0

    fun undo(plotId: Int, currentPlots: List<Plot>): Result {
        val stack = undoByPlot[plotId]
        val target = stack?.lastOrNull() ?: return Result.Conflict("এই প্লটে আনডু করার মতো কিছু নেই")
        val cur = currentPlots.firstOrNull { it.id == plotId }
            ?: return Result.Conflict("প্লটটি বর্তমান নকশায় পাওয়া যায়নি")

        val applied = tryApplyPlotState(plotId, cur, target, currentPlots, "এই প্লট আগের অবস্থায় ফেরানো হয়েছে")
        if (applied is Result.Ok) {
            stack.removeLast()
            val redo = redoByPlot.getOrPut(plotId) { ArrayDeque() }
            redo.addLast(copyPlot(cur))
            while (redo.size > maxPerPlot) redo.removeFirst()
            lastEditSeq[plotId] = ++seq
            _version.value++
        }
        return applied
    }

    fun redo(plotId: Int, currentPlots: List<Plot>): Result {
        val stack = redoByPlot[plotId]
        val target = stack?.lastOrNull() ?: return Result.Conflict("এই প্লটে রিডু করার মতো কিছু নেই")
        val cur = currentPlots.firstOrNull { it.id == plotId }
            ?: return Result.Conflict("প্লটটি বর্তমান নকশায় পাওয়া যায়নি")

        val applied = tryApplyPlotState(plotId, cur, target, currentPlots, "এই প্লট পরের অবস্থায় নেওয়া হয়েছে")
        if (applied is Result.Ok) {
            stack.removeLast()
            val undo = undoByPlot.getOrPut(plotId) { ArrayDeque() }
            undo.addLast(copyPlot(cur))
            while (undo.size > maxPerPlot) undo.removeFirst()
            lastEditSeq[plotId] = ++seq
            _version.value++
        }
        return applied
    }

    private fun tryApplyPlotState(
        plotId: Int,
        cur: Plot,
        target: Plot,
        currentPlots: List<Plot>,
        okMsg: String,
    ): Result {
        val geomChanged = !cur.pts.contentEquals(target.pts)
        if (!geomChanged) {
            val restored = cur.copy(
                dag = target.dag,
                kind = target.kind,
                sideOverrideFt = target.sideOverrideFt,
                diagOverrideFt = target.diagOverrideFt,
                edited = target.edited,
            )
            return Result.Ok(currentPlots.map { if (it.id == plotId) restored else it }, okMsg)
        }

        // জাল-নিরাপত্তা: যদি কোনো পাশের প্লট এই প্লটের চেয়ে পরে একই সাধারণ কোণা বদলে থাকে,
        // তাহলে একা এই প্লট ফেরালে ডাবল বাহু বা ফাঁকা তৈরি হবে।
        val mySeq = lastEditSeq[plotId] ?: 0L
        val sharedNeighbors = HashSet<Int>()
        for (i in 0 until cur.n) {
            val cx = cur.pts[2 * i]
            val cy = cur.pts[2 * i + 1]
            val moved = i >= target.n || hypot(target.pts[2 * i] - cx, target.pts[2 * i + 1] - cy) > 0.5f
            if (!moved) continue
            for ((npid, _) in CornerEditor.sharedCorners(currentPlots, plotId, cx, cy, tol = 3.0f)) {
                sharedNeighbors.add(npid)
            }
        }
        for (npid in sharedNeighbors) {
            if ((lastEditSeq[npid] ?: 0L) > mySeq) {
                return Result.Conflict("পাশের প্লটে সাধারণ কোণা পরে বদলানো হয়েছে—জাল যেন না ছেঁড়ে তাই ম্যাপের আনডু ব্যবহার করুন")
            }
        }

        // একই সাধারণ কোণা থাকা পাশের প্লটগুলোও সাথে সাথে ফিরিয়ে মেলানো (যদি পরে বদলানো না হয়ে থাকে)
        val moves = if (cur.n == target.n) {
            (0 until cur.n).mapNotNull { i ->
                val ox = cur.pts[2 * i]; val oy = cur.pts[2 * i + 1]
                val nx = target.pts[2 * i]; val ny = target.pts[2 * i + 1]
                if (hypot(nx - ox, ny - oy) > 0.25f) floatArrayOf(ox, oy, nx, ny) else null
            }
        } else emptyList()

        var updated = currentPlots.map { if (it.id == plotId) copyPlot(target) else it }
        if (moves.isNotEmpty()) {
            updated = CornerEditor.propagate(updated, plotId, moves, tol = 3.0f).first
        }
        return Result.Ok(updated, okMsg)
    }

    private fun isSameContent(a: Plot, b: Plot): Boolean =
        a.dag == b.dag &&
            a.kind == b.kind &&
            a.pts.contentEquals(b.pts) &&
            a.sideOverrideFt == b.sideOverrideFt &&
            a.diagOverrideFt == b.diagOverrideFt

    private fun copyPlot(p: Plot): Plot = p.copy(pts = p.pts.copyOf())
}
