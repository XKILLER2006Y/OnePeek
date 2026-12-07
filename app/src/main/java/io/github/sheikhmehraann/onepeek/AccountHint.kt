package io.github.sheikhmehraann.onepeek

import android.accounts.AccountManager
import android.content.Context
import android.os.Bundle
import android.util.Log

internal object AccountHint {
    private const val TAG = "OnePeek"
    private const val PREFS_NAME = "onepeek_account"
    private const val PREF_SELECTED = "selected_account"
    private const val GOOGLE_ACCOUNT_TYPE = "com.google"

    const val KEY_LIBRARY_VERSION = "playBillingLibraryVersion"
    const val KEY_ACCOUNT_NAME = "accountName"
    const val MODULE_BILLING_LIBRARY_VERSION = "9.1.0"
    const val MODE_PLAY_DEFAULT = "__play_default__"

    @Volatile
    private var observed: String? = null

    @Volatile
    private var selected: String? = null

    @Volatile
    private var playDefaultMode: Boolean = false

    @Volatile
    private var autoInjectionSuppressed: Boolean = false

    @Volatile
    private var lastInjected: String? = null

    @Volatile
    private var missingAccountLogged = false

    private val injecting = ThreadLocal<Boolean>()

    val selectedAccount: String?
        get() = selected

    val observedAccount: String?
        get() = observed

    val isPlayDefaultMode: Boolean
        get() = playDefaultMode

    val isAutoInjectionSuppressed: Boolean
        get() = autoInjectionSuppressed

    val lastInjectedAccount: String?
        get() = lastInjected

    val effectiveAccount: String?
        get() = if (playDefaultMode) null else (selected ?: observed)

    fun setAutoInjectionSuppressed(suppressed: Boolean) {
        autoInjectionSuppressed = suppressed
    }

    internal fun resolveInjectionAccount(): String? = when {
        playDefaultMode -> null
        selected != null -> selected
        autoInjectionSuppressed -> null
        else -> observed
    }

    fun load(context: Context) {
        val raw = preferences(context).getString(PREF_SELECTED, null)
        if (raw == MODE_PLAY_DEFAULT) {
            playDefaultMode = true
            selected = null
        } else {
            playDefaultMode = false
            selected = sanitizeAccount(raw)
        }
    }

    fun select(context: Context, account: String?) {
        val editor = preferences(context).edit()
        if (account == MODE_PLAY_DEFAULT) {
            playDefaultMode = true
            selected = null
            lastInjected = null
            editor.putString(PREF_SELECTED, MODE_PLAY_DEFAULT)
            editor.apply()
            Log.i(TAG, "Account selection changed: Play Store default (no override)")
            return
        }
        val cleaned = sanitizeAccount(account)
        playDefaultMode = false
        selected = cleaned
        if (cleaned == null) {
            editor.remove(PREF_SELECTED)
        } else {
            editor.putString(PREF_SELECTED, cleaned)
        }
        editor.apply()
        Log.i(TAG, "Account selection changed: ${cleaned?.let(::mask) ?: "auto"}")
    }

    fun googleAccounts(context: Context): List<String> = try {
        AccountManager.get(context)
            .getAccountsByType(GOOGLE_ACCOUNT_TYPE)
            .mapNotNull { sanitizeAccount(it.name) }
            .distinct()
            .sorted()
    } catch (t: Throwable) {
        Log.w(TAG, "Unable to list Google accounts", t)
        emptyList()
    }

    fun onBundlePutString(bundle: Bundle?, key: String?, value: String?) {
        if (key == null) return
        if (key == KEY_ACCOUNT_NAME) {
            if (recordObserved(value)) {
                observed?.let { Log.i(TAG, "Observed Google One billing account: ${mask(it)}") }
            }
        } else if (isModuleBillingVersionWrite(key, value) && bundle != null) {
            inject(bundle)
        }
    }

    internal fun isModuleBillingVersionWrite(key: String?, value: String?): Boolean = key == KEY_LIBRARY_VERSION && value == MODULE_BILLING_LIBRARY_VERSION

    internal fun recordObserved(value: String?): Boolean {
        if (injecting.get() == true) return false
        val cleaned = sanitizeAccount(value) ?: return false
        if (cleaned == observed) return false
        observed = cleaned
        missingAccountLogged = false
        return true
    }

    internal fun sanitizeAccount(raw: String?): String? {
        val trimmed = raw?.trim() ?: return null
        val at = trimmed.indexOf('@')
        if (at <= 0 || at == trimmed.lastIndex || trimmed.any(Char::isWhitespace)) return null
        return trimmed
    }

    internal fun mask(account: String): String {
        val at = account.indexOf('@')
        if (at <= 0) return "***"
        return account.first() + "***" + account.substring(at)
    }

    private fun inject(bundle: Bundle) {
        if (bundle.containsKey(KEY_ACCOUNT_NAME)) return
        if (playDefaultMode) {
            lastInjected = null
            return
        }
        val account = resolveInjectionAccount()
        if (account == null) {
            lastInjected = null
            if (!missingAccountLogged && !autoInjectionSuppressed) {
                missingAccountLogged = true
                Log.w(TAG, "No Google One account observed yet; Play Store will choose default account")
            }
            return
        }
        injecting.set(true)
        try {
            bundle.putString(KEY_ACCOUNT_NAME, account)
            lastInjected = account
        } finally {
            injecting.remove()
        }
        Log.d(TAG, "Attached account to Play Billing request: ${mask(account)}")
    }

    private fun preferences(context: Context) = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    internal fun resetForTest() {
        observed = null
        selected = null
        playDefaultMode = false
        autoInjectionSuppressed = false
        lastInjected = null
        missingAccountLogged = false
        injecting.remove()
    }

    internal fun setSelectedForTest(account: String?) {
        if (account == MODE_PLAY_DEFAULT) {
            playDefaultMode = true
            selected = null
        } else {
            playDefaultMode = false
            selected = sanitizeAccount(account)
        }
    }
}
