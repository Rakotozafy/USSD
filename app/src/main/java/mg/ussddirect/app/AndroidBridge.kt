package mg.ussddirect.app.bridge

import android.webkit.JavascriptInterface

class AndroidBridge(
    private val onOpenNativeScreen: () -> Unit
) {

    @JavascriptInterface
    fun ouvrirApplicationNative() {
        onOpenNativeScreen()
    }
}