/*
 * Copyright (c) 2023-2026 Huawei Device Co., Ltd.
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package ohos.ace.adapter.capability.web;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.http.SslError;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.GeolocationPermissions;
import android.webkit.HttpAuthHandler;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebBackForwardList;
import android.webkit.WebChromeClient;
import android.webkit.WebMessage;
import android.webkit.WebMessagePort;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.ArrayList;
import java.util.ArrayDeque;
import android.animation.ValueAnimator;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.ProtocolException;
import java.net.URL;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import ohos.ace.adapter.ALog;
import ohos.ace.adapter.IAceOnResourceEvent;
import ohos.ace.adapter.capability.web.AceWeb.WebviewBroadcastReceive;
import ohos.ace.adapter.capability.web.AceWebConsoleMessageObject;
import ohos.ace.adapter.capability.web.AceWebErrorReceiveObject;
import ohos.ace.adapter.capability.web.AceWebHttpErrorReceiveObject;
import ohos.ace.adapter.capability.web.AceWebOverrideUrlObject;
import ohos.ace.adapter.capability.web.AceWebRefreshAccessedHistoryObject;
import ohos.ace.adapter.capability.web.AceWebFullScreenEnterObject;
import ohos.ace.adapter.capability.web.AceWebFullScreenExitObject;
import ohos.ace.adapter.capability.web.AceWebJavascriptProxyCallback;
import java.util.Map;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URLConnection;
import java.net.URL;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
import java.net.URI;
import java.net.URLDecoder;
import java.util.LinkedHashMap;
import java.util.Collections;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

import ohos.ace.adapter.capability.web.AceWebScrollObject;
import ohos.ace.adapter.capability.web.AceWebSchemeHandler;
import ohos.ace.adapter.capability.web.AceWebNestedScrollOptionsExtObject;
import ohos.ace.adapter.capability.vibrator.VibratorAosp;

/**
 * This class handles the lifecycle of a AceWebview.
 *
 * @since 1
 */
public class AceWeb extends AceWebBase {
    private static final String LOG_TAG = "AceWeb";

    private static final String ACE_OBJECT_NAME = "internalAceWebJS";

    private static final String WEBVIEW_WIDTH = "width";

    private static final String WEBVIEW_HEIGHT = "height";

    private static final String WEBVIEW_POSITION_LEFT = "left";

    private static final String WEBVIEW_POSITION_TOP = "top";

    private static final String WEBVIEW_SRC = "src";

    private static final String WEBVIEW_PAGE_URL = "pageUrl";

    private static final String WEBVIEW_PAGE_INVALID = "pageInvalid";

    private static final String PAGE_INVALID_FLAG = "1";

    private static final String SUCCESS_TAG = "success";

    private static final String FAIL_TAG = "fail";

    private static final String WEBVIEW_ACESS_STEP = "accessStep";
    private static final String WEBVIEW_PARAM_LOAD_URL = "load_url";
    private static final String NTC_PARAM_DEL_INTERFACE = "javaScriptInterfaceName";
    private static final String NTC_PARAM_LOADDATA_BASEURL = "load_data_base_url";
    private static final String NTC_PARAM_LOADDATA_DATA = "load_data_data";
    private static final String NTC_PARAM_LOADDATA_MIMETYPE = "load_data_mimetype";
    private static final String NTC_PARAM_LOADDATA_ENCODING = "load_data_encoding";
    private static final String NTC_PARAM_LOADDATA_HISTORY = "load_data_history_url";
    private static final String NTC_PARAM_REGISTER_JS_NAME = "jsInterfaceName";
    private static final String NTC_PARAM_REGISTER_JS_METHODLIST = "jsInterfaceMethodList";
    private static final String NTC_PARAM_SCROLLTO_X = "scroll_to_x";
    private static final String NTC_PARAM_SCROLLTO_Y = "scroll_to_y";
    private static final String NTC_PARAM_SCROLLBY_DELTAX = "scroll_by_deltax";
    private static final String NTC_PARAM_SCROLLBY_DELTAY = "scroll_by_deltay";
    private static final String NTC_ZOOM_FACTOR = "zoom_factor";

    private static final String NTC_ZOOM_ACCESS = "zoomAccess";
    private static final String NTC_ONLINE_IMAGE_ACCESS = "onlineImageAccess";
    private static final String NTC_GEOLOCATION_ACCESS = "geolocationAccess";
    private static final String NTC_BLOCK_NETWORK = "blockNetwork";
    private static final String NTC_MIXED_MODE = "mixedMode";
    private static final String NTC_DOM_STORAGE_ACCESS = "domStorageAccess";
    private static final String NTC_CACHE_MODE = "cacheMode";
    private static final String NTC_FILE_ACCESS = "fileAccess";
    private static final String NTC_IMAGE_ACCESS = "imageAccess";
    private static final String NTC_JAVASCRIPT_ACCESS = "javascriptAccess";
    private static final String NTC_MIN_FONT_SIZE = "minFontSize";
    private static final String NTC_TEXT_ZOOM_RATIO = "textZoomRatio";
    private static final String NTC_HORIZONTAL_SCROLLBAR_ACCESS = "horizontalScrollBarAccess";
    private static final String NTC_VERTICAL_SCROLLBAR_ACCESS = "verticalScrollBarAccess";
    private static final String NTC_BACKGROUND_COLOR = "backgroundColor";
    private static final String NTC_INITIAL_SCALE = "initialScale";
    private static final String NTC_OVER_SCROLL_MODE = "overScrollMode";
    private static final String NTC_MEDIA_PLAY_GESTURE_ACCESS = "mediaPlayGestureAccess";
    private static final String WEB_MESSAGE_PORT_ONE = "port1";
    private static final String WEB_MESSAGE_PORT_TWO = "port2";
    private static final String ONE_STRING = "1";
    private static final String WEB_WEBVIEW_DB = "webview.db";
    private static final String WEB_WEBVIEW_CACHE = "webviewCache.db";
    private static final String NTC_OVERVIEW_MODE_ACCESS = "overviewModeAccess";
    private static final String NTC_LAYOUT_MODE = "layoutMode";
    private static final String NTC_DARK_MODE = "darkMode";
    private static final String NTC_FORCE_DARK_ACCESS = "forceDarkAccess";
    private static final String NTC_DEFAULT_FONT_SIZE = "defaultFontSize";

    private static final String WEB_DOWNLOAD_CONCAT_DIR = "/Temp/";

    private static final String WEB_DOWNLOAD_START_EVENT = "webDownloadStartEvent";

    private static final String WEB_DOWNLOAD_UPDATE_EVENT = "webDownloadUpdateEvent";

    private static final String WEB_DOWNLOAD_FAILED_EVENT = "webDownloadFailedEvent";

    private static final String WEB_DOWNLOAD_COMPLETE_EVENT = "webDownloadCompleteEvent";

    private static final String WEBVIEW_NESTEDSCROLL_UP = "scrollUp";
    private static final String WEBVIEW_NESTEDSCROLL_DOWN = "scrollDown";
    private static final String WEBVIEW_NESTEDSCROLL_LEFT = "scrollLeft";
    private static final String WEBVIEW_NESTEDSCROLL_RIGHT = "scrollRight";

    private static final int NO_ERROR = 0;

    private static final int SHOW_VIDEO_TIME = 200;

    private static final int WEBVIEW_PAGE_TOP = 0;

    private static final int WEBVIEW_PAGE_HALF = 2;

    private static final int WEBVIEW_DURATION = 500;

    private static final int WEB_DOWNLOAD_TASK_NUM = 3;

    private static final int WEB_DOWNLOAD_PERCENT = 100;

    private static final int WEB_DOWNLOAD_TIMER_DELAY = 500;

    private static final long WEB_DOWNLOAD_SPEED_RATE = 2L;

    private static final int CAN_NOT_POST_MESSAGE = 17100010;

    private static final int CAN_NOT_REGISTER_MESSAGE_EVENT = 17100006;

    private static final int CORE_POOL_SIZE = 5;

    private static final int MAXIMUM_POOL_SIZE = 10;

    private static final int CAPACITY = 100;

    private static final float WEBVIEW_ZOOMIN_VALUE = 1.2f;

    private static final float WEBVIEW_ZOOMOUT_VALUE = 0.8f;

    private static final int WEB_NETWORK_DISCONNECTED = 22;

    private static final int WEB_DOWNLOAD_USER_CANCELED = 40;

    private static final int WEB_DOWNLOAD_RUNNING = 0;

    private static final int WEB_DOWNLOAD_COMPLETED = 1;

    private static final int WEB_DOWNLOAD_CANCEL = 2;

    private static final int WEB_DOWNLOAD_INTERRUPTED = 3;

    private static final int WEB_DOWNLOAD_DEPANDING = 4;

    private static final Object WEB_LOCK = new Object();

    private static final int MIXED_MODE_DEFAULT_VALUE = 0;

    private static final int CACHE_MODE_OH_DEFAULT_VALUE = 0;

    private static final int CACHE_MODE_DEFAULT_VALUE = -1;

    private static final int RECEIVER_EXPORTED = 0x2;

    private static final int ANDROID_VERSION_TIRAMISU = 33;

    private static final long THREAD_TIME_OUT = 1000L;

    private static final int WEB_TEXT_ZOOM = 100;

    private static final int DEFAULT_LAYOUT_SIZE = 1;

    private static final int DRAG_HAPTIC_THROTTLE_MS = 40;

    private static final long SELECTION_HAPTIC_DEDUP_INTERVAL_MS = 500L;

    private static final float SCALE_PERCENT_MAX = 1000.0f;

    private static final int API_29 = 29;

    private static final int API_33 = 33;

    private static final int FORCE_DARK_AUTO = 2;

    private static final int RENDER_EXIT_REASON_CRASHED = 2;

    private static final int RENDER_EXIT_REASON_UNKNOWN = 4;

    private static final String ASSETS_SUB_PATH = "arkui-x";

    private static final String PUBLIC_SUFFIX_LIST_FILE_NAME = "effective_tld_names.dat";

    private static final String[] PUBLIC_SUFFIX_LIST_FILE_DIRS = {
        ASSETS_SUB_PATH + "/systemres/domains"
    };

    private static final Set<String> PUBLIC_SUFFIX_RULES = Collections.synchronizedSet(new HashSet<String>());

    private static final Set<String> PUBLIC_SUFFIX_WILDCARD_RULES = Collections.synchronizedSet(new HashSet<String>());

    private static final Set<String> PUBLIC_SUFFIX_EXCEPTION_RULES = Collections.synchronizedSet(new HashSet<String>());

    private static volatile boolean isPublicSuffixListLoaded = false;

    private static final Object PUBLIC_SUFFIX_LIST_LOCK = new Object();

    private static String currentPageUrl;

    private static String routerUrl;

    /** No touch sequence is in progress, or the size of the web content is unknown. */
    private static final int NESTED_SCROLL_NONE = 0;

    /** The content under the finger may still scroll: the web keeps the drag. */
    private static final int NESTED_SCROLL_WATCH = 1;

    /** The kernel reported that the document received the drag at one of its edges: the parent scrolls. */
    private static final int NESTED_SCROLL_HANDED = 2;

    /**
     * Scroll position reported to the engine while the state is WATCH, see reportScrollGeometry: one pixel below the
     * top edge.
     */
    private static final int NESTED_SCROLL_WATCH_SCROLL_Y = 1;

    /**
     * Amount added to the view height for the content height reported in the WATCH state, so that one more pixel of
     * content is below that position.
     */
    private static final int NESTED_SCROLL_WATCH_CONTENT_EXTRA = 2;

    private float width;

    private float height;

    private float left;

    private float top;

    private float screenDensity = 0.0f;

    private final IAceOnResourceEvent callback;

    private final Context context;

    private final AceWebView webView;

    private final View rootView;

    private boolean isWebOnPage = true;

    private boolean isZoomAccess = true;

    private boolean isIncognitoMode = false;

    private boolean isErrorOccurred = false;

    private MotionEvent motionEvent;

    private ExecutorService downloadExecutor_;

    private boolean isJavaScriptEnabled = false;

    private List<JsProxyConfig> jsProxyConfigList = new ArrayList<JsProxyConfig>();

    private boolean isFitContentMode = false;

    private int darkModeValue = 0;

    private boolean isPageLoaded = false;

    private List<WebMessagePort> webMessagePorts = new ArrayList<WebMessagePort>();
    private int videoWidth = 0;
    private int videoHeight = 0;
    private boolean isFullScreenExit = false;
    private View mCustomView;
    private WebChromeClient.CustomViewCallback mCustomViewCallback;

    private WebviewBroadcastReceive webviewBroadcastReceive_;

    private Timer webDownloadUpdateTimer_ = null;

    private HashMap<Long, String> webDownloadItemIdMap_ = new HashMap<Long, String>();

    private HashMap<String, AceWebDownloadItemObject> webDownloadItemMap_ =
        new HashMap<String, AceWebDownloadItemObject>();

    private ArrayList<String> webSchemeHandlerList = new ArrayList<>();

    private final AtomicReference<Boolean> resultRef = new AtomicReference<>(false);

    private boolean isMainFrame = false;

    private String referrer;

    private final Map<String, DocumentEndScriptItem> documentEndScriptMap =
        java.util.Collections.synchronizedMap(new LinkedHashMap<>());

    private float touchStartX;
    private float touchStartY;
    private boolean isNeedParallelScroll = false;
    private MotionEvent cacheDownEvent = null;
    private boolean isParallelScrollLocked = false;
    private int initialPointerCount = 0;

    // Hand-over of a drag to the parent scroll container. The engine decides it from the geometry of the document
    // alone, which says nothing about content that scrolls inside the page, for example in an iframe.
    private int nestedScrollState = NESTED_SCROLL_NONE;
    private float nestedScrollLastY = 0.0f;
    private int nestedScrollFingerDir = 0;
    private float nestedScrollBack = 0.0f;
    private final float nestedScrollSlop;

    private AceWebNestedScrollOptionsExtObject nestedScrollOptionsExtObject = new AceWebNestedScrollOptionsExtObject();

    private VibratorAosp vibratorAosp;
    private volatile boolean enableHapticFeedbackSwitch = true;
    private volatile long lastDragHapticTimeMs = 0L;
    private volatile long lastLongPressSelectionTimeMs = 0L;
    private String lastSelectionText = "";
    private boolean isReceiverRegistered = false;  // 新增注册标志位

    private boolean isAllowWindowOpenMethod = true;

    private boolean isMultiWindowAccessEnabled = false;

    private final ArrayDeque<String> pendingPopupTargetUrls = new ArrayDeque<String>();

    private static class JsProxyConfig {
        String objectName;
        String[] methodList;
        String[] asyncMethodList;

        JsProxyConfig(String objectName, String[] methodList, String[] asyncMethodList) {
            this.objectName = objectName;
            this.methodList = methodList;
            this.asyncMethodList = asyncMethodList;
        }
    }

    public AceWeb(long id, Context context, View view, IAceOnResourceEvent callback) {
        super(id, callback);
        this.callback = callback;
        this.context = context;
        this.rootView = view;
        // The view created below needs the context as well and cannot be created without it, so the fallback for a
        // missing context is never used.
        nestedScrollSlop = (context != null) ? (float) ViewConfiguration.get(context).getScaledTouchSlop() : 0.0f;
        if (this.context != null) {
            android.content.res.Resources resources = this.context.getResources();
            if (resources != null) {
                android.util.DisplayMetrics displayMetrics = resources.getDisplayMetrics();
                this.screenDensity = (displayMetrics != null) ? displayMetrics.density : 0.0f;
            }
        }
        webView = new AceWebView(context);
        downloadExecutor_ = Executors.newFixedThreadPool(WEB_DOWNLOAD_TASK_NUM);
        registerWebviewReceiver(context);
        if (webView != null) {
            webView.getSettings().setJavaScriptEnabled(true);
            webView.addJavascriptInterface(
                new AceWebJavascriptProxyCallback(this.context, webView), "AceWebHandler");
        }
    }

    private static class UrlRegexRule {
        final String secondLevelDomain;
        final String rule;
        final Pattern compiledPattern;

        UrlRegexRule(String sld, String rule) {
            this.secondLevelDomain = sld == null ? "" : sld;
            this.rule = rule == null ? "" : rule;
            Pattern p = null;
            if (!this.rule.isEmpty()) {
                try {
                    p = Pattern.compile(this.rule);
                } catch (PatternSyntaxException e) {
                    ALog.e(LOG_TAG, "UrlRegexRule compile pattern failed: " + e.getMessage());
                }
            }
            this.compiledPattern = p;
        }
    }

    private static class DocumentEndScriptItem {
        final String script;
        final List<String> scriptRules;
        final List<UrlRegexRule> urlRegexRules;

        DocumentEndScriptItem(String script, List<String> scriptRules, List<UrlRegexRule> urlRegexRules) {
            this.script = script;
            this.scriptRules = scriptRules;
            this.urlRegexRules = urlRegexRules;
        }
    }

