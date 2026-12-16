// ============================================================================
// Reference sample — NOT part of the library. Copy what you need.
// Two entry points; pick ONE.
// ============================================================================

import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import ps.blockbuilders.payment.PaymentCallbacks
import ps.blockbuilders.payment.PaymentConfig
import ps.blockbuilders.payment.PaymentContract
import ps.blockbuilders.payment.PaymentResult
import ps.blockbuilders.payment.PaymentSDK
import ps.blockbuilders.payment.PaymentStatus

class CheckoutActivity : AppCompatActivity() {

    private val config = PaymentConfig(
        ereference = "ORDER_123",
        token = "your_token",
        url = "https://your-server.com/sign",
        lang = "en",
        clientVersion = "1.0.0"   // required: your app's version
    )

    // ------------------------------------------------------------------
    // OPTION A — web-style callbacks (mirrors PaymentWidget.init({...}))
    // Use when you want onLoad / onPending while the screen is still open.
    // ------------------------------------------------------------------
    private fun payWithCallbacks() {
        PaymentSDK.start(
            context = this,
            config = config,
            callbacks = object : PaymentCallbacks {

                override fun onLoad() {
                    // Gateway page rendered for the first time.
                }

                override fun onSuccess(result: PaymentResult) {
                    toast("Paid — txn ${result.transactionId}, ${result.amount} ${result.currency}")
                }

                override fun onCancel(result: PaymentResult) {
                    toast("Cancelled")
                }

                override fun onFail(result: PaymentResult) {
                    toast("Failed: ${result.message}")
                }

                override fun onError(result: PaymentResult) {
                    // Payment errors AND gateway page-load failures.
                    // Page-load failures are NOT terminal — Retry is still shown.
                }

                override fun onPending(result: PaymentResult) {
                    // Screen stays open on the gateway's processing view.
                    // May fire more than once.
                }

                override fun onFinish(result: PaymentResult) {
                    // Always last, once, for a terminal result.
                }
            }
        )
    }

    // ------------------------------------------------------------------
    // OPTION B — Activity Result API (idiomatic, survives process death)
    // Register as a property, before the Activity reaches STARTED.
    // ------------------------------------------------------------------
    private val paymentLauncher =
        registerForActivityResult(PaymentContract()) { result ->
            when (result.status) {
                PaymentStatus.SUCCESS -> toast("Paid — txn ${result.transactionId}")
                PaymentStatus.CANCEL -> toast("Cancelled")
                PaymentStatus.ERROR -> toast("Error: ${result.message}")
                PaymentStatus.PENDING -> Unit // not normally delivered here
            }
        }

    private fun payWithContract() {
        paymentLauncher.launch(config)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_checkout)

        findViewById<Button>(R.id.payButton).setOnClickListener {
            payWithCallbacks()   // or payWithContract()
        }
    }

    private fun toast(msg: String) =
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
