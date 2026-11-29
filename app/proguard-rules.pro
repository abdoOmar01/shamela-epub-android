# Methods called from JavaScript through addJavascriptInterface.
-keepclassmembers class app.shamelaepub.engine.EngineBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