    @Override
    public void release() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            ALog.w(LOG_TAG, "release main thread");
            doRelease();
        } else {
            ALog.w(LOG_TAG, "release main thread post");
            new Handler(Looper.getMainLooper()).post(this::doRelease);
        }
    }

    private void doRelease() {
        if (webView != null) {
            removeWebFromSurface(webView);
            webView.destroy();
        }
        if (webviewBroadcastReceive_ != null && isReceiverRegistered) {
            try {
                context.unregisterReceiver(webviewBroadcastReceive_);
            } catch (IllegalArgumentException e) {
                ALog.e(LOG_TAG, "unregisterReceiver failed: " + e.getMessage());
            }
            isReceiverRegistered = false;
        }
    }

    public WebView getWebview() {
        return webView;
    }

    /**
     * This is to set the ace page url which webview located.
     */
    public class AceWebView extends WebView {
        private static final String LOG_TAG = "AceWebView";

        private static final float SCROLL_THRESHOLD = 10.0f;
        private static final int SCROLL_END_DELAY_THRESHOLD = 150;

        private Handler mScrollHandler;
        private Runnable mScrollRunnable;
        private boolean mIsScrolling = false;
        private int mLastScrollX = 0;
        private int mLastScrollY = 0;

        private float startX = 0.0f;
        private float startY = 0.0f;
        private boolean isScrolling = false;
        private boolean isTouching = false;
        private boolean isSendEnd = false;

        public AceWebView(Context context) {
            super(context);
            mScrollHandler = new Handler(Looper.getMainLooper());
        }

        /**
         * computeHorizontalScrollRange() is protected in WebView, so it is exposed here for the outer class.
         *
         * @return the horizontal scroll range of the web content.
         */
        public int getHorizontalScrollRange() {
            return computeHorizontalScrollRange();
        }

        @Override
        protected void onScrollChanged(int l, int t, int oldl, int oldt) {
            super.onScrollChanged(l, t, oldl, oldt);

            if (!mIsScrolling) {
                mIsScrolling = true;
                AceWebScrollObject object = new AceWebScrollObject(l, t);
                AceWeb.this.fireScrollWillStart(object);

                int deltaX = l - mLastScrollX;
                int deltaY = t - mLastScrollY;
                object = new AceWebScrollObject(deltaX, deltaY);
                AceWeb.this.fireScrollStart(object);

                object = new AceWebScrollObject(l, t, webView.computeHorizontalScrollRange(),
                    getContentHeightPx(), webView.getWidth(), webView.getHeight());
                AceWeb.this.fireScrollChanged(object);
            } else {
                AceWebScrollObject object = new AceWebScrollObject(l, t, webView.computeHorizontalScrollRange(),
                    getContentHeightPx(), webView.getWidth(), webView.getHeight());
                AceWeb.this.fireScrollChanged(object);
            }

            if (mScrollRunnable != null) {
                mScrollHandler.removeCallbacks(mScrollRunnable);
            }

            if (!isTouching) {
                sendScrollEndEvent();
            } else {
                isSendEnd = true;
            }

            mLastScrollX = l;
            mLastScrollY = t;
        }

        @Override
        protected boolean overScrollBy(int deltaX, int deltaY,
                                       int scrollX, int scrollY,
                                       int scrollRangeX, int scrollRangeY,
                                       int maxOverScrollX, int maxOverScrollY,
                                       boolean isTouchEvent) {
            // Only the vertical axis is checked. A drag that the document receives at its left or right edge is left
            // to the engine, which decides from the horizontal geometry; that is reported unchanged.
            // isTouchEvent is not used: on the tested device the kernel reports false for it on drags made with the
            // finger. A drag that is reported while the document is at an edge is handed over whatever drives it. The
            // engine does the same from the next drag once the scroll event has reported the edge.
            boolean handOver = nestedScrollState == NESTED_SCROLL_WATCH && deltaY != 0
                    && !canDocumentScrollBy(scrollY, deltaY, scrollRangeY);
            if (handOver) {
                // The kernel reports every drag that reaches the document. This one reaches it at an edge, where the
                // content cannot consume it any more: from now on the parent scrolls.
                nestedScrollState = NESTED_SCROLL_HANDED;
                nestedScrollFingerDir = deltaY < 0 ? 1 : -1;
                nestedScrollBack = 0.0f;
            }
            onScrollChanged(scrollX + deltaX, scrollY + deltaY, scrollX, scrollY);
            boolean consumed = super.overScrollBy(deltaX, deltaY, scrollX, scrollY,
                    scrollRangeX, scrollRangeY, maxOverScrollX, maxOverScrollY, isTouchEvent);
            if (handOver) {
                // Reported once the view has taken the position of this drag.
                reportScrollGeometry();
            }
            return consumed;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    startX = event.getX();
                    startY = event.getY();
                    isScrolling = false;
                    isTouching = true;

                    if (getParent() instanceof ViewGroup) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                    float deltaX = Math.abs(event.getX() - startX);
                    float deltaY = Math.abs(event.getY() - startY);

                    if (!isScrolling && (deltaX > SCROLL_THRESHOLD || deltaY > SCROLL_THRESHOLD)) {
                        isScrolling = true;
                        if (getParent() instanceof ViewGroup) {
                            getParent().requestDisallowInterceptTouchEvent(true);
                        }
                    }
                    isTouching = true;
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (getParent() instanceof ViewGroup) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    isScrolling = false;
                    isTouching = false;

                    if (isSendEnd) {
                        sendScrollEndEvent();
                        isSendEnd = false;
                    }
                    break;
            }
            return super.onTouchEvent(event);
        }

        private void sendScrollEndEvent() {
            mScrollRunnable = new Runnable() {
                @Override
                public void run() {
                    mIsScrolling = false;
                    AceWebScrollObject object = new AceWebScrollObject(mLastScrollX, mLastScrollY);
                    AceWeb.this.fireScrollEnd(object);
                }
            };
            mScrollHandler.postDelayed(mScrollRunnable, SCROLL_END_DELAY_THRESHOLD);
        }
    }

    /**
     * This is to mark the ace page url which webview located.
     *
     * @param pageUrl the page url of the current Ace app.
     */
    public void setPageUrl(String pageUrl) {
        currentPageUrl = pageUrl;
    }

    @Override
    public String getLastJavascriptProxyCallingFrameUrl() {
        if (webView == null) {
            return "";
        }
        return AceWebJavascriptProxyCallback.getLastProxyFrameUrl(webView.hashCode());
    }

    /**
     * This is to get the ace page url which webview located.
     */
    @Override
    public String getUrl() {
        if (this.webView == null) {
            return "";
        }
        return this.webView.getUrl();
    }

    @Override
    public String updateWebLayout(Map<String, String> params) {
        if ((!params.containsKey(WEBVIEW_POSITION_LEFT)) || (!params.containsKey(WEBVIEW_POSITION_TOP)) ||
                (!params.containsKey(WEBVIEW_WIDTH)) || (!params.containsKey(WEBVIEW_HEIGHT))) {
            ALog.w(LOG_TAG, "setWebLayout fail");
            return FAIL_TAG;
        }
        try {
            left = Float.parseFloat(params.get(WEBVIEW_POSITION_LEFT));
            top = Float.parseFloat(params.get(WEBVIEW_POSITION_TOP));
            width = Float.parseFloat(params.get(WEBVIEW_WIDTH));
            height = Float.parseFloat(params.get(WEBVIEW_HEIGHT));
            removeWebFromSurface(webView);
            addWebToSurface(buildLayoutParams(width, height, left, top));
        } catch (NumberFormatException ignored) {
            ALog.w(LOG_TAG, "updateWebLayout NumberFormatException");
            return FAIL_TAG;
        }
        return SUCCESS_TAG;
    }

    /**
     * This is called to add the webview to the surface to display.
     *
     * @param params layout params
     */
    public void addWebToSurface(FrameLayout.LayoutParams params) {
        Activity activity = (Activity) webView.getContext();
        if (activity.getWindow() == null) {
            return;
        }
        if (this.rootView == null) {
            ALog.w(LOG_TAG, "addWebToSurface rooView null");
            return;
        }
        View contentView = (ViewGroup) this.rootView.getParent();
        ViewGroup contentView1;
        if (contentView instanceof FrameLayout) {
            contentView1 = (FrameLayout) contentView;
            int contentChildCount = contentView1.getChildCount();
            contentView1.addView(webView, contentChildCount - 1, params);
            for (int index = 0; index < contentChildCount; index++) {
                View view = contentView1.getChildAt(index);
                String viewClassName = view.getClass().getName();
                if ("ohos.ace.adapter.WindowView".equals(viewClassName)) {
                    view.setZ(100.f);
                } else {
                    view.setZ(-1.f);
                }
            }
        } else {
            ALog.w(LOG_TAG, "addWebToSurface error, not FrameLayout");
        }
    }

    /**
     * This is called to remove the webview to the surface.
     *
     * @param webView the instance of the webview.
     */
    public void removeWebFromSurface(View webView) {
        if (webView == null) {
            ALog.e(LOG_TAG, "cannot remove web because web is null");
            return;
        }
        if (webView.getParent() instanceof ViewGroup) {
            ((ViewGroup) webView.getParent()).removeView(webView);
        }
    }

    /**
     * This is called to set the size and position of webview.
     *
     * @param width  the width of the webview size.
     * @param height the height of the webview size.
     * @param left   the left of the webview pos.
     * @param top    the top of the webview pos.
     */
    public void setWebLayout(float width, float height, float left, float top) {
        this.width = width;
        this.height = height;
        this.left = left;
        this.top = top;
    }

    /**
     * This is called to add the event listener for web.
     *
     */
    public void initWebEventListener() {
        if (webView == null) {
            return;
        }
        webView.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                return false;
            }
        });
    }

    private boolean isVideoUrl(String urlStr) {
        try {
            URL url = new URL(urlStr);
            if (urlStr == null || urlStr.isEmpty()) {
                ALog.w(LOG_TAG, "URL string is null or empty");
                return false;
            }
            URLConnection uRLConnection = url.openConnection();
            if (uRLConnection instanceof HttpURLConnection) {
                HttpURLConnection connection = (HttpURLConnection) uRLConnection;
                connection.setRequestMethod("HEAD");
                connection.connect();
                int responseCode = connection.getResponseCode();
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    String contentType = connection.getContentType();
                    if (contentType != null && contentType.startsWith("video")) {
                        return true;
                    } else {
                        return false;
                    }
                }
            }
        } catch (IOException e) {
            ALog.e(LOG_TAG, "isVideoUrl is not right");
        }
        return false;
    }

    private void getSize() {
        if (videoWidth == 0 || videoHeight == 0) {
            new Handler().postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (videoWidth == 0 || videoHeight == 0) {
                        getSize();
                    } else {
                        showSend();
                    }
                }
            }, SHOW_VIDEO_TIME);
        } else {
            showSend();
        }
    }

    /**
     * This is called to add callback interface for web.
     *
     */
    public void initWebCallBack() {
        if (webView == null) {
            return;
        }
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                isErrorOccurred = true;
                AceWebErrorReceiveObject object = new AceWebErrorReceiveObject(
                    error.getErrorCode(), error.getDescription().toString(), request);
                AceWeb.this.fireErrorReceive(object);
            }

            @Override
            public void onLoadResource(WebView view, String url) {
                AceWeb.this.onResourceLoaded(url);
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                AceWeb.this.onLoadingPage(url);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (!isJavaScriptEnabled && !jsProxyConfigList.isEmpty()) {
                    isJavaScriptEnabled = true;
                    for (JsProxyConfig config : jsProxyConfigList) {
                        registerJavaScriptProxy(config.objectName, config.methodList, config.asyncMethodList, "");
                    }
                }
                AceWeb.this.onPageLoaded(url);
                injectTextSelectionScript();
                injectDocumentEndScripts(url);
                injectPopupHookScript();
                isPageLoaded = true;
                if (isFitContentMode) {
                    updateContentHeight();
                }

                if (url != null && (url.startsWith("http") || url.startsWith("https"))) {
                    ThreadPoolExecutor executorService = new ThreadPoolExecutor(
                            CORE_POOL_SIZE,
                            MAXIMUM_POOL_SIZE,
                            0L, TimeUnit.MILLISECONDS,
                            new LinkedBlockingQueue<Runnable>(CAPACITY),
                            new ThreadPoolExecutor.CallerRunsPolicy()
                    );
                    executorService.execute(new Runnable() {
                        @Override
                        public void run() {
                            if (!isVideoUrl(url)) {
                                return;
                            }
                            MediaMetadataRetriever mediaMetadataRetriever = new MediaMetadataRetriever();
                            mediaMetadataRetriever.setDataSource(url, new HashMap());
                            try {
                                videoWidth = Integer.parseInt(mediaMetadataRetriever.
                                extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                                videoHeight = Integer.parseInt(mediaMetadataRetriever.
                                extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                            } catch (Exception e) {
                                videoWidth = 0;
                                videoHeight = 0;
                                ALog.e(LOG_TAG, "Exception occurred while getting video dimensions");
                            } finally {
                                try {
                                    if (mediaMetadataRetriever != null) {
                                        mediaMetadataRetriever.release();
                                    }
                                } catch (IllegalStateException e) {
                                    ALog.e(LOG_TAG, "Failed to release MediaMetadataRetriever: " + e.getMessage());
                                }
                            }
                        }
                    });
                    if (executorService.isTerminated()) {
                        executorService.shutdown();
                    }
                }
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                AceWebHttpErrorReceiveObject object = new AceWebHttpErrorReceiveObject(request, response);
                AceWeb.this.fireHttpErrorReceive(object);
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                if (isErrorOccurred) {
                    isErrorOccurred = false;
                    return;
                }
                AceWebRefreshAccessedHistoryObject object = new AceWebRefreshAccessedHistoryObject(url, isReload);
                AceWeb.this.fireRefreshHistory(object);
            }

            @Override
            public void onScaleChanged(WebView view, float oldScale, float newScale) {
                AceWebScaleObject object = new AceWebScaleObject(oldScale, newScale);
                AceWeb.this.fireScaleChanged(object);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                AceWebOverrideUrlObject object = new AceWebOverrideUrlObject(request);
                return AceWeb.this.fireUrlLoadIntercept(object) || AceWeb.this.fireOverrideUrlLoading(object);
            }

            @Override
            public void onPageCommitVisible(WebView view, String url) {
                AceWeb.this.firePageVisible(url);
            }

            @Override
            public void onReceivedHttpAuthRequest(WebView view, HttpAuthHandler handler, String host, String realm) {
                AceWebHttpAuthRequestObject object = new AceWebHttpAuthRequestObject(handler, host, realm, context);
                AceWeb.this.fireHttpAuthRequestReceive(object);
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                isMainFrame = request.isForMainFrame();
                referrer = request.getRequestHeaders() != null ? request.getRequestHeaders().get("Referer") : "";
                AceWebResourceRequestObject object = new AceWebResourceRequestObject(request);
                Object response = AceWeb.this.fireShouldInterceptRequest(object);
                if (response instanceof WebResourceResponse) {
                    return (WebResourceResponse) response;
                } else {
                    return handleSchemeRequest(view, request);
                }
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                if (isMainFrame) {
                    AceWebSslErrorReceiveObject sslErrorObject = new AceWebSslErrorReceiveObject(error, handler);
                    AceWeb.this.fireSslErrorReceive(sslErrorObject);
                }
                AceWebAllSslErrorReceiveObject allSslErrorObject = new AceWebAllSslErrorReceiveObject(
                        error, handler, referrer, isMainFrame);
                AceWeb.this.fireAllSslErrorReceive(allSslErrorObject);
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (detail != null && detail.didCrash()) {
                    AceWeb.this.fireRenderExited(RENDER_EXIT_REASON_CRASHED);
                } else {
                    AceWeb.this.fireRenderExited(RENDER_EXIT_REASON_UNKNOWN);
                }
                return true;
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                AceWeb.this.firePageChanged(newProgress);
            }

            @Override
            public void onReceivedTitle(WebView view, String title) {
                AceWeb.this.firePageRecvTitle(title);
            }

            @Override
            public void onShowCustomView(View view, WebChromeClient.CustomViewCallback customViewCallback) {
                super.onShowCustomView(view, customViewCallback);
                if (mCustomView != null || mCustomViewCallback != null) {
                    mCustomViewCallback.onCustomViewHidden();
                    return;
                }
                if (webView != null && webView.getParent() != null
                && webView.getParent().getParent() instanceof ViewGroup) {
                    // Get the layout of the video when the webView is fullscreen
                    ViewGroup parent = (ViewGroup) webView.getParent().getParent();
                    if (parent == null) {
                        ALog.e(LOG_TAG, "Parent view is null");
                        return;
                    }
                    parent.setVisibility(View.GONE);
                    if (parent.getParent() instanceof ViewGroup) {
                        ViewGroup rootLayout = (ViewGroup) parent.getParent();
                        if (rootLayout == null) {
                            ALog.e(LOG_TAG, "Root layout is null");
                            return;
                        }
                        rootLayout.addView(view, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT));
                    }
                }
                mCustomView = view;
                mCustomViewCallback = customViewCallback;
                getSize();
            }

            @Override
            public void onHideCustomView() {
                super.onHideCustomView();
                if (mCustomView != null) {
                    if (mCustomViewCallback != null) {
                        mCustomViewCallback.onCustomViewHidden();
                        mCustomViewCallback = null;
                    }
                    if (mCustomView != null && mCustomView.getParent() != null) {
                        if (mCustomView.getParent() instanceof ViewGroup) {
                            ViewGroup parent = (ViewGroup) mCustomView.getParent();
                            parent.removeView(mCustomView);
                        }
                        showParentCustomView(webView);
                        mCustomView = null;
                    }
                }
                AceWebFullScreenExitObject Obj = new AceWebFullScreenExitObject();
                AceWeb.this.fireFullScreenExit(Obj);
            }

            @Override
            public boolean onJsBeforeUnload(WebView view, String url, String message, JsResult result) {
                AceWebJsDialogObject aceWebJsDialogObject = new AceWebJsDialogObject(url, message, result);
                boolean jsResult = AceWeb.this.fireJsBeforeUnload(aceWebJsDialogObject);
                if (!jsResult) {
                    aceWebJsDialogObject.cancel();
                }
                return jsResult;
            }

            @Override
            public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
                AceWebConsoleMessageObject object = new AceWebConsoleMessageObject(consoleMessage);
                return AceWeb.this.firePageOnConsoleMessage(object);
            }

            @Override
            public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback,
                    WebChromeClient.FileChooserParams fileChooserParams) {
                AceWebFileChooserObject object = new AceWebFileChooserObject(filePathCallback, fileChooserParams);
                return AceWeb.this.firePageOnShowFileChooser(object);
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                AceWebGeolocationPermissionsShowObject object = new AceWebGeolocationPermissionsShowObject(origin,
                        callback, isIncognitoMode);
                AceWeb.this.firePageGeoPermission(object);
            }

            @Override
            public void onGeolocationPermissionsHidePrompt() {
                AceWeb.this.firePageGeoHidePermission();
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                AceWebPermissionRequestObject object = new AceWebPermissionRequestObject(request);
                AceWeb.this.firePermissionRequest(object);
            }

            @Override
            public boolean onJsPrompt(WebView view, String url, String message, String defaultValue,
                    JsPromptResult result) {
                AceWebJsPromptObject object = new AceWebJsPromptObject(url, message, defaultValue, result);
                boolean jsResult = AceWeb.this.fireJsPrompt(object);
                if (!jsResult) {
                    object.cancel();
                }
                return true;
            }

            @Override
            public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
                AceWebJsDialogObject object = new AceWebJsDialogObject(url, message, result);
                boolean jsResult = AceWeb.this.fireJsAlert(object);
                if (!jsResult) {
                    object.cancel();
                }
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                AceWebJsDialogObject object = new AceWebJsDialogObject(url, message, result);
                boolean jsResult = AceWeb.this.fireJsConfirm(object);
                if (!jsResult) {
                    object.cancel();
                }
                return true;
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture,
                    android.os.Message resultMsg) {
                if (!isMultiWindowAccessEnabled) {
                    return false;
                }
                String targetUrl = pollPendingPopupTargetUrl();
                if ((targetUrl == null || targetUrl.isEmpty()) && view != null) {
                    WebView.HitTestResult hitTestResult = view.getHitTestResult();
                    if (hitTestResult != null && hitTestResult.getExtra() != null) {
                        targetUrl = hitTestResult.getExtra();
                    }
                }
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                AceWebWindowNewObject object = new AceWebWindowNewObject(
                    context, isDialog, isUserGesture, targetUrl, transport, resultMsg);
                AceWeb.this.fireWindowNew(object);
                return true;
            }

            @Override
            public void onCloseWindow(WebView window) {
                AceWeb.this.fireWindowExit(null);
            }
        });
        webView.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition, String mimetype,
                    long contentLength) {
                AceWebDownloadStartObject object = new AceWebDownloadStartObject(url, userAgent, contentDisposition,
                        mimetype, contentLength);
                AceWeb.this.fireDownloadStart(object);
            }
        });
    }

    private void showParentCustomView(AceWebView webView) {
        if (webView != null && webView.getParent() != null && webView.getParent().getParent() != null) {
            if (webView.getParent().getParent() instanceof ViewGroup) {
                ViewGroup parentView = (ViewGroup) webView.getParent().getParent();
                parentView.setVisibility(View.VISIBLE);
            }
        }
    }

    private void showSend() {
        AceWebFullScreenEnterObject fullScreenEnterObject = new AceWebFullScreenEnterObject(videoWidth, videoHeight);
        fullScreenEnterObject.setFullEnterRequestExitCallback(mCustomViewCallback);
        AceWeb.this.fireFullScreenEnter(fullScreenEnterObject);
    }

    /**
     * This is called to init the web.
     *
     */
    public void initWeb() {
        if (webView == null) {
            return;
        }
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);
        initWebSetting();
        initWebEventListener();
        initWebCallBack();

        CookieManager.getInstance().setAcceptCookie(AceWebPluginBase.isAcceptCookieAllowed());
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView,
            AceWebPluginBase.isAcceptThirdPartyCookieAllowed());

        try {
            webView.getSettings().setJavaScriptEnabled(true);
            webView.addJavascriptInterface(new TextSelectionJSInterface(), "AceWebSelectionHandler");
            webView.addJavascriptInterface(new PopupWindowJSInterface(), "AceWebPopupHandler");
            String url = webView.getUrl();
            if (url != null && !url.isEmpty()) {
                injectTextSelectionScript();
                injectPopupHookScript();
            }
        } catch (IllegalArgumentException | SecurityException e) {
            ALog.e(LOG_TAG, "initWeb injection failed");
        } catch (RuntimeException e) {
            ALog.e(LOG_TAG, "initWeb injection runtime error");
        }
    }

    @Override
    public void setAcceptThirdPartyCookies(boolean accept) {
        if (webView == null) {
            return;
        }
        Runnable action = () ->
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, accept);
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            new Handler(Looper.getMainLooper()).post(action);
        }
    }

    /**
     * This is called when an error occured.
     *
     * @param url         the url of current webview is loading.
     * @param errorCode   the specific code of the error.
     * @param description the detail description of the error.
     */
    public void onError(String url, int errorCode, String description) {
        fireError(url, errorCode, description);
    }

    /**
     * This is called when the page is loading.
     *
     * @param url the url of current webview is loading.
     */
    public void onLoadingPage(String url) {
        firePageStarted(url);
    }

    /**
     * This is called when the page is already loaded.
     *
     * @param url the url of current webview is loaded.
     */
    public void onPageLoaded(String url) {
        firePageFinished(url);
    }

    /**
     * This is called when a resource is loaded.
     *
     * @param url the url of the loaded resource.
     */
    public void onResourceLoaded(String url) {
        fireResourceLoad(url);
    }

    private WebResourceResponse handleSchemeRequest(WebView view, WebResourceRequest request) {
        try {
            if (!request.isForMainFrame()) {
                return null;
            }
            for (String scheme : webSchemeHandlerList) {
                if (!request.getUrl().getScheme().equals(scheme)) {
                    continue;
                }
                AceWebSchemeHandler handler = new AceWebSchemeHandler(request);
                CountDownLatch latch = new CountDownLatch(1);
                new Handler(Looper.getMainLooper()).post(() -> {
                    boolean isIntercepted = AceWebPluginBase.onSchemeHandlerRequestStart(scheme, handler);
                    resultRef.set(isIntercepted);
                    latch.countDown();
                });
                boolean isCompleted = latch.await(THREAD_TIME_OUT, TimeUnit.MILLISECONDS);
                if (!isCompleted) {
                    ALog.e(LOG_TAG, "onSchemeHandlerRequestStart timed out waiting for result.");
                    resultRef.set(false);
                }
                if (resultRef.get().booleanValue()) {
                    return handleInterceptRequest(view, request, handler, scheme);
                }
                return null;
            }
        } catch (InterruptedException e) {
            ALog.e(LOG_TAG, "shouldInterceptRequest InterruptedException error");
            return null;
        }
        return null;
    }

    private WebResourceResponse handleInterceptRequest(
        WebView view, WebResourceRequest request, AceWebSchemeHandler handler, String scheme) {
        if (handler.getResponseErrCode() != 0) {
            AceWebErrorReceiveObject errObject = new AceWebErrorReceiveObject(
                handler.getResponseErrCode(), handler.getResponseErrInfo(), request);
            AceWeb.this.fireErrorReceive(errObject);
        }
        if (handler.getErrorCode() != 0) {
            AceWebErrorReceiveObject errObject = new AceWebErrorReceiveObject(
                handler.getErrorCode(), handler.getErrorInfo(), request);
            AceWeb.this.fireErrorReceive(errObject);
        }
        if (!handler.getResponseUrl().isEmpty() && handler.getResponseErrCode() == 0) {
            new Handler(Looper.getMainLooper()).post(() -> {
                AceWebPluginBase.onSchemeHandlerRequestStop(scheme, handler);
                view.loadUrl(handler.getResponseUrl());
            });
            return null;
        }
        if (handler.getResponseFinish() || handler.getResponseFail()) {
            new Handler(Looper.getMainLooper()).post(() -> {
                AceWebPluginBase.onSchemeHandlerRequestStop(scheme, handler);
            });
        }
        return handler.getResponse();
    }

    /**
     * This is called to set the websetting.
     *
     */
    public void initWebSetting() {
        final WebSettings webSettings = webView.getSettings();
        webSettings.setJavaScriptEnabled(true);

        webSettings.setUseWideViewPort(true);
        webSettings.setLoadWithOverviewMode(true);

        webSettings.setSupportZoom(true);
        webSettings.setBuiltInZoomControls(true);
        webSettings.setDisplayZoomControls(false);

        webSettings.setCacheMode(WebSettings.LOAD_DEFAULT);
        webSettings.setAllowFileAccess(false);
        webSettings.setJavaScriptCanOpenWindowsAutomatically(isAllowWindowOpenMethod);
        webSettings.setSupportMultipleWindows(isMultiWindowAccessEnabled);
        webSettings.setLoadsImagesAutomatically(true);
        webSettings.setDefaultTextEncodingName("utf-8");
        webSettings.setDomStorageEnabled(true);
        webSettings.setBlockNetworkLoads(false);
        webSettings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        webSettings.setBlockNetworkImage(true);
        webSettings.setGeolocationEnabled(true);
        webSettings.setAllowContentAccess(false);

        webSettings.setAllowFileAccessFromFileURLs(true);
        WebView.setWebContentsDebuggingEnabled(false);
    }

    /**
     * Set stealth mode.
     *
     * @param incognitoModeValue The incoming stealth mode value.
     */
    public void setIncognitoMode(String incognitoModeValue) {
        final WebSettings webSettings = webView.getSettings();
        if (ONE_STRING.equals(incognitoModeValue)) {
            CookieManager.getInstance().removeAllCookies(null);
            CookieManager.getInstance().flush();
            context.deleteDatabase(WEB_WEBVIEW_DB);
            context.deleteDatabase(WEB_WEBVIEW_CACHE);
            webView.clearCache(true);
            webView.clearHistory();
            webView.clearFormData();
            webSettings.setCacheMode(WebSettings.LOAD_NO_CACHE);
            isIncognitoMode = true;
        } else {
            webSettings.setAppCacheEnabled(true);
            String appCachePath = webView.getContext().getApplicationContext().getDir(
                            "cache", Context.MODE_PRIVATE).getPath();
            webSettings.setAppCachePath(appCachePath);
            isIncognitoMode = false;
        }
    }

    /**
     * This is called to use basic size and pos to create the layout type.
     *
     * @param width  the width of the webview size.
     * @param height the height of the webview size.
     * @param left   the left of the webview pos.
     * @param top    the top of the webview pos.
     * @return LayoutParams
     */
    public FrameLayout.LayoutParams buildLayoutParams(float width, float height, float left, float top) {
        Activity activity = (Activity) webView.getContext();
        FrameLayout.LayoutParams params;
        if (height != 0 && width != 0) {
            params = new FrameLayout.LayoutParams(Math.round(width), Math.round(height));
            params.setMargins(Math.round(left), Math.round(top), 0, 0);
        } else {
            params = new FrameLayout.LayoutParams(DEFAULT_LAYOUT_SIZE, DEFAULT_LAYOUT_SIZE);
        }
        return params;
    }

    /**
     * This is called to judge whether the two float numbers are equal.
     *
     * @param a one float number.
     * @param b the other float number.
     * @return boolean true means equal, false means not equal
     */
    public boolean isEqual(float a, float b) {
        if (Float.isNaN(a) || Float.isNaN(b) || Float.isInfinite(a) || Float.isInfinite(b)) {
            return false;
        }
        return (a - b) < 0.001d;
    }

    /**
     * This is called to load the given url.
     *
     * @param url the url the web needs to load.
     * @return the result.
     */
    public String loadUrl(String url) {
        if (webView != null) {
            this.webView.loadUrl(url);
            return SUCCESS_TAG;
        }
        return FAIL_TAG;
    }

    /**
     * This is called to load the given url.
     *
     * @param url the url the web needs to load.
     * @param header the header of the url.
     */
    @Override
    public void loadUrl(String url, Map<String, String> header) {
        if (this.webView == null) {
            return;
        }
        this.webView.loadUrl(url, header);
    }

    /**
     * This is called to load the data.
     *
     * @param params the string map.
     * @return String the result of the function.
     */
    @Override
    public String loadData(Map<String, String> params) {
        if (!params.containsKey(NTC_PARAM_LOADDATA_DATA)) {
            return FAIL_TAG;
        }
        if (!params.containsKey(NTC_PARAM_LOADDATA_MIMETYPE)) {
            return FAIL_TAG;
        }
        if (!params.containsKey(NTC_PARAM_LOADDATA_ENCODING)) {
            return FAIL_TAG;
        }
        String data = params.get(NTC_PARAM_LOADDATA_DATA);
        String mimeType = params.get(NTC_PARAM_LOADDATA_MIMETYPE);
        String encoding = params.get(NTC_PARAM_LOADDATA_ENCODING);
        if (params.containsKey(NTC_PARAM_LOADDATA_BASEURL)) {
            String baseUrl = params.get(NTC_PARAM_LOADDATA_BASEURL);
            String historyUrl = params.get(NTC_PARAM_LOADDATA_HISTORY);
            this.webView.loadDataWithBaseURL(baseUrl, data, mimeType, encoding, historyUrl);
            return SUCCESS_TAG;
        } else {
            this.webView.loadData(data, mimeType, encoding);
            return SUCCESS_TAG;
        }
    }

    /**
     * This is called to reloads the current URL.
     *
     * @param params the string map.
     * @return String the result of the function.
     */
    @Override
    public String reload(Map<String, String> params) {
        if (webView != null) {
            this.webView.reload();
            return SUCCESS_TAG;
        }
        return FAIL_TAG;
    }

    /**
     * This is called to stop loading the current URL.
     *
     * @param params the string map.
     * @return String the result of the function.
     */
    @Override
    public String stopLoading(Map<String, String> params) {
        if (webView != null) {
            this.webView.stopLoading();
            return SUCCESS_TAG;
        }
        return FAIL_TAG;
    }

    /**
     * This is called to update the current URL.
     *
     * @param params the string map.
     * @return String the result of the function.
     */
    @Override
    public String updateUrl(Map<String, String> params) {
        if (params == null || webView == null) {
            return FAIL_TAG;
        }
        if (!params.containsKey(WEBVIEW_SRC)) {
            return FAIL_TAG;
        }
        String webSrc = params.get(WEBVIEW_SRC);
        if (webView != null) {
            this.webView.loadUrl(webSrc);
            return SUCCESS_TAG;
        }
        return FAIL_TAG;
    }

    /**
     * This is called to router back webview.
     *
     * @param params the string map.
     * @return String the result of the function.
     */
    @Override
    public String routerBack(Map<String, String> params) {
        if (webView != null) {
            removeWebFromSurface(webView);
            return SUCCESS_TAG;
        }
        return FAIL_TAG;
    }

    @Override
    public String changePageUrl(Map<String, String> params) {
        if (webView == null || !params.containsKey(WEBVIEW_PAGE_URL)) {
            return FAIL_TAG;
        }
        String newPageUrl = params.get(WEBVIEW_PAGE_URL);
        if (newPageUrl.equals(currentPageUrl)) {
            addWebToSurface(buildLayoutParams(width, height, left, top));
            webView.onResume();
            isWebOnPage = true;
        }
        return SUCCESS_TAG;
    }

    @Override
    public String pagePathInvalid(Map<String, String> params) {
        if (webView == null || !params.containsKey(WEBVIEW_PAGE_INVALID)) {
            return FAIL_TAG;
        }
        String isPagePathInvalid = params.get(WEBVIEW_PAGE_INVALID);
        if (!routerUrl.equals(currentPageUrl) && webView != null
                && PAGE_INVALID_FLAG.equals(isPagePathInvalid)) {
            isWebOnPage = false;
            removeWebFromSurface(webView);
            webView.onPause();
        }
        return SUCCESS_TAG;
    }

    /**
     * This is called to sets whether the WebView should support zooming.
     *
     * @param isSupport the boolean var to specify.
     */
    public void setSupportZoom(boolean isSupport) {
        if (webView != null) {
            webView.getSettings().setSupportZoom(isSupport);
        }
    }

    /**
     * This is called to sets whether the WebView should support for the "viewport"
     * HTML meta tag
     * or should use a wide viewport.
     *
     * @param isSupport the boolean var to specify.
     */
    public void setUseWideViewPort(boolean isSupport) {
        if (webView != null) {
            webView.getSettings().setUseWideViewPort(isSupport);
        }
    }

    @Override
    public void onActivityPause() {
        ALog.i(LOG_TAG, "onActivityPause enter.");
    }

    @Override
    public void onActivityResume() {
        ALog.i(LOG_TAG, "onActivityResume enter.");
    }

    /**
     * This is called to destroy the webview when the activity is destroyed.
     *
     */
    public void onActivityDestroy() {
        webView.destroy();
    }

    @Override
    public String backward(Map<String, String> params) {
        this.webView.goBack();
        return SUCCESS_TAG;
    }

    @Override
    public String forward(Map<String, String> params) {
        this.webView.goForward();
        return SUCCESS_TAG;
    }

    @Override
    public String accessBackward(Map<String, String> params) {
        return String.valueOf(webView.canGoBack());
    }

    @Override
    public String accessForward(Map<String, String> params) {
        return String.valueOf(webView.canGoForward());
    }

    @Override
    public String accessStep(Map<String, String> params) {
        if (params == null || webView == null) {
            return String.valueOf(false);
        }
        if (!params.containsKey(WEBVIEW_ACESS_STEP)) {
            return String.valueOf(false);
        }
        String accessStep = params.get(WEBVIEW_ACESS_STEP);
        try {
            return String.valueOf(webView.canGoBackOrForward(Integer.parseInt(accessStep)));
        } catch (NumberFormatException e) {
            ALog.e(LOG_TAG, "JSAPI parse int error, accessStep:" + accessStep);
            return String.valueOf(false);
        }
    }

    @Override
    public String getHitTest(Map<String, String> params) {
        int hitTestType = webView.getHitTestResult().getType();
        return String.valueOf(hitTestType);
    }

    @Override
    public String onActive(Map<String, String> params) {
        this.webView.onResume();
        if (this.webView.getVisibility() != View.VISIBLE) {
            this.webView.setVisibility(View.VISIBLE);
        }
        return SUCCESS_TAG;
    }

    @Override
    public String requestFocus(Map<String, String> params) {
        this.webView.requestFocus();
        return SUCCESS_TAG;
    }

    @Override
    public String onInactive(Map<String, String> params) {
        this.webView.onPause();
        if (this.webView.getVisibility() != View.INVISIBLE) {
            this.webView.setVisibility(View.INVISIBLE);
        }
        return SUCCESS_TAG;
    }

    @Override
    public void setTouchEvent(MotionEvent event) {
        motionEvent = MotionEvent.obtain(event);
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            beginNestedScroll(event);
            reportScrollGeometry();
        }
        if (action == MotionEvent.ACTION_MOVE) {
            updateNestedScroll(event);
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            endNestedScroll();
        }
    }

    /**
     * Reports the scroll geometry (scroll position, content size and visible size) of the web content to the
     * engine. The engine decides whether a drag on the web is handed over to the parent scroll container from a
     * cached copy of these values, and that cache is only refreshed when the content scrolls. A page that has
     * never been scrolled therefore looks like it is already at its end, and the first drag moves the parent
     * container instead of the page. Reporting at the start of every touch sequence keeps the cache up to date.
     * The values are taken in the same way as in onScrollChanged. The engine applies a report in place only when it
     * arrives on the thread that handles touch events, which is the main thread here; the callers run on it.
     */
    private void reportScrollGeometry() {
        if (nestedScrollState == NESTED_SCROLL_WATCH) {
            // Tell the engine that the content can still scroll upwards and downwards. The engine then leaves every
            // drag to the web until the kernel reports that the document received a drag at one of its edges, see
            // overScrollBy.
            int viewHeight = webView.getHeight();
            fireScrollGeometry(new AceWebScrollObject(webView.getScrollX(), NESTED_SCROLL_WATCH_SCROLL_Y,
                webView.getHorizontalScrollRange(), viewHeight + NESTED_SCROLL_WATCH_CONTENT_EXTRA, webView.getWidth(),
                viewHeight));
            return;
        }
        fireScrollGeometry(new AceWebScrollObject(webView.getScrollX(), webView.getScrollY(),
            webView.getHorizontalScrollRange(), getContentHeightPx(), webView.getWidth(), webView.getHeight()));
    }

    /**
     * Returns the content height in view pixels, measured in the same way as in the scroll events. It is 0 while the
     * page has no content, where the measure alone would give a negative value.
     */
    private int getContentHeightPx() {
        return Math.max(0, (int) ((webView.getContentHeight() - 1) * webView.getScale()));
    }

    /**
     * Called at the start of a touch sequence. The engine decides from the geometry of the document alone whether
     * a drag goes to the web or to the parent, and hands a drag to the parent as soon as the document is at the
     * edge in the direction of the drag. That is wrong while content inside the page can still scroll, for
     * example in an iframe. The web therefore keeps every drag until the kernel reports that the document received
     * it at an edge, see overScrollBy.
     *
     * Every web instance of the process receives every touch sequence, see WindowViewCommon.setWebTouchEvent, so a
     * sequence that starts outside this web sets the state here as well. The position of the event is not checked on
     * purpose: the state and the geometry reported for this web are only read when the engine handles a drag on this
     * web, which begins with this same event, and a web that was not touched gets both again at the start of its
     * next sequence.
     */
    private void beginNestedScroll(MotionEvent event) {
        nestedScrollState = NESTED_SCROLL_NONE;
        nestedScrollLastY = event.getY();
        nestedScrollFingerDir = 0;
        nestedScrollBack = 0.0f;
        if (webView.getHeight() > 0 && getContentHeightPx() > 0) {
            nestedScrollState = NESTED_SCROLL_WATCH;
        }
    }

    /**
     * Returns whether the document can still scroll by deltaY. scrollY is its current position and scrollRangeY the
     * position of its bottom edge, both as passed to overScrollBy.
     */
    private static boolean canDocumentScrollBy(int scrollY, int deltaY, int scrollRangeY) {
        int newPosition = scrollY + deltaY;
        return newPosition >= 0 && newPosition <= scrollRangeY;
    }

    /**
     * Ends the touch sequence. The next one starts without a hand-over, see beginNestedScroll.
     */
    private void endNestedScroll() {
        nestedScrollState = NESTED_SCROLL_NONE;
    }

    /**
     * Hands the drag back to the web once the finger moves back after a hand-over: the content can then scroll in the
     * new direction, and the kernel reports again if it cannot. A kernel that keeps the whole gesture on the
     * document does so with the next move, so the parent then pauses for at most one move event.
     */
    private void updateNestedScroll(MotionEvent event) {
        float currentY = event.getY();
        float delta = currentY - nestedScrollLastY;
        nestedScrollLastY = currentY;
        if (nestedScrollState == NESTED_SCROLL_HANDED && delta * (float) nestedScrollFingerDir < 0) {
            nestedScrollBack += Math.abs(delta);
            if (nestedScrollBack > nestedScrollSlop) {
                nestedScrollState = NESTED_SCROLL_WATCH;
                nestedScrollFingerDir = 0;
            }
        }
        if (delta * (float) nestedScrollFingerDir > 0) {
            nestedScrollBack = 0.0f;
        }
        if (nestedScrollState == NESTED_SCROLL_WATCH) {
            // Repeated for every touch move: a scroll event reported earlier may still be waiting to update the
            // engine, and it carries the real geometry of the document, which may place it at an edge.
            reportScrollGeometry();
        }
    }

    /**
     * This is called to process touch events.
     */
    public void processTouchEvent() {
        if (motionEvent == null || webView == null) {
            return;
        }
        MotionEvent eventClone = MotionEvent.obtain(motionEvent);
        int action = eventClone.getActionMasked();
        int pointerCount = eventClone.getPointerCount();

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                handleActionDown(eventClone);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                handleActionPointerDown(eventClone, pointerCount);
                break;
            case MotionEvent.ACTION_MOVE:
                handleActionMove(eventClone, pointerCount);
                break;
            case MotionEvent.ACTION_POINTER_UP:
                handleActionPointerUp(eventClone);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                handleActionUpOrCancel(eventClone);
                break;
            default:
                break;
        }
    }

    private void handleActionDown(MotionEvent eventClone) {
        webView.requestFocus();
        touchStartX = eventClone.getX();
        touchStartY = eventClone.getY();
        isNeedParallelScroll = false;
        isParallelScrollLocked = false;
        initialPointerCount = 1;
        motionEvent = null;
        if (cacheDownEvent != null) {
            cacheDownEvent.recycle();
        }
        cacheDownEvent = MotionEvent.obtain(eventClone);
    }

    private void handleActionPointerDown(MotionEvent eventClone, int pointerCount) {
        isNeedParallelScroll = false;
        isParallelScrollLocked = false;
        if (cacheDownEvent != null) {
            cacheDownEvent.offsetLocation(-left, -top);
            webView.dispatchTouchEvent(cacheDownEvent);
            cacheDownEvent.recycle();
            cacheDownEvent = null;
        }
        eventClone.offsetLocation(-left, -top);
        webView.dispatchTouchEvent(eventClone);
        motionEvent = null;
        initialPointerCount = pointerCount;
    }

    private void handleActionMove(MotionEvent eventClone, int pointerCount) {
        if (pointerCount > 1 || initialPointerCount > 1) {
            eventClone.offsetLocation(-left, -top);
            webView.dispatchTouchEvent(eventClone);
            motionEvent = null;
            return;
        }
        float touchDeltaX = eventClone.getX() - touchStartX;
        float touchDeltaY = eventClone.getY() - touchStartY;
        if (!isParallelScrollLocked) {
            isNeedParallelScroll = nestedScrollOptionsExtObject.needParallelScroll(touchDeltaX, touchDeltaY);
            isParallelScrollLocked = true;
            if (cacheDownEvent != null) {
                if (!isNeedParallelScroll) {
                    cacheDownEvent.offsetLocation(-left, -top);
                }
                webView.dispatchTouchEvent(cacheDownEvent);
                cacheDownEvent.recycle();
                cacheDownEvent = null;
            }
        }
        if (!isNeedParallelScroll) {
            eventClone.offsetLocation(-left, -top);
        }
        webView.dispatchTouchEvent(eventClone);
        motionEvent = null;
    }

    private void handleActionPointerUp(MotionEvent eventClone) {
        if (!isNeedParallelScroll) {
            eventClone.offsetLocation(-left, -top);
        }
        webView.dispatchTouchEvent(eventClone);
        motionEvent = null;
    }

    private void handleActionUpOrCancel(MotionEvent eventClone) {
        if (cacheDownEvent != null) {
            if (!isNeedParallelScroll) {
                cacheDownEvent.offsetLocation(-left, -top);
            }
            webView.dispatchTouchEvent(cacheDownEvent);
            cacheDownEvent.recycle();
            cacheDownEvent = null;
        }
        if (!isNeedParallelScroll) {
            eventClone.offsetLocation(-left, -top);
        }
        webView.dispatchTouchEvent(eventClone);
        motionEvent = null;
        isNeedParallelScroll = false;
        isParallelScrollLocked = false;
        initialPointerCount = 0;
    }

    @Override
    public String touchDown(Map<String, String> params) {
        processTouchEvent();
        return SUCCESS_TAG;
    }

    @Override
    public String touchUp(Map<String, String> params) {
        processTouchEvent();
        return SUCCESS_TAG;
    }

    @Override
    public String touchMove(Map<String, String> params) {
        processTouchEvent();
        return SUCCESS_TAG;
    }

    @Override
    public String touchCancel(Map<String, String> params) {
        processTouchEvent();
        return SUCCESS_TAG;
    }

    @Override
    public String updateLayout(Map<String, String> params) {
        if ((!params.containsKey(WEBVIEW_POSITION_LEFT)) || (!params.containsKey(WEBVIEW_POSITION_TOP)) ||
                (!params.containsKey(WEBVIEW_WIDTH)) || (!params.containsKey(WEBVIEW_HEIGHT))) {
            ALog.w(LOG_TAG, "setWebLayout fail");
            return FAIL_TAG;
        }
        if (webView != null) {
            try {
                left = Float.parseFloat(params.get(WEBVIEW_POSITION_LEFT));
                top = Float.parseFloat(params.get(WEBVIEW_POSITION_TOP));
                width = Float.parseFloat(params.get(WEBVIEW_WIDTH));
                height = Float.parseFloat(params.get(WEBVIEW_HEIGHT));
                webView.setLayoutParams(buildLayoutParams(width, height, left, top));
                ALog.i(LOG_TAG, String.format("updateLayout: left=%.1f, top=%.1f, width=%.1f, height=%.1f",
                        left, top, width, height));

                // Force measure and layout to fix layout issue in ArkUI-X
                int widthSpec = View.MeasureSpec.makeMeasureSpec((int) width, View.MeasureSpec.EXACTLY);
                int heightSpec = View.MeasureSpec.makeMeasureSpec((int) height, View.MeasureSpec.EXACTLY);
                webView.measure(widthSpec, heightSpec);
                webView.layout((int) left, (int) top,
                        (int) left + webView.getMeasuredWidth(),
                        (int) top + webView.getMeasuredHeight());

                return SUCCESS_TAG;
            } catch (NumberFormatException ignored) {
                ALog.w(LOG_TAG, "updateLayout NumberFormatException");
                return FAIL_TAG;
            }
        }
        return FAIL_TAG;
    }

    @Override
    public String setNestedScrollExt(Map<String, String> params) {
        if (webView != null) {
            try {
                nestedScrollOptionsExtObject.set(
                Integer.parseInt(params.get(WEBVIEW_NESTEDSCROLL_UP)),
                Integer.parseInt(params.get(WEBVIEW_NESTEDSCROLL_DOWN)),
                Integer.parseInt(params.get(WEBVIEW_NESTEDSCROLL_LEFT)),
                Integer.parseInt(params.get(WEBVIEW_NESTEDSCROLL_RIGHT)));
                return SUCCESS_TAG;
            } catch (NumberFormatException ignored) {
                ALog.w(LOG_TAG, "setNestedScrollExt NumberFormatException");
                return FAIL_TAG;
            }
        }
        return FAIL_TAG;
    }

    @Override
    public String runJavaScriptOnDocumentEnd(Map<String, String> params) {
        if (params == null) {
            return FAIL_TAG;
        }
        String encoded = params.get("runJavaScriptOnDocumentEnd");
        if (encoded == null || encoded.isEmpty()) {
            return FAIL_TAG;
        }
        try {
            String json = URLDecoder.decode(encoded, "UTF-8");
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                processDocumentEndScriptItem(array.getJSONObject(i));
            }
        } catch (org.json.JSONException | java.io.UnsupportedEncodingException | IllegalArgumentException e) {
            ALog.e(LOG_TAG, "parse runJavaScriptOnDocumentEnd params failed: " + e.getMessage());
            return FAIL_TAG;
        }
        return SUCCESS_TAG;
    }

    private void processDocumentEndScriptItem(JSONObject item) throws org.json.JSONException {
        String script = item.optString("script", "");
        if (script.isEmpty()) {
            return;
        }
        List<String> scriptRules = new ArrayList<>();
        JSONArray rulesArr = item.optJSONArray("scriptRules");
        if (rulesArr != null) {
            for (int j = 0; j < rulesArr.length(); j++) {
                String rule = rulesArr.getString(j);
                if (rule != null) {
                    scriptRules.add(rule);
                }
            }
        }
        if (!scriptRules.isEmpty() && !validateScriptRulesFormat(scriptRules)) {
            return;
        }
        List<UrlRegexRule> urlRegexRules = new ArrayList<>();
        JSONArray regexArr = item.optJSONArray("urlRegexRules");
        if (regexArr != null) {
            for (int j = 0; j < regexArr.length(); j++) {
                JSONObject r = regexArr.getJSONObject(j);
                urlRegexRules.add(new UrlRegexRule(
                    r.optString("secondLevelDomain", ""),
                    r.optString("rule", "")));
            }
        }
        synchronized (documentEndScriptMap) {
            if (!documentEndScriptMap.containsKey(script)) {
                documentEndScriptMap.put(script,
                    new DocumentEndScriptItem(script, scriptRules, urlRegexRules));
            }
        }
    }

    private void injectDocumentEndScripts(String url) {
        if (documentEndScriptMap.isEmpty() || webView == null || url == null) {
            return;
        }
        String matchUrl = normalizeAssetUrl(url);
        List<DocumentEndScriptItem> matchedItems = new ArrayList<>();
        synchronized (documentEndScriptMap) {
            for (DocumentEndScriptItem item : documentEndScriptMap.values()) {
                if (shouldInject(matchUrl, item)) {
                    matchedItems.add(item);
                }
            }
        }
        injectDocumentEndScriptsSequentially(matchedItems, 0);
    }

    /**
     * Normalize Android asset URL to OH resource scheme for cross-platform rule matching.
     * Only affects script rule matching, the actual loaded URL stays unchanged.
     * Actual path pattern: file:///android_asset/arkui-x/{module}/resources/rawfile/{file}
     * Normalized to:       resource://rawfile/{file}
     */
    private String normalizeAssetUrl(String url) {
        if (url == null) {
            return url;
        }
        final String assetPrefix = "file:///android_asset/";
        if (!url.startsWith(assetPrefix)) {
            return url;
        }
        String path = url.substring(assetPrefix.length());
        // Match arkui-x/{module}/resources/rawfile/{filename}
        final String rawfileMarker = "/resources/rawfile/";
        int pos = path.indexOf(rawfileMarker);
        if (pos < 0) {
            return url;
        }
        return "resource://rawfile/" + path.substring(pos + rawfileMarker.length());
    }

    private void injectDocumentEndScriptsSequentially(List<DocumentEndScriptItem> items, int index) {
        if (items == null || index >= items.size() || webView == null) {
            return;
        }
        DocumentEndScriptItem item = items.get(index);
        webView.evaluateJavascript(item.script, new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                injectDocumentEndScriptsSequentially(items, index + 1);
            }
        });
    }

    private boolean shouldInject(String url, DocumentEndScriptItem item) {
        if (!item.scriptRules.isEmpty()) {
            for (String rule : item.scriptRules) {
                if (matchScriptRule(url, rule)) {
                    return true;
                }
            }
            return false;
        } else if (!item.urlRegexRules.isEmpty()) {
            for (UrlRegexRule r : item.urlRegexRules) {
                if (matchUrlRegexRule(url, r)) {
                    return true;
                }
            }
            return false;
        }
        return false;
    }

    private boolean matchScriptRule(String url, String rule) {
        if (url == null || url.isEmpty() || rule == null || rule.isEmpty()) {
            return false;
        }
        if ("*".equals(rule)) {
            return true;
        }
        // Custom scheme rules end with "://" (e.g. "resource://"), use prefix match
        if (rule.endsWith("://")) {
            return url.startsWith(rule);
        }
        // Normalize: browsers auto-append "/" to the page URL (e.g. "https://www.baidu.com"
        // becomes "https://www.baidu.com/"). Strip the trailing "/" from the URL so that
        // rules written without a trailing "/" (e.g. "https://www.baidu.com") still match.
        // (Custom scheme rules ending with "://" already returned above, so stripping a
        // single trailing "/" here is safe for http/https rules.)
        String normalizedUrl = url;
        if (normalizedUrl.endsWith("/")) {
            normalizedUrl = normalizedUrl.substring(0, normalizedUrl.length() - 1);
        }
        // http/https exact match
        if (normalizedUrl.equals(rule)) {
            return true;
        }
        if (!rule.contains("*")) {
            return false;
        }
        StringBuilder regex = new StringBuilder("^");
        for (int i = 0; i < rule.length(); i++) {
            char c = rule.charAt(i);
            if (c == '*') {
                regex.append(".*");
            } else {
                if (isRegexMetaChar(c)) {
                    regex.append('\\');
                }
                regex.append(c);
            }
        }
        regex.append("$");
        return Pattern.matches(regex.toString(), normalizedUrl);
    }

    private boolean validateScriptRulesFormat(List<String> rules) {
        for (String rule : rules) {
            if (!validateScriptRuleFormat(rule)) {
                return false;
            }
        }
        return true;
    }

    private boolean validateScriptRuleFormat(String rule) {
        if (rule == null || rule.isEmpty()) {
            return false;
        }
        if ("*".equals(rule)) {
            return true;
        }
        int p = rule.indexOf("://");
        if (p < 0) {
            return false;
        }
        String scheme = rule.substring(0, p).toLowerCase(Locale.ENGLISH);
        boolean isHttp = "http".equals(scheme) || "https".equals(scheme);
        int star = rule.indexOf('*');
        if (star >= 0) {
            return isHttp && rule.indexOf('*', star + 1) < 0
                && star == p + 3 && rule.length() > star + 2
                && rule.charAt(star + 1) == '.';
        }
        return isHttp ? rule.length() > p + 3 : rule.endsWith("://");
    }

    private boolean matchUrlRegexRule(String url, UrlRegexRule r) {
        if (url == null || url.isEmpty() || r.compiledPattern == null) {
            return false;
        }
        String sld = extractSecondLevelDomain(url);
        if (!sld.equalsIgnoreCase(r.secondLevelDomain)) {
            return false;
        }
        try {
            return r.compiledPattern.matcher(url).find();
        } catch (PatternSyntaxException e) {
            ALog.e(LOG_TAG, "matchUrlRegexRule failed: " + e.getMessage());
            return false;
        }
    }

    private void ensurePublicSuffixListLoaded() {
        if (isPublicSuffixListLoaded) {
            return;
        }
        synchronized (PUBLIC_SUFFIX_LIST_LOCK) {
            if (isPublicSuffixListLoaded) {
                return;
            }
            loadPublicSuffixList();
            isPublicSuffixListLoaded = true;
        }
    }

    private void loadPublicSuffixList() {
        if (context == null) {
            ALog.e(LOG_TAG, "load public suffix list failed, context is null");
            return;
        }
        int ruleCount = 0;
        try (InputStream inputStream = openPublicSuffixList();
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, "UTF-8"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                addPublicSuffixRule(line);
                ruleCount++;
            }
        } catch (IOException e) {
            ALog.e(LOG_TAG, "load public suffix list failed: " + e.getMessage());
        }
    }

    private InputStream openPublicSuffixList() throws IOException {
        IOException lastException = null;
        for (String fileDir : PUBLIC_SUFFIX_LIST_FILE_DIRS) {
            String filePath = fileDir + "/" + PUBLIC_SUFFIX_LIST_FILE_NAME;
            try {
                return context.getAssets().open(filePath);
            } catch (IOException e) {
                lastException = e;
            }
        }
        throw lastException == null ? new IOException("public suffix list asset file not found") : lastException;
    }

    private void addPublicSuffixRule(String line) {
        if (line == null) {
            return;
        }
        String rule = line.trim().toLowerCase(Locale.ENGLISH);
        if (rule.isEmpty() || rule.startsWith("//")) {
            return;
        }
        if (rule.startsWith("!")) {
            PUBLIC_SUFFIX_EXCEPTION_RULES.add(rule.substring(1));
            return;
        }
        if (rule.startsWith("*.")) {
            PUBLIC_SUFFIX_WILDCARD_RULES.add(rule.substring(2));
            return;
        }
        PUBLIC_SUFFIX_RULES.add(rule);
    }

    private String getRegistrableDomain(String host) {
        String[] parts = host.split("\\.");
        int labelCount = parts.length;
        if (labelCount <= 1) {
            return "";
        }
        int publicSuffixLabelCount = getPublicSuffixLabelCount(parts);
        if (publicSuffixLabelCount >= labelCount) {
            return "";
        }
        int registrableLabelCount = publicSuffixLabelCount + 1;
        return joinLabels(parts, labelCount - registrableLabelCount, labelCount);
    }

    private int getPublicSuffixLabelCount(String[] parts) {
        ensurePublicSuffixListLoaded();
        int labelCount = parts.length;
        if (PUBLIC_SUFFIX_RULES.isEmpty() && PUBLIC_SUFFIX_WILDCARD_RULES.isEmpty()
            && PUBLIC_SUFFIX_EXCEPTION_RULES.isEmpty()) {
            ALog.w(LOG_TAG, "public suffix list is empty, use default suffix label count");
            return 1;
        }
        int longestMatchLabelCount = 1;
        for (int i = 0; i < labelCount; i++) {
            String candidate = joinLabels(parts, i, labelCount);
            if (PUBLIC_SUFFIX_EXCEPTION_RULES.contains(candidate)) {
                return labelCount - i - 1;
            }
            if (PUBLIC_SUFFIX_RULES.contains(candidate)) {
                longestMatchLabelCount = Math.max(longestMatchLabelCount, labelCount - i);
            }
            if (i > 0 && PUBLIC_SUFFIX_WILDCARD_RULES.contains(candidate)) {
                longestMatchLabelCount = Math.max(longestMatchLabelCount, labelCount - i + 1);
            }
        }
        return longestMatchLabelCount;
    }

    private String joinLabels(String[] parts, int start, int end) {
        StringBuilder builder = new StringBuilder();
        for (int i = start; i < end; i++) {
            if (builder.length() > 0) {
                builder.append('.');
            }
            builder.append(parts[i]);
        }
        return builder.toString();
    }

    private String extractSecondLevelDomain(String url) {
        String lowerUrl = url.toLowerCase(Locale.ENGLISH);
        if (lowerUrl.startsWith("file:")
            || lowerUrl.startsWith("resource://rawfile/")
            || (!lowerUrl.startsWith("http:") && !lowerUrl.startsWith("https:")
                && lowerUrl.contains("/resources/rawfile/"))) {
            return "";
        }
        try {
            URI uri = new URI(url);
            String host = uri.getHost();
            if (host == null) {
                return "";
            }
            host = host.toLowerCase(Locale.ENGLISH);
            if (host.endsWith(".")) {
                host = host.substring(0, host.length() - 1);
            }
            if (host.startsWith("[") && host.endsWith("]")) {
                host = host.substring(1, host.length() - 1);
            }
            if (host.isEmpty()) {
                return host;
            }
            if (host.matches("^\\d{1,3}(\\.\\d{1,3}){3}$") || host.contains(":")) {
                return host;
            }
            return getRegistrableDomain(host);
        } catch (java.net.URISyntaxException e) {
            ALog.e(LOG_TAG, "extractSecondLevelDomain failed: " + e.getMessage());
            return "";
        }
    }

    private boolean isRegexMetaChar(char c) {
        return ".*+?^${}()|[]\\".indexOf(c) >= 0;
    }

    @Override
    public String zoomAccess(Map<String, String> params) {
        if (!params.containsKey(NTC_ZOOM_ACCESS) || webView == null) {
            return FAIL_TAG;
        }
        boolean access = true;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_ZOOM_ACCESS));
            access = accessNum == 1 ? true : false;
        } catch (NumberFormatException ignored) {
            ALog.w(LOG_TAG, "zoomAccess NumberFormatException");
            return FAIL_TAG;
        }
        isZoomAccess = access;
        webView.getSettings().setSupportZoom(access);
        return SUCCESS_TAG;
    }

    private String getErrorInfo(String params) {
        ALog.w(LOG_TAG, params + " NumberFormatException");
        return FAIL_TAG;
    }

    @Override
    public String onlineImageAccess(Map<String, String> params) {
        if (!params.containsKey(NTC_ONLINE_IMAGE_ACCESS) || webView == null) {
            return FAIL_TAG;
        }
        boolean access = true;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_ONLINE_IMAGE_ACCESS));
            access = accessNum != 0;
        } catch (NumberFormatException ignored) {
            return getErrorInfo("onlineImageAccess");
        }
        webView.getSettings().setBlockNetworkImage(access);
        return SUCCESS_TAG;
    }

    @Override
    public String geolocationAccess(Map<String, String> params) {
        if (!params.containsKey(NTC_GEOLOCATION_ACCESS) || webView == null) {
            return FAIL_TAG;
        }
        boolean access = true;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_GEOLOCATION_ACCESS));
            access = accessNum != 0;
        } catch (NumberFormatException ignored) {
            return getErrorInfo("geolocationAccess");
        }
        webView.getSettings().setGeolocationEnabled(access);
        return SUCCESS_TAG;
    }

    @Override
    public String blockNetwork(Map<String, String> params) {
        if (!params.containsKey(NTC_BLOCK_NETWORK) || webView == null) {
            return FAIL_TAG;
        }
        boolean access = true;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_BLOCK_NETWORK));
            access = accessNum != 0;
        } catch (NumberFormatException ignored) {
            return getErrorInfo("blockNetwork");
        }
        webView.getSettings().setBlockNetworkLoads(access);
        return SUCCESS_TAG;
    }

    @Override
    public String mixedMode(Map<String, String> params) {
        if (!params.containsKey(NTC_MIXED_MODE) || webView == null) {
            return FAIL_TAG;
        }
        int access = MIXED_MODE_DEFAULT_VALUE;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_MIXED_MODE));
            access = accessNum;
        } catch (NumberFormatException ignored) {
            return getErrorInfo("mixedMode");
        }
        webView.getSettings().setMixedContentMode(access);
        return SUCCESS_TAG;
    }

    @Override
    public String domStorageAccess(Map<String, String> params) {
        if (!params.containsKey(NTC_DOM_STORAGE_ACCESS) || webView == null) {
            return FAIL_TAG;
        }
        boolean access = true;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_DOM_STORAGE_ACCESS));
            access = accessNum != 0;
        } catch (NumberFormatException ignored) {
            return getErrorInfo("domStorageAccess");
        }
        webView.getSettings().setDomStorageEnabled(access);
        return SUCCESS_TAG;
    }

    @Override
    public String cacheMode(Map<String, String> params) {
        if (!params.containsKey(NTC_CACHE_MODE) || webView == null) {
            return FAIL_TAG;
        }
        int access = CACHE_MODE_DEFAULT_VALUE;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_CACHE_MODE));
            access = accessNum == CACHE_MODE_OH_DEFAULT_VALUE ? CACHE_MODE_DEFAULT_VALUE : accessNum;
        } catch (NumberFormatException ignored) {
            return getErrorInfo("cacheMode");
        }
        webView.getSettings().setCacheMode(access);
        return SUCCESS_TAG;
    }

    @Override
    public String fileAccess(Map<String, String> params) {
        if (webView == null || !params.containsKey(NTC_FILE_ACCESS)) {
            return FAIL_TAG;
        }
        boolean access = false;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_FILE_ACCESS));
            access = accessNum != 0;
        } catch (NumberFormatException ignored) {
            return getErrorInfo("fileAccess");
        }
        webView.getSettings().setAllowFileAccess(access);
        return SUCCESS_TAG;
    }

    @Override
    public String imageAccess(Map<String, String> params) {
        if (!params.containsKey(NTC_IMAGE_ACCESS) || webView == null) {
            return FAIL_TAG;
        }
        boolean access = true;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_IMAGE_ACCESS));
            access = accessNum != 0;
        } catch (NumberFormatException ignored) {
            return getErrorInfo("imageAccess");
        }
        webView.getSettings().setLoadsImagesAutomatically(access);
        return SUCCESS_TAG;
    }

    @Override
    public String javascriptAccess(Map<String, String> params) {
        if (!params.containsKey(NTC_JAVASCRIPT_ACCESS) || webView == null) {
            return FAIL_TAG;
        }
        boolean access = true;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_JAVASCRIPT_ACCESS));
            access = accessNum == 1 ? true : false;
        } catch (NumberFormatException ignored) {
            ALog.w(LOG_TAG, "javascriptAccess NumberFormatException");
            return FAIL_TAG;
        }
        webView.getSettings().setJavaScriptEnabled(access);
        return SUCCESS_TAG;
    }

    @Override
    public String minFontSize(Map<String, String> params) {
        if (!params.containsKey(NTC_MIN_FONT_SIZE) || webView == null) {
            return FAIL_TAG;
        }
        int fontSize = 0;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_MIN_FONT_SIZE));
            fontSize = accessNum;
        } catch (NumberFormatException ignored) {
            ALog.w(LOG_TAG, "minFontSize NumberFormatException");
            return FAIL_TAG;
        }
        webView.getSettings().setMinimumFontSize(fontSize);
        return SUCCESS_TAG;
    }

    @Override
    public String textZoomRatio(Map<String, String> params) {
        if (!params.containsKey(NTC_TEXT_ZOOM_RATIO) || webView == null) {
            ALog.e(LOG_TAG, "textZoomRatio failed");
            return FAIL_TAG;
        }
        int textZoom = WEB_TEXT_ZOOM;
        try {
            int textZoomRatio = Integer.parseInt(params.get(NTC_TEXT_ZOOM_RATIO));
            textZoom = textZoomRatio;
        } catch (NumberFormatException ignored) {
            ALog.w(LOG_TAG, "textZoom NumberFormatException");
            return FAIL_TAG;
        }
        webView.getSettings().setTextZoom(textZoom);
        return SUCCESS_TAG;
    }

    @Override
    public String horizontalScrollBarAccess(Map<String, String> params) {
        if (!params.containsKey(NTC_HORIZONTAL_SCROLLBAR_ACCESS) || webView == null) {
            return FAIL_TAG;
        }
        boolean access = true;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_HORIZONTAL_SCROLLBAR_ACCESS));
            access = accessNum == 1 ? true : false;
        } catch (NumberFormatException ignored) {
            ALog.w(LOG_TAG, "horizontalScrollBarAccess NumberFormatException");
            return FAIL_TAG;
        }
        webView.setHorizontalScrollBarEnabled(access);
        return SUCCESS_TAG;
    }

    @Override
    public String verticalScrollBarAccess(Map<String, String> params) {
        if (!params.containsKey(NTC_VERTICAL_SCROLLBAR_ACCESS) || webView == null) {
            return FAIL_TAG;
        }
        boolean access = true;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_VERTICAL_SCROLLBAR_ACCESS));
            access = accessNum == 1 ? true : false;
        } catch (NumberFormatException ignored) {
            ALog.w(LOG_TAG, "verticalScrollBarAccess NumberFormatException");
            return FAIL_TAG;
        }
        webView.setVerticalScrollBarEnabled(access);
        return SUCCESS_TAG;
    }

    @Override
    public String backgroundColor(Map<String, String> params) {
        if (!params.containsKey(NTC_BACKGROUND_COLOR) || webView == null) {
            return FAIL_TAG;
        }
        int backgroundColor = 0;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_BACKGROUND_COLOR));
            backgroundColor = accessNum;
        } catch (NumberFormatException ignored) {
            ALog.w(LOG_TAG, "backgroundColor NumberFormatException");
            return FAIL_TAG;
        }
        webView.setBackgroundColor(backgroundColor);
        return SUCCESS_TAG;
    }

    @Override
    public String initialScale(Map<String, String> params) {
        if (params == null || !params.containsKey(NTC_INITIAL_SCALE) || webView == null) {
            return FAIL_TAG;
        }
        int pageScalePercent = 0;
        try {
            float scale = Float.parseFloat(params.get(NTC_INITIAL_SCALE));
            if (Float.compare(scale, 0.0f) == 0) {
                return SUCCESS_TAG;
            }
            scale = Math.min(scale, SCALE_PERCENT_MAX);
            if (Float.compare(this.screenDensity, 0.0f) <= 0) {
                pageScalePercent = Math.round(scale);
            } else {
                pageScalePercent = Math.round(scale * this.screenDensity);
            }
        } catch (NumberFormatException ignored) {
            ALog.e(LOG_TAG, "initialScale NumberFormatException");
            return FAIL_TAG;
        }
        webView.setInitialScale(pageScalePercent);
        return SUCCESS_TAG;
    }

    @Override
    public String overScrollMode(Map<String, String> params) {
        if (params == null || !params.containsKey(NTC_OVER_SCROLL_MODE) || webView == null) {
            return FAIL_TAG;
        }
        int mode = View.OVER_SCROLL_NEVER;
        try {
            int overScrollMode = Integer.parseInt(params.get(NTC_OVER_SCROLL_MODE));
            switch (overScrollMode) {
                case 0:
                    mode = View.OVER_SCROLL_NEVER;
                    break;
                case 1:
                    mode = View.OVER_SCROLL_ALWAYS;
                    break;
                default:
                    mode = View.OVER_SCROLL_NEVER;
                    break;
            }
        } catch (NumberFormatException ignored) {
            ALog.e(LOG_TAG, "overScrollMode NumberFormatException");
            return FAIL_TAG;
        }
        webView.setOverScrollMode(mode);
        return SUCCESS_TAG;
    }

    @Override
    public String mediaPlayGestureAccess(Map<String, String> params) {
        if (!params.containsKey(NTC_MEDIA_PLAY_GESTURE_ACCESS) || webView == null) {
            return FAIL_TAG;
        }
        boolean access = true;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_MEDIA_PLAY_GESTURE_ACCESS));
            access = accessNum == 1 ? true : false;
        } catch (NumberFormatException ignored) {
            ALog.w(LOG_TAG, "mediaPlayGestureAccess NumberFormatException");
            return FAIL_TAG;
        }
        webView.getSettings().setMediaPlaybackRequiresUserGesture(access);
        return SUCCESS_TAG;
    }

    @Override
    public void evaluateJavascript(String script, long asyncCallbackInfoId) {
        if (this.webView == null) {
            return;
        }
        this.webView.evaluateJavascript(script, new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                ALog.w(LOG_TAG, "evaluateJavascript onReceiveValue:" + value);
                // native c++
                AceWebPluginBase.onReceiveValue(value, asyncCallbackInfoId);
            }
        });
    }

    @Override
    public void evaluateJavascriptExt(String script, long asyncCallbackInfoId) {
        if (this.webView == null) {
            return;
        }
        this.webView.evaluateJavascript(script, new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                if (value.equals("null")) {
                    value = "This type not support, only string is supported";
                }
                AceWebPluginBase.onReceiveRunJavaScriptExtValue(value, asyncCallbackInfoId);
            }
        });
    }

    @Override
    public WebBackForwardList getBackForwardEntries() {
        if (this.webView == null) {
            return null;
        }
        return webView.copyBackForwardList();
    }

    @Override
    public void clearCache(boolean includeDiskFiles) {
        if (this.webView == null) {
            return;
        }
        webView.clearCache(includeDiskFiles);
    }

    @Override
    public void goBackOrForward(int steps) {
        if (this.webView == null) {
            return;
        }
        webView.goBackOrForward(steps);
    }

    @Override
    public String getTitle() {
        if (this.webView == null) {
            return "";
        }
        return webView.getTitle();
    }

    @Override
    public int getContentHeight() {
        if (this.webView == null) {
            return -1;
        }
        return webView.getContentHeight();
    }

    @Override
    public String[] createWebMessagePorts() {
        WebMessagePort[] messagePorts = webView.createWebMessageChannel();
        webMessagePorts.clear();
        for (WebMessagePort port : messagePorts) {
            webMessagePorts.add(port);
        }
        String[] ports = {WEB_MESSAGE_PORT_ONE, WEB_MESSAGE_PORT_TWO};
        return ports;
    }

    /**
     * get web message port
     *
     * @param port port name
     */
    public WebMessagePort getWebMessagePort(String port) {
        if (webMessagePorts.isEmpty()) {
            return null;
        }
        if (WEB_MESSAGE_PORT_ONE.equals(port)) {
            return webMessagePorts.get(0);
        }
        if (WEB_MESSAGE_PORT_TWO.equals(port)) {
            return webMessagePorts.get(1);
        }
        return null;
    }

    @Override
    public void postWebMessage(String message, String[] ports, String targetUri) {
        if (!webMessagePorts.isEmpty()) {
            int length = ports.length;
            WebMessagePort[] messagePorts = new WebMessagePort[length];
            for (int i = 0; i < length; i++) {
                messagePorts[i] = getWebMessagePort(ports[i]);
            }
            WebMessage webMessage = new WebMessage(message, messagePorts);
            try {
                webView.postWebMessage(webMessage, Uri.parse(targetUri));
            } catch (IllegalStateException e) {
                ALog.e(LOG_TAG, "Port is already transferred");
            }
        }
    }

    @Override
    public void closeWebMessagePort(String portHandle) {
        if (webMessagePorts.isEmpty() || portHandle == null) {
            return;
        }
        WebMessagePort port = getWebMessagePort(portHandle);
        if (port != null) {
            try {
                port.close();
            } catch (IllegalStateException e) {
                ALog.e(LOG_TAG, "Port is already transferred");
            }
        }
    }

    @Override
    public int postMessageEvent(String portHandle, String webMessageData) {
        if (webMessagePorts.isEmpty() || portHandle == null) {
            return CAN_NOT_POST_MESSAGE;
        }
        WebMessagePort port = getWebMessagePort(portHandle);
        if (port == null) {
            return CAN_NOT_POST_MESSAGE;
        }
        WebMessage webMessage = new WebMessage(webMessageData);
        try {
            port.postMessage(webMessage);
        } catch (IllegalStateException e) {
            ALog.e(LOG_TAG, "postMessageEvent has already disenabled");
            return CAN_NOT_POST_MESSAGE;
        }
        return NO_ERROR;
    }

    /**
     * Send message to HTML5.
     *
     * @param portHandle Message port handle.
     * @param webMessageData The webMessageData is a message sent to H5.
     */
    @Override
    public int postMessageEventExt(String portHandle, String webMessageData) {
        if (webMessagePorts.isEmpty() || portHandle == null) {
            return CAN_NOT_POST_MESSAGE;
        }
        WebMessagePort port = getWebMessagePort(portHandle);
        if (port == null) {
            return CAN_NOT_POST_MESSAGE;
        }
        ALog.e(LOG_TAG, "postMessageEventExt webMessageData:" + webMessageData);
        WebMessage webMessage = new WebMessage(webMessageData);
        try {
            port.postMessage(webMessage);
        } catch (IllegalStateException e) {
            ALog.e(LOG_TAG, "postMessageEventExt has already disenabled");
            return CAN_NOT_POST_MESSAGE;
        }
        return NO_ERROR;
    }

    @Override
    public int onWebMessagePortEvent(long id, String portHandle) {
        if (webMessagePorts.isEmpty() || portHandle == null) {
            return CAN_NOT_REGISTER_MESSAGE_EVENT;
        }
        WebMessagePort port = getWebMessagePort(portHandle);
        if (port == null) {
            return CAN_NOT_REGISTER_MESSAGE_EVENT;
        }
        try {
            port.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
                @Override
                public void onMessage(WebMessagePort port, WebMessage message) {
                    if (message == null) {
                        return;
                    }
                    // native c++
                    AceWebPluginBase.onMessage(id, portHandle, message.getData());
                }
            });
        } catch (IllegalStateException e) {
            ALog.e(LOG_TAG, "onWebMessagePortEvent has already disenabled");
            return CAN_NOT_REGISTER_MESSAGE_EVENT;
        }
        return NO_ERROR;
    }

    /**
     * Start a download task with url.
     *
     * @param id Wevbiew id.
     * @param url The url of the download task.
     */
    @Override
    public void startDownload(long id, String url) {
        String guid = AceWebDownloadHelperObject.createDownloadGuid();
        String suggestedName = URLUtil.guessFileName(url, null, null);
        AceWebDownloadItemObject object = new AceWebDownloadItemObject(id, guid, suggestedName,
            WEB_DOWNLOAD_DEPANDING, url);
        if (object == null) {
            ALog.e(LOG_TAG, "can't create webdownload data");
            return;
        }
        synchronized (WEB_LOCK) {
            webDownloadItemMap_.put(guid, object);
        }
        try {
            downloadExecutor_.execute(new WebDownloadHeadRunnable(guid));
        } catch (RejectedExecutionException e) {
            ALog.e(LOG_TAG, "startDownload failed:" + e);
            sendWebviewDownloadFailedBroadcast(guid, 0);
        }
    }

    /**
     * Change task download path.
     *
     * @param id Wevbiew id.
     * @param guid The unique identifier of the download task.
     * @param path The path of the download task.
     */
    @Override
    public void start(long id, String guid, String path) {
        AceWebDownloadItemObject object;
        synchronized (WEB_LOCK) {
            object = webDownloadItemMap_.get(guid);
            if (object == null) {
                ALog.e(LOG_TAG, "can't find webdownload data");
                return;
            }
            setDownloadPath(path, object);
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(object.getUrl()));
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setAllowedOverMetered(false);
            request.setVisibleInDownloadsUi(true);
            request.setAllowedOverMetered(true);
            request.setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI |
                DownloadManager.Request.NETWORK_MOBILE);
            File downloadFile = new File(object.getRealPath(), object.getRealName());
            Uri downloadUri = Uri.fromFile(downloadFile);
            request.setDestinationUri(downloadUri);
            Object downloadService = context.getSystemService(Context.DOWNLOAD_SERVICE);
            if (downloadService != null && downloadService instanceof DownloadManager) {
                DownloadManager downloadManager = (DownloadManager) downloadService;
                if (downloadManager != null) {
                    long downloadId = downloadManager.enqueue(request);
                    object.setDownloadId(downloadId);
                    webDownloadItemIdMap_.put(downloadId, guid);
                    startDownloadUpdateTimer();
                    return;
                }
            }
            sendWebviewDownloadFailedBroadcast(object.getGuid(), 0);
        }
    }

    /**
     * Cancel download task.
     *
     * @param id Wevbiew id.
     * @param guid The unique identifier of the download task.
     */
    @Override
    public void cancel(long id, String guid) {
        synchronized (WEB_LOCK) {
            AceWebDownloadItemObject object = webDownloadItemMap_.get(guid);
            if (object == null) {
                ALog.e(LOG_TAG, "download failed, start aceWebDownloadItemObject is null");
                return;
            }
            DownloadManager downloadManager = null;
            Object downloadService = context.getSystemService(Context.DOWNLOAD_SERVICE);
            if (downloadService != null && downloadService instanceof DownloadManager) {
                downloadManager = (DownloadManager) downloadService;
            }
            if (downloadManager != null) {
                downloadManager.remove(object.getDownloadId());
            }
            updateDownloadDataWithState(object, WEB_DOWNLOAD_CANCEL, WEB_DOWNLOAD_USER_CANCELED);
            AceWebPluginBase.onDownloadFailedObject(object.getWebId(), object);
            clearAllDownloadDataByGuid(guid, object.getDownloadId(), object.getFullPath());
        }
    }

    /**
     * Create runnable to get download head data.
     */
    class WebDownloadHeadRunnable implements Runnable {
        private final String guid_;

        public WebDownloadHeadRunnable(String guid) {
            this.guid_ = guid;
        }

        /**
         * Execute runnable to get download head data.
         */
        @Override
        public void run() {
            AceWebDownloadItemObject object;
            synchronized (WEB_LOCK) {
                object = webDownloadItemMap_.get(this.guid_);
                if (object == null) {
                    clearAllDownloadDataByGuid(this.guid_, -1, object.getFullPath());
                    ALog.e(LOG_TAG, "can't find webdownload data");
                    return;
                }
            }
            HttpURLConnection connection = null;
            try {
                Object httpConnection = new URL(object.getUrl()).openConnection();
                if (httpConnection != null && httpConnection instanceof HttpURLConnection) {
                    connection = (HttpURLConnection) httpConnection;
                }
                if (connection == null) {
                    sendWebviewDownloadBroadcastByKey(WEB_DOWNLOAD_START_EVENT, this.guid_);
                    return;
                }
                connection.setRequestMethod("HEAD");
                object.setMethod("GET");
                int responseCode = connection.getResponseCode();
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    long fileSize = connection.getContentLength();
                    String mimeType = connection.getContentType();
                    object.setTotalBytes(fileSize == -1 ? 0 : fileSize);
                    object.setMimeType(mimeType == null ? "" : mimeType);
                }
                connection.disconnect();
                sendWebviewDownloadBroadcastByKey(WEB_DOWNLOAD_START_EVENT, this.guid_);
            } catch (ProtocolException e) {
                sendWebviewDownloadFailedBroadcast(object.getGuid(), 0);
                ALog.e(LOG_TAG, "connect failed," + e);
            } catch (IOException e) {
                sendWebviewDownloadFailedBroadcast(object.getGuid(), WEB_NETWORK_DISCONNECTED);
                ALog.e(LOG_TAG, "connect failed," + e);
            }
        }
    }

    private int queryDownloadState(AceWebDownloadItemObject object) {
        DownloadManager downloadManager = null;
        Object downloadService = context.getSystemService(Context.DOWNLOAD_SERVICE);
        if (downloadService != null && downloadService instanceof DownloadManager) {
            downloadManager = (DownloadManager) downloadService;
        }
        DownloadManager.Query query = new DownloadManager.Query();
        if (downloadManager == null || query == null || object == null) {
            ALog.e(LOG_TAG, "queryDownloadState failed");
            return DownloadManager.STATUS_PENDING;
        }
        query.setFilterById(object.getDownloadId());
        Cursor cursor = downloadManager.query(query);
        if (cursor.moveToFirst()) {
            try {
                object.setState(cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)));
                int errCode = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                object.setLastErrorCode(AceWebDownloadHelperObject.convertsHttpErrorCode(errCode));
                object.setReceivedBytes(cursor.getLong(cursor.getColumnIndex(
                    DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)));
                long totalBytes = cursor.getLong(cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                if (totalBytes != -1) {
                    object.setTotalBytes(totalBytes);
                }
            } catch (IllegalArgumentException e) {
                ALog.e(LOG_TAG, "query failed," + e);
            }
        }
        return object.getState();
    }

    private void startDownloadUpdateTimer() {
        synchronized (WEB_LOCK) {
            if (webDownloadUpdateTimer_ != null) {
                return;
            }
            webDownloadUpdateTimer_ = new Timer();
        }
        TimerTask timerTask = new TimerTask() {
            @Override
            public void run() {
                synchronized (WEB_LOCK) {
                    if (webDownloadItemMap_.isEmpty()) {
                        stopDownloadUpdateTimer();
                    }
                    for (Map.Entry<String, AceWebDownloadItemObject> objectPairs : webDownloadItemMap_.entrySet()) {
                        AceWebDownloadItemObject object = objectPairs.getValue();
                        if (object == null || object.getDownloadId() == -1) {
                            continue;
                        }
                        int state = queryDownloadState(object);
                        if (state == DownloadManager.STATUS_RUNNING) {
                            updateDownloadDataWithState(object, WEB_DOWNLOAD_RUNNING, 0);
                            sendWebviewDownloadBroadcastByKey(WEB_DOWNLOAD_UPDATE_EVENT, object.getGuid());
                        } else if (state == DownloadManager.STATUS_PAUSED) {
                            if (object.getLastErrorCode() != 0) {
                                DownloadManager downloadManager = null;
                                Object downloadService = context.getSystemService(Context.DOWNLOAD_SERVICE);
                                if (downloadService != null && downloadService instanceof DownloadManager) {
                                    downloadManager = (DownloadManager) downloadService;
                                }
                                if (downloadManager != null) {
                                    downloadManager.remove(object.getDownloadId());
                                }
                                updateDownloadDataWithState(object, WEB_DOWNLOAD_INTERRUPTED,
                                    object.getLastErrorCode());
                                sendWebviewDownloadFailedBroadcast(object.getGuid(), object.getLastErrorCode());
                            }
                        } else if (state == DownloadManager.STATUS_FAILED) {
                            updateDownloadDataWithState(object, WEB_DOWNLOAD_INTERRUPTED, object.getLastErrorCode());
                            sendWebviewDownloadFailedBroadcast(object.getGuid(), 0);
                        }
                    }
                }
            }
        };
        if (webDownloadUpdateTimer_ != null && timerTask != null) {
            webDownloadUpdateTimer_.schedule(timerTask, 0, WEB_DOWNLOAD_TIMER_DELAY);
        }
    }

    private void stopDownloadUpdateTimer() {
        synchronized (WEB_LOCK) {
            if (webDownloadUpdateTimer_ != null && webDownloadItemMap_.isEmpty()) {
                webDownloadUpdateTimer_.cancel();
                webDownloadUpdateTimer_ = null;
            }
        }
    }

    private void updateDownloadDataWithState(AceWebDownloadItemObject object, int state, int errCode) {
        if (object != null) {
            object.setState(state);
            object.setLastErrorCode(errCode);
            if (state == WEB_DOWNLOAD_CANCEL || state == WEB_DOWNLOAD_INTERRUPTED) {
                object.setPercentComplete(0);
                object.setReceivedBytes(0);
                object.setFullPath("");
                return;
            }
            long lastBytes = object.getLastBytes();
            long receivedBytes = object.getReceivedBytes();
            long totalBytes = object.getTotalBytes();
            object.setCurrentSpeed((receivedBytes - lastBytes) * WEB_DOWNLOAD_SPEED_RATE > totalBytes ?
                totalBytes : (receivedBytes - lastBytes) * WEB_DOWNLOAD_SPEED_RATE);
            object.setLastBytes(receivedBytes);
            if (totalBytes > 0) {
                object.setPercentComplete(Math.round(WEB_DOWNLOAD_PERCENT * receivedBytes / totalBytes));
            }
        }
    }

    private void onWebviewDownloadFailedInMain(String guid, int err) {
        synchronized (WEB_LOCK) {
            AceWebDownloadItemObject object = webDownloadItemMap_.get(guid);
            if (object != null) {
                updateDownloadDataWithState(object, WEB_DOWNLOAD_INTERRUPTED, err);
                AceWebPluginBase.onDownloadFailedObject(object.getWebId(), object);
                clearAllDownloadDataByGuid(guid, -1, object.getFullPath());
            }
        }
    }

    private void actionWebviewDownloadStart(Intent intent) {
        String guid = intent.getStringExtra("guid");
        AceWebDownloadItemObject object;
        synchronized (WEB_LOCK) {
            object = webDownloadItemMap_.get(guid);
            if (object != null) {
                AceWebPluginBase.onBeforeDownloadObject(object.getWebId(), object);
            }
        }
    }

    private void actionWebviewDownloadUpdate(Intent intent) {
        String guid = intent.getStringExtra("guid");
        synchronized (WEB_LOCK) {
            AceWebDownloadItemObject object = webDownloadItemMap_.get(guid);
            if (object != null) {
                AceWebPluginBase.onDownloadUpdatedObject(object.getWebId(), object);
            }
        }
    }

    private void actionWebviewDownloadFailed(Intent intent) {
        String guid = intent.getStringExtra("guid");
        int errCode = intent.getIntExtra("errCode", 0);
        onWebviewDownloadFailedInMain(guid, errCode);
    }

    private void actionWebviewDownloadComplete(Intent intent) {
        Long downloadId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
        synchronized (WEB_LOCK) {
            String guid = webDownloadItemIdMap_.get(downloadId);
            AceWebDownloadItemObject object;
            object = webDownloadItemMap_.get(guid);
            if (object != null) {
                int state = queryDownloadState(object);
                if (state == DownloadManager.STATUS_FAILED) {
                    updateDownloadDataWithState(object, WEB_DOWNLOAD_INTERRUPTED, object.getLastErrorCode());
                    AceWebPluginBase.onDownloadFailedObject(object.getWebId(), object);
                } else {
                    updateDownloadDataWithState(object, WEB_DOWNLOAD_COMPLETED, 0);
                    AceWebPluginBase.onDownloadFinishObject(object.getWebId(), object);
                }
                clearAllDownloadDataByGuid(guid, object.getDownloadId(), object.getFullPath());
            }
        }
    }

    /**
     * Receive broadcast.
     */
    class WebviewBroadcastReceive extends BroadcastReceiver {
        /**
         * Receive broadcast.
         *
         * @param context Application context.
         * @param intent Intent object.
         */
        @Override
        public void onReceive(Context context, Intent intent) {
            String strAction = intent.getAction();
            if (WEB_DOWNLOAD_START_EVENT.equals(strAction)) {
                actionWebviewDownloadStart(intent);
            } else if (WEB_DOWNLOAD_UPDATE_EVENT.equals(strAction)) {
                actionWebviewDownloadUpdate(intent);
            } else if (WEB_DOWNLOAD_FAILED_EVENT.equals(strAction)) {
                actionWebviewDownloadFailed(intent);
            } else if (DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(strAction)) {
                actionWebviewDownloadComplete(intent);
            }
        }
    };

    private void registerWebviewReceiver(Context context) {
        if (webviewBroadcastReceive_ == null) {
            webviewBroadcastReceive_ = new WebviewBroadcastReceive();
        }
        // 已注册，无需重复注册
        if (isReceiverRegistered) {
            return;
        }

        IntentFilter itFilter = new IntentFilter();
        if (itFilter == null) {
            ALog.e(LOG_TAG, "registerWebviewReceiver itFilter is null!");
            webviewBroadcastReceive_ = null;
            return;
        }
        itFilter.addAction(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        itFilter.addAction(WEB_DOWNLOAD_UPDATE_EVENT);
        itFilter.addAction(WEB_DOWNLOAD_START_EVENT);
        itFilter.addAction(WEB_DOWNLOAD_FAILED_EVENT);
        try {
            if (Build.VERSION.SDK_INT >= ANDROID_VERSION_TIRAMISU) {
                context.registerReceiver(webviewBroadcastReceive_, itFilter, RECEIVER_EXPORTED);
            } else {
                context.registerReceiver(webviewBroadcastReceive_, itFilter);
            }
            isReceiverRegistered = true;
        } catch (IllegalArgumentException e) {
            ALog.e(LOG_TAG, "registerWebviewReceiver IllegalArgumentException: " + e.getMessage());
        } catch (SecurityException e) {
            ALog.e(LOG_TAG, "registerWebviewReceiver SecurityException: " + e.getMessage());
        }
    }

    private void sendWebviewDownloadBroadcastByKey(String eventName, String guid) {
        Intent intent = new Intent(eventName);
        if (intent != null) {
            intent.putExtra("guid", guid);
            sendWebviewDownloadBroadcast(intent);
        }
    }

    private void sendWebviewDownloadFailedBroadcast(String guid, int err) {
        Intent intent = new Intent(WEB_DOWNLOAD_FAILED_EVENT);
        if (intent != null) {
            intent.putExtra("guid", guid);
            intent.putExtra("errCode", err);
            sendWebviewDownloadBroadcast(intent);
        }
    }

    private void sendWebviewDownloadBroadcast(Intent intent) {
        if (context != null) {
            context.sendBroadcast(intent);
        }
    }

    private void setDownloadPath(String path, AceWebDownloadItemObject object) {
        String fullPath = object.getFullPath();
        if (!fullPath.equals("")) {
            return;
        }
        String finalPath = "";
        if (AceWebDownloadHelperObject.isLegalPath(path)) {
            finalPath = AceWebDownloadHelperObject.getNonDuplicatePath(path);
        } else {
            String fileName = object.getSuggestedFileName();
            File downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            finalPath = AceWebDownloadHelperObject.getNonDuplicatePath(downloadsDir.getPath() +
                WEB_DOWNLOAD_CONCAT_DIR + fileName);
        }
        int divideIndex = finalPath.lastIndexOf('/');
        if (divideIndex != -1) {
            String realPath = finalPath.substring(0, divideIndex + 1);
            String realName = finalPath.substring(divideIndex + 1);
            object.setRealName(realName);
            object.setRealPath(realPath);
        } else {
            object.setRealPath(finalPath);
        }
        object.setFullPath(finalPath);
    }

    private void clearAllDownloadDataByGuid(String guid, long downloadId, String path) {
        synchronized (WEB_LOCK) {
            webDownloadItemMap_.remove(guid);
            webDownloadItemIdMap_.remove(downloadId);
            AceWebDownloadHelperObject.removeFilePathFromList(path);
            stopDownloadUpdateTimer();
        }
    }

    /**
     * Monitor messages sent by H5
     *
     * @param id Wevbiew id.
     * @param portHandle Message port handle.
     */
    @Override
    public int onWebMessagePortEventExt(long id, String portHandle) {
        if (webMessagePorts.isEmpty() || portHandle == null) {
            return CAN_NOT_REGISTER_MESSAGE_EVENT;
        }
        WebMessagePort port = getWebMessagePort(portHandle);
        if (port == null) {
            return CAN_NOT_REGISTER_MESSAGE_EVENT;
        }
        try {
            port.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
                @Override
                public void onMessage(WebMessagePort port, WebMessage message) {
                    if (message == null) {
                        return;
                    }
                    // native c++
                    AceWebPluginBase.onMessageEventExt(id, portHandle, message.getData());
                }
            });
        } catch (IllegalStateException e) {
            ALog.e(LOG_TAG, "onWebMessagePortEventExt has already disenabled");
            return CAN_NOT_REGISTER_MESSAGE_EVENT;
        }
        return NO_ERROR;
    }

    /**
     * Scroll to the specified position.
     *
     * @param params The scroll parameters.
     * @return The result of the scroll operation.
     */
    @Override
    public String scrollTo(Map<String, String> params) {
        if (!params.containsKey(NTC_PARAM_SCROLLTO_X) || !params.containsKey(NTC_PARAM_SCROLLTO_Y) || webView == null) {
            return FAIL_TAG;
        }
        int scrollX = 0, scrollY = 0;
        try {
            scrollX = Integer.parseInt(params.get(NTC_PARAM_SCROLLTO_X));
            scrollY = Integer.parseInt(params.get(NTC_PARAM_SCROLLTO_Y));
        } catch (NumberFormatException ignored) {
            ALog.w(LOG_TAG, "scrollTo NumberFormatException");
            return FAIL_TAG;
        }
        webView.scrollTo(scrollX, scrollY);
        return SUCCESS_TAG;
    }

    @Override
    public String scrollBy(Map<String, String> params) {
        if (!params.containsKey(NTC_PARAM_SCROLLBY_DELTAX) || !params.containsKey(NTC_PARAM_SCROLLBY_DELTAY)
            || webView == null) {
            return FAIL_TAG;
        }
        int deltaX = 0, deltaY = 0;
        try {
            deltaX = Integer.parseInt(params.get(NTC_PARAM_SCROLLBY_DELTAX));
            deltaY = Integer.parseInt(params.get(NTC_PARAM_SCROLLBY_DELTAY));
        } catch (NumberFormatException ignored) {
            ALog.w(LOG_TAG, "scrollBy NumberFormatException");
            return FAIL_TAG;
        }

        int curentScrollX = webView.getScrollX();
        int curentScrollY = webView.getScrollY();

        int offsetX = curentScrollX + deltaX;
        int offsetY = curentScrollX + deltaY;

        webView.scrollBy(offsetX < 0 ? -curentScrollX : deltaX, offsetY < 0 ? -curentScrollY : deltaY);
        return SUCCESS_TAG;
    }

    @Override
    public String zoom(Map<String, String> params) {
        if (params == null || webView == null) {
            return FAIL_TAG;
        }
        if (!params.containsKey(NTC_ZOOM_FACTOR)) {
            return FAIL_TAG;
        }
        String zoomFactor = params.get(NTC_ZOOM_FACTOR);
        if (webView != null) {
            this.webView.zoomBy(Float.parseFloat(zoomFactor));
            return SUCCESS_TAG;
        }
        return FAIL_TAG;
    }

    @Override
    public String zoomIn() {
        if (webView == null) {
            return FAIL_TAG;
        }
        if (webView != null) {
            this.webView.zoomBy(WEBVIEW_ZOOMIN_VALUE);
            return SUCCESS_TAG;
        }
        return FAIL_TAG;
    }

    @Override
    public String zoomOut() {
        if (webView == null) {
            return FAIL_TAG;
        }
        if (webView != null) {
            this.webView.zoomBy(WEBVIEW_ZOOMOUT_VALUE);
            return SUCCESS_TAG;
        }
        return FAIL_TAG;
    }

    @Override
    public void setNetworkAvailable(boolean enable) {
        if (webView != null) {
            webView.setNetworkAvailable(enable);
        }
    }

    @Override
    public void pageUp(boolean top) {
        if (this.webView == null) {
            return;
        }
        int webViewHeight = webView.getHeight();
        int halfScreenHeight = webViewHeight / WEBVIEW_PAGE_HALF;
        int currentOffsetY = this.webView.getScrollY();
        int finalY = top ? WEBVIEW_PAGE_TOP : Math.max(0, currentOffsetY - halfScreenHeight);
        ValueAnimator animator = ValueAnimator.ofInt(currentOffsetY, finalY);
        animator.setDuration(WEBVIEW_DURATION);
        animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                int value = (int) animation.getAnimatedValue();
                webView.scrollTo(0, value);
            }
        });
        animator.start();
    }

    @Override
    public String getOriginalUrl() {
        if (this.webView == null) {
            return "";
        }
        return this.webView.getOriginalUrl();
    }

    public boolean getZoomAccess() {
        return isZoomAccess;
    }

    @Override
    public String clearHistory(Map<String, String> params) {
        if (webView != null) {
            this.webView.clearHistory();
            return SUCCESS_TAG;
        }
        return FAIL_TAG;
    }

    @Override
    public void setUserAgentString(String userAgent) {
        final WebSettings webSettings = webView.getSettings();
        webSettings.setUserAgentString(userAgent);
    }

    @Override
    public String getUserAgentString() {
        final WebSettings webSettings = webView.getSettings();
        return webSettings.getUserAgentString();
    }

    /**
     * setWebDebuggingAccess.
     *
     * @param webDebuggingAccess is webDebuggingAccess boolean.
     */
    @Override
    public void setWebDebuggingAccess(boolean webDebuggingAccess) {
        WebView.setWebContentsDebuggingEnabled(webDebuggingAccess);
    }

    @Override
    public String pageDown(boolean bottom) {
        if (this.webView != null) {
            int webViewHeight = webView.getHeight();
            int ContentHeight = (int) (webView.getContentHeight() * webView.getScale() - webViewHeight);
            int halfScreenHeight = webViewHeight / WEBVIEW_PAGE_HALF;
            int currentOffsetY = webView.getScrollY();
            int currentOffsetX = webView.getScrollX();
            int finalY = bottom ? ContentHeight : Math.min(ContentHeight, currentOffsetY + halfScreenHeight);
            ValueAnimator animator = ValueAnimator.ofInt(currentOffsetY, finalY);
            animator.setDuration(WEBVIEW_DURATION);
            animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    int value = (int) animation.getAnimatedValue();
                    webView.scrollTo(currentOffsetX, value);
                }
            });
            animator.start();
            return SUCCESS_TAG;
        }
        return FAIL_TAG;
    }

    @Override
    public String postUrl(String url, byte[] postData) {
        if (webView != null) {
            this.webView.postUrl(url, postData);
            return SUCCESS_TAG;
        }
        return FAIL_TAG;
    }

    /**
     * Registers a JavaScript proxy object with the specified methods.
     *
     * @param objectName The name of the JavaScript object.
     * @param methodList An array of method names to be exposed in the JavaScript object.
     * @param asyncMethodList An array of asynchronous method names to be exposed in the JavaScript object.
     * @param permission Configure JSBridge's permission control through this string.
     */
    @Override
    public void registerJavaScriptProxy(
        String objectName, String[] methodList, String[] asyncMethodList, String permission) {
        ALog.i(LOG_TAG, "registerJavaScriptProxy objectName: " + objectName);
        if (!isJavaScriptEnabled) {
            jsProxyConfigList.add(new JsProxyConfig(objectName, methodList, asyncMethodList));
        }
        if (webView == null) {
            ALog.e(LOG_TAG, "registerJavaScriptProxy webView is null");
            return;
        }
        webView.getSettings().setJavaScriptEnabled(true);
        for (String method : methodList) {
            String jsResult = String.format("window.%s = window.%s || {}; window.%s.%s = function(...args) {" +
            "const paramsJson = JSON.stringify(args); " +
            "let ret = AceWebHandler.callSyncFunction('%s', '%s', paramsJson);" +
            "const obj = JSON.parse(ret);" +
            "return obj.value;" +
            "};", objectName, objectName, objectName, method, objectName, method);
            webView.evaluateJavascript(jsResult, null);
        }

        for (String asyncMethod : asyncMethodList) {
            String jsResult = String.format("window.%s = window.%s || {}; window.%s.%s = function(...args) {" +
            "const paramsJson = JSON.stringify(args); " +
            "AceWebHandler.callAsyncFunction('%s', '%s', paramsJson);" +
            "};",
            objectName, objectName, objectName, asyncMethod, objectName, asyncMethod);
            webView.evaluateJavascript(jsResult, null);
        }
    }

    /**
     * Deletes the JavaScript object registered with the given object name.
     *
     * @param objectName The name of the JavaScript object to be deleted.
     */
    @Override
    public void deleteJavaScriptRegister(String objectName) {
        ALog.i(LOG_TAG, "deleteJavaScriptRegister objectName: " + objectName);
        if (webView != null) {
            String jsResult = String.format("delete window.%s;", objectName);
            webView.evaluateJavascript(jsResult, null);
        }
        jsProxyConfigList.removeIf(config -> config.objectName.equals(objectName));
    }

    /**
     * Registers a custom scheme handler for the WebView.
     *
     * @param scheme The URL scheme to be handled (e.g., "myapp").
     * @return true if the scheme handler was successfully registered; false if the WebView is not initialized.
     */
    @Override
    public boolean setWebSchemeHandler(String scheme) {
        webSchemeHandlerList.add(scheme);
        return true;
    }

    /**
     * Clears all registered web scheme handlers from the handler list.
     * This method removes all elements from the internal list that manages
     * custom web scheme handlers, effectively resetting the handler state.
     */
    @Override
    public void clearWebSchemeHandler() {
        webSchemeHandlerList.clear();
    }

    /**
     * Retrieves the default user agent string for the web view.
     *
     * @return A {@link String} representing the default user agent.
     * This user agent is used to identify the application to web servers.
     */
    @Override
    public String getDefaultUserAgent() {
        return WebSettings.getDefaultUserAgent(context);
    }

    /**
     * Injects a JavaScript snippet into the WebView to detect touch/selection
     * events
     * (long press, selection change) and forward them to the Java-side JS bridge.
     * Handles SDK compatibility (evaluateJavascript vs loadUrl).
     */
    private void injectTextSelectionScript() {
        if (webView == null) {
            return;
        }

        final String selectionJS = buildSelectionScript();

        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.KITKAT) {
                webView.evaluateJavascript(selectionJS, null);
            } else {
                webView.loadUrl("javascript:" + selectionJS);
            }
        } catch (IllegalArgumentException | SecurityException | IllegalStateException e) {
            ALog.e(LOG_TAG, "inject selectionJS failed");
        } catch (RuntimeException e) {
            ALog.e(LOG_TAG, "inject selectionJS runtime error");
        }
    }

    /**
     * Builds JavaScript for detecting touch/selection events.
     *
     * @return JavaScript code string
     */
    private String buildSelectionScript() {
        return "(function() {" +
                "    var lp = false, timer = null;" +
                "    " +
                "    function getSelectedText() {" +
                "        try {" +
                "            var s = window.getSelection ? window.getSelection() : null;" +
                "            return s ? String(s) : '';" +
                "        } catch (e) {" +
                "            return '';" +
                "        }" +
                "    }" +
                "    " +
                "    function notifySelectionChanged(type) {" +
                "        var text = getSelectedText();" +
                "        try {" +
                "            if (window.AceWebSelectionHandler && " +
                "                window.AceWebSelectionHandler.onTextSelectionChanged) {" +
                "                window.AceWebSelectionHandler.onTextSelectionChanged(type, text);" +
                "            }" +
                "        } catch (e) {}" +
                "    }" +
                "    " +
                "    function startLongPressTimer() {" +
                "        lp = false;" +
                "        if (timer) {" +
                "            clearTimeout(timer);" +
                "        }" +
                "        timer = setTimeout(function() {" +
                "            lp = true;" +
                "            notifySelectionChanged('longPressSelect');" +
                "        }, 380);" +
                "    }" +
                "    " +
                "    function cancelLongPressTimer() {" +
                "        if (timer) {" +
                "            clearTimeout(timer);" +
                "            timer = null;" +
                "        }" +
                "    }" +
                "    " +
                "    document.addEventListener('touchstart', startLongPressTimer, true);" +
                "    document.addEventListener('touchmove', cancelLongPressTimer, true);" +
                "    document.addEventListener('touchend', cancelLongPressTimer, true);" +
                "    document.addEventListener('touchcancel', cancelLongPressTimer, true);" +
                "    document.addEventListener('selectionchange', function() {" +
                "        var type = lp ? 'selectionChangeAfterLongPress' : 'selectionChange';" +
                "        notifySelectionChanged(type);" +
                "    }, true);" +
                "})();";
    }

    /**
     * JavaScript interface exposed to the WebView. Methods must be annotated with
     *
     * @JavascriptInterface to be callable from injected JS.
     */
    private class TextSelectionJSInterface {
        /**
         * Called from injected JavaScript when a selection-related event occurs.
         *
         * @param eventType    one of "longPressSelect",
         *                     "selectionChangeAfterLongPress",
         *                     or "selectionChange"
         * @param selectedText the currently selected text (may be empty)
         */
        @android.webkit.JavascriptInterface
        public void onTextSelectionChanged(final String eventType, final String selectedText) {
            if (webView == null) {
                return;
            }
            webView.post(new Runnable() {
                @Override
                public void run() {
                    if (!enableHapticFeedbackSwitch) {
                        return;
                    }
                    boolean shouldVibrateType = "longPressSelect".equals(eventType) ||
                            "selectionChangeAfterLongPress".equals(eventType) ||
                            "selectionChange".equals(eventType);
                    if (!shouldVibrateType || !shouldTriggerSelectionHaptic(eventType, selectedText)) {
                        return;
                    }
                    // throttle continuous drag/selection haptics to DRAG_HAPTIC_THROTTLE_MS
                    long now = System.currentTimeMillis();
                    if (now - lastDragHapticTimeMs < DRAG_HAPTIC_THROTTLE_MS) {
                        return;
                    }
                    lastDragHapticTimeMs = now;
                    callVibrator();
                }
            });
        }
    }

    /**
     * Decide whether a selection event should trigger haptic feedback.
     * Records long-press and suppresses immediate
     * identical selectionChangeAfterLongPress events within a configured interval.
     *
     * @param eventType    event type as sent from injected JS
     * @param selectedText current selected text
     * @return true if haptic feedback should be triggered, false to suppress
     */
    private boolean shouldTriggerSelectionHaptic(String eventType, String selectedText) {
        long now = System.currentTimeMillis();
        if ("longPressSelect".equals(eventType)) {
            lastLongPressSelectionTimeMs = now;
            lastSelectionText = selectedText == null ? "" : selectedText;
            return false;
        }
        if ("selectionChangeAfterLongPress".equals(eventType) &&
                now - lastLongPressSelectionTimeMs < SELECTION_HAPTIC_DEDUP_INTERVAL_MS &&
                lastSelectionText != null && lastSelectionText.equals(selectedText == null ? "" : selectedText)) {
            return false;
        }
        lastSelectionText = selectedText == null ? "" : selectedText;
        return true;
    }

    /**
     * Initialize and invoke the platform vibrator through VibratorAosp.
     * Catches permission and runtime errors and logs them.
     */
    private void callVibrator() {
        try {
            if (vibratorAosp == null && context != null) {
                vibratorAosp = new VibratorAosp(context);
            }
            if (vibratorAosp != null) {
                vibratorAosp.vibrate("slide");
            }
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            ALog.e(LOG_TAG, "callVibrator failed");
        } catch (RuntimeException e) {
            ALog.e(LOG_TAG, "callVibrator runtime error");
        }
    }

    /**
     * Update the enabled haptic feedback flag.
     *
     * @param enable true to enable haptic feedback, false to disable
     */
    public synchronized void updateEnabledHapticFeedback(boolean enable) {
        if (enableHapticFeedbackSwitch != enable) {
            enableHapticFeedbackSwitch = enable;
            if (enable) {
                lastLongPressSelectionTimeMs = 0;
                lastDragHapticTimeMs = 0;
            }
        }
    }

    /**
     * Handle a bridge request to enable or disable haptic feedback.
     *
     * Expects params to contain the key "enableHapticFeedback" with a value
     * of "true"/"false" (case-insensitive) or "1"/"0".
     *
     * @param params the parameter map from the JS/C++ bridge
     * @return SUCCESS_TAG when the switch is updated, otherwise FAIL_TAG
     */
    @Override
    public String enableHapticFeedbackMethod(Map<String, String> params) {
        if (params == null || !params.containsKey("enableHapticFeedback")) {
            ALog.e(LOG_TAG, "enableHapticFeedback params missing");
            return FAIL_TAG;
        }
        String value = params.get("enableHapticFeedback");
        if (value == null) {
            ALog.e(LOG_TAG, "enableHapticFeedback value is null");
            return FAIL_TAG;
        }
        try {
            boolean enable = "1".equals(value) || "true".equalsIgnoreCase(value);
            updateEnabledHapticFeedback(enable);
            return SUCCESS_TAG;
        } catch (NullPointerException | IllegalArgumentException | SecurityException e) {
            ALog.e(LOG_TAG, "enableHapticFeedback failed");
            return FAIL_TAG;
        } catch (RuntimeException e) {
            ALog.e(LOG_TAG, "enableHapticFeedback unexpected runtime error");
            return FAIL_TAG;
        }
    }

    @Override
    public String overviewModeAccess(Map<String, String> params) {
        if (params == null || !params.containsKey(NTC_OVERVIEW_MODE_ACCESS) || webView == null) {
            ALog.e(LOG_TAG, "overviewModeAccess params error");
            return FAIL_TAG;
        }
        boolean access = true;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_OVERVIEW_MODE_ACCESS));
            access = accessNum == 1 ? true : false;
        } catch (NumberFormatException ignored) {
            ALog.e(LOG_TAG, "overviewModeAccess NumberFormatException");
            return FAIL_TAG;
        }
        webView.getSettings().setUseWideViewPort(access);
        webView.getSettings().setLoadWithOverviewMode(access);
        return SUCCESS_TAG;
    }

    @Override
    public String layoutMode(Map<String, String> params) {
        if (params == null || !params.containsKey(NTC_LAYOUT_MODE) || webView == null) {
            ALog.e(LOG_TAG, "layoutMode params error");
            return FAIL_TAG;
        }
        try {
            int mode = Integer.parseInt(params.get(NTC_LAYOUT_MODE));
            if (mode == 1) {
                isFitContentMode = true;
                if (isPageLoaded) {
                    updateContentHeight();
                }
            } else {
                isFitContentMode = false;
            }
        } catch (NumberFormatException ignored) {
            ALog.e(LOG_TAG, "layoutMode NumberFormatException");
            return FAIL_TAG;
        }
        return SUCCESS_TAG;
    }

    @Override
    public String darkMode(Map<String, String> params) {
        if (params == null || !params.containsKey(NTC_DARK_MODE)) {
            ALog.e(LOG_TAG, "darkMode params error");
            return FAIL_TAG;
        }
        try {
            darkModeValue = Integer.parseInt(params.get(NTC_DARK_MODE));
        } catch (NumberFormatException ignored) {
            ALog.e(LOG_TAG, "darkMode NumberFormatException");
            return FAIL_TAG;
        }
        return SUCCESS_TAG;
    }

    @Override
    public String forceDarkAccess(Map<String, String> params) {
        if (params == null || !params.containsKey(NTC_FORCE_DARK_ACCESS) || webView == null) {
            return FAIL_TAG;
        }
        boolean access = true;
        try {
            int accessNum = Integer.parseInt(params.get(NTC_FORCE_DARK_ACCESS));
            access = accessNum == 1 ? true : false;
        } catch (NumberFormatException ignored) {
            ALog.e(LOG_TAG, "forceDarkAccess NumberFormatException");
            return FAIL_TAG;
        }
        WebSettings settings = webView.getSettings();
        if (Build.VERSION.SDK_INT >= API_33) {
            return setForceDarkModeForApi33(settings, access);
        } else if (Build.VERSION.SDK_INT >= API_29) {
            return setForceDarkModeForApi29(settings, access);
        } else {
            return SUCCESS_TAG;
        }
    }

    private String setForceDarkModeForApi33(WebSettings settings, boolean access) {
        try {
            Method method = settings.getClass().getMethod("setAlgorithmicDarkeningAllowed", boolean.class);
            method.invoke(settings, false);
            if (darkModeValue == 0 || darkModeValue == FORCE_DARK_AUTO) {
                return SUCCESS_TAG;
            }
            method.invoke(settings, access);
            return SUCCESS_TAG;
        } catch (NoSuchMethodException | InvocationTargetException | IllegalAccessException e) {
            ALog.e(LOG_TAG, "setForceDarkModeForApi33 failed");
            return FAIL_TAG;
        }
    }

    private String setForceDarkModeForApi29(WebSettings settings, boolean access) {
        try {
            Field forceDarkOnField = WebSettings.class.getField("FORCE_DARK_ON");
            Field forceDarkOffField = WebSettings.class.getField("FORCE_DARK_OFF");
            Method setForceDarkMethod = WebSettings.class.getMethod("setForceDark", int.class);
            setForceDarkMethod.invoke(settings, (int) forceDarkOffField.getInt(null));
            if (darkModeValue == 0 || darkModeValue == FORCE_DARK_AUTO) {
                return SUCCESS_TAG;
            }
            int forceDarkValue = access ? (int) forceDarkOnField.getInt(null) : (int) forceDarkOffField.getInt(null);
            setForceDarkMethod.invoke(settings, forceDarkValue);
            return SUCCESS_TAG;
        } catch (NoSuchMethodException | InvocationTargetException | IllegalAccessException | NoSuchFieldException e) {
            ALog.e(LOG_TAG, "setForceDarkModeForApi29 failed");
            return FAIL_TAG;
        }
    }

    @Override
    public String defaultFontSize(Map<String, String> params) {
        if (params == null || !params.containsKey(NTC_DEFAULT_FONT_SIZE) || webView == null) {
            ALog.e(LOG_TAG, "defaultFontSize params error");
            return FAIL_TAG;
        }
        int fontSize = 0;
        try {
            fontSize = Integer.parseInt(params.get(NTC_DEFAULT_FONT_SIZE));
        } catch (NumberFormatException ignored) {
            ALog.e(LOG_TAG, "defaultFontSize NumberFormatException");
            return FAIL_TAG;
        }
        webView.getSettings().setDefaultFontSize(fontSize);
        return SUCCESS_TAG;
    }

    private void updateContentHeight() {
        if (webView == null) {
            return;
        }
        webView.setVerticalScrollBarEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        final String script = "(function() {" +
            "var body = document.body || {};" +
            "var documentElement = document.documentElement || {};" +
            "var contentHeight = Math.max(" +
            "body.scrollHeight || 0," +
            "body.offsetHeight || 0," +
            "body.clientHeight || 0," +
            "documentElement.scrollHeight || 0," +
            "documentElement.offsetHeight || 0," +
            "documentElement.clientHeight || 0" +
            ");" +
            "if (body.style) { body.style.overflow = 'hidden'; }" +
            "if (documentElement.style) { documentElement.style.overflow = 'hidden'; }" +
            "return contentHeight;" +
            "})();";
        webView.evaluateJavascript(script, value -> {
            if (value == null || "null".equals(value)) {
                return;
            }
            try {
                float contentHeight = Float.parseFloat(value);
                int scaledContentHeight = Math.round(contentHeight * webView.getScale());
                AceWeb.this.fireContentHeightChanged(scaledContentHeight);
            } catch (NumberFormatException ignored) {
                ALog.e(LOG_TAG, "updateContentHeight parse js height failed");
            }
        });
    }

    /**
     * Allows or disallows the WebView to open new windows automatically.
     *
     * @param params A map containing the "allowWindowOpenMethod" key with a value of "1" to allow or "0" to disallow.
     * @return SUCCESS_TAG if the operation was successful, otherwise FAIL_TAG.
     */
    public String allowWindowOpenMethod(Map<String, String> params) {
        if (params == null || !params.containsKey("allowWindowOpenMethod") || webView == null) {
            return FAIL_TAG;
        }
        boolean access = true;
        try {
            int accessNum = Integer.parseInt(params.get("allowWindowOpenMethod"));
            access = accessNum == 1;
        } catch (NumberFormatException ignored) {
            ALog.e(LOG_TAG, "allowWindowOpenMethod NumberFormatException");
            return FAIL_TAG;
        }
        isAllowWindowOpenMethod = access;
        webView.getSettings().setJavaScriptCanOpenWindowsAutomatically(access);
        return SUCCESS_TAG;
    }

    /**
     * Enables or disables multi-window access for the WebView.
     *
     * @param params A map containing the "multiWindowAccess" key with a value of "1" to enable or "0" to disable.
     * @return SUCCESS_TAG if the operation was successful, otherwise FAIL_TAG.
     */
    public String multiWindowAccess(Map<String, String> params) {
        if (params == null || !params.containsKey("multiWindowAccess") || webView == null) {
            return FAIL_TAG;
        }
        boolean access = false;
        try {
            int accessNum = Integer.parseInt(params.get("multiWindowAccess"));
            access = accessNum == 1;
        } catch (NumberFormatException ignored) {
            ALog.e(LOG_TAG, "multiWindowAccess NumberFormatException");
            return FAIL_TAG;
        }
        isMultiWindowAccessEnabled = access;
        webView.getSettings().setSupportMultipleWindows(access);
        return SUCCESS_TAG;
    }

    /**
     * Injects a JavaScript snippet into the WebView to intercept popup window
     * requests (window.open / target=_blank) and forward them to the Java-side
     * JS bridge via AceWebPopupHandler.
     */
    private void injectPopupHookScript() {
        if (webView == null) {
            return;
        }

        final String popupHookJS = buildPopupHookScript();

        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.KITKAT) {
                webView.evaluateJavascript(popupHookJS, null);
            } else {
                webView.loadUrl("javascript:" + popupHookJS);
            }
        } catch (IllegalArgumentException | SecurityException | IllegalStateException e) {
            ALog.e(LOG_TAG, "inject popupHookJS failed");
        } catch (RuntimeException e) {
            ALog.e(LOG_TAG, "inject popupHookJS runtime error");
        }
    }

    /**
     * Builds JavaScript for intercepting popup window requests (window.open / target=_blank).
     *
     * @return JavaScript code string for popup hook
     */
    private String buildPopupHookScript() {
        return "(function() {" +
                "    if (!window.__acePopupHookInstalled) {" +
                "        window.__acePopupHookInstalled = true;" +
                "        var nativeOpen = window.open;" +
                "        var notifyPopupTarget = function(url) {" +
                "            try {" +
                "                var resolvedUrl = url ? new URL(url, document.baseURI).toString() : '';" +
                "                if (window.AceWebPopupHandler && window.AceWebPopupHandler.onPopupRequested) {" +
                "                    window.AceWebPopupHandler.onPopupRequested(resolvedUrl);" +
                "                }" +
                "            } catch (e) {" +
                "                try {" +
                "                    if (window.AceWebPopupHandler && window.AceWebPopupHandler.onPopupRequested) {" +
                "                        window.AceWebPopupHandler.onPopupRequested(url ? String(url) : '');" +
                "                    }" +
                "                } catch (ignore) {}" +
                "            }" +
                "        };" +
                "        window.open = function(url, name, specs, replace) {" +
                "            notifyPopupTarget(url);" +
                "            if (!nativeOpen) {" +
                "                return null;" +
                "            }" +
                "            return nativeOpen.call(window, url, name, specs, replace);" +
                "        };" +
                "        document.addEventListener('click', function(event) {" +
                "            var node = event.target;" +
                "            while (node) {" +
                "                if (node.tagName &&" +
                "                    node.tagName.toLowerCase() === 'a' &&" +
                "                    node.target === '_blank') {" +
                "                    notifyPopupTarget(node.href);" +
                "                    break;" +
                "                }" +
                "                node = node.parentElement;" +
                "            }" +
                "        }, true);" +
                "    }" +
                "})();";
    }

    private synchronized void cachePopupTargetUrl(String targetUrl) {
        if (targetUrl == null || targetUrl.isEmpty() || !isMultiWindowAccessEnabled) {
            return;
        }
        pendingPopupTargetUrls.offer(targetUrl);
    }

    private synchronized String pollPendingPopupTargetUrl() {
        String targetUrl = pendingPopupTargetUrls.poll();
        return targetUrl == null ? "" : targetUrl;
    }

    private class PopupWindowJSInterface {
        /**
         * Receives the popup target URL captured by injected JavaScript.
         *
         * @param targetUrl popup target URL requested by window.open or target=_blank.
         */
        @android.webkit.JavascriptInterface
        public void onPopupRequested(final String targetUrl) {
            if (webView == null) {
                return;
            }
            webView.post(new Runnable() {
                @Override
                public void run() {
                    cachePopupTargetUrl(targetUrl == null ? "" : targetUrl);
                }
            });
        }
    }
}
