# Changelog

All notable changes to OnePeek are documented in this file.

## [0.9.3-beta.1] - 2026-12-06

Plan A upgrade to `g1.ai.pro` (`P1M` monthly lines) with live subscription adoption and clean-account/strip-base guards, `Longest Single Trial (1 SKU)` risk-reduction preset, and `30s/85s/150s` expected-SKU post-checkout refund monitoring.

### Fixed

- Updated `PlanAPolicy` from the obsolete `g1.2tb.ai.annual` (`P1Y`-preferred) prototype to the verified **`g1.ai.pro`** (`P1M` regular monthly) 3-stage multi-line replacement flow (`g1.30gb + g1.workspace_addon` -> `g1.30gb + g1.ai.pro` -> `g1.ai.pro`), preventing mixed `P1Y`/`P1M` multi-line mismatches.
- Removed the unnecessary saved `offerToken` requirement on `KEEP_EXISTING` Plan A items (which previously deadlocked Steps 2 and 3 after manual verification saved empty token maps).
- Fixed Plan A Step 3 (`strip-base`) completion detection (`isStripCompleted`) to recognize Play Billing `9.1.0`'s promoted base-item state (`["g1.ai.pro", "g1.30gb"]` with a new `purchaseToken`) in addition to single-item Ultra and deferred same-token transitions, and added a pre-check to avoid re-launching checkout when Step 3 is already active.
- Added a Step 1 clean-account conflict guard (blocking duplicate Step 1 checkouts on already-subscribed accounts that trigger `0.00` revocations) and automatic live subscription adoption (`adoptActiveStage`) inside **Verify / Adopt Active Subscription**.
- Fixed post-checkout revocation monitoring (`SubscriptionPolicy.findCheckoutRecords` + `scheduleCheckoutWatch`) to match orders by expected product IDs and pre-checkout baseline tokens (fixing multi-trial stack and Plan A revocation blind spots), track `sawActive` dynamically across delayed commits, and extend auto-rechecks to `30s`, `85s`, and `150s` to cover the full 1–2+ minute server revocation window.
- Corrected the multi-trial stack confirmation summary to reflect that entitlement duration equals only the longest single trial (not additive) while each extra stacked SKU adds an independent renewal date and server-side EFT revocation risk.

### Added

- Added **`Longest Single Trial (1 SKU - Lowest Risk)`** (`TrialStackPolicy.longestOnly`) to **Cart Presets** and added `g1.2tb.ai.15months_eft` to `TrialStackPolicy.candidateSkus` (`19` Pro / `37` total candidates, excluded into `excludedP15m` by default).
- Displayed `Base item: <products[0]>` on multi-line subscriptions in **Active Subscriptions** and **Post-Checkout Status** so Plan A base-item promotion is immediately visible.
- Expanded JUnit 4 tests in `PlanAPolicyTest`, `TrialStackPolicyTest`, and `SubscriptionPolicyTest`.

## [0.9.2-beta.1] - 2026-12-05

Same-tier multi-trial stacking across all Google One tiers (`AI Pro`, `AI Plus / Helium`, `2 TB`, `200 GB`, `100 GB`), generic non-OEM offer preference, and cart conflict-isolation presets (`Minimal Pair`, `Drop Longest`, `First/Second Half` bisect).

### Added

- Partitioned multi-trial stacking by subscription tier family (`TrialTierFamily`: `AI_PRO`, `AI_PLUS_HELIUM`, `STORAGE_2TB`, `STORAGE_200GB`, `STORAGE_100GB`, `STORAGE_30GB`, `ULTRA`) and expanded **Stack Free Trials by Tier (1 Checkout)** to query 36 candidate SKUs across 2 batches so non-AI-Pro tiers can also be stacked strictly within their own tier without cross-tier Play rejections.
- Added **Presets** inside the multi-select trial picker (`Recommended`, `Minimal Pair`, `Drop Longest`, `First Half`, `Second Half`, `Select All Compatible`, and `Switch Account & Rescan`) so users can isolate any single conflicting SKU or test whether an account hits a server-side multi-account/payment-profile limit.

### Fixed

- Updated `TrialStackPolicy` offer deduplication to prefer generic `eft-*` / `freetrial` offers over OEM/partner/student/winback-tagged offers (`pixel`, `samsung`, `xiaomi`, `jio`, `student`, `winback`) when a SKU exposes multiple `$0` offers under the same recurring period.

