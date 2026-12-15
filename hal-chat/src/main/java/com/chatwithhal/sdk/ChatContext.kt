package com.chatwithhal.sdk

import android.content.Context
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import org.json.JSONObject
import java.util.Locale
import java.util.TimeZone

internal object ChatContext {
    private var screen: String? = null
    private var attributes = emptyMap<String, Any>()

    @Synchronized fun screen(value: String?) {
        screen = value?.takeIf { it.length <= 128 }
    }

    @Synchronized fun attributes(values: Map<String, *>) {
        val safe = mutableMapOf<String, Any>()
        for ((key, value) in values) {
            if (!key.matches(Regex("[a-zA-Z][a-zA-Z0-9_-]{0,39}"))) continue
            if (value is Boolean || value is String && value.length <= 128 ||
                value is Number && value.toDouble().isFinite()) safe[key] = value
            if (safe.size == 20) break
        }
        attributes = if (JSONObject(safe).toString().toByteArray().size <= 4096) safe else emptyMap()
    }

    @Synchronized fun clear() {
        screen = null
        attributes = emptyMap()
    }

    @Synchronized fun explicit(): JSONObject = JSONObject().apply {
        put("currentScreen", screen)
        if (attributes.isNotEmpty()) put("customAttributes", JSONObject(attributes))
    }

    @Suppress("DEPRECATION")
    fun collect(context: Context): JSONObject = explicit().apply {
        val resources = context.resources
        val metrics = resources.displayMetrics
        put("platform", "android")
        put("isWebView", true)
        put("osVersion", Build.VERSION.RELEASE)
        put("deviceModel", Build.MODEL)
        put("sdkVersion", BuildConfig.HAL_VERSION)
        put("bundleId", context.packageName)
        put("locale", Locale.getDefault().toLanguageTag())
        put("timezone", TimeZone.getDefault().id)
        put("screenWidth", metrics.widthPixels)
        put("screenHeight", metrics.heightPixels)
        put("screenScale", metrics.density.toDouble())
        put("darkMode", (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES)
        runCatching {
            val manager = context.packageManager
            put("appName", manager.getApplicationLabel(context.applicationInfo).toString())
            val info = manager.getPackageInfo(context.packageName, 0)
            put("appVersion", info.versionName)
            put("appBuild", if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toString() else info.versionCode.toString())
        }
        // Only use access the host already has. Never request network permissions.
        runCatching {
            if (context.checkSelfPermission(android.Manifest.permission.ACCESS_NETWORK_STATE) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED) return@runCatching
            val manager = context.getSystemService(ConnectivityManager::class.java)
            val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return@runCatching
            put("networkType", when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
                else -> "other"
            })
        }
    }
}
