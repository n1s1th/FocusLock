package com.focuslock.app.service

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.telephony.TelephonyManager
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.focuslock.app.FocusLockApp
import com.focuslock.app.ui.screens.lock.LockScreenActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Locale

class FocusAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(Dispatchers.IO)
    private var lastInspectionTime = 0L
    private var lastBlockedPackage: String? = null

    // Cache for app configuration to prevent constant database I/O on accessibility events
    private var reelBlockConfigCache: Map<String, com.focuslock.app.data.database.entities.ReelBlockAppEntity> = emptyMap()
    private var lastFeatureInspectionTime: Long = 0L
    private var lastFeatureBlockTime: Long = 0L

    // Essential system packages that must never be blocked (emergency calls, input methods, system UI/permissions)
    private val systemEssentialPackages = setOf(
        "android",
        "com.android.phone",
        "com.google.android.dialer",
        "com.android.dialer",
        "com.android.server.telecom",
        "com.android.incallui",
        "com.samsung.android.incallui",
        "com.samsung.android.dialer",
        "com.miui.incallui",
        "com.coloros.incallui",
        "com.coloros.telephony",
        "com.vivo.incallui",
        "com.oneplus.dialer",
        "com.oppo.dialer",
        "com.transsion.incallui",
        "com.huawei.android.incallui",
        "com.google.android.inputmethod.latin",
        "com.android.inputmethod.latin",
        "com.samsung.android.honeyboard",
        "com.google.android.deskclock",
        "com.android.deskclock",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.documentsui",
        "com.google.android.documentsui",
        "com.google.android.settings.intelligence",
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.keyguard",
        "com.samsung.android.app.aodservice",
        "com.miui.aod",
        "com.oplus.aod",
        "com.vivo.upslide",
        "com.google.android.ambientindication",
        // System Contacts packages
        "com.google.android.contacts",
        "com.android.contacts",
        "com.samsung.android.app.contacts",
        "com.samsung.android.contacts",
        "com.sonyericsson.android.socialphonebook",
        "com.oneplus.contacts",
        // System Document / PDF viewers
        "com.google.android.apps.docs",
        "com.google.android.apps.viewer",
        "com.adobe.reader",
        "com.sec.android.app.myfiles",
        "com.samsung.android.app.notes"
    )

    private fun isPhoneCallPackage(packageName: String): Boolean {
        val lower = packageName.lowercase(Locale.ROOT)
        return lower.contains("incallui") ||
                lower.contains("telecom") ||
                lower.contains("telephony") ||
                (lower.contains("dialer") && !lower.contains("game")) ||
                lower.contains("calling") ||
                lower.contains("contacts")
    }

    private fun isPdfOrDocViewerPackage(packageName: String): Boolean {
        val lower = packageName.lowercase(Locale.ROOT)
        if (lower.contains("pdf") || lower.contains("reader") || lower.contains("viewer")) {
            return true
        }
        return isIntentResolvableByPackage(packageName, "application/pdf")
    }

    private fun isIntentResolvableByPackage(packageName: String, mimeType: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(android.net.Uri.parse("content://dummy/file.pdf"), mimeType)
            }
            val matches = packageManager.queryIntentActivities(intent, 0)
            matches.any { it.activityInfo?.packageName == packageName }
        } catch (e: Exception) {
            false
        }
    }

    private fun isClockPackage(packageName: String): Boolean {
        val lower = packageName.lowercase(Locale.ROOT)
        return lower.contains("deskclock") ||
                lower.contains("alarmclock") ||
                lower.contains("clockpackage") ||
                lower == "com.google.android.deskclock" ||
                lower == "com.android.deskclock" ||
                lower.contains("com.vivo.clock") ||
                lower.contains("com.xiaomi.clock")
    }

    private fun isSpotifyPackage(packageName: String): Boolean {
        val lower = packageName.lowercase(Locale.ROOT)
        return lower == "com.spotify.music" || lower == "com.spotify.lite"
    }

    private fun isPhoneCallActiveOrRinging(): Boolean {
        return try {
            val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            @Suppress("DEPRECATION")
            val state = tm?.callState ?: TelephonyManager.CALL_STATE_IDLE
            state == TelephonyManager.CALL_STATE_RINGING || state == TelephonyManager.CALL_STATE_OFFHOOK
        } catch (e: Exception) {
            false
        }
    }

    companion object {
        @Volatile
        var instance: FocusAccessibilityService? = null
            private set

        var isServiceRunning: Boolean = false
            private set

        @Volatile
        var allowedPackagesCache: Set<String> = emptySet()
            private set

        @Volatile
        var lastAllowedLaunchTime: Long = 0L
            private set

        @Volatile
        var currentlyLaunchingPackage: String? = null
            private set

        fun updateAllowedPackages(packages: Set<String>) {
            allowedPackagesCache = packages
            Log.d("FocusA11y", "Updated allowedPackagesCache: ${packages.size} items: $packages")
        }

        fun notifyAppLaunching(packageName: String) {
            currentlyLaunchingPackage = packageName
            lastAllowedLaunchTime = SystemClock.uptimeMillis()
            Log.d("FocusA11y", "App launching initiated for: $packageName at $lastAllowedLaunchTime")
        }

        @Volatile
        var lastScreenOffTime: Long = 0L
            private set

        fun turnScreenOff(): Boolean {
            val service = instance
            if (service != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                lastScreenOffTime = SystemClock.uptimeMillis()
                Log.i("FocusA11y", "Calling performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) at $lastScreenOffTime")
                return service.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            }
            Log.w("FocusA11y", "Cannot turn screen off: instance=$service, sdk=${Build.VERSION.SDK_INT}")
            return false
        }
    }

    private var defaultLauncherPackage: String? = null

    private fun isLauncherPackage(packageName: String): Boolean {
        if (defaultLauncherPackage == null) {
            try {
                val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                defaultLauncherPackage = packageManager.resolveActivity(homeIntent, 0)?.activityInfo?.packageName
            } catch (e: Exception) {
                // Ignore
            }
        }
        return defaultLauncherPackage == packageName ||
                packageName == "com.google.android.apps.nexuslauncher" ||
                packageName == "com.android.launcher3" ||
                packageName == "com.sec.android.app.launcher" ||
                packageName.contains("launcher", ignoreCase = true)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        isServiceRunning = true
        refreshAllowedPackages()

        serviceScope.launch {
            val app = FocusLockApp.instance
            app.database.reelBlockAppDao().getAllReelBlockApps().collect { apps ->
                reelBlockConfigCache = apps.associateBy { it.packageName }
                Log.d("FocusA11y", "Loaded ${apps.size} ReelBlock configurations into cache.")
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance == this) {
            instance = null
        }
        isServiceRunning = false
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance == this) {
            instance = null
        }
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val app = FocusLockApp.instance
        val eventType = event.eventType
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED &&
            eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            return
        }

        val packageName = event.packageName?.toString() ?: return

        if (!app.preferences.isSessionActive()) {
            // Standalone 24/7 Feature Blocker (Reels, Shorts, Stories, etc.)
            enforceFeatureBlocker(packageName)
            return
        }

        val className = event.className?.toString() ?: ""

        // 0. If display was turned off within last 2.5s, ignore lock transitions
        if (SystemClock.uptimeMillis() - lastScreenOffTime < 2500L) {
            return
        }

        // 1. If screen is OFF or sleeping (not interactive), NEVER redirect or wake up screen!
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (powerManager?.isInteractive == false) {
            return
        }

        // 2. Never intercept, block, or redirect when a phone call is incoming/ringing or active
        if (isPhoneCallActiveOrRinging() || isPhoneCallPackage(packageName)) {
            Log.d("FocusA11y", "Allowing active/ringing phone call interaction: $packageName ($className)")
            return
        }

        // 3. Never intercept OS Lock Screen, Keyguard, or AOD components
        val lowerPkg = packageName.lowercase(Locale.ROOT)
        val lowerClass = className.lowercase(Locale.ROOT)
        if (lowerPkg.contains("keyguard") ||
            lowerPkg.contains("aod") ||
            lowerPkg.contains("ambientindication") ||
            lowerPkg.contains("lockscreen") ||
            lowerClass.contains("keyguard") ||
            lowerClass.contains("aod")) {
            return
        }

        // Check for SystemUI shade or recents suppression
        if (packageName == "com.android.systemui") {
            handleSystemUiInteractions(className, app)
            return
        }

        // If package is FocusLock itself, allow
        if (packageName == applicationContext.packageName) {
            return
        }

        // Check if package is system essential (Emergency phone, dialer, keyboards, alarms)
        if (systemEssentialPackages.contains(packageName)) {
            return
        }

        // If an allowed app is currently launching, ignore launcher transition events (2.5s window)
        val timeSinceLaunch = SystemClock.uptimeMillis() - lastAllowedLaunchTime
        if (timeSinceLaunch < 2500L) {
            if (packageName == currentlyLaunchingPackage || isLauncherPackage(packageName)) {
                Log.d("FocusA11y", "Allowing transition window event: $packageName (launching: $currentlyLaunchingPackage)")
                return
            }
        }

        // Rate limit inspections slightly to avoid CPU spikes
        val now = SystemClock.uptimeMillis()
        if (now - lastInspectionTime < 150 && packageName == lastBlockedPackage) {
            return
        }

        // Stricter rate limit for content change events
        if (eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && (now - lastInspectionTime < 500)) {
            return
        }
        lastInspectionTime = now

        // Check against active bag whitelist
        if (!isPackageAllowed(packageName)) {
            lastBlockedPackage = packageName
            Log.d("FocusA11y", "Distraction detected: $packageName - Enforcing Focus Lock")
            app.preferences.incrementDistractionsBlocked()
            redirectToLockOverlay()
            return
        }

        // Feature Blocker (Reels, Stories, etc.) for allowed apps
        enforceFeatureBlocker(packageName)
    }

    private fun enforceFeatureBlocker(packageName: String) {
        val appConfig = reelBlockConfigCache[packageName] ?: return
        if (!appConfig.blockReels && !appConfig.blockStories && !appConfig.blockMarketplace && !appConfig.blockGaming) {
            return
        }

        val now = SystemClock.uptimeMillis()
        if (now - lastFeatureBlockTime < 800L) return
        if (now - lastFeatureInspectionTime < 350L) return
        lastFeatureInspectionTime = now

        // Full-app short-form blockers (TikTok)
        if (appConfig.blockReels && (packageName == "com.zhiliaoapp.musically" || packageName == "com.ss.android.ugc.trill")) {
            lastFeatureBlockTime = now
            Log.d("FocusA11y", "Blocked short-form app: $packageName")
            performGlobalAction(GLOBAL_ACTION_HOME)
            return
        }

        val rootNode = rootInActiveWindow ?: return
        try {
            if (detectBlockedFeaturesInNode(rootNode, packageName, appConfig)) {
                lastFeatureBlockTime = now
                Log.d("FocusA11y", "Blocked feature detected in: $packageName - navigating back")
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
        } finally {
            rootNode.recycle()
        }
    }

    private fun detectBlockedFeaturesInNode(
        node: AccessibilityNodeInfo?,
        packageName: String,
        appConfig: com.focuslock.app.data.database.entities.ReelBlockAppEntity
    ): Boolean {
        if (node == null) return false

        val viewId = node.viewIdResourceName ?: ""
        val contentDesc = node.contentDescription?.toString() ?: ""

        if (appConfig.blockReels) {
            when (packageName) {
                "com.instagram.android" -> {
                    if (viewId == "com.instagram.android:id/clips_video_container" ||
                        viewId == "com.instagram.android:id/reels_viewer_root" ||
                        viewId == "com.instagram.android:id/clips_viewer_view_pager" ||
                        (node.isSelected && contentDesc.equals("Reels", ignoreCase = true))) {
                        return true
                    }
                }
                "com.google.android.youtube" -> {
                    if (viewId == "com.google.android.youtube:id/reel_player_view" ||
                        viewId == "com.google.android.youtube:id/reel_recycler" ||
                        viewId == "com.google.android.youtube:id/reel_watch_fragment_root" ||
                        viewId == "com.google.android.youtube:id/shorts_player_view" ||
                        (node.isSelected && contentDesc.equals("Shorts", ignoreCase = true))) {
                        return true
                    }
                }
                "com.facebook.katana" -> {
                    if (viewId.contains("reels_viewer", ignoreCase = true) ||
                        viewId.contains("fb_shorts", ignoreCase = true) ||
                        (node.isSelected && contentDesc.equals("Reels", ignoreCase = true))) {
                        return true
                    }
                }
            }
        }

        if (appConfig.blockStories && packageName == "com.instagram.android") {
            if (viewId == "com.instagram.android:id/reel_viewer_root" ||
                viewId == "com.instagram.android:id/story_viewer_container") {
                return true
            }
        }

        if (appConfig.blockMarketplace && packageName == "com.facebook.katana") {
            if (node.isSelected && contentDesc.contains("Marketplace", ignoreCase = true)) {
                return true
            }
        }

        if (appConfig.blockGaming && packageName == "com.facebook.katana") {
            if (node.isSelected && contentDesc.contains("Gaming", ignoreCase = true)) {
                return true
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (detectBlockedFeaturesInNode(child, packageName, appConfig)) {
                child?.recycle()
                return true
            }
            child?.recycle()
        }

        return false
    }

    override fun onInterrupt() {
        Log.w("FocusA11y", "Accessibility Service interrupted")
    }

    private fun handleSystemUiInteractions(className: String, app: FocusLockApp) {
        // If a call is ringing or active, do not dismiss notification shade or go home
        if (isPhoneCallActiveOrRinging()) {
            Log.d("FocusA11y", "Phone call active/ringing; bypassing SystemUI dismissal")
            return
        }

        val lowerClass = className.lowercase(Locale.ROOT)

        // Block multitasking / recents switcher
        if (app.preferences.isBlockRecentsEnabled()) {
            val isRecents = lowerClass.contains("recent") ||
                    lowerClass.contains("overview") ||
                    lowerClass.contains("taskview") ||
                    lowerClass.contains("splitscreen") ||
                    lowerClass.contains("multiwindow")

            if (isRecents) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                redirectToLockOverlay()
                return
            }
        }

        // Block notification shade pull-downs
        if (app.preferences.isBlockShadeEnabled()) {
            val isShade = lowerClass.contains("notification") ||
                    lowerClass.contains("shade") ||
                    lowerClass.contains("quicksettings") ||
                    lowerClass.contains("panel")

            if (isShade) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                } else {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
            }
        }
    }

    private fun isPackageAllowed(packageName: String): Boolean {
        // 0. Phone calls and dialer UI
        if (isPhoneCallActiveOrRinging() || isPhoneCallPackage(packageName)) return true

        // 1. Clock and Spotify access from lock screen
        if (isClockPackage(packageName) || isSpotifyPackage(packageName)) return true

        // 2. Essential system apps and document/PDF viewers
        if (systemEssentialPackages.contains(packageName) || isPdfOrDocViewerPackage(packageName)) return true

        // 2. Currently launching allowed app within 3 seconds
        if (packageName == currentlyLaunchingPackage && (SystemClock.uptimeMillis() - lastAllowedLaunchTime < 3000L)) {
            return true
        }

        // 3. Fast in-memory cache
        if (allowedPackagesCache.contains(packageName)) return true

        // 4. Live SharedPreferences check
        val activeAllowed = FocusLockApp.instance.preferences.getActiveAllowedPackages()
        if (activeAllowed.contains(packageName)) {
            allowedPackagesCache = activeAllowed
            return true
        }

        // 5. Fallback refresh from database
        val activeBagId = FocusLockApp.instance.preferences.getActiveBagId()
        if (activeAllowed.isEmpty() && activeBagId > 0) {
            refreshAllowedPackages()
        }

        return false
    }

    fun refreshAllowedPackages() {
        serviceScope.launch {
            val app = FocusLockApp.instance
            val activeBagId = app.preferences.getActiveBagId()
            val bag = app.database.bagDao().getBagById(activeBagId)
            val bagPackages = (bag?.allowedPackages ?: emptyList()).filter { it.isNotBlank() }.toSet()
            app.preferences.setActiveAllowedPackages(bagPackages)
            allowedPackagesCache = bagPackages
            Log.d("FocusA11y", "Refreshed allowed packages for bag $activeBagId: $bagPackages")
        }
    }

    private fun redirectToLockOverlay() {
        val lockIntent = Intent(this, LockScreenActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        startActivity(lockIntent)
    }
}