## [0.9.1-beta.1] - 2026-12-05

Multi-line Play Billing compatibility filtering, interactive checkbox trial stacker, active-subscription conflict check, multi-account BillingClient disconnect fix, and stack-from-any-scan support.

### Fixed

- Enforced Google Play's multi-line subscription compatibility rules in `TrialStackPolicy`: all stacked items must be auto-renewing (`RECURRENCE_INFINITE`), non-installment, and share the same recurring billing period (`P1M` monthly preferred), preventing mixed `P1M`/`P1Y` or prepaid/installment carts from triggering `"The selected items cannot be purchased together"`.
- Pre-selected only the verified Core 7 monthly AI Pro trials (`g1.2tb.ai.{2,3,4,6,12,18}months_eft` + `g1.play.2tb.ai`) by default in the stack picker while leaving high-conflict SKUs (`student`, `subs_variant`, `5tb`, `30tb`, extra pools) unchecked so users can toggle individual items with checkboxes instead of failing the entire cart.
- Closed and reset `BillingClient` immediately upon switching accounts in `showAccountPicker` so subsequent stack/checkout flows never reuse a connection bound to the previous email, and added an active-subscription pre-check + account-mismatch notice before multi-trial checkout.

### Added

- Interactive multi-select checkbox picker (`Select Trials to Stack`) with an in-dialog **Account** switch/rescan shortcut and **Back** navigation from confirmation to adjust selections.
- **Stack Trials** shortcut directly inside **Offer List** whenever any scan (`Quick`, `Ultra`, `Full`, or `Custom`) returns two or more compatible `$0` free trials (enabling multi-trial cart checkout across AI Plus/Helium and core storage tiers as well).

## [0.9.0-beta.1] - 2026-12-05

Single-checkout AI Pro free-trial cart stacking (`TrialStackPolicy`) and Billing 9.1.0 multi-line item-level subscription replacement (`PlanAPolicy` / `SubscriptionProductReplacementParams`).

### Added

- **Stack AI Pro Free Trials (1 Checkout)** (`TrialStackPolicy` + `TrialStackPolicyTest`): queries the 18 candidate free-trial SKUs, retains `$0` free-intro offers, automatically excludes 15-month (`P15M`) offers rejected by Play, deduplicates by longest offer per SKU, sorts shortest to longest, and launches a single Google Play `BillingFlowParams` multi-item checkout (`$0` due today, queued as back-to-back renewals) after manual review and confirmation.
- **Multi-Line Ultra (Plan A)** (`PlanAPolicy` + `PlanAStateStore` + `PlanAPolicyTest`): implements Play Billing `9.1.0` item-level subscription replacement (`SubscriptionProductReplacementParams` with `KEEP_EXISTING` and `WITHOUT_PRORATION`) across `g1.30gb + g1.workspace_addon` -> `g1.30gb + g1.2tb.ai.annual` -> `g1.2tb.ai.annual`, with persistent stage state, active subscription verification, and explicit confirmation on every stage.
- Shared `executeBillingFlow` checkout launcher across single-SKU, multi-trial cart stack, and multi-line replacement flows.

## [0.8.1-beta.1] - 2026-12-05

Automatic 30s/85s post-checkout server-revocation monitoring, 15-month (`P15M`) Play checkout rejection warning, duplicate callback guard, and 19 additional live-verified promo and EFT SKUs (`296` total).

### Added

- Automatic post-checkout server verification checks scheduled at `30s` and `85s` after `BillingResponseCode.OK` inside **Post-Checkout Status**: refreshes live subscription status in place, notifies if Google One revokes the trial server-side (`0.00` refund), and logs `"revoked_server_side"` in `HookDiagnostics`.
- Pre-checkout warning for 15-month (`P15M`) free offers, which Google Play commonly rejects at checkout launch.
- Expanded `SkuCatalog` to 296 unique SKUs (`82` AI Pro/Plus/Student including `g1.2tb.ai.{12months,6months}_eft.{2,3}`, `g1.play.2tb.ai.subs_variant`, `g1.2tb.ai.annual.1y_ip_50p_ghostbusters`, `g1.2tb.ai.annual.1year_ip_40p_alien`, `g1.helium.{6months,3months}_eft`, `g1.helium.subs_variant`, `g1.helium.3months_ip_{90p.acq,85p,50p}`; `120` Core Storage including `g1.100gb.9months_eft`, `g1.{100gb,200gb,2tb}.3months_ip_75p`, `g1.2tb.3months_ip_90p.acq`, `g1.2tb.3months_ip_70p`).

