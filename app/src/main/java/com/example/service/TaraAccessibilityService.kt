package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.ArrayDeque

class TaraAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isServiceActive.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.packageName?.toString()?.let { pkg ->
            if (pkg != packageName && !pkg.contains("systemui")) {
                _activePackageName.value = pkg
            }
        }
    }

    override fun onInterrupt() {
        _isServiceActive.value = false
        instance = null
    }

    override fun onDestroy() {
        super.onDestroy()
        _isServiceActive.value = false
        instance = null
    }

    companion object {
        private var instance: TaraAccessibilityService? = null
        private val mainHandler = Handler(Looper.getMainLooper())

        private val _isServiceActive = MutableStateFlow(false)
        val isServiceActive: StateFlow<Boolean> = _isServiceActive.asStateFlow()

        private val _activePackageName = MutableStateFlow<String?>(null)
        val activePackageName: StateFlow<String?> = _activePackageName.asStateFlow()

        fun isAccessibilityEnabled(context: Context): Boolean {
            val expectedServiceName = "${context.packageName}/${TaraAccessibilityService::class.java.name}"
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: ""
            val colonSplitter = TextUtils.SimpleStringSplitter(':')
            colonSplitter.setString(enabledServices)
            while (colonSplitter.hasNext()) {
                val componentName = colonSplitter.next()
                if (componentName.equals(expectedServiceName, ignoreCase = true)) {
                    return true
                }
            }
            return _isServiceActive.value
        }

        fun performHome(): Boolean = instance?.performGlobalAction(GLOBAL_ACTION_HOME) ?: false
        fun performBack(): Boolean = instance?.performGlobalAction(GLOBAL_ACTION_BACK) ?: false
        fun performRecents(): Boolean = instance?.performGlobalAction(GLOBAL_ACTION_RECENTS) ?: false
        fun performNotifications(): Boolean = instance?.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) ?: false
        fun performQuickSettings(): Boolean = instance?.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS) ?: false

        fun performScreenshot(): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                instance?.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) ?: false
            } else false
        }

        fun scrollActiveScreen(forward: Boolean): Boolean {
            val root = instance?.rootInActiveWindow ?: return false
            val scrollable = findNodeBfs(root) { it.isScrollable } ?: return false
            val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            return scrollable.performAction(action)
        }

        fun readActiveScreenSummary(): String {
            val root = instance?.rootInActiveWindow ?: return "Screen padhne ke liye Accessibility enable karein."
            val labels = LinkedHashSet<String>()
            traverseBfs(root) { node ->
                if (!node.isVisibleToUser) return@traverseBfs
                val text = node.text?.toString()?.trim()
                val desc = node.contentDescription?.toString()?.trim()
                val chosen = text?.takeIf { it.length in 2..60 } ?: desc?.takeIf { it.length in 2..60 }
                if (chosen != null) {
                    labels.add(chosen)
                }
            }
            return if (labels.isEmpty()) {
                "Screen par abhi koi readable text nahi dikh raha."
            } else {
                "Screen par yeh options dikh rahe hain: " + labels.take(8).joinToString(", ")
            }
        }

        /**
         * Clicks ANY visible UI control matching text, contentDescription, hintText,
         * or ordinal shortcuts (__FIRST__, __SECOND__, __THIRD__).
         * Falls back to real Accessibility Gesture tap at node bounds if ACTION_CLICK is unsupported.
         */
        fun clickTextOnScreen(targetText: String): Boolean {
            val rootNode = instance?.rootInActiveWindow ?: return false
            val cleanTarget = targetText.trim()

            // Handle ordinal item taps ("first video", "pehla result", "second item")
            val ordinalIndex = when (cleanTarget) {
                "__FIRST__" -> 0
                "__SECOND__" -> 1
                "__THIRD__" -> 2
                else -> -1
            }
            if (ordinalIndex >= 0) {
                val contentItems = collectClickableContentItems(rootNode)
                val chosen = contentItems.getOrNull(ordinalIndex)
                if (chosen != null && clickOrGestureTap(chosen)) return true
            }

            // 1. Standard Android text search
            val directNodes = rootNode.findAccessibilityNodeInfosByText(cleanTarget)
            if (!directNodes.isNullOrEmpty()) {
                for (node in directNodes) {
                    if (node.isVisibleToUser && clickOrGestureTap(node)) return true
                }
            }

            // 2. Full BFS match across text, contentDescription, and hintText
            val matchedNode = findNodeBfs(rootNode) { node ->
                if (!node.isVisibleToUser) return@findNodeBfs false
                val text = node.text?.toString().orEmpty()
                val desc = node.contentDescription?.toString().orEmpty()
                val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString().orEmpty() else ""
                text.contains(cleanTarget, ignoreCase = true) ||
                    desc.contains(cleanTarget, ignoreCase = true) ||
                    hint.contains(cleanTarget, ignoreCase = true)
            }
            if (matchedNode != null && clickOrGestureTap(matchedNode)) return true

            // 3. Multi-word token match (e.g. "skip ad" matching "Skip Ads" or "Play Song")
            val tokens = cleanTarget.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }
            if (tokens.isNotEmpty()) {
                val fuzzyNode = findNodeBfs(rootNode) { node ->
                    if (!node.isVisibleToUser) return@findNodeBfs false
                    val combined = "${node.text ?: ""} ${node.contentDescription ?: ""}".lowercase()
                    tokens.all { token -> combined.contains(token) }
                }
                if (fuzzyNode != null && clickOrGestureTap(fuzzyNode)) return true
            }

            return false
        }

        private fun collectClickableContentItems(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
            val items = mutableListOf<AccessibilityNodeInfo>()
            traverseBfs(root) { node ->
                if (!node.isVisibleToUser || !node.isClickable || node.isEditable) return@traverseBfs
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                val label = "${node.text ?: ""} ${node.contentDescription ?: ""}".trim()
                val id = node.viewIdResourceName?.lowercase() ?: ""
                val looksLikeContentCard = (bounds.width() > 260 && bounds.height() > 110) ||
                    id.contains("video") ||
                    id.contains("result") ||
                    id.contains("track") ||
                    id.contains("item") ||
                    label.length > 10
                if (looksLikeContentCard && bounds.top > 180) {
                    items.add(node)
                }
            }
            return items
        }

        /**
         * Waits for an external app window to open, then triggers search & auto-play inside it.
         */
        fun scheduleSearchAndPlayInApp(expectedPackagePrefix: String?, query: String) {
            fun attempt(retriesLeft: Int) {
                val service = instance ?: return
                val root = service.rootInActiveWindow
                val pkg = root?.packageName?.toString().orEmpty()
                val isTargetReady = root != null &&
                    pkg != service.packageName &&
                    (expectedPackagePrefix == null || pkg.contains(expectedPackagePrefix, ignoreCase = true))

                if (isTargetReady && searchAndPlayInActiveApp(query)) {
                    return
                }
                if (retriesLeft > 0) {
                    mainHandler.postDelayed({ attempt(retriesLeft - 1) }, 750L)
                }
            }
            mainHandler.postDelayed({ attempt(retriesLeft = 4) }, 800L)
        }

        /**
         * Searches inside whichever app is currently open on screen (YouTube, Spotify, Chrome, etc.)
         * and attempts to submit & tap the first result to play.
         */
        fun searchAndPlayInActiveApp(query: String): Boolean {
            val service = instance ?: return false
            val root = service.rootInActiveWindow ?: return false

            val existingInput = findNodeBfs(root) { it.isVisibleToUser && it.isEditable }
            if (existingInput != null) {
                fillAndSubmitSearch(existingInput, query)
                return true
            }

            // Look for Search icon/button/bar in active app
            val searchButton = findNodeBfs(root) { node ->
                if (!node.isVisibleToUser) return@findNodeBfs false
                val desc = node.contentDescription?.toString()?.lowercase() ?: ""
                val text = node.text?.toString()?.lowercase() ?: ""
                val id = node.viewIdResourceName?.lowercase() ?: ""
                (desc.contains("search") || text.contains("search") || id.contains("search") || id.contains("url_bar")) &&
                    (node.isClickable || node.parent?.isClickable == true)
            }

            if (searchButton != null && clickOrGestureTap(searchButton)) {
                mainHandler.postDelayed({
                    val newRoot = instance?.rootInActiveWindow ?: return@postDelayed
                    val newInput = findNodeBfs(newRoot) { it.isVisibleToUser && it.isEditable }
                    if (newInput != null) {
                        fillAndSubmitSearch(newInput, query)
                    }
                }, 700L)
                return true
            }

            return false
        }

        private fun fillAndSubmitSearch(inputNode: AccessibilityNodeInfo, query: String) {
            inputNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query)
            }
            inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

            mainHandler.postDelayed({
                var submitted = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    submitted = inputNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                }
                if (!submitted) {
                    val root = instance?.rootInActiveWindow
                    val goBtn = root?.let { r ->
                        findNodeBfs(r) { node ->
                            val desc = node.contentDescription?.toString()?.lowercase() ?: ""
                            val text = node.text?.toString()?.lowercase() ?: ""
                            node.isVisibleToUser && node.isClickable && !node.isEditable &&
                                (desc == "search" || text == "search" || desc.contains("submit"))
                        }
                    }
                    if (goBtn != null) {
                        clickOrGestureTap(goBtn)
                    }
                }

                // After submitting search, tap first playable video/song/result
                mainHandler.postDelayed({
                    val root = instance?.rootInActiveWindow ?: return@postDelayed
                    val queryTokens = query.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }
                    val firstPlayable = findNodeBfs(root) { node ->
                        if (!node.isVisibleToUser || node.isEditable) return@findNodeBfs false
                        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
                        val text = node.text?.toString()?.lowercase() ?: ""
                        val id = node.viewIdResourceName?.lowercase() ?: ""
                        val clickable = node.isClickable || node.parent?.isClickable == true
                        clickable && (
                            queryTokens.any { desc.contains(it) || text.contains(it) } ||
                                id.contains("video") ||
                                id.contains("result") ||
                                id.contains("track") ||
                                id.contains("play")
                            )
                    } ?: collectClickableContentItems(root).firstOrNull()
                    firstPlayable?.let { clickOrGestureTap(it) }
                }, 1450L)
            }, 400L)
        }

        private fun clickOrGestureTap(node: AccessibilityNodeInfo): Boolean {
            if (clickNodeOrParent(node)) return true
            return tapNodeBoundsWithGesture(node)
        }

        private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
            if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            var parent = node.parent
            while (parent != null) {
                if (parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                parent = parent.parent
            }
            return false
        }

        private fun tapNodeBoundsWithGesture(node: AccessibilityNodeInfo): Boolean {
            val service = instance ?: return false
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (rect.width() <= 0 || rect.height() <= 0) return false

            val x = rect.centerX().toFloat().coerceAtLeast(1f)
            val y = rect.centerY().toFloat().coerceAtLeast(1f)
            val path = Path().apply { moveTo(x, y) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            return service.dispatchGesture(gesture, null, null)
        }

        private fun traverseBfs(
            root: AccessibilityNodeInfo,
            visitor: (AccessibilityNodeInfo) -> Unit
        ) {
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                visitor(current)
                for (i in 0 until current.childCount) {
                    current.getChild(i)?.let { queue.add(it) }
                }
            }
        }

        private fun findNodeBfs(
            root: AccessibilityNodeInfo,
            predicate: (AccessibilityNodeInfo) -> Boolean
        ): AccessibilityNodeInfo? {
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                if (predicate(current)) return current
                for (i in 0 until current.childCount) {
                    current.getChild(i)?.let { queue.add(it) }
                }
            }
            return null
        }
    }
}
