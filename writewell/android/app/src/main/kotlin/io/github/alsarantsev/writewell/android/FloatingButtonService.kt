package io.github.alsarantsev.writewell.android

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import android.widget.Toast
import java.util.UUID

/**
 * Optional helper for apps whose selection menu has no "Check writing" item.
 *
 * When the user selects text inside an editable field, a small round button appears next to
 * the selection. Tapping it opens the WriteWell sheet with the selected text; "Replace" writes
 * the result back into the field. The service only looks at the focused text field's
 * selection, and reads the text only when the button is tapped.
 */
class FloatingButtonService : AccessibilityService() {

    private data class Target(val node: AccessibilityNodeInfo, val fullText: String, val start: Int, val end: Int)

    private val handler = Handler(Looper.getMainLooper())
    private var bubble: View? = null
    private var target: Target? = null
    private val hideRunnable = Runnable { hideBubble() }

    override fun onServiceConnected() {
        SelectionBridge.service = this
    }

    override fun onDestroy() {
        hideBubble()
        if (SelectionBridge.service === this) SelectionBridge.service = null
        super.onDestroy()
    }

    override fun onInterrupt() = hideBubble()

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName == packageName) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> onSelectionChanged(event)
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> hideBubble()
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> if (event.source?.isEditable != true) hideBubble()
        }
    }

    private fun onSelectionChanged(event: AccessibilityEvent) {
        val node = event.source ?: return hideBubble()
        if (!node.isEditable || node.isPassword) return hideBubble()
        val text = node.text?.toString() ?: return hideBubble()
        val start = minOf(node.textSelectionStart, node.textSelectionEnd)
        val end = maxOf(node.textSelectionStart, node.textSelectionEnd)
        if (start < 0 || end > text.length || end - start < MIN_SELECTION || text.substring(start, end).isBlank()) {
            return hideBubble()
        }
        target = Target(node, text, start, end)
        showBubble(anchorFor(node, end))
    }

    /** Screen position just below the end of the selection (falls back to the field's corner). */
    private fun anchorFor(node: AccessibilityNodeInfo, end: Int): Pair<Int, Int> {
        val size = dp(BUTTON_DP)
        runCatching {
            if (AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY in node.availableExtraData) {
                val args = Bundle().apply {
                    putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX, end - 1)
                    putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, 1)
                }
                if (node.refreshWithExtraData(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY, args)) {
                    @Suppress("DEPRECATION")
                    val rects = node.extras.getParcelableArray(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY)
                    (rects?.firstOrNull() as? RectF)?.let { r -> return r.right.toInt() - size / 2 to r.bottom.toInt() + dp(6) }
                }
            }
        }
        val bounds = Rect().also(node::getBoundsInScreen)
        return (bounds.right - size - dp(8)) to (bounds.bottom - size - dp(8)).coerceAtLeast(bounds.top)
    }

    private fun showBubble(at: Pair<Int, Int>) {
        handler.removeCallbacks(hideRunnable)
        val wm = getSystemService(WindowManager::class.java) ?: return
        val metrics = resources.displayMetrics
        val size = dp(BUTTON_DP)
        val params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = at.first.coerceIn(0, metrics.widthPixels - size)
            y = at.second.coerceIn(0, metrics.heightPixels - size)
        }
        val view = bubble
        if (view == null) {
            val button = TextView(this).apply {
                text = "✓"
                textSize = 20f
                setTextColor(0xFFFFFFFF.toInt())
                gravity = Gravity.CENTER
                contentDescription = "Check selected text with WriteWell"
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(getColor(R.color.brand))
                }
                elevation = dp(6).toFloat()
                setOnClickListener { openSheet() }
            }
            runCatching { wm.addView(button, params) }.onSuccess { bubble = button }
        } else {
            runCatching { wm.updateViewLayout(view, params) }
        }
        handler.postDelayed(hideRunnable, AUTO_HIDE_MS)
    }

    private fun hideBubble() {
        handler.removeCallbacks(hideRunnable)
        val view = bubble ?: return
        bubble = null
        runCatching { getSystemService(WindowManager::class.java)?.removeView(view) }
    }

    private fun openSheet() {
        val t = target ?: return hideBubble()
        hideBubble()
        val id = UUID.randomUUID().toString()
        SelectionBridge.pending[id] = PendingReplacement(t.node, t.fullText, t.start, t.end)
        startActivity(
            Intent(this, ProcessTextActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_HISTORY)
                .putExtra(ProcessTextActivity.EXTRA_REQUEST_ID, id)
                .putExtra(ProcessTextActivity.EXTRA_TEXT, t.fullText.substring(t.start, t.end)),
        )
    }

    /** Writes [replacement] over the original selection, if the field still holds the same text. */
    fun applyReplacement(p: PendingReplacement, replacement: String): Boolean {
        val node = p.node
        if (!node.refresh()) return false
        val current = node.text?.toString() ?: return false
        if (current != p.fullText) return false
        val updated = current.substring(0, p.start) + replacement + current.substring(p.end)
        val ok = node.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updated) },
        )
        if (ok) {
            val caret = p.start + replacement.length
            node.performAction(
                AccessibilityNodeInfo.ACTION_SET_SELECTION,
                Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, caret)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, caret)
                },
            )
        }
        return ok
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val BUTTON_DP = 44
        private const val MIN_SELECTION = 2
        private const val AUTO_HIDE_MS = 8_000L

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val me = ComponentName(context, FloatingButtonService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        /** Android 13+ blocks accessibility for apps installed outside an app store until allowed in App info. */
        val mayNeedRestrictedSettings: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    }
}

class PendingReplacement(val node: AccessibilityNodeInfo, val fullText: String, val start: Int, val end: Int)

/** Hands the corrected text from the sheet back to the floating-button service (same process). */
object SelectionBridge {
    @Volatile
    var service: FloatingButtonService? = null
    val pending = java.util.concurrent.ConcurrentHashMap<String, PendingReplacement>()

    fun complete(requestId: String, text: String, context: Context) {
        val p = pending.remove(requestId)
        val svc = service
        val appContext = context.applicationContext
        if (p == null || svc == null) {
            appContext.copyToClipboard(text)
            return
        }
        // Give the original app a moment to regain focus before editing its field.
        Handler(Looper.getMainLooper()).postDelayed({
            if (!svc.applyReplacement(p, text)) {
                appContext.copyToClipboard(text)
                Toast.makeText(appContext, "Couldn't replace the text automatically. The corrected text was copied. Paste it in.", Toast.LENGTH_LONG).show()
            }
        }, 350)
    }
}
