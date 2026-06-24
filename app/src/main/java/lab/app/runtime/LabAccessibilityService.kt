package lab.app.runtime

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

class LabAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        activeService = this
    }

    override fun onDestroy() {
        if (activeService === this) {
            activeService = null
        }
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    companion object {
        @Volatile
        private var activeService: LabAccessibilityService? = null

        internal fun isReady(): Boolean = activeService != null
    }
}
