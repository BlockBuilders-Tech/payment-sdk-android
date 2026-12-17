package ps.blockbuilders.payment

import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.content.IntentCompat

/**
 * The main entry point for the Payment SDK — the native equivalent of the
 * Flutter `PaymentWidget.startPayment(...)`.
 *
 * Usage from a host Activity or Fragment:
 * ```
 * private val paymentLauncher =
 *     registerForActivityResult(PaymentContract()) { result ->
 *         if (result.isSuccess) { /* handle success */ }
 *     }
 *
 * // then, on a button tap:
 * paymentLauncher.launch(
 *     PaymentConfig(
 *         ereference = "ORDER_123",
 *         token = "your_token",
 *         url = "https://your-server.com/sign",
 *         clientVersion = "1.0.0", // your app's version
 *     )
 * )
 * ```
 *
 * Config is validated inside [PaymentActivity]; an invalid config returns an
 * error [PaymentResult] instead of showing the WebView.
 */
class PaymentContract : ActivityResultContract<PaymentConfig, PaymentResult>() {

    override fun createIntent(context: Context, input: PaymentConfig): Intent =
        Intent(context, PaymentActivity::class.java)
            .putExtra(PaymentActivity.EXTRA_CONFIG, input)

    override fun parseResult(resultCode: Int, intent: Intent?): PaymentResult {
        val result = intent?.let {
            IntentCompat.getParcelableExtra(
                it, PaymentActivity.EXTRA_RESULT, PaymentResult::class.java
            )
        }
        // No result (e.g. the screen was dismissed by the system) -> cancel,
        // matching the Flutter SDK's "pop with null == cancel" behaviour.
        return result ?: PaymentResult(PaymentStatus.CANCEL, PaymentResult.CLOSED_WITHOUT_RESULT)
    }
}