### Fixed

- Guarded `handleCheckoutCallback` with `awaitingCheckoutCallback` so Play Billing `9.1.0`'s internal `LOCAL_BROADCAST_PURCHASES_UPDATED` receiver and OnePeek's fallback local receiver never open duplicate **Post-Checkout Status** dialogs or timers for the same checkout.

## [0.8.0-beta.1] - 2026-12-05

Play Billing `9.1.0` client upgrade, `UnfetchedProduct` eligibility diagnostics, Play billing country readout, `CHARGE_FULL_PRICE` replacement default, suspended subscription visibility, and verified Google One `1.337.1029237232` hook parity with an expanded 277-SKU catalog.

### Added

- Upgraded the embedded Play Billing client from `5.2.1` to `9.1.0` (`PendingPurchasesParams` with one-time + prepaid plans enabled, `enableAutoServiceReconnection()`, `QueryProductDetailsResult`, and `AccountHint` bundle filter `playBillingLibraryVersion == "9.1.0"`). Because Google One `1.336` uses `9.2.0` and `1.337` uses `9.2.1`, `"9.1.0"` stays completely isolated from Google One's own bundles while preserving `ProxyBillingActivity` compatibility down to Google One `1.191`.
- Surfaced `QueryProductDetailsResult.unfetchedProductList` status breakdowns in `ScanStats` and exported scan reports (`NO_ELIGIBLE_OFFER`, `PRODUCT_NOT_FOUND`, `INVALID_PRODUCT_ID_FORMAT`), plus a sample list of ineligible SKUs so users can separate account/region eligibility denials from retired catalog SKUs (`g1.20tb`, `g1.30tb`).
- Added Play Billing `getBillingConfigAsync` country-code lookup (`Play billing country: ...`) to `HookDiagnostics`, **Active & Suspended Subscriptions**, and **Copy Report**.
- Enabled `includeSuspendedSubscriptions(true)` in `QueryPurchasesParams` and surfaced `Suspended` state on Google One subscriptions alongside `PurchasesUpdatedListener` sub-response codes (`user_ineligible`, `insufficient_funds`) in `HookDiagnostics`.
- Expanded `SkuCatalog` to 277 unique SKUs (`79` Ultra 5x/20x including `.m` and `g1.30tb.ai.12months_eft`, `69` AI Pro/Plus/Student including `g1.2tb.ai.9months_eft`, `g1.5tb.ai.6months_eft`, `g1.ai.2tb.12months_eft`, `g1.ai.5tb.12months_eft`, and `g1.gemini.2tb.12months_eft`, `114` Core Storage live-verified promo variants across `30gb`/`100gb`/`200gb`/`2tb`, and `15` Add-Ons including `g1.workspace_addon`, with **Quick Scan** expanded to 36 SKUs in 2 batches).

### Changed

- Migrated subscription replacement from deprecated `ProrationMode` to `SubscriptionUpdateParams.ReplacementMode` and placed `CHARGE_FULL_PRICE` (`Immediate and charge full price (Recommended)`) first in the replacement dialog to avoid plan-change rejections seen on promotional/zero-cost subscriptions under prorated modes.
- Removed calls to `queryPurchaseHistoryAsync` / `QueryPurchaseHistoryParams` (dropped in Play Billing 8/9) and focused subscription inspection on `queryPurchasesAsync` (`includeSuspendedSubscriptions(true)`).
- Updated `BatchPolicyTest`, `HookDiagnosticsTest`, `AccountHintTest`, and `SkuCatalogTest`.

## [0.7.2-beta.1] - 2026-11-29

Post-checkout live status verifier, Play server purchase history inspection, server-gate offer labeling, and direct Google Payments Activity access to diagnose `0.00` refunds and mandate cancellations.

### Added

