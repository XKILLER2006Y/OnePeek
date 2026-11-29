# Architecture

OnePeek is a single-purpose Xposed module built strictly for `com.google.android.apps.subscriptions.red` (Google One), verified longitudinally against shipped Google One `1.191.571481160` (2025, Billing `6.0.1`), `1.335.1018429345` (`680972`), and `1.336.1024043136` (`682232`, Billing `9.2.0`, `targetSdk 37`).

## Xposed Framework Flavors

Classic LSPosed (`1.9.2` / `1.9.3` and JingMatrix `1.10.x` API 100) checks `META-INF/xposed/java_init.list` before `assets/xposed_init`. Shipping API 102 metadata inside the same APK breaks classic LSPosed because it tries to instantiate an API 102 `XposedModule()` class against the incompatible API 100 signature. OnePeek therefore builds two clean product flavors sharing the same core codebase:

1. **`universal` (default):** Classic Xposed API 82/93 (`assets/xposed_init`, `xposedmodule=true`, `xposedminversion=82`, `xposedscope=@array/xposed_scope`) with zero `META-INF/xposed/*` files. Runs on LSPosed 1.9.2/1.9.3, JingMatrix LSPosed (API 93/100), JingMatrix Vector (API 102 via its built-in `legacy/` bridge), ReLSPosed, and LSPatch.
2. **`api102`:** Native `libxposed:api:102` (`META-INF/xposed/{java_init.list,module.prop,scope.list}`, `staticScope=true`) with zero `assets/xposed_init` file, for native API 102 frameworks such as JingMatrix Vector.

## Process Identity, Isolated Hooks, and HMA-Safe Resources

Play Billing scopes subscription catalogs by the calling package UID passed over Android Binder to `com.android.vending` (`IInAppBillingService`). Executing inside Google One's process lets OnePeek query official Play Billing offers without coupling to any R8-obfuscated Google One classes.

Five hooks are registered independently (each inside its own `try/catch` and tracked by `HookDiagnostics`):

1. `onepeek.activity.resume` (`Activity.onResume`, after): attaches or brings to front the floating `Offers` pill on `decorView` with Android 15/16/17 (`targetSdk 37`) `WindowInsets` bottom-margin offset, skipping `com.android.billingclient.*` (`ProxyBillingActivity`, `ProxyBillingActivityV2`) and six non-UI wrapper/gateway activities verified in Google One `1.336`'s manifest (`PlayCoreDialogWrapperActivity`, `TransparentGoogleOneSdkActivity`, `GatewayActivity`, `AnimatedGatewayActivity`, `GoogleApiActivity`, `SystemTrayActivity`).
2. `onepeek.activity.destroy` (`Activity.onDestroy`, before): closes the per-Activity `BillingSession` and ends its `BillingClient` connection.
3. `onepeek.bundle.skus` (`Bundle.putStringArrayList`, before): watches exclusively for `ITEM_ID_LIST` and `SKU_SERIALIZED_DOCID_LIST`, recording live server-delivered SKUs.
4. `onepeek.bundle.details` (`Bundle.getStringArrayList`, after): passively reads `DETAILS_LIST` and `UNFETCHED_PRODUCT_LIST` returned to Google One's Billing `9.2.0` client (`Lhbu;->C`), extracting top-level and nested `transitionPlanDetails` `"productId"` values without mutating responses.
5. `onepeek.bundle.account` (`BaseBundle.putString`, after): passively observes Google One's active billing `accountName` (written by `1.336` `Lhdf;->i` and `Lqtw;->b`) and attaches `accountName` exclusively to OnePeek's Play Billing `5.2.1` request bundles (`playBillingLibraryVersion == "5.2.1"`). A `ThreadLocal` guard prevents recursion, and `AccountHint` masks email addresses (`a***@gmail.com`) in logs and reports.

`ModuleResources` resolves strings through a three-tier waterfall (`PackageManager.getResourcesForApplication` -> direct `AssetManager.addAssetPath(modulePath)` -> built-in English fallback map) so Hide My Applist (HMA) or LSPatch package-visibility isolation can never break UI rendering or crash Google One.

