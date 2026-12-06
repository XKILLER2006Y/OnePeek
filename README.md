# OnePeek

An Xposed module scoped strictly to Google One (`com.google.android.apps.subscriptions.red`), published in both a **universal** Xposed API 82/93 build (LSPosed 1.9.x, JingMatrix LSPosed API 100, JingMatrix Vector API 102, ReLSPosed, and LSPatch) and a native **libxposed API 102** build.

OnePeek adds a floating `Offers` button inside Google One that opens a fast control menu for scanning Google Play Billing offers and free trials on the active Play account, viewing active subscriptions and live diagnostics, and manually launching Google Play's official checkout sheet after confirmation.

## Requirements

- Android 8.0+ (`minSdk 26`)
- Any compatible Xposed framework:
  - **Recommended (`universal` APK):** LSPosed 1.9.2 / 1.9.3, JingMatrix LSPosed (API 93 / 100), JingMatrix Vector (API 102), ReLSPosed, or LSPatch (non-root)
  - **Native API 102 (`api102` APK):** JingMatrix Vector or another native libxposed API 102 framework
- Google One (`com.google.android.apps.subscriptions.red`, verified against `1.191.571481160`, `1.335.1018429345`, `1.336.1024043136`, and `1.337.1029237232`) and Google Play Store (`com.android.vending`)

## Repository Layout

```text
.
├── .github/workflows/
│   ├── ci.yml                  # Spotless, dual-flavor unit tests, APK assembly, signature and metadata checks
│   └── release.yml             # Tag-driven pre-release and stable release publisher with SHA256SUMS.txt
├── app/src/
│   ├── main/
│   │   ├── java/io/github/sheikhmehraann/onepeek/
│   │   │   ├── OverlayController.kt  # Edge-to-edge Offers pill, activity filter, shared hook callbacks
│   │   │   ├── BillingSession.kt       # Menu, paced scanner, trial stacker, Plan A, checkout, sync
│   │   │   ├── BatchPolicy.kt          # Bounded concurrency, transient retry backoff, scan statistics
│   │   │   ├── TrialStackPolicy.kt     # Multi-trial cart selection, P15M exclusion, shortest-first ordering
│   │   │   ├── PlanAPolicy.kt          # Billing 9.1.0 multi-line item replacement state machine and store
│   │   │   ├── SubscriptionPolicy.kt   # Active Google One conflict detection and replacement eligibility checks
│   │   │   ├── AccountHint.kt          # Multi-account Play Billing accountName observer & selector
│   │   │   ├── SkuCatalog.kt           # 296-SKU catalog, Quick/Ultra/Full scan sets, live & custom SKUs
│   │   │   ├── OfferPricing.kt         # Compound ISO-8601 parser, OfferKind, EFT matcher, promo math, raw JSON meta
│   │   │   ├── HookDiagnostics.kt      # Runtime hook status, framework info, and shareable diagnostics report
│   │   │   └── ModuleResources.kt      # PackageManager -> AssetManager -> built-in English fallback resolver
│   │   └── res/                        # Vector launcher icon and English strings
│   ├── universal/                      # Classic Xposed API 82/93 entry point (assets/xposed_init + xposedmodule)
│   ├── api102/                         # Native libxposed API 102 entry point (META-INF/xposed/*)
│   └── test/                           # JUnit 4 tests for AccountHint, BatchPolicy, HookDiagnostics, OfferPricing, PlanAPolicy, SkuCatalog, SubscriptionPolicy, TrialStackPolicy
├── docs/architecture.md              # Flavor split, hook surface, billing engine, Google One 1.337 verification
├── CHANGELOG.md
└── LICENSE
```

## How Subscription and Trial Discovery Works

Google Play Billing has no "list all SKUs" RPC; Google One fetches plan SKUs dynamically from Google's servers and exchanges them with Google Play through `Bundle` lists. OnePeek covers known, Ultra 5x/20x, annual, student, and newly introduced subscriptions cleanly and reliably:

