# PaymentSDK — native Android plugin (builds to an AAR)

Reusable Android **library module** for the BlockBuilders payment gateway.
Native port of the Flutter plugin, with the same callbacks as the web widget
(`paymentwidget.js` v1.0.8).

Current version: **1.0.7** (set in `gradle.properties`).

```
PaymentSDK/
├── settings.gradle.kts
├── build.gradle.kts            ← plugin versions
├── gradle.properties           ← SDK_VERSION lives here
├── gradlew / gradlew.bat       ← Gradle wrapper, ready to run
├── release.sh                  ← ./release.sh 2.0.1
├── jitpack.yml
├── .github/workflows/publish.yml
├── USAGE_SAMPLE.kt             ← reference only, not part of the library
├── PUBLISHING.md               ← where to publish + versioning
├── CHANGELOG.md
└── paymentsdk/                 ← the library module (this becomes the AAR)
    ├── build.gradle.kts
    ├── consumer-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/ps/blockbuilders/payment/
        │   ├── PaymentConfig.kt
        │   ├── PaymentResult.kt
        │   ├── PaymentCallbacks.kt
        │   ├── PaymentActivity.kt
        │   ├── PaymentContract.kt
        │   └── PaymentSDK.kt
        └── res/
            ├── layout/activity_payment.xml
            └── drawable/ic_close.xml
```

minSdk 24 · compileSdk 34 · JDK 17 · Kotlin

---

## Build the AAR

1. Open the `PaymentSDK` folder in Android Studio, let it sync
   (first sync downloads Gradle 8.9 + AGP — needs internet).
2. Build:
   ```bash
   ./gradlew :paymentsdk:assembleRelease
   ```
3. Output: `paymentsdk/build/outputs/aar/paymentsdk-release.aar`

No Android Studio? Create `local.properties` with `sdk.dir=/path/to/Android/Sdk`
and run the same command.

---

## Add it to an app

Drop the AAR in `app/libs/`, then:
```kotlin
dependencies {
    implementation(files("libs/paymentsdk-release.aar"))

    // The AAR doesn't bundle its dependencies — the app must supply them:
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
}
```
No manifest edits needed — the INTERNET permission and `PaymentActivity` merge
in from the library.

For publishing to JitPack / GitHub Packages / Maven Central, see **PUBLISHING.md**.

---

## Use it — two entry points, pick one

### A. Web-style callbacks
Mirrors `PaymentWidget.init({...})`. Use when you want `onLoad` / `onPending`
while the screen is still open.

```kotlin
PaymentSDK.start(
    context = this,
    config = PaymentConfig(
        ereference = "ORDER_123",
        token = "your_token",
        url = "https://your-server.com/sign",
        clientVersion = "1.0.0",   // required: your app's version
    ),
    callbacks = object : PaymentCallbacks {
        override fun onSuccess(result: PaymentResult) {
            println("txn ${result.transactionId}, ${result.amount} ${result.currency}")
        }
        override fun onCancel(result: PaymentResult) {}
        override fun onFail(result: PaymentResult) {}
        override fun onPending(result: PaymentResult) {}  // screen stays open
    }
)
```

`url` is the signing endpoint on **your** server. Before every request, the
checkout POSTs `{ "body", "msgId" }` to it and expects `{ "signature" }` back. It
must be on HTTPS and allow the gateway's origin (CORS).

`clientVersion` is required: letters, digits and `. _ + -` only, up to 32
characters. An empty or invalid value returns an error result
(`Invalid config: …`) and the payment screen does not open.

| web widget | Android |
| --- | --- |
| `onLoad` | `onLoad()` — first page load only |
| `onSuccess` | `onSuccess(result)` |
| `onCancel` | `onCancel(result)` |
| `onFail` | `onFail(result)` |
| `onError` | `onError(result)` — payment errors *and* page-load failures |
| `onPending` | `onPending(result)` — not terminal |
| *(none)* | `onFinish(result)` — always last |

> Callbacks live in a singleton, so they **do not survive process death**.
> If that matters, use option B.

### B. Activity Result API
Idiomatic Android, survives process death.

```kotlin
private val paymentLauncher =
    registerForActivityResult(PaymentContract()) { result ->
        if (result.isSuccess) { /* ... */ }
    }

paymentLauncher.launch(config)
```

Full example of both: `USAGE_SAMPLE.kt`.

---

## The result object

```kotlin
result.status          // SUCCESS | ERROR | CANCEL | PENDING
result.message
result.reference
result.orderReference
result.transactionId
result.amount          // String; result.amountValue for Double?
result.currency
result.timestamp
result.extras          // anything unmapped, incl. the nested "data" as raw JSON
result.rawJson         // exact payload the gateway sent
```

---

## How results arrive

The injected bridge listens on **two transports**, so one gateway build drives
web, Android and iOS with no user-agent branching:

1. `payment-result` CustomEvent — the WebView/SDK path.
2. `postMessage` — the same path the web widget uses. Inside a WebView there's
   no parent frame, so the gateway's `window.parent.postMessage(...)` lands back
   on the same window.

Only the gateway can send a result. The bridge runs on the gateway's own address
alone, takes a `postMessage` only from the gateway's own window and with its
marker, and passes it on with a key made for that session. A result
from an embedded frame or an outside page is ignored.

Identical payloads are de-duped in JS, so a gateway firing both won't
double-report. The bridge is re-injected on every page load, because the gateway
navigates internally (select → card / iburaq / esadad → success / cancel).

The gateway URL also gets a `_t` cache-buster, matching the web widget.

---

## Notes

- Change the gateway URL: `SERVER_URL` in `PaymentActivity.kt`.
- The close button and system back ask the gateway first. After a payment has
  gone through they return `SUCCESS`; before that, `CANCEL`. Back on the open
  invoice returns to the confirmation.
- Google Pay is part of the card form and needs nothing from the app. The phone
  needs Google Play services 25.18.30 and Android System WebView 137, or later.
- `PENDING` deliberately keeps the screen open so the user sees the gateway's
  processing view.