- `OfferGate` classifier in `OfferPricing` (`EFT_PROMO`, `STUDENT`, `PROMO_TIER_5TB`, `STANDARD`) displayed in Offer Breakdown and pre-checkout confirmation so server-gated offers (EFT/partner promos, SheerID student tiers, and 5 TB hardware/promo tiers) are flagged before approving payment or UPI Autopay.
- Post-checkout live status dialog (`Post-Checkout Status`) shown immediately after `BillingResponseCode.OK`: displays the `SOP.xxxx` order ID, purchase/renewal/acknowledgment state, a **Recheck Status** button that re-queries Play Billing to detect backend acknowledgment or revocation, and a direct **Payments Activity** (`https://pay.google.com`) shortcut to distinguish server-side `Refunded` revocations from UPI Autopay / Google Payments `Canceled` orders.
- Server-side Play purchase history (`queryPurchaseHistoryAsync(SUBS)`) inside **Active Subscriptions & History**, surfacing previously purchased/trialed Google One SKUs even after revocation or expiration, caching session history to warn on repeat-trial SKUs before checkout, and recording the last checkout outcome in `HookDiagnostics`.
- Expanded JUnit 4 tests in `OfferPricingTest`, `SubscriptionPolicyTest`, and `HookDiagnosticsTest`.

## [0.7.1-beta.1] - 2026-11-29

Pre-checkout active subscription conflict detection, official Play Billing `SubscriptionUpdateParams` replacement flow, Google One `1.336` Billing `9.2.0` local callback interop, and post-purchase account state sync.

### Added

- Pure-Kotlin `SubscriptionRecord` and `SubscriptionPolicy` with `SubscriptionPolicyTest` JUnit 4 coverage for identifying active or pending Google One plan conflicts and verifying acknowledged replaceable subscriptions before checkout.
- Pre-checkout conflict guard and official `BillingFlowParams.SubscriptionUpdateParams` replacement flow (`IMMEDIATE_WITH_TIME_PRORATION`, `IMMEDIATE_AND_CHARGE_PRORATED_PRICE`, `IMMEDIATE_AND_CHARGE_FULL_PRICE`, `IMMEDIATE_WITHOUT_PRORATION`, `DEFERRED`): detects when an active Google One subscription already exists on the account, warns that opening a duplicate subscription can trigger a `0.00` revocation/refund, lets the user choose a replacement proration mode or jump to Google Play Subscriptions, and re-verifies the existing purchase token immediately before launch.
- Richer **Active Subscriptions** details showing Google Play order IDs (`SOP.xxxx`), purchase timestamps, acknowledgment and renewal state, plus a direct `Play Subscriptions` shortcut.

### Fixed

- Added a read-only local `BroadcastReceiver` for `com.android.vending.billing.LOCAL_BROADCAST_PURCHASES_UPDATED` (with `RECEIVER_NOT_EXPORTED` on Android 13+) so Play Billing `5.2.1` inside Google One `1.336` (Billing `9.2.0` `ProxyBillingActivity`) reliably receives local cancel and error callback codes.
- Added expedited `ContentResolver.requestSync` for `com.google.android.gms.auth.accountstate` after `BillingResponseCode.OK` purchase callbacks, matching Google One `1.336`'s own post-purchase `StoragePurchaseFragment` behavior without altering server-side eligibility checks.
- Clarified in the pre-checkout confirmation notice that Google One validates promotional and EFT eligibility server-side after checkout and may revoke ineligible or conflicting orders with a `0.00` refund.

## [0.7.0-beta.1] - 2026-11-29

Universal Xposed API 82/93 compatibility flavor, paced retry-and-timeout Play Billing scanner, Hide My Applist / LSPatch resilient string loading, edge-to-edge button placement for Google One `1.336` (`targetSdk 37`), and built-in diagnostics.

### Added

- Dual Gradle product flavors separating **`universal`** (classic Xposed API 82/93 via `assets/xposed_init` and `xposedmodule`, compatible with LSPosed 1.9.2/1.9.3, JingMatrix LSPosed API 100, JingMatrix Vector API 102, ReLSPosed, and LSPatch) from **`api102`** (native `libxposed` API 102 via `META-INF/xposed/*`), preventing classic LSPosed's `java_init.list` loader from rejecting or crashing on API 102 modules.
- Interactive top-level `Offers` menu offering **Quick Scan** (~28 high-yield Ultra & EFT SKUs in 2 batches), **Ultra Plans & Trials Scan** (69 SKUs), **Full Catalog Scan** (231+ SKUs), **Add Custom SKU**, top-level **Account** picker, **Active Subscriptions** (`queryPurchasesAsync`), and **Diagnostics & Last Report** (also reachable via long-press on the `Offers` pill).
- Pure-Kotlin `BatchPolicy`, `ScanStats`, and `HookDiagnostics` modules with new `BatchPolicyTest`, `HookDiagnosticsTest`, and expanded `SkuCatalogTest` JUnit 4 suites.
- `android:description` on `<application>` so modern Xposed managers display the module description properly.

