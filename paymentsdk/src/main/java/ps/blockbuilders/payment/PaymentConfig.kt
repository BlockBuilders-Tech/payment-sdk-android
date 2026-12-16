package ps.blockbuilders.payment

import android.net.Uri
import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * What the gateway accepts as a version (_captureClientVersion in its
 * nav.dart). It drops anything else without an error, and the backend would
 * then get an empty or an older Client-Version, so a bad value is refused in
 * [PaymentConfig.validate]. The web widget applies the same rule.
 */
private val CLIENT_VERSION_FORMAT = Regex("[A-Za-z0-9._+-]{1,32}")

/**
 * Configuration for initiating a payment session.
 *
 * @property url The signing endpoint on your server. The checkout calls it before
 *   every request to get the request's signature.
 * @property clientVersion Required. The version of your app, e.g. "1.0.0":
 *   letters, digits and `. _ + -` only, up to 32 characters. The gateway sends
 *   it as the `Client-Version` header on every backend call.
 */
@Parcelize
data class PaymentConfig(
    val ereference: String,
    val token: String,
    val url: String,
    val lang: String = "en",
    // Last on purpose: before `lang`, an existing positional call
    // PaymentConfig(ref, token, url, "ar") would still compile and send "ar"
    // as the version. No default, so old code fails to compile instead.
    val clientVersion: String
) : Parcelable {

    /** Basic validation before launching the payment screen. Returns null when valid. */
    fun validate(): String? {
        if (ereference.trim().isEmpty()) return "ereference is required"
        if (token.trim().isEmpty()) return "token is required"
        if (url.trim().isEmpty()) return "url is required"

        val uri = runCatching { Uri.parse(url) }.getOrNull()
        if (uri == null || uri.scheme.isNullOrEmpty()) return "url is not a valid URL"

        if (clientVersion.trim().isEmpty()) return "clientVersion is required"
        if (!CLIENT_VERSION_FORMAT.matches(clientVersion.trim())) {
            return "clientVersion must be a version such as \"1.0.0\" " +
                "(letters, digits and . _ + - only, up to 32 characters)"
        }

        return null // null == valid
    }

    fun toQueryParams(): Map<String, String> = mapOf(
        "ereference" to ereference,
        "token" to token,
        "url" to url,
        "lang" to lang,
        "clientVersion" to clientVersion.trim()
    )
}
