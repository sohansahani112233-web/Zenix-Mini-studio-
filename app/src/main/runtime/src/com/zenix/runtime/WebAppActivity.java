package com.zenix.runtime;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.GeolocationPermissions;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.MimeTypeMap;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class WebAppActivity extends Activity {

    private static final String LOCAL_ORIGIN_HOST = "zenix.local";
    private static final String LOCAL_ORIGIN_BASE = "https://" + LOCAL_ORIGIN_HOST + "/";

    private WebView webView;
    private ProgressBar progressBar;
    private boolean externalLinksInBrowser = true;
    private String baseHost = "";
    private boolean isLocalHtml = true;
    private String localHomeDir = "";
    private float touchStartY = 0f;
    private boolean swipeToRefresh = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        JSONObject cfg = loadConfig();
        String appName = cfg.optString("applicationName", "Zenix App");
        String homepage = cfg.optString("homepage", "index.html");
        String sourceUrl = cfg.optString("sourceUrl", "");
        boolean offlineSnapshot = cfg.optBoolean("offlineSnapshot", false);
        String titleBarHex = cfg.optString("titleBarColor", "#3F51B5");
        boolean fullscreenMode = cfg.optBoolean("fullscreenMode", false);
        boolean hideTitleBar = cfg.optBoolean("hideTitleBar", false);
        boolean allowLongPress = cfg.optBoolean("allowLongPress", true);
        boolean showLoadingUi = cfg.optBoolean("showLoadingUi", true);
        boolean allowZoom = cfg.optBoolean("allowZoom", true);
        boolean pcMode = cfg.optBoolean("pcMode", false);
        boolean mediaAutoplay = cfg.optBoolean("mediaAutoplay", false);
        boolean enableJavaScript = cfg.optBoolean("enableJavaScript", true);
        swipeToRefresh = cfg.optBoolean("swipeToRefresh", true);
        externalLinksInBrowser = cfg.optBoolean("externalLinksInBrowser", true);

        boolean splashEnabled = cfg.optBoolean("splashEnabled", false);
        String splashColorHex = cfg.optString("splashColorHex", "#090F1D");
        int splashDurationMs = cfg.optInt("splashDurationMs", 1200);
        String appThemeMode = cfg.optString("appThemeMode", "SYSTEM");

        int barColor = parseColorSafe(titleBarHex, 0xFF3F51B5);
        int bgColor = "DARK".equalsIgnoreCase(appThemeMode)
            ? 0xFF090F1D
            : ("LIGHT".equalsIgnoreCase(appThemeMode) ? 0xFFF8FAFC : 0xFF090F1D);

        if (fullscreenMode) {
            getWindow().setFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN
            );
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(barColor);
        }

        FrameLayout container = new FrameLayout(this);
        container.setBackgroundColor(bgColor);
        container.setLayoutParams(new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));

        if (!hideTitleBar && !fullscreenMode) {
            root.addView(buildTitleBar(appName, barColor));
        }

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(3)
        ));
        progressBar.setVisibility(View.GONE);
        if (showLoadingUi) {
            root.addView(progressBar);
        }

        webView = new WebView(this);
        webView.setBackgroundColor(bgColor);
        webView.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ));
        configureWebView(
            webView,
            enableJavaScript,
            allowZoom,
            pcMode,
            mediaAutoplay,
            allowLongPress,
            showLoadingUi
        );

        if (swipeToRefresh) {
            webView.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    if (event.getAction() == MotionEvent.ACTION_DOWN) {
                        touchStartY = event.getY();
                    } else if (event.getAction() == MotionEvent.ACTION_UP) {
                        float delta = event.getY() - touchStartY;
                        if (webView.getScrollY() == 0 && delta > dp(110)) {
                            webView.reload();
                        }
                    }
                    return false;
                }
            });
        }

        root.addView(webView);
        container.addView(root);

        if (splashEnabled && splashDurationMs > 0) {
            final LinearLayout splashOverlay = buildSplashOverlay(appName, splashColorHex);
            container.addView(splashOverlay);
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    splashOverlay.animate()
                        .alpha(0f)
                        .setDuration(260)
                        .withEndAction(new Runnable() {
                            @Override
                            public void run() {
                                splashOverlay.setVisibility(View.GONE);
                            }
                        })
                        .start();
                }
            }, Math.min(Math.max(splashDurationMs, 300), 4000));
        }

        setContentView(container);

        if (sourceUrl != null && !sourceUrl.trim().isEmpty() && !offlineSnapshot) {
            isLocalHtml = false;
            try {
                baseHost = Uri.parse(sourceUrl).getHost();
                if (baseHost == null) baseHost = "";
            } catch (Exception ignored) {}
            webView.loadUrl(sourceUrl);
        } else {
            isLocalHtml = true;
            String cleanHome = (homepage == null || homepage.trim().isEmpty() || homepage.startsWith("http"))
                ? "index.html"
                : homepage.replaceAll("^/+", "");
            int slash = cleanHome.lastIndexOf('/');
            localHomeDir = (slash > 0) ? cleanHome.substring(0, slash + 1) : "";
            webView.loadUrl(LOCAL_ORIGIN_BASE + cleanHome);
        }
    }

    private LinearLayout buildSplashOverlay(String appName, String colorHex) {
        LinearLayout splash = new LinearLayout(this);
        splash.setOrientation(LinearLayout.VERTICAL);
        splash.setGravity(Gravity.CENTER);
        splash.setBackgroundColor(parseColorSafe(colorHex, 0xFF090F1D));
        splash.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));

        TextView title = new TextView(this);
        title.setText(appName);
        title.setTextColor(Color.WHITE);
        title.setTextSize(26f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(dp(24), dp(8), dp(24), dp(8));

        TextView badge = new TextView(this);
        badge.setText("POWERED BY ZENIX // AJIT");
        badge.setTextColor(0xFF60A5FA);
        badge.setTextSize(11f);
        badge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        badge.setGravity(Gravity.CENTER);

        splash.addView(title);
        splash.addView(badge);
        return splash;
    }

    private LinearLayout buildTitleBar(String title, int bgColor) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(bgColor);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(10), dp(8), dp(10));

        TextView backBtn = new TextView(this);
        backBtn.setText("<");
        backBtn.setTextColor(Color.WHITE);
        backBtn.setTextSize(18f);
        backBtn.setTypeface(Typeface.DEFAULT_BOLD);
        backBtn.setPadding(dp(12), dp(4), dp(12), dp(4));
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBackPressed();
            }
        });

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(17f);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setSingleLine(true);
        titleView.setLayoutParams(new LinearLayout.LayoutParams(
            0,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            1f
        ));

        TextView reloadBtn = new TextView(this);
        reloadBtn.setText("R");
        reloadBtn.setTextColor(Color.WHITE);
        reloadBtn.setTextSize(16f);
        reloadBtn.setTypeface(Typeface.DEFAULT_BOLD);
        reloadBtn.setPadding(dp(12), dp(4), dp(12), dp(4));
        reloadBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (webView != null) webView.reload();
            }
        });

        bar.addView(backBtn);
        bar.addView(titleView);
        bar.addView(reloadBtn);
        return bar;
    }

    private void configureWebView(
        WebView wv,
        boolean enableJs,
        boolean allowZoom,
        boolean pcMode,
        boolean mediaAutoplay,
        boolean allowLongPress,
        final boolean showLoadingUi
    ) {
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(enableJs);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setAllowFileAccessFromFileURLs(true);
        s.setAllowUniversalAccessFromFileURLs(true);
        s.setSupportZoom(allowZoom);
        s.setBuiltInZoomControls(allowZoom);
        s.setDisplayZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(!mediaAutoplay);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        }
        if (pcMode) {
            s.setUserAgentString("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36");
            s.setUseWideViewPort(true);
            s.setLoadWithOverviewMode(true);
        }

        wv.setLongClickable(allowLongPress);
        wv.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                return !allowLongPress;
            }
        });

        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (!showLoadingUi || progressBar == null) return;
                if (newProgress >= 100) {
                    progressBar.setVisibility(View.GONE);
                } else {
                    progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress(newProgress);
                }
            }

            @Override
            public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
                return true;
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                callback.invoke(origin, true, false);
            }

            @Override
            public boolean onJsAlert(WebView view, String url, String message, final JsResult result) {
                new AlertDialog.Builder(WebAppActivity.this)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok, new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialog, int which) {
                            result.confirm();
                        }
                    })
                    .setCancelable(false)
                    .show();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, final JsResult result) {
                new AlertDialog.Builder(WebAppActivity.this)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok, new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialog, int which) {
                            result.confirm();
                        }
                    })
                    .setNegativeButton(android.R.string.cancel, new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialog, int which) {
                            result.cancel();
                        }
                    })
                    .show();
                return true;
            }

            @Override
            public boolean onJsPrompt(WebView view, String url, String message, String defaultValue, final JsPromptResult result) {
                final EditText input = new EditText(WebAppActivity.this);
                input.setText(defaultValue);
                new AlertDialog.Builder(WebAppActivity.this)
                    .setMessage(message)
                    .setView(input)
                    .setPositiveButton(android.R.string.ok, new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialog, int which) {
                            result.confirm(input.getText().toString());
                        }
                    })
                    .setNegativeButton(android.R.string.cancel, new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialog, int which) {
                            result.cancel();
                        }
                    })
                    .show();
                return true;
            }
        });

        wv.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri != null && LOCAL_ORIGIN_HOST.equalsIgnoreCase(uri.getHost())) {
                    return openLocalAssetResponse(uri.getPath());
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri == null) return false;
                String scheme = uri.getScheme();
                if (scheme == null) return false;
                String lower = scheme.toLowerCase(Locale.US);
                if ("file".equals(lower)) return false;
                if (("https".equals(lower) || "http".equals(lower))
                    && LOCAL_ORIGIN_HOST.equalsIgnoreCase(uri.getHost())) {
                    return false;
                }
                if (!"http".equals(lower) && !"https".equals(lower)) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    } catch (Exception ignored) {}
                    return true;
                }
                if (externalLinksInBrowser) {
                    if (isLocalHtml) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, uri));
                        } catch (Exception ignored) {}
                        return true;
                    } else if (!baseHost.isEmpty() && uri.getHost() != null && !uri.getHost().contains(baseHost)) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, uri));
                        } catch (Exception ignored) {}
                        return true;
                    }
                }
                return false;
            }
        });
    }

    private WebResourceResponse openLocalAssetResponse(String rawPath) {
        String clean = (rawPath == null) ? "" : rawPath.replaceAll("^/+", "");
        if (clean.isEmpty()) clean = "index.html";
        if (clean.contains("..")) return null;

        InputStream stream = openAssetSafe("www/" + clean);
        if (stream == null && !localHomeDir.isEmpty() && !clean.startsWith(localHomeDir)) {
            stream = openAssetSafe("www/" + localHomeDir + clean);
        }
        if (stream == null) {
            return new WebResourceResponse(
                "text/plain",
                "UTF-8",
                404,
                "Not Found",
                null,
                new ByteArrayInputStream("Asset not found".getBytes(StandardCharsets.UTF_8))
            );
        }

        String mime = guessMimeType(clean);
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Access-Control-Allow-Origin", "*");
        return new WebResourceResponse(mime, "UTF-8", 200, "OK", headers, stream);
    }

    private InputStream openAssetSafe(String assetPath) {
        try {
            return getAssets().open(assetPath);
        } catch (IOException e) {
            return null;
        }
    }

    private String guessMimeType(String path) {
        String lower = path.toLowerCase(Locale.US);
        int q = lower.indexOf('?');
        if (q >= 0) lower = lower.substring(0, q);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html";
        if (lower.endsWith(".css")) return "text/css";
        if (lower.endsWith(".js") || lower.endsWith(".mjs")) return "application/javascript";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".ico")) return "image/x-icon";
        if (lower.endsWith(".woff")) return "font/woff";
        if (lower.endsWith(".woff2")) return "font/woff2";
        if (lower.endsWith(".ttf")) return "font/ttf";
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".wav")) return "audio/wav";
        if (lower.endsWith(".txt")) return "text/plain";
        if (lower.endsWith(".xml")) return "application/xml";
        String ext = MimeTypeMap.getFileExtensionFromUrl(lower);
        if (ext != null) {
            String detected = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (detected != null) return detected;
        }
        return "application/octet-stream";
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    private JSONObject loadConfig() {
        try {
            InputStream is = getAssets().open("zenix_config.json");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int len;
            while ((len = is.read(buf)) != -1) {
                out.write(buf, 0, len);
            }
            is.close();
            return new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private int parseColorSafe(String hex, int fallback) {
        try {
            return Color.parseColor(hex);
        } catch (Exception e) {
            return fallback;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
