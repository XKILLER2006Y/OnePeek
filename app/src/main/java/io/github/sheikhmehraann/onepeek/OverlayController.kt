package io.github.sheikhmehraann.onepeek

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.TextView
import java.util.Collections
import java.util.WeakHashMap

internal object OverlayController {
    const val TAG = "OnePeek"
    const val GOOGLE_ONE_PACKAGE = "com.google.android.apps.subscriptions.red"
    private const val BUTTON_TAG = "onepeek.googleone.button"

    private val sessions = Collections.synchronizedMap(WeakHashMap<Activity, BillingSession>())

    private val outboundSkuKeys = setOf(
        "ITEM_ID_LIST",
        "SKU_SERIALIZED_DOCID_LIST",
    )

    private val inboundDetailsKeys = setOf(
        "DETAILS_LIST",
        "UNFETCHED_PRODUCT_LIST",
    )

    private val excludedPrefixes = listOf(
        "com.android.billingclient.",
    )

    private val excludedActivities = setOf(
        "com.android.play.core.common.PlayCoreDialogWrapperActivity",
        "com.google.android.apps.subscriptions.red.LauncherActivity",
        "com.google.android.apps.subscriptions.red.deeplink.DeepLink",
        "com.google.android.apps.subscriptions.red.deeplink.ExplicitDeepLink",
        "com.google.android.apps.subscriptions.red.sdk.GoogleOneSdkActivity",
        "com.google.android.apps.subscriptions.red.sdk.TransparentGoogleOneSdkActivity",
        "com.google.android.apps.subscriptions.red.update.ImmediateUpdateActivity",
        "com.google.android.apps.subscriptions.red.update.RecommendedUpdateActivity",
        "com.google.android.gms.common.api.GoogleApiActivity",
        "com.google.android.libraries.notifications.entrypoints.systemtray.SystemTrayActivity",
        "com.google.android.libraries.onegoogle.accountmanagement.AddAccountActivity",
        "com.google.android.libraries.surveys.internal.view.SurveyActivity",
        "com.google.apps.tiktok.account.ui.modalselector.SelectAccountActivity",
        "com.google.apps.tiktok.account.ui.onegoogle.expresssignin.selector.ExpressSignInActivity",
        "com.google.apps.tiktok.nav.gateway.AnimatedGatewayActivity",
        "com.google.apps.tiktok.nav.gateway.GatewayActivity",
    )

    fun onActivityResumed(activity: Activity) {
        if (!shouldAttach(activity)) return
        activity.runOnUiThread {
            try {
                installOrRefreshButton(activity)
                AccountHint.detectFromActivity(activity)
                if (AccountHint.observedAccount == null) {
                    activity.window?.decorView?.postDelayed(
                        {
                            if (!activity.isFinishing && !activity.isDestroyed) {
                                AccountHint.detectFromActivity(activity)
                            }
                        },
                        1200L,
                    )
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to install Offers button on ${activity.javaClass.name}", t)
            }
        }
    }

    fun onActivityDestroyed(activity: Activity) {
        try {
            sessions.remove(activity)?.close()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to close session for ${activity.javaClass.name}", t)
        }
    }

    fun onBundlePutStringArrayList(key: Any?, value: Any?) {
        if (key !is String || key !in outboundSkuKeys) return
        val added = SkuCatalog.recordObserved(value as? Collection<*>)
        if (added > 0) {
            Log.i(TAG, "Captured $added live outbound SKU(s) from Google One")
        }
    }

    fun onBundleGetStringArrayList(key: Any?, result: Any?) {
        if (key !is String || key !in inboundDetailsKeys) return
        val added = SkuCatalog.recordObservedDetailsJson(result as? Collection<*>)
        if (added > 0) {
            Log.i(TAG, "Captured $added live inbound SKU(s) from Play Billing response")
        }
    }

    fun onBundlePutString(bundle: Any?, key: Any?, value: Any?) {
        AccountHint.onBundlePutString(
            bundle as? Bundle,
            key as? String,
            value as? String,
        )
    }

    fun onHostPurchaseConstructed(purchase: Any?) {
        if (purchase == null) return
        val rawJson = runCatching {
            var found: String? = null
            for (field in purchase.javaClass.declaredFields) {
                val typeName = field.type.name
                if (typeName == "org.json.JSONObject" || field.type == String::class.java) {
                    field.isAccessible = true
                    val text = field.get(purchase)?.toString()
                    if (!text.isNullOrBlank() && text.startsWith("{") && "\"purchaseToken\"" in text) {
                        found = text
                        break
                    }
                }
            }
            found
        }.getOrNull() ?: return
        if (SubscriptionPolicy.recordHarvestedJson(rawJson)) {
            Log.i(TAG, "Captured active Google One purchase record from host billing callback")
        }
    }

    internal fun shouldAttachClassName(className: String): Boolean {
        if (excludedPrefixes.any { className.startsWith(it) }) return false
        return className !in excludedActivities
    }

    private fun shouldAttach(activity: Activity): Boolean = shouldAttachClassName(activity.javaClass.name)

    private fun installOrRefreshButton(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val decor = activity.window?.decorView as? FrameLayout ?: return
        val existing = decor.findViewWithTag<View>(BUTTON_TAG)
        if (existing != null) {
            existing.visibility = View.VISIBLE
            existing.bringToFront()
            return
        }

        val density = activity.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density + 0.5f).toInt()

        val button = TextView(activity).apply {
            tag = BUTTON_TAG
            text = ModuleResources.text(activity, R.string.button_inspect)
            contentDescription = ModuleResources.text(activity, R.string.button_inspect_desc)
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setPadding(dp(16), dp(10), dp(16), dp(10))
            elevation = dp(10).toFloat()
            translationZ = dp(6).toFloat()
            background = GradientDrawable().apply {
                setColor(Color.rgb(29, 78, 216))
                cornerRadius = dp(24).toFloat()
            }
            setOnClickListener {
                if (activity.isFinishing || activity.isDestroyed) return@setOnClickListener
                sessionFor(activity).showMenu()
            }
            setOnLongClickListener {
                if (activity.isFinishing || activity.isDestroyed) return@setOnLongClickListener true
                sessionFor(activity).showDiagnostics()
                true
            }
        }

        val baseBottom = dp(88)
        val layout = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.END or Gravity.BOTTOM,
        ).apply {
            marginEnd = dp(18)
            bottomMargin = baseBottom + bottomSystemInset(decor)
        }

        button.setOnApplyWindowInsetsListener { view, insets ->
            val lp = view.layoutParams as? FrameLayout.LayoutParams
            if (lp != null) {
                val insetBottom = extractBottomInset(insets)
                val desired = baseBottom + insetBottom
                if (lp.bottomMargin != desired) {
                    lp.bottomMargin = desired
                    view.layoutParams = lp
                }
            }
            insets
        }

        decor.addView(button, layout)
        button.bringToFront()
        button.requestApplyInsets()
        HookDiagnostics.recordActivityAttached(activity.javaClass.name)
    }

    private fun sessionFor(activity: Activity): BillingSession = synchronized(sessions) {
        sessions.getOrPut(activity) { BillingSession(activity) }
    }

    private fun bottomSystemInset(view: View): Int = view.rootWindowInsets?.let(::extractBottomInset) ?: 0

    private fun extractBottomInset(insets: WindowInsets): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        insets.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout()).bottom
    } else {
        @Suppress("DEPRECATION")
        insets.systemWindowInsetBottom
    }
}
