package sr.app.mylenses.ui.shop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SellerLinkTest {
    private val host = "shop-1.example.test"
    private val page = "https://$host/pack-30-lenses/"

    @Test
    fun exactStorefrontAndProductPathArePreservedWithoutAStaticMerchantList() {
        for (url in listOf(page, "https://$host/optics/pack-30.html", "https://$host/30")) {
            assertEquals(url, sellerLink(url, listOf(host)))
        }
    }

    @Test
    fun absentOrAmbiguousAuthorizationDisablesOpening() {
        assertNull(sellerLink(null, emptyList()))
        assertNull(sellerLink(null, listOf(host)))
        assertNull(sellerLink(page, emptyList()))
        assertNull(sellerLink(page, listOf("example.test")))
        assertNull(sellerLink(page, listOf(host, "other.test")))
    }

    @Test
    fun malformedHostsAndUrlsAreInert() {
        for (domain in listOf(
            "localhost", "127.0.0.1", "shop.test.", "-shop.test", "shop-.test", "*.example.test",
            "shop..test", "shop.test:443", "user@shop.test", "shop.test/redirect", "sĥop.test",
            "shop.test?x=1", "shop.test#section", "a".repeat(64) + ".test"
        )) {
            assertNull(domain, sellerLink("https://$domain/lenses", listOf(domain)))
        }
        for (url in listOf(
            "", "http://$host/item", "https://sub.$host/item", "https://$host.other.test/item",
            "https://$host@other.test/item", "https://$host:443/item", "https://$host/",
            "https://$host/..", "https://$host/redirect%2fother", "https://$host/a\\b", "$page/next",
            "$page?tracking=abc", "$page#anchor", "$page\n", page + "a".repeat(250)
        )) {
            assertNull(url, sellerLink(url, listOf(host)))
        }
    }
}
