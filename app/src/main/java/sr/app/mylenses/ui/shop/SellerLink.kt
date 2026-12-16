package sr.app.mylenses.ui.shop

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.w
import java.net.URI

// Keep unknown sellers visible, but enable navigation only for verified storefronts.
private val storefronts = mapOf(
    "adrialenti" to "www.adrialenti.it",
    "lentiamo" to "www.lentiamo.it",
    "mille" to "www.1000lenti.it",
    "sconta" to "scontaocchiali.it",
    "spegetti" to "spegettiottica.it",
    "salmoiraghi" to "www.salmoiraghievigano.it"
)
private val productPath = Regex("""/[a-z0-9][a-z0-9/-]*(?:\.html)?""")

internal fun StoreOffer.productUrl(): String? {
    val host = storefronts[shopId] ?: return null
    // StoreOffer already checks URI syntax. Match the entire URL to exclude extra parameters.
    val path = URI.create(url).rawPath
    if (path.length > 250 || "//" in path || !productPath.matches(path)) return null
    return url.takeIf { it == "https://$host$path" }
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
