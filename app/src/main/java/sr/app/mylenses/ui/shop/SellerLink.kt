package sr.app.mylenses.ui.shop

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.w

private val domainLabel = Regex("""[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?""")
private val domainSuffix = Regex("""[a-z]{2,63}""")
private val productPath = Regex("""/[a-z0-9][a-z0-9/-]*(?:\.html)?""")

internal fun StoreOffer.productUrl() = sellerLink(url, allowedDomains)

// Match the whole original string. Do not repair malformed links or infer a domain from the seller.
internal fun sellerLink(url: String?, allowedDomains: List<String>): String? {
    val host = allowedDomains.singleOrNull() ?: return null
    if (url == null || host.length > 253 || '.' !in host) return null
    if (!domainSuffix.matches(host.substringAfterLast('.')) || !host.split('.').all(domainLabel::matches)) return null
    val prefix = "https://$host"
    if (!url.startsWith(prefix) || url.length > prefix.length + 250) return null
    val path = url.substring(prefix.length)
    return url.takeIf { "//" !in path && productPath.matches(path) }
}

internal fun Context.openSellerPage(url: String): Boolean = try {
    startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
    true
} catch (failure: ActivityNotFoundException) {
    w(LogEvent.STORE_LINK_FAILED, failure)
    false
} catch (failure: SecurityException) {
    w(LogEvent.STORE_LINK_FAILED, failure)
    false
}
