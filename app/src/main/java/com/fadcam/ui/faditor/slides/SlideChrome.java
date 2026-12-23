package com.fadcam.ui.faditor.slides;

import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.WebChromeClient;
import android.webkit.WebView;

/** A card can't put up a box of its own over the app (it could pretend to be the app and ask for something). */
class SlideChrome extends WebChromeClient {
    @Override public boolean onJsAlert(WebView v, String url, String message, JsResult r) { r.cancel(); return true; }
    @Override public boolean onJsConfirm(WebView v, String url, String message, JsResult r) { r.cancel(); return true; }
    @Override public boolean onJsBeforeUnload(WebView v, String url, String message, JsResult r) { r.confirm(); return true; }
    @Override public boolean onJsPrompt(WebView v, String url, String message, String start, JsPromptResult r) { r.cancel(); return true; }
}