1. **Paced, fault-tolerant Play Billing scanner:** Queries Play Billing with bounded concurrency (`2` in-flight batches, `100 ms` pacing), `15 s` per-batch watchdog timeouts, automatic retries with backoff and reconnect on transient Play Store errors (`SERVICE_TIMEOUT`, `SERVICE_DISCONNECTED`, `SERVICE_UNAVAILABLE`, `ERROR`), a live progress dialog with a `Stop` button that displays already-collected offers, and partial-result preservation if individual batches fail.
2. **Three scan modes plus custom lookup:**
   - **Quick Scan:** 36 high-yield Ultra 5x/20x, `.m`, AI Pro/Plus/Student, EFT, and core storage SKUs plus any live-observed or custom SKUs (2 batches, finishes in ~1–2 seconds).
   - **Ultra Plans & Trials Scan:** All 79 Google AI Ultra 5x (20 TB) and Ultra 20x (30 TB) SKUs (5 paced batches).
   - **Full Catalog Scan:** All 296 categorized SKUs across 17 paced batches.
   - **Add Custom SKU:** Query arbitrary SKUs or full `subs:com.google.android.apps.subscriptions.red:<sku>` doc IDs on demand.
   - **Stack Free Trials by Tier (1 Checkout):** Queries 37 free-trial SKUs (including `g1.2tb.ai.15months_eft`, excluded by default) across `AI Pro`, `AI Plus (Helium)`, `2 TB`, `200 GB`, and `100 GB`, partitions results strictly by tier family (never mixing incompatible tiers), prefers generic non-OEM offers, enforces Play multi-line compatibility (auto-renewing, non-installment, identical recurring period such as `P1M`, excluding `P15M`), and provides an interactive checkbox picker with risk/conflict-isolation presets (`Recommended`, `Longest Single Trial (1 SKU)`, `Minimal Pair`, `Drop Longest`, `First/Second Half` bisect, and `Switch Account & Rescan`). Any Quick/Full scan with 2+ compatible same-tier `$0` trials also exposes **Stack Trials** directly in Offer List.
   - **Multi-Line Ultra (Plan A):** Guides the 3-stage Billing `9.1.0` item-level `SubscriptionProductReplacementParams` replacement flow (`P1M` regular lines: `g1.30gb + g1.workspace_addon` -> `g1.30gb + g1.ai.pro` -> `g1.ai.pro`) with clean-account Step 1 guard, promoted base-item Step 3 recognition, live subscription adoption, and persistent per-account stage tracking.
3. **Dual-direction passive live SKU capture:** Hooks `android.os.Bundle.putStringArrayList` (`ITEM_ID_LIST` and `SKU_SERIALIZED_DOCID_LIST`) and `android.os.Bundle.getStringArrayList` (`DETAILS_LIST` and `UNFETCHED_PRODUCT_LIST`) in isolated `try/catch` guards to record server-pushed SKUs without touching obfuscated Google One classes.
4. **Multi-account Play Billing binding:** Hooks `android.os.BaseBundle.putString` to observe the active `accountName` Google One sends to Google Play and attaches it to OnePeek's Billing `9.1.0` requests (`playBillingLibraryVersion == "9.1.0"`). Switch accounts directly from the main menu or inside the Offer List.
5. **Active & suspended subscriptions, unfetched eligibility stats, country readout & auto-monitored checkout:** Inspect current and suspended Google One Play Billing subscriptions (`queryPurchasesAsync` with `includeSuspendedSubscriptions(true)`), surface `UnfetchedProduct` denials (`NO_ELIGIBLE_OFFER` vs `PRODUCT_NOT_FOUND`) and the active Play Billing country (`getBillingConfigAsync`), jump straight to **Payments Activity** (`https://pay.google.com`) or **Play Subscriptions**, automatically re-verify post-checkout status at `30s`, `85s`, and `150s` against expected SKU/token baselines (plus one-tap **Recheck Status**) to detect server-side `0.00` revocations across single-SKU, trial-stack, and Plan A checkouts, or tap **Diagnostics & Last Report** (or long-press the `Offers` pill) to copy full hook health, framework API version, host version, billing country, account state, last scan stats, and last checkout outcome (`OnPurchasesUpdatedSubResponseCode` included).