### Fixed

- Replaced the unthrottled 13-batch simultaneous `queryProductDetailsAsync` loop (which could hang indefinitely if any batch timed out or disconnected) with a paced scheduler (`MAX_CONCURRENCY = 2`, `100 ms` pacing, `15 s` per-batch watchdog timeout, automatic retry with backoff and reconnect on transient Play Billing errors, live progress dialog with `Stop`, and partial-result display).
- Hardened `ModuleResources` with a three-tier resolver (`PackageManager.getResourcesForApplication` -> direct `AssetManager.addAssetPath` -> built-in English fallback map) so Hide My Applist (HMA) or LSPatch package-visibility restrictions never crash Google One or prevent the `Offers` pill from appearing.
- Isolated every hook registration (`Activity.onResume`, `Activity.onDestroy`, `Bundle.putStringArrayList`, `Bundle.getStringArrayList`, `BaseBundle.putString`) in independent `try/catch` blocks and wrapped UI attachment in `try/catch` so an optional hook failure never disables the `Offers` button.
- Added Android 15/16/17 (`targetSdk 37`) `WindowInsets` bottom-margin awareness and `bringToFront()` refresh on `OverlayController` so the `Offers` button stays visible above edge-to-edge navigation bars.
- Updated Play Checkout launch to work on all offer types (still behind the two-step confirmation dialog showing account, SKU, and full pricing phases), automatically reconnect `BillingClient` if disconnected, and refresh the offer token before calling `launchBillingFlow`.

## [0.6.0-beta.1] - 2026-11-29

Multi-account Play Billing `accountName` binding, compound ISO-8601 duration parsing (`P52W1D`, `P26W2D`, `P13W1D`, `P8W6D`, `P4W3D`), and expanded 231-SKU live-observed catalog.

### Added

- Multi-account binding via `AccountHint` and protective hook `onepeek.bundle.account` on `android.os.BaseBundle.putString`: passively observes the active `accountName` written by Google One's Billing `9.2.0` (`Lhdf;->i`) and attaches it to OnePeek's Billing `5.2.1` request bundles (`playBillingLibraryVersion == "5.2.1"`), fixing multi-account mismatch on offer queries and Play checkout.
- Account picker (`Account` action inside `Filter` and empty-results dialogs) supporting `Auto: follow Google One` or manual selection from visible Google accounts (`AccountManager`), immediately re-querying offers on switch, showing the active account in Offer Breakdown, and masking addresses (`a***@gmail.com`) in logs and exported scan reports.
- `AccountHintTest` JUnit 4 suite covering email sanitization, log masking, priority rules, and Billing `5.2.1` bundle version filtering.

### Changed

- Upgraded `OfferPricing.parsePeriodDays` and `formatScaledPeriod` to parse compound ISO-8601 durations returned by Play Billing for Google One EFT trials (`P52W1D`, `P26W2D`, `P13W1D`, `P8W6D`, `P4W3D`), fixing duration ranking and intro math.
- Expanded `SkuCatalog` to 231 unique SKUs (69 Ultra 5x/20x including `g1.20tb.v2`, `g1.30tb.v2`, promoted `g1.ai.pro`, and Ultra intro-promo SKUs; 64 AI Pro/Plus/Student including `g1.play.2tb.ai`, `g1.play.2tb.ai.student`, `g1.play.helium.student`, and `g1.2tb.ai.{18,15,4,2}months_eft`; 84 Core Storage/EFT/annual/intro SKUs including `1year_eft` and `annual.*_eft`; and 14 Add-On/Bundle SKUs including `g1.youtube_premium_lite_add_on`).

## [0.5.1-beta.1] - 2026-11-28

Regional Play Store billing currency diagnostics informed by a full 251-region Google One server pricing audit (171 recognized markets across 63 billing currencies).

### Added

- Captures `PricingPhase.priceCurrencyCode` in `OfferPhase` and adds `OfferPricing.detectCurrency` with JUnit 4 coverage.
- Displays the active Play Store billing currency (`USD`, `INR`, `EUR`, `GBP`, `TRY`, `BRL`, `JPY`, etc.) in the Offer List header, Offer Breakdown (`Currency: ...`), and exported `Copy Report` summary.

## [0.5.0-beta.1] - 2026-11-24

