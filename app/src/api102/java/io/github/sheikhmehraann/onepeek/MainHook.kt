package io.github.sheikhmehraann.onepeek

import android.app.Activity
import android.app.Application
import android.os.BaseBundle
import android.os.Build
import android.os.Bundle
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.ExceptionMode
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

class MainHook : XposedModule() {
    private val installed = AtomicBoolean(false)

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        val info = "$frameworkName $frameworkVersion (API $apiVersion)"
        HookDiagnostics.setRuntime(BuildConfig.XPOSED_FLAVOR, info)
        Log.i(OverlayController.TAG, "Loaded on $info")
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (param.packageName != OverlayController.GOOGLE_ONE_PACKAGE) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            Application.getProcessName() != OverlayController.GOOGLE_ONE_PACKAGE
        ) {
            return
        }
        ModuleResources.init(moduleApplicationInfo)
        if (!installed.compareAndSet(false, true)) return

        installHook("onepeek.activity.resume", { Activity::class.java.getDeclaredMethod("onResume") }) { chain ->
            val result = chain.proceed()
            val activity = chain.thisObject as? Activity
            if (activity != null) {
                OverlayController.onActivityResumed(activity)
            }
            result
        }

        installHook("onepeek.activity.destroy", { Activity::class.java.getDeclaredMethod("onDestroy") }) { chain ->
            val activity = chain.thisObject as? Activity
            if (activity != null) {
                OverlayController.onActivityDestroyed(activity)
            }
            chain.proceed()
        }

        installHook(
            "onepeek.bundle.skus",
            { Bundle::class.java.getDeclaredMethod("putStringArrayList", String::class.java, ArrayList::class.java) },
        ) { chain ->
            val args = chain.args
            if (args.size >= 2) {
                OverlayController.onBundlePutStringArrayList(args[0], args[1])
            }
            chain.proceed()
        }

        installHook(
            "onepeek.bundle.details",
            { Bundle::class.java.getDeclaredMethod("getStringArrayList", String::class.java) },
        ) { chain ->
            val result = chain.proceed()
            val args = chain.args
            if (args.isNotEmpty()) {
                OverlayController.onBundleGetStringArrayList(args[0], result)
            }
            result
        }

        installHook(
            "onepeek.bundle.account",
            { BaseBundle::class.java.getDeclaredMethod("putString", String::class.java, String::class.java) },
        ) { chain ->
            val result = chain.proceed()
            val args = chain.args
            if (args.size >= 2) {
                OverlayController.onBundlePutString(chain.thisObject, args[0], args[1])
            }
            result
        }

        installPurchaseHarvestHook(param.classLoader)
    }

    private fun installPurchaseHarvestHook(classLoader: ClassLoader?) {
        if (classLoader == null) return
        try {
            val purchaseClass = Class.forName("com.android.billingclient.api.Purchase", false, classLoader)
            for (ctor in purchaseClass.declaredConstructors) {
                hook(ctor)
                    .setId("onepeek.purchase.harvest")
                    .setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        OverlayController.onHostPurchaseConstructed(chain.thisObject)
                        res
                    }
            }
            HookDiagnostics.recordHookInstalled("onepeek.purchase.harvest")
        } catch (t: Throwable) {
            val reason = "${t.javaClass.simpleName}: ${t.message.orEmpty()}"
            HookDiagnostics.recordHookFailed("onepeek.purchase.harvest", reason)
            Log.w(OverlayController.TAG, "Hook onepeek.purchase.harvest failed: $reason")
        }
    }

    private fun installHook(id: String, methodProvider: () -> Method, hooker: XposedInterface.Hooker) {
        try {
            hook(methodProvider())
                .setId(id)
                .setExceptionMode(ExceptionMode.PROTECTIVE)
                .intercept(hooker)
            HookDiagnostics.recordHookInstalled(id)
        } catch (t: Throwable) {
            val reason = "${t.javaClass.simpleName}: ${t.message.orEmpty()}"
            HookDiagnostics.recordHookFailed(id, reason)
            Log.w(OverlayController.TAG, "Hook $id failed: $reason", t)
        }
    }
}