Every returned offer is classified into `FREE_TRIAL` (with `EFT` tagging and multi-phase `Free -> Intro -> Recurring` display), `INTRO_PROMO` (with normalized daily-rate discount percentage), or `BASE_PLAN`, tagged with its server-side eligibility gate (`EFT / Partner Promo`, `Student Verification`, `5 TB Hardware / Promo Tier`, or `Standard Play Billing`), badged by Ultra sub-tier (`[ULTRA 20x]`, `[ULTRA 5x]`, `[ULTRA]`), and enriched in Offer Breakdown with billing currency (`priceCurrencyCode`), `installmentPlanDetails`, and `serializedDocid`. Before launching official Play checkout, OnePeek checks for conflicting active Google One subscriptions (offering Google Play's official `SubscriptionUpdateParams.ReplacementMode` flow, defaulting to `CHARGE_FULL_PRICE` first as recommended for promo/zero-cost plans), reconnects if needed, and refreshes the offer token against Google Play.

## Important Note on Post-Checkout `0.00` Refunds

Google Play Billing `queryProductDetailsAsync` returns SKU definitions for promotional and Extended Free Trial (`*_eft`) offers before Google One runs full server-side account eligibility validation. Both Google One `1.336` (Billing `9.2.0`) and `1.337` (Billing `9.2.1`) omit client-side `acknowledgePurchase()`; after checkout completes (even after Play issues a provisional receipt or welcome email), Google One's backend validates account/EFT eligibility and single-plan constraints server-side and may revoke ineligible, ungranted, or conflicting orders within 1–2 minutes with a `0.00` refund (or Google Payments / bank UPI Autopay may cancel the mandate). OnePeek cannot bypass server-side eligibility checks or issue server grants; check order status (`Refunded` vs `Canceled`) in [Google Payments Activity](https://pay.google.com).

## Installation

1. Download **`OnePeek-<version>-universal-release.apk`** from [Releases](https://github.com/sheikhmehraann/OnePeek/releases) (or **`OnePeek-<version>-api102-release.apk`** if you specifically want native libxposed API 102 on Vector) and verify its digest against `SHA256SUMS.txt`.
2. Install the APK and enable OnePeek in your Xposed manager with scope limited to Google One (`com.google.android.apps.subscriptions.red`).
3. Force-stop and reopen Google One.
4. Tap the **Offers** pill in the bottom-right corner (or long-press it to open Diagnostics).

Seeing an offer in the list does not guarantee account eligibility. Always verify the active Google Play account, trial length, renewal price, and first billing date on Google Play's checkout sheet.

## Building from Source

Requires JDK 21 and the Android SDK (`compileSdk 36`):

```bash
./gradlew spotlessCheck :app:testUniversalDebugUnitTest :app:testApi102DebugUnitTest :app:assembleUniversalRelease :app:assembleApi102Release
```

Optional environment variables for release signing:

- `ONEPEEK_KEYSTORE_PATH`
- `ONEPEEK_STORE_PASSWORD`
- `ONEPEEK_KEY_ALIAS`
- `ONEPEEK_KEY_PASSWORD`

## Release Process

- Pushing to `main` or opening a pull request triggers **CI** (Spotless check, unit tests on both flavors, debug/release APK builds, `apksigner` and `aapt2` metadata validation).
- Pushing a pre-release tag such as `v0.7.0-beta.1` triggers **Release** and publishes a GitHub Pre-Release with signed universal and api102 APKs plus `SHA256SUMS.txt`.
- Pushing a clean semver tag such as `v1.0.0` publishes a stable GitHub Release.
- Set repository secrets `SIGNING_KEYSTORE_BASE64`, `ONEPEEK_STORE_PASSWORD`, `ONEPEEK_KEY_ALIAS`, and `ONEPEEK_KEY_PASSWORD` to keep a fixed release signing key across builds; otherwise CI generates an ephemeral RSA-2048 keystore.

## License

MIT. See [LICENSE](LICENSE).
