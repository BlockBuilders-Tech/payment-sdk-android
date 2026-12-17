package ps.blockbuilders.payment

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import org.json.JSONObject

enum class PaymentStatus {
    SUCCESS,
    ERROR,
    CANCEL,
    PENDING
}

/**
 * Result of a payment session.
 *
 * Fields mirror the gateway's `MerchantPaymentCallback` payload, the same one
 * the web widget receives:
 * `{ status, reference, orderReference, transactionId, amount, currency,
 *    message, timestamp, data }`
 */
@Parcelize
data class PaymentResult(
    val status: PaymentStatus,
    val message: String? = null,
    val reference: String? = null,
    val orderReference: String? = null,
    val transactionId: String? = null,
    val amount: String? = null,
    val currency: String? = null,
    val timestamp: String? = null,
    /**
     * Any field not mapped above, as strings. The gateway's nested `data`
     * object lands here under the key `"data"`, as raw JSON.
     */
    val extras: Map<String, String> = emptyMap(),
    /** The exact JSON the gateway sent, for logging or custom parsing. */
    val rawJson: String? = null
) : Parcelable {

    val isSuccess: Boolean get() = status == PaymentStatus.SUCCESS
    val isError: Boolean get() = status == PaymentStatus.ERROR
    val isCancelled: Boolean get() = status == PaymentStatus.CANCEL
    val isPending: Boolean get() = status == PaymentStatus.PENDING

    /** [amount] parsed as a number, or null if absent/unparseable. */
    val amountValue: Double? get() = amount?.toDoubleOrNull()

    @Deprecated(
        "Renamed to extras — 'data' collided with the gateway's own data field.",
        ReplaceWith("extras")
    )
    val data: Map<String, String> get() = extras

    override fun toString(): String =
        "PaymentResult(status=$status, message=$message, reference=$reference, " +
            "transactionId=$transactionId, amount=$amount $currency, extras=$extras)"

    companion object {

        private val MAPPED_KEYS = setOf(
            "status", "message", "reference", "orderReference",
            "transactionId", "amount", "currency", "timestamp"
        )

        fun success(message: String? = null, extras: Map<String, String> = emptyMap()) =
            PaymentResult(PaymentStatus.SUCCESS, message, extras = extras)

        fun error(message: String? = null) =
            PaymentResult(PaymentStatus.ERROR, message)

        /**
         * The customer left the payment screen (back or the close button)
         * before paying. Nothing is cancelled on the backend: the payment
         * request stays as it was, so the message must not say "cancelled".
         */
        fun cancel() =
            PaymentResult(PaymentStatus.CANCEL, CLOSED_BY_CUSTOMER)

        internal const val CLOSED_BY_CUSTOMER =
            "The customer closed the payment screen before completing the payment. " +
                "The payment request was not cancelled."

        /** The screen ended with no result, without the customer closing it. */
        internal const val CLOSED_WITHOUT_RESULT =
            "The payment screen closed before the payment was completed. " +
                "The payment request was not cancelled."

        /**
         * Parses the gateway payload delivered through the JS bridge.
         * Status matching is case-insensitive and accepts common synonyms.
         */
        fun fromJson(raw: String): PaymentResult {
            val obj = JSONObject(raw)

            fun str(key: String): String? =
                if (obj.has(key) && !obj.isNull(key)) {
                    obj.get(key).toString().takeIf { it.isNotEmpty() }
                } else {
                    null
                }

            val status = when (obj.optString("status").trim().lowercase()) {
                "success", "paid", "completed" -> PaymentStatus.SUCCESS
                "cancel", "cancelled", "canceled" -> PaymentStatus.CANCEL
                "pending", "processing" -> PaymentStatus.PENDING
                else -> PaymentStatus.ERROR
            }

            val extras = HashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key !in MAPPED_KEYS && !obj.isNull(key)) {
                    extras[key] = obj.get(key).toString()
                }
            }

            return PaymentResult(
                status = status,
                message = str("message"),
                reference = str("reference"),
                orderReference = str("orderReference"),
                transactionId = str("transactionId"),
                amount = str("amount"),
                currency = str("currency"),
                timestamp = str("timestamp"),
                extras = extras,
                rawJson = raw
            )
        }
    }
}
