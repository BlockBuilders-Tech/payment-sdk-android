package ps.blockbuilders.payment

import android.net.Uri
import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/** Configuration for initiating a payment session. */
@Parcelize
data class PaymentConfig(
    val ereference: String,
    val token: String,
    val url: String,
    val lang: String = "en"
) : Parcelable {

    /** Basic validation before launching the payment screen. Returns null when valid. */
    fun validate(): String? {
        if (ereference.trim().isEmpty()) return "ereference is required"
        if (token.trim().isEmpty()) return "token is required"
        if (url.trim().isEmpty()) return "url is required"

        val uri = runCatching { Uri.parse(url) }.getOrNull()
        if (uri == null || uri.scheme.isNullOrEmpty()) return "url is not a valid URL"

        return null // null == valid
    }

    fun toQueryParams(): Map<String, String> = mapOf(
        "ereference" to ereference,
        "token" to token,
        "url" to url,
        "lang" to lang
    )
}