Ultra-first inspection defaults, multi-phase pricing chain display, transition-plan SKU capture, and one-tap scan report export.

### Added

- `Copy Report` action inside the `Filter` picker exporting a structured summary of scanned SKU totals, live-captured count, all discovered Ultra 5x/20x plans and trials, and all free trials across every tier.
- Unit tests covering 3-phase `Free -> Intro -> Recurring` compact formatting and multi-`productId` (`transitionPlanDetails`) extraction from Play Billing `DETAILS_LIST` JSON.

### Changed

- Updated default offer view to open directly on `Ultra Free Trials` whenever Google Play returns `$0` Ultra trial offers on the active account, falling back smoothly to `All Free Trials`, `All Trials & Intro Promos`, `All Ultra Plans & Promos`, and `All Returned Offers`.
- Updated `SkuCatalog.recordObservedDetailsJson` to extract all `"productId"` occurrences in each Play Billing JSON object (capturing nested `transitionPlanDetails` target SKUs as well as top-level products).
- Updated `OfferPricing.formatCompactPrice` to display both the intermediate discounted phase and final recurring price on 3-phase `Free -> Intro -> Recurring` offers (`Free 1M -> $49.99/P1M -> $99.99/P1M`).

## [0.4.0-beta.1] - 2026-11-24

Deep Ultra 5x/20x differentiation, dual-direction Play Billing live SKU capture, and raw `ProductDetails` metadata extraction informed by deep DEX diffing of Google One `1.335` -> `1.336`, Billing `5.2.1` `ProductDetails` bytecode inspection, and live `one.google.com` pricing feed (`pricing_2026_11_16.json`) verification.

### Added

- Expanded `SkuCatalog` to 146 unique categorized SKUs (56 Ultra 5x/20x, 37 AI Pro/Plus/Student including 400 GB, 40 Core Storage & EFT, and 13 Add-On/Bundle including `g1.home_premium_advanced`), incorporating `.annual` subscription SKUs verified on `one.google.com/about/plans` (`g1.30gb.annual`, `g1.100gb.annual`, `g1.2tb.ai.annual`, plus high-tier `.annual` equivalents) and expanded Ultra 5x/20x duration and EFT families.
- Added `UltraTier` classification distinguishing **Google AI Ultra 20x (30 TB)** (`[ULTRA 20x]`, `g1.play.ai.pro`, `g1.30tb`) from **Google AI Ultra 5x (20 TB)** (`[ULTRA 5x]`, `g1.play.20tb`, `g1.20tb`) and generic/dynamic Ultra SKUs (`[ULTRA]`) across row labels, sorting, and Offer Breakdown.
- Added dual-direction passive SKU capture in `MainHook`: hooks `Bundle.putStringArrayList` for both `ITEM_ID_LIST` and `SKU_SERIALIZED_DOCID_LIST` (stripping `subs:com.google.android.apps.subscriptions.red:`) and adds protective hook `onepeek.bundle.details` on `Bundle.getStringArrayList` for `DETAILS_LIST` and `UNFETCHED_PRODUCT_LIST` returned to Google One's Billing `9.2.0` client.
- Added pure-Kotlin `OfferPricing.parseRawOfferMeta` to extract `serializedDocid` and `installmentPlanDetails` (`commitmentPaymentsCount`, `subsequentCommitmentPaymentsCount`) from Billing `5.2.1` `ProductDetails` raw JSON payloads without reflection.
- Upgraded the `Filter` picker to 5 instant in-memory views: `Ultra Free Trials`, `All Ultra Plans & Promos`, `All Free Trials`, `All Trials & Intro Promos`, and `All Returned Offers`.
- Added unit tests covering `UltraTier`, dual-direction `SKU_SERIALIZED_DOCID_LIST` / `DETAILS_LIST` capture, and per-offer `RawOfferMeta` JSON isolation.

## [0.3.0-beta.1] - 2026-11-24

Deep Google AI Ultra and all-tier trial expansion informed by longitudinal analysis across official Google One `1.191.571481160` (2025, Billing `6.0.1`), `1.335.1018429345` (`680972`), and `1.336.1024043136` (`682232`, Billing `9.2.0`).

### Added

