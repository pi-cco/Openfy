package com.openfy.app.data.search

import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogClientKeyProviderTest {
    @Test
    fun extractsClientKeyFromWebClientHtml() {
        val key = "abcdefghijklmnopqrstuvwxyz0123456789ABCD"
        val html = """<html><script>var cfg = {"INNERTUBE_API_KEY":"$key"};</script></html>"""
        assertEquals(key, CatalogClientKeyProvider.extractKey(html))
    }

    @Test
    fun returnsEmptyWhenKeyIsAbsent() {
        assertEquals("", CatalogClientKeyProvider.extractKey("<html><body>No config</body></html>"))
    }
}