## Paced Play Billing 5.2.1 Scanner and Checkout Flow

OnePeek pins `com.android.billingclient:billing:5.2.1` with `isMinifyEnabled = false` so `com.android.billingclient.api.ProxyBillingActivity` resolves directly against Google One `1.336`'s manifest entry:

- **Bounded concurrency and watchdog timeouts (`BatchPolicy` + `BillingSession`):** Batches of up to 18 SKUs are pumped with `MAX_CONCURRENCY = 2`, `100 ms` launch pacing, and a `15 s` watchdog per batch. Transient Play Billing errors (`SERVICE_TIMEOUT`, `SERVICE_DISCONNECTED`, `SERVICE_UNAVAILABLE`, `ERROR`) throttle concurrency to `1`, retry up to twice with linear backoff (`500 ms * attempt`), and attempt one clean `BillingClient` reconnect if disconnected. Any already-collected offers are always shown even if individual batches fail or the user taps `Stop`.
- **Scan tiers:** Tapping `Offers` opens an instant menu supporting **Quick Scan** (~28 core Ultra/AI Pro/EFT/storage SKUs in 2 batches), **Ultra Plans & Trials Scan** (69 Ultra 5x/20x SKUs), **Full Catalog Scan** (231+ SKUs), **Add Custom SKU**, **Account** selection, **Active Subscriptions & History** (`queryPurchasesAsync` + `queryPurchaseHistoryAsync`), and **Diagnostics & Last Report**.
- **Offer classification, server-gate labels, and raw metadata (`OfferPricing` + `SkuCatalog`):** Parses standard and compound ISO-8601 durations (`P52W1D`, `P26W2D`, `P13W1D`, `P8W6D`, `P4W3D`), detects active Play Store currency (`priceCurrencyCode`), classifies `FREE_TRIAL` / `INTRO_PROMO` / `BASE_PLAN`, flags server-gated offers (`OfferGate`: `EFT_PROMO`, `STUDENT`, `PROMO_TIER_5TB`, `STANDARD`) and Ultra sub-tiers (`[ULTRA 20x]` 30 TB vs `[ULTRA 5x]` 20 TB), and extracts `serializedDocid` and `installmentPlanDetails` from `ProductDetails.toString()` raw JSON without reflection.
- **Two-step confirmed checkout with conflict guard, official replacement, and post-checkout verification:** Before opening checkout, OnePeek queries active Google One subscriptions (`queryPurchasesAsync(SUBS)`) via `SubscriptionPolicy`. If an active or pending Google One plan already exists on the account, OnePeek warns the user and offers Google Play's official `BillingFlowParams.SubscriptionUpdateParams` replacement flow (supporting all five `ProrationMode` options with pre-launch token re-verification) or a shortcut to Play Subscriptions, preventing accidental duplicate-plan revocations. Every checkout refreshes the single SKU via `queryProductDetailsAsync` to obtain a fresh `offerToken`. After `BillingResponseCode.OK`, OnePeek displays a **Post-Checkout Status** dialog showing the `SOP.xxxx` order ID and acknowledgment state with one-tap **Recheck Status** and **Payments Activity** (`https://pay.google.com`) actions.
- **Google One `1.336` callback interop and account sync:** Registers an unexported local receiver for `com.android.vending.billing.LOCAL_BROADCAST_PURCHASES_UPDATED` emitted by Google One `1.336`'s Billing `9.2.0` `ProxyBillingActivity`, and triggers an expedited `ContentResolver.requestSync` on `com.google.android.gms.auth.accountstate` after `BillingResponseCode.OK` (matching Google One's own `Lrcg;->d` post-purchase sync). Google One `1.336` does not call client-side `acknowledgePurchase()` (`Lhbu;` strips it completely); acknowledgment and promotional/EFT eligibility are enforced exclusively server-side.

## Explicit Non-Goals

OnePeek does not perform account switching, credential entry, payment card handling, response tampering, automated checkout clicking, or purchase acknowledgment. All eligibility enforcement and billing terms remain under Google Play's control.
