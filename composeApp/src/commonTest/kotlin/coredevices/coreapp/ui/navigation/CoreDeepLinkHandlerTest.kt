package coredevices.coreapp.ui.navigation

import CommonRoutes
import com.eygraber.uri.Uri
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// handle() itself isn't exercised here because its fallback path constructs a
// NavUri (android.net.Uri on Android), which isn't available in JVM unit tests.
class CoreDeepLinkHandlerTest {
    private val handler = CoreDeepLinkHandler()

    private fun routeFor(uri: String) = handler.routeFor(Uri.parse(uri))

    @Test
    fun speechModelDeepLinkOpensTheDownloadDialog() {
        assertEquals(CommonRoutes.SpeechModelDownloadDialog, routeFor(CommonRoutes.SPEECH_MODEL_DOWNLOAD_DEEP_LINK))
    }

    @Test
    fun wrongSchemeHostOrPathDoesNotParse() {
        assertNull(routeFor("pebble://deep-link/speech-model-download"))
        assertNull(routeFor("pebblecore://other/speech-model-download"))
        assertNull(routeFor("pebblecore://deep-link/unknown"))
    }
}
