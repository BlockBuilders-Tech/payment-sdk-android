package ps.blockbuilders.payment

/**
 * Web-style callbacks, mirroring `PaymentWidget.init({ onSuccess, onCancel, ... })`
 * from paymentwidget.js v1.0.8.
 *
 * Every method has a default empty body, so implement only what you need.
 *
 * Mapping to the web widget:
 * | web            | here                                      |
 * |----------------|-------------------------------------------|
 * | `onLoad`       | [onLoad] — first successful page load only |
 * | `onSuccess`    | [onSuccess]                               |
 * | `onCancel`     | [onCancel]                                |
 * | `onFail`       | [onFail]                                  |
 * | `onError`      | [onError] — payment errors *and* page-load failures |
 * | `onPending`    | [onPending] — screen stays open           |
 * | *(none)*       | [onFinish] — always last for a terminal result |
 *
 * All methods are invoked on the main thread.
 */
interface PaymentCallbacks {

    /** The gateway page finished loading for the first time. */
    fun onLoad() {}

    /** Terminal. Payment completed. */
    fun onSuccess(result: PaymentResult) {}

    /** Terminal. User cancelled (close button, system back, or gateway cancel). */
    fun onCancel(result: PaymentResult) {}

    /** Terminal. Payment failed. Fires alongside [onError], like the web widget. */
    fun onFail(result: PaymentResult) {}

    /**
     * Payment failed, OR the gateway page could not be loaded.
     * Matches the web widget, where `onError` covers both cases.
     * Page-load failures are delivered as a synthesized error result and are
     * NOT terminal — the user can still tap Retry.
     */
    fun onError(result: PaymentResult) {}

    /**
     * Gateway reported `pending`. NOT terminal — the payment screen stays open
     * so the user can watch the gateway's processing view.
     */
    fun onPending(result: PaymentResult) {}

    /** Always called once, last, with the terminal result before the screen closes. */
    fun onFinish(result: PaymentResult) {}
}

/**
 * Holds the callbacks between [PaymentSDK.start] and [PaymentActivity].
 *
 * Callbacks are not Parcelable, so they can't travel in an Intent. This holder
 * is cleared as soon as the payment screen finishes.
 *
 * Caveat: if Android kills the process mid-payment, the callbacks are lost.
 * Use [PaymentContract] instead if you need to survive process death — it
 * delivers the result through the Activity Result API.
 */
internal object PaymentCallbackHolder {
    @Volatile
    var callbacks: PaymentCallbacks? = null
}
