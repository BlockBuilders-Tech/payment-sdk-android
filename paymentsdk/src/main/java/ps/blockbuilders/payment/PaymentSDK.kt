package ps.blockbuilders.payment

import android.app.Activity
import android.content.Context
import android.content.Intent

/**
 * Web-style entry point — the closest analogue to `PaymentWidget.init({...})`.
 *
 * ```kotlin
 * PaymentSDK.start(
 *     context = this,
 *     config = PaymentConfig(
 *         ereference = "ORDER_123",
 *         token = "your_token",
 *         url = "https://your-server.com/sign",
 *         clientVersion = "1.0.0", // your app's version
 *     ),
 *     callbacks = object : PaymentCallbacks {
 *         override fun onSuccess(result: PaymentResult) { /* ... */ }
 *         override fun onCancel(result: PaymentResult)  { /* ... */ }
 *         override fun onFail(result: PaymentResult)    { /* ... */ }
 *         override fun onPending(result: PaymentResult) { /* ... */ }
 *     }
 * )
 * ```
 *
 * Prefer [PaymentContract] if you want the idiomatic Activity Result API, which
 * also survives process death. Both drive the same [PaymentActivity]; pick one.
 */
object PaymentSDK {

    /** Version of this SDK, e.g. "2.0.0". Not what is sent as `clientVersion`. */
    @JvmField
    val VERSION: String = BuildConfig.SDK_VERSION

    /**
     * Validates [config], then launches the payment screen and reports progress
     * through [callbacks].
     *
     * An invalid config never shows UI — it reports `onError` + `onFinish`
     * immediately, matching the web widget's fail-fast validation.
     */
    @JvmStatic
    fun start(
        context: Context,
        config: PaymentConfig,
        callbacks: PaymentCallbacks
    ) {
        val validationError = config.validate()
        if (validationError != null) {
            val result = PaymentResult.error("Invalid config: $validationError")
            callbacks.onError(result)
            callbacks.onFinish(result)
            return
        }

        PaymentCallbackHolder.callbacks = callbacks

        val intent = Intent(context, PaymentActivity::class.java)
            .putExtra(PaymentActivity.EXTRA_CONFIG, config)

        // startActivity from a non-Activity context requires a new task.
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        context.startActivity(intent)
    }

    /** Detaches any pending callbacks. Rarely needed; the SDK clears them itself. */
    @JvmStatic
    fun clearCallbacks() {
        PaymentCallbackHolder.callbacks = null
    }
}
