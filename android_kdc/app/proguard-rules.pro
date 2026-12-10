# Jembatan JavaScript -> Kotlin harus tetap utuh setelah minify.
-keepclassmembers class com.kukuh.kdc.MainActivity$ScrollBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
