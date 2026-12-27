package com.qarmasaustu.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.abs

class IconBoundsAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var launcherPackages: Set<String> = emptySet()

    private val scanRunnable = Runnable { scanScreenIcons() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        SnowStateRepository.isAccessibilityConnected = true
        launcherPackages = detectLauncherPackages()
        SnowStateRepository.notifyStateChanged()
        scheduleScan(120L)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        scheduleScan(220L)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacks(scanRunnable)
        SnowStateRepository.isAccessibilityConnected = false
        SnowStateRepository.updateLedges(emptyList(), onHome = true)
        super.onDestroy()
    }

    private fun scheduleScan(delayMs: Long) {
        handler.removeCallbacks(scanRunnable)
        handler.postDelayed(scanRunnable, delayMs)
    }

    private fun detectLauncherPackages(): Set<String> {
        val result = mutableSetOf<String>()
        try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            for (info in resolved) {
                info.activityInfo?.packageName?.let { result.add(it) }
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun isLauncherPackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        if (pkg in launcherPackages) return true
        val lower = pkg.lowercase()
        return lower.contains("launcher") ||
            lower.contains("hihome") ||
            lower.contains("trebuchet") ||
            lower.contains("miui.home") ||
            lower.contains("sec.android.app.launcher") ||
            lower.contains("hihonor.android.launcher") ||
            lower.contains("huawei.android.launcher")
    }

    private fun scanScreenIcons() {
        val root = rootInActiveWindow ?: return
        val activePkg = root.packageName?.toString()
        val onHome = isLauncherPackage(activePkg)

        if (!SnowStateRepository.accumulateOnIcons) {
            SnowStateRepository.updateLedges(emptyList(), onHome)
            return
        }

        val dm = resources.displayMetrics
        val screenW = dm.widthPixels.toFloat()
        val screenH = dm.heightPixels.toFloat()
        val d = dm.density

        val minW = 34f * d
        val maxW = screenW * 0.92f
        val minH = 30f * d
        val maxH = screenH * 0.40f
        val topMargin = 32f * d
        val bottomMargin = 32f * d

        val collected = mutableListOf<RectF>()
        val visited = intArrayOf(0)

        try {
            traverseNode(
                node = root,
                depth = 0,
                visited = visited,
                out = collected,
                minW = minW,
                maxW = maxW,
                minH = minH,
                maxH = maxH,
                topMargin = topMargin,
                maxBottom = screenH - bottomMargin,
                density = d
            )
        } finally {
            @Suppress("DEPRECATION")
            try {
                root.recycle()
            } catch (_: Exception) {
            }
        }

        // Only keep top-most reasonable 28 ledges so rendering stays silky smooth
        val filtered = deduplicateLedges(collected, d).take(28)
        SnowStateRepository.updateLedges(filtered, onHome)
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo,
        depth: Int,
        visited: IntArray,
        out: MutableList<RectF>,
        minW: Float,
        maxW: Float,
        minH: Float,
        maxH: Float,
        topMargin: Float,
        maxBottom: Float,
        density: Float
    ) {
        if (depth > 12 || visited[0] > 260) return
        visited[0]++

        val rect = Rect()
        node.getBoundsInScreen(rect)
        val w = rect.width().toFloat()
        val h = rect.height().toFloat()

        val isGoodCandidate = node.isVisibleToUser &&
            (node.isClickable || node.childCount == 0) &&
            w in minW..maxW &&
            h in minH..maxH &&
            rect.top >= topMargin &&
            rect.bottom <= maxBottom &&
            rect.left >= 0 &&
            rect.right <= resources.displayMetrics.widthPixels + (4 * density)

        if (isGoodCandidate) {
            // Slight inset on left/right so snow sits neatly on top of the rounded icon shape
            val inset = (w * 0.08f).coerceAtMost(8f * density)
            out.add(RectF(rect.left + inset, rect.top.toFloat(), rect.right - inset, rect.bottom.toFloat()))
            // If clickable icon/widget matched, no need to dig into its inner label TextViews
            if (node.isClickable && w < maxW * 0.55f) return
        }

        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            try {
                traverseNode(
                    node = child,
                    depth = depth + 1,
                    visited = visited,
                    out = out,
                    minW = minW,
                    maxW = maxW,
                    minH = minH,
                    maxH = maxH,
                    topMargin = topMargin,
                    maxBottom = maxBottom,
                    density = density
                )
            } finally {
                @Suppress("DEPRECATION")
                try {
                    child.recycle()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun deduplicateLedges(raw: List<RectF>, density: Float): List<RectF> {
        val result = mutableListOf<RectF>()
        val tol = 14f * density
        for (r in raw) {
            val duplicate = result.any {
                abs(it.left - r.left) < tol &&
                    abs(it.top - r.top) < tol &&
                    abs(it.right - r.right) < tol
            }
            if (!duplicate) {
                result.add(r)
            }
        }
        return result
    }
}
