package ps.blockbuilders.payment

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.IntentCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import java.lang.ref.WeakReference
import java.util.UUID

/**
 * The payment screen. Loads the gateway in a WebView and listens for the
 * result on two transports (see [bridgeScript]).
 *
 * Results are delivered both ways, so either entry point works:
 *  - [PaymentContract] — via the Activity Result API
 *  - [PaymentSDK.start] — via [PaymentCallbacks]
 */
class PaymentActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var errorContainer: View
    private lateinit var errorText: TextView

    private lateinit var config: PaymentConfig
    private var finished = false
    private var didFireOnLoad = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private var askingGateway = false

    /**
     * Proves to [JsBridge] that a message comes from [bridgeScript].
     *
     * Android exposes a JavascriptInterface to every frame on the page, the
     * card form's included, and gives no way to tell which one called. Only
     * the bridge script is handed this key.
     */
    private val bridgeKey = UUID.randomUUID().toString()

    private val callbacks: PaymentCallbacks?
        get() = PaymentCallbackHolder.callbacks

    companion object {
        const val EXTRA_CONFIG = "ps.blockbuilders.payment.CONFIG"
        const val EXTRA_RESULT = "ps.blockbuilders.payment.RESULT"

        private const val TAG = "PaymentSDK"
        private const val SERVER_URL = "https://portaltest.qredit.tech/plugin/"
        private const val CHANNEL = "PaymentChannel"

        /** `scheme://host` of [SERVER_URL], as `location.origin` writes it. */
        private val GATEWAY_ORIGIN = Uri.parse(SERVER_URL).run { "$scheme://$encodedAuthority" }

        /**
         * The marker the gateway puts on everything it posts
         * (`MerchantPaymentCallback.sourceId`). Part of its public contract.
         */
        private const val GATEWAY_SOURCE = "qredit-payment-gateway"

        /** How long the page gets to answer [askGateway] before we cancel. */
        private const val GATEWAY_ANSWER_MS = 1500L

        /**
         * Listens on BOTH transports the gateway may use:
         *
         *  1. `payment-result` CustomEvent — the SDK/WebView path.
         *  2. `postMessage` — the same path paymentwidget.js uses on the web.
         *     Inside a WebView there is no parent frame, so the gateway's
         *     `window.parent.postMessage(...)` lands back on this window.
         *
         * Listening to both means one gateway build drives web, Android and iOS
         * with no user-agent branching. Duplicate payloads are de-duped here so
         * a gateway that fires both transports doesn't double-report.
         *
         * Only the gateway may end the session, so the script does nothing on
         * any other page, such as a bank's or Sadad Gate's own, and [key] never
         * leaves it.
         */
        private fun bridgeScript(key: String) = """
            (function() {
              if (window.location.origin !== '$GATEWAY_ORIGIN') return;
              if (window.__paymentBridgeInstalled) return;
              window.__paymentBridgeInstalled = true;

              var lastPayload = null;

              function post(payload) {
                try {
                  if (window.$CHANNEL) { $CHANNEL.postMessage(payload, '$key'); }
                } catch (err) {
                  console.error('PaymentSDK bridge error:', err);
                }
              }

              function forward(raw) {
                if (!raw) return;
                var d = raw;
                if (typeof d === 'string') {
                  try { d = JSON.parse(d); } catch (e) { return; }
                }
                if (!d || typeof d.status !== 'string') return;

                var s = JSON.stringify(d);
                if (s === lastPayload) return;   // de-dupe both transports
                lastPayload = s;
                post(s);
              }

              window.addEventListener('payment-result', function(e) {
                forward(e.detail);
              });

              // Any embedded frame can post here, and CyberSource's card form
              // does, some of it with a `status` of its own. The gateway posts
              // from this window, with its marker.
              window.addEventListener('message', function(e) {
                if (e.source !== window) return;
                var d = e.data;
                if (typeof d === 'string') {
                  try { d = JSON.parse(d); } catch (err) { return; }
                }
                if (d && d.source === '$GATEWAY_SOURCE') forward(d);
              });
            })();
        """
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_payment)

        bindViews()

        val cfg = IntentCompat.getParcelableExtra(
            intent, EXTRA_CONFIG, PaymentConfig::class.java
        )
        if (cfg == null) {
            finishWith(PaymentResult.error("Missing payment config"))
            return
        }
        config = cfg

        val validationError = config.validate()
        if (validationError != null) {
            finishWith(PaymentResult.error("Invalid config: $validationError"))
            return
        }

        setupToolbar()
        setupBackHandling()
        setupWebView()
        loadPayment()
    }

    override fun onPause() {
        super.onPause()
        // Suspends the WebView's JavaScript, timers and rendering. The gateway
        // polls the payment status every five seconds; without this it keeps
        // polling through a phone call or while the user is in another app.
        if (::webView.isInitialized) webView.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) webView.onResume()
    }

    override fun onDestroy() {
        // Release the callbacks once this screen is genuinely going away.
        if (isFinishing) {
            PaymentCallbackHolder.callbacks = null
        }
        teardownWebView()
        super.onDestroy()
    }

    /**
     * Releases the WebView.
     *
     * `finish()` alone does not do this. A WebView owns a native counterpart
     * and a renderer process that live until `destroy()` is called, and until
     * then its JavaScript keeps running — so the gateway's five-second poll
     * carries on against a screen the customer already closed.
     *
     * The order is not arbitrary:
     *  - the bridge goes first, so no message can arrive mid-teardown;
     *  - `about:blank` stops scripts and timers that are already queued;
     *  - the view leaves the hierarchy before `destroy()`, because the
     *    platform forbids calling anything on a WebView afterwards.
     *
     * Guarded on initialisation: `onCreate` can reject a bad config and finish
     * before the views are ever bound, and a `lateinit` read would throw.
     */
    private fun teardownWebView() {
        if (!::webView.isInitialized) return

        mainHandler.removeCallbacksAndMessages(null)
        webView.removeJavascriptInterface(CHANNEL)
        webView.stopLoading()
        webView.loadUrl("about:blank")
        webView.webChromeClient = null
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
    }

    private fun bindViews() {
        webView = findViewById(R.id.paymentWebView)
        progressBar = findViewById(R.id.paymentProgress)
        errorContainer = findViewById(R.id.errorContainer)
        errorText = findViewById(R.id.errorText)
        findViewById<Button>(R.id.retryButton).setOnClickListener {
            errorContainer.visibility = View.GONE
            loadPayment()
        }
    }

    private fun setupToolbar() {
        val toolbar = findViewById<Toolbar>(R.id.paymentToolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.title = "Payment"
        toolbar.setNavigationOnClickListener { askGateway(leaving = true) }
    }

    private fun setupBackHandling() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = askGateway(leaving = false)
        })
    }

    /**
     * Lets the gateway answer the back key and the close button, and cancels
     * when it has nothing to say.
     *
     * Only the page knows where the customer is. Once a payment has gone
     * through, leaving is a success and not a cancel, and back on the open
     * invoice returns to the confirmation. The page answers `true` when it
     * dealt with the press; a success then arrives through [onJsMessage].
     *
     * A gateway without the function, an error page and a page that does not
     * answer in time all end in a cancel, so the customer can always leave.
     */
    private fun askGateway(leaving: Boolean) {
        if (finished || askingGateway) return
        askingGateway = true

        val giveUp = Runnable {
            askingGateway = false
            finishWith(PaymentResult.cancel())
        }
        mainHandler.postDelayed(giveUp, GATEWAY_ANSWER_MS)

        webView.evaluateJavascript(
            "typeof window.qreditCheckoutBack === 'function'" +
                " && window.qreditCheckoutBack($leaving) === true"
        ) { answer ->
            if (!askingGateway) return@evaluateJavascript
            mainHandler.removeCallbacks(giveUp)
            askingGateway = false
            if (answer != "true") finishWith(PaymentResult.cancel())
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
        }
        enableGooglePay()

        webView.addJavascriptInterface(JsBridge(this, bridgeKey), CHANNEL)

        webView.webViewClient = object : WebViewClient() {

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                showLoading(true)
                errorContainer.visibility = View.GONE
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                showLoading(false)
                // Re-inject on every load — the gateway navigates internally
                // and the listener does not survive those navigations.
                view?.evaluateJavascript(bridgeScript(bridgeKey), null)

                // Mirrors the web widget's onLoad, which fires once per init.
                if (!didFireOnLoad) {
                    didFireOnLoad = true
                    callbacks?.onLoad()
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    showError(error?.description?.toString() ?: "Something went wrong")
                }
            }
        }
    }

    /**
     * Lets the card form offer Google Pay.
     *
     * Google Pay reaches the phone's payment sheet through the Payment Request
     * API, which a WebView keeps off by default. The `queries` in the manifest
     * are the other half. On a WebView too old for it nothing changes: the
     * customer still pays by typing the card.
     */
    private fun enableGooglePay() {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.PAYMENT_REQUEST)) {
            WebSettingsCompat.setPaymentRequestEnabled(webView.settings, true)
        }
    }

    private fun loadPayment() {
        val builder = Uri.parse(SERVER_URL).buildUpon()
        config.toQueryParams().forEach { (k, v) -> builder.appendQueryParameter(k, v) }
        // Cache-buster, same as the web widget's `_t` param — stops the WebView
        // serving a stale gateway page.
        builder.appendQueryParameter("_t", System.currentTimeMillis().toString())
        webView.loadUrl(builder.build().toString())
    }

    /** Handles messages posted from the web page via the JS bridge. */
    private fun onJsMessage(message: String) {
        val result = try {
            PaymentResult.fromJson(message)
        } catch (e: Exception) {
            Log.d(TAG, "failed to parse JS message – ${e.message}")
            return
        }

        // `pending` is NOT terminal — keep the screen open so the user sees
        // the gateway's processing view. Same as the web widget's onPending.
        if (result.isPending) {
            Log.d(TAG, "status pending — staying on screen")
            callbacks?.onPending(result)
            return
        }

        finishWith(result)
    }

    private fun showLoading(loading: Boolean) {
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun showError(description: String) {
        showLoading(false)
        errorText.text = description
        errorContainer.visibility = View.VISIBLE

        // The web widget routes iframe-load failures to onError too. This is
        // NOT terminal — the user can still tap Retry.
        callbacks?.onError(PaymentResult.error(description))
    }

    /** Dispatches callbacks, returns the result to the caller, and closes (once). */
    private fun finishWith(result: PaymentResult) {
        if (finished) return
        finished = true

        callbacks?.let { cb ->
            when (result.status) {
                PaymentStatus.SUCCESS -> cb.onSuccess(result)
                PaymentStatus.CANCEL -> cb.onCancel(result)
                PaymentStatus.ERROR -> {
                    // Web fires both onFail and onError for a failed payment.
                    cb.onFail(result)
                    cb.onError(result)
                }
                PaymentStatus.PENDING -> cb.onPending(result)
            }
            cb.onFinish(result)
        }

        setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_RESULT, result))
        finish()
    }

    /**
     * JS interface exposed as `window.PaymentChannel`. Its methods run on a
     * background thread, so hop to the UI thread before touching views.
     *
     * Deliberately NOT an `inner` class. A JavascriptInterface is retained by
     * the WebView's native side, and an inner class would drag its outer
     * instance along with it — keeping an entire destroyed Activity in memory
     * for as long as the WebView survived. A weak reference cannot.
     *
     * This is belt and braces alongside [teardownWebView], which removes the
     * interface outright. Either alone would do; both together mean a mistake
     * in one is not a leak.
     */
    private class JsBridge(activity: PaymentActivity, private val key: String) {
        private val activityRef = WeakReference(activity)

        /** Ignores any caller that does not have the session's [bridgeKey]. */
        @JavascriptInterface
        fun postMessage(message: String, key: String) {
            if (key != this.key) return
            val activity = activityRef.get() ?: return
            if (activity.isFinishing || activity.isDestroyed) return
            activity.runOnUiThread { activity.onJsMessage(message) }
        }
    }
}