- Expanded categorized 110-SKU Google One catalog (`SkuCatalog`) partitioned across 42 Ultra and high-tier trial/promo SKUs (`g1.play.20tb`, `g1.play.ai.pro`, `g1.30tb`, `g1.20tb`, `g1.ai.ultra`, `.subs_variant`, duration-scoped `g1.play.*`, EFT, and acquisition promo variants), 27 AI Pro/Plus/Student SKUs, 29 Core Storage and EFT SKUs (`30GB` through `10TB` and `helium`), and 12 Add-On/Bundle SKUs.
- Offer classification (`OfferKind`: `FREE_TRIAL`, `INTRO_PROMO`, `BASE_PLAN`), EFT detection matching Google One `1.336`'s `.*eft.*` pattern across `offerId`, `basePlanId`, and `offerTags`, and normalized daily-rate introductory discount percentage computation in `OfferPricing`.
- Four instant in-memory filter views accessible via the `Filter` picker (`All Free Trials`, `Ultra Trials & Promos`, `All Trials & Intro Promos`, and `All Returned Offers`) with live per-bucket counts.
- Inline `[ULTRA]` row tags, `(EFT)` trial labels (`Free 1Y (EFT) -> $99.99/P1M`), intro promo summaries (`Intro -50% 3M ($124.99) -> $249.99/P1M`), and SKU Category plus Offer Type fields in the Offer Breakdown dialog.
- Expanded JUnit 4 tests in `OfferPricingTest` and `SkuCatalogTest` covering offer classification, EFT detection, daily-rate intro discount math, and SKU categorization.

### Changed

- Updated offer ranking to prioritize free trials, then intro promos, then Ultra tier, then longest free duration, then highest intro discount percentage.
- Enabled the two-step manual `Open Play Checkout` flow for both `FREE_TRIAL` and `INTRO_PROMO` offers (including Ultra discounted intro promotions).

## [0.2.0-beta.1] - 2026-11-24

Verified against official Google One `1.335.1018429345` (`680972`) and `1.336.1024043136` (`682232`) APKM builds (Play Billing `9.2.0`, `targetSdk 37`).

### Added

- Full 59-SKU Google One subscription catalog (`SkuCatalog`) covering storage tiers (`30GB` through `30TB`, `helium`), AI Plus/Pro/Ultra and `g1.play.*` trial variants, acquisition/EFT promo SKUs, and add-ons (YouTube Premium, Home/Nest, Health/Fitbit, Play Pass), queried across resilient 18-SKU Play Billing batches with per-batch fault isolation and offer deduplication.
- Passive live SKU discovery via a protective hook on `android.os.Bundle.putStringArrayList` (`ITEM_ID_LIST`), capturing new server-delivered SKUs directly from Google One's own Play Billing `9.2.0` queries with zero obfuscated-symbol coupling.
- Trial-first offer list defaulting to all discovered free-trial subscriptions with inline trial duration and renewal price (`Free 1Y -> $99.99/P1M`), a one-tap toggle between free trials and all offers, and an inline `Add SKU` dialog for arbitrary SKU lookups.
- Unit test suite expanded with `SkuCatalogTest` and compact price formatting assertions in `OfferPricingTest`.

### Changed

- Expanded non-UI Activity exclusion list in `MainHook` to skip `PlayCoreDialogWrapperActivity`, `TransparentGoogleOneSdkActivity`, `GatewayActivity`, `AnimatedGatewayActivity`, `GoogleApiActivity`, and `SystemTrayActivity` in addition to `ProxyBillingActivity` and `ProxyBillingActivityV2`.

## [0.1.0-beta.1] - 2026-11-24

Initial public pre-release of OnePeek for Google One (`com.google.android.apps.subscriptions.red`).

### Added

- Standalone libxposed API 102 module statically scoped solely to `com.google.android.apps.subscriptions.red`.
- Protective `Activity.onResume` and `Activity.onDestroy` hooks that skip `com.android.billingclient.*` activities so the floating button never covers `ProxyBillingActivity`.
- Google Play Billing Library `5.2.1` offer inspector with ISO-8601 duration parsing (`P(\d+)([DWMY])`) and consecutive leading free-phase scoring.
- Offer breakdown dialog showing SKU, title, offer ID, base plan ID, offer tags, full pricing phases, clipboard copy, and two-step manual confirmation before opening Play checkout.
- Thread-safe cross-process module string resolution via `ApplicationInfo` and `BillingClient.isReady` verification before checkout launch.
- Split GitHub Actions `CI` and `Release` workflows with APK signature validation, Xposed metadata checks, and `SHA256SUMS.txt` generation.
