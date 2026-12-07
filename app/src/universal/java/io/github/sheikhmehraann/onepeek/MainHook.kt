package io.github.sheikhmehraann.onepeek

import android.app.Activity
import android.os.BaseBundle
import android.os.Bundle
import android.util.Log
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

class MainHook :
    IXposedHookZygoteInit,
    IXposedHookLoadPackage {
    private val installed = AtomicBoolean(false)

    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam) {
        ModuleResources.initPath(startupParam.modulePath)
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != OverlayController.GOOGLE_ONE_PACKAGE) return
        if (lpparam.processName != OverlayController.GOOGLE_ONE_PACKAGE) return
        if (!installed.compareAndSet(false, true)) return

        val xposedVersion = runCatching { XposedBridge.getXposedVersion() }.getOrDefault(-1)
        HookDiagnostics.setRuntime(BuildConfig.XPOSED_FLAVOR, "XposedBridge API $xposedVersion")
        Log.i(OverlayController.TAG, "Loaded universal hook on XposedBridge API $xposedVersion")

        installHook("onepeek.activity.resume", { Activity::class.java.getDeclaredMethod("onResume") }) {
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val activity = param.thisObject as? Activity ?: return
                    OverlayController.onActivityResumed(activity)
                }
            }
        }

        installHook("onepeek.activity.destroy", { Activity::class.java.getDeclaredMethod("onDestroy") }) {
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val activity = param.thisObject as? Activity ?: return
                    OverlayController.onActivityDestroyed(activity)
                }
            }
        }

        installHook(
            "onepeek.bundle.skus",
            { Bundle::class.java.getDeclaredMethod("putStringArrayList", String::class.java, ArrayList::class.java) },
        ) {
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val args = param.args
                    if (args != null && args.size >= 2) {
                        OverlayController.onBundlePutStringArrayList(args[0], args[1])
                    }
                }
            }
        }

        installHook(
            "onepeek.bundle.details",
            { Bundle::class.java.getDeclaredMethod("getStringArrayList", String::class.java) },
        ) {
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val args = param.args
                    if (args != null && args.isNotEmpty()) {
                        OverlayController.onBundleGetStringArrayList(args[0], param.result)
                    }
                }
            }
        }

        installHook(
            "onepeek.bundle.account",
            { BaseBundle::class.java.getDeclaredMethod("putString", String::class.java, String::class.java) },
        ) {
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val args = param.args
                    if (args != null && args.size >= 2) {
                        OverlayController.onBundlePutString(param.thisObject, args[0], args[1])
                    }
                }
            }
        }

        installPurchaseHarvestHook(lpparam.classLoader)
    }

    private fun installPurchaseHarvestHook(classLoader: ClassLoader?) {
        if (classLoader == null) return
        try {
            val purchaseClass = Class.forName("com.android.billingclient.api.Purchase", false, classLoader)
            XposedBridge.hookAllConstructors(
                purchaseClass,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        OverlayController.onHostPurchaseConstructed(param.thisObject)
                    }
                },
            )
            HookDiagnostics.recordHookInstalled("onepeek.purchase.harvest")
        } catch (t: Throwable) {
            val reason = "${t.javaClass.simpleName}: ${t.message.orEmpty()}"
            HookDiagnostics.recordHookFailed("onepeek.purchase.harvest", reason)
            Log.w(OverlayController.TAG, "Hook onepeek.purchase.harvest failed: $reason")
        }
    }

    private fun installHook(id: String, methodProvider: () -> Method, callbackFactory: () -> XC_MethodHook) {
        try {
            XposedBridge.hookMethod(methodProvider(), callbackFactory())
            HookDiagnostics.recordHookInstalled(id)
        } catch (t: Throwable) {
            val reason = "${t.javaClass.simpleName}: ${t.message.orEmpty()}"
            HookDiagnostics.recordHookFailed(id, reason)
            Log.w(OverlayController.TAG, "Hook $id failed: $reason", t)
        }
    }
}
