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

package ohos.stage.ability.adapter;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.LocaleList;
import android.os.Looper;
import android.os.Process;
import android.os.Trace;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.FileNotFoundException;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ForkJoinTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.List;
import java.util.Locale;

import ohos.ace.adapter.AcePlatformCapability;
import ohos.ace.adapter.AceEnv;
import ohos.ace.adapter.ALog;
import ohos.ace.adapter.AppModeConfig;
import ohos.ace.adapter.ILogger;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * This class is responsible for communicating with the stage application delegate jni.
 *
 * @since 1
 */
public class StageApplicationDelegate {
    private static final String LOG_TAG = "StageApplicationDelegate";

    private static final String ASSETS_SUB_PATH = "arkui-x";

    private static final String TEMP_DIR = "/temp";

    private static final String FILES_DIR = "/files";

    private static final String PREFERENCE_DIR = "/preference";

    private static final String DATABASE_DIR = "/database";

    private static final String RESOURCES_DIR = "resources";

    private static final String SYSTEMRES_DIR = "systemres";

    private static final String SHARED_PREFERENCES_NAME = "assets_path";

    private static final String ASSETS_PATH_KEY = "assets_path_key";

    private static final String APP_VERSION_CODE = "versionCode";

    private static final String STUB_VERSION_CODE = "stubVersionCode";

    private static final String WANT_PARAMS = "params";

    private static final String ARKUIX_LIBS = "/arkui-x/libs/";

    private static final String ARKUIX_LIB_NAME = "/libarkui_android.so";

    private static final String ARCH_ARM64 = "arm64-v8a";

    private static final String ARCH_ARM = "armeabi-v7a";

    private static final String ARCH_X86 = "x86_64";

    private static final String CACERT_FILE = "/cacert.ca";

    private static final String ARKUIX_JSON = "arkui-x.json";

    private static final int MAX_SANDBOX_SEARCH_DIRECTORIES = 32;

    private static final String LANGUAGE_SHARE_PREFERENCE = "language_prefs";

    private static final String KEY_LANGUAGE = "app_language";

    private static final String LOAD_MODULE_PATH_REGEX = "^\\./ets/([^/]+/)*[^/]+$";

    private static final String ACCESSIBILITY_HIGH_TEXT_CONTRAST_ENABLED = "high_text_contrast_enabled";

    private static final int ERR_INVALID_PARAMETERS = -1;

    private static final int ERR_OK = 0;

    private static final int DEFAULT_VERSION_CODE = -1;

    private static final int LOG_MIN = 0;

    private static final int LOG_MAX = 4;

    private static final int COUNT_ONE = 1;

    private static final int COUNT_ZERO = 0;

    private static final int ASSET_COPY_BUFFER_SIZE = 64 * 1024;

    private static final int STARTUP_COPY_WORKERS = 2;

    private static final long STARTUP_COPY_IDLE_SECONDS = 1L;

    private static final String TEMP_FILE_PREFIX = "arkuix_";

    private static final String TEMP_FILE_SUFFIX = ".tmp";

    private static final long STALE_TEMP_FILE_MILLIS = 10 * 60 * 1000L;

    private static boolean isInitialized = false;

    private static boolean isCopyNativeLibs = false;

    private static volatile boolean isCopyResources = false;

    private static ThreadPoolExecutor startupCopyExecutor;

    private Application stageApplication = null;

    private volatile Activity topActivity = null;

    private AcePlatformCapability platformCapability = null;

    private AtomicInteger activityCount = new AtomicInteger(0);

    private boolean isBackground = false;

    private String assetsModulePath = "";

    // In-process cache of the forced assets scan in getAssetsPath(true); assets never
    // change within one process, so repeated forced scans in a single startup are redundant.
    private String cachedAssetsScanPath = null;

    private boolean shouldLoadUI = true;

    private float lastFontScale = 1.0f;

    private ContentObserver fontScaleObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(boolean selfChange) {
            if (stageApplication == null) {
                ALog.e(LOG_TAG, "stageApplication is null");
                return;
            }
            float fontScale = Settings.System.getFloat(stageApplication.getContentResolver(),
                    Settings.System.FONT_SCALE, 1.0f);
            if (Float.compare(fontScale, lastFontScale) == 0) {
                return;
            }
            lastFontScale = fontScale;
            Configuration config = stageApplication.getResources().getConfiguration();
            config.fontScale = fontScale;
            onConfigurationChanged(config);
        }
    };

    private ContentObserver highTextContrastObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(boolean selfChange) {
            onHighContrastChanged();
        }
    };

    /**
     * Constructor.
     */
    public StageApplicationDelegate() {
        ALog.i(LOG_TAG, "Constructor called.");
    }

    /**
     * Dynamic load sandbox lib
     *
     * @return true:load libray success,else false
     */
    public boolean loadLibraryFromAppData() {
        try {
            String str = stageApplication.getApplicationContext().getApplicationInfo().nativeLibraryDir;
            String architecture = str.substring(str.lastIndexOf('/') + 1);
            if ("arm64".equals(architecture)) {
                architecture = ARCH_ARM64;
            } else if ("arm".equals(architecture)) {
                architecture = ARCH_ARM;
            } else {
                architecture = ARCH_X86;
            }
            ALog.i(LOG_TAG, "Current system CPU architecture : " + architecture);
            String path = stageApplication.getApplicationContext().getFilesDir().getPath() + ARKUIX_LIBS
                            + architecture + ARKUIX_LIB_NAME;
            ALog.i(LOG_TAG, "Dynamically loading path : " + path);
            System.load(path);
            return true;
        } catch (UnsatisfiedLinkError error) {
            ALog.e(LOG_TAG, "System.load failed " + error.getMessage());
            return false;
        }
    }

    /**
     * Initialize stage application.
     *
     * @param application the stage application.
     */
    public void initApplication(Application application) {
        ALog.i(LOG_TAG, "init application.");
        if (isInitialized) {
            if (!isCopyResources) {
                ALog.i(LOG_TAG, "The application is initialized, but copy resource failed.");
                stageApplication = application;
                copyAllModuleResources();
            }
            return;
        }
        isInitialized = true;
        stageApplication = application;
        // Resolve the engine before accessing AceEnv. Its constructor loads the packaged library.
        boolean isDynamic = isDynamicUpdateLibs();
        if (isDynamic) {
            if (!loadLibraryFromAppData()) {
                AceEnv.getInstance().isLibraryLoaded();
            }
        } else {
            if (!AceEnv.getInstance().isLibraryLoaded()) {
                loadLibraryFromAppData();
            }
        }
        Trace.beginSection("initApplication");
        AppModeConfig.initAppMode();

        if (ALog.getLogger() != null) {
            nativeSetLogger(ALog.getLogger());
            nativeSetLogLevel(ALog.getLoggerLevel());
        }

        attachStageApplication();

        Context context = stageApplication.getApplicationContext();
        setPidAndUid(Process.myPid(), getUid(context));

        Trace.beginSection("prepareAssets");
        setIsDynamicLoadLibs(isDynamic);
        String apkPath = context.getPackageCodePath();
        setHapPath(apkPath);
        setNativeAssetManager(stageApplication.getAssets());

        nativeSetAppLibDir(context.getApplicationInfo().nativeLibraryDir);

        // Join and publish the stub on this thread before launchApplication creates the runtime.
        try (StartupCopy stub = startStubAnExtraction(context)) {
            createStagePath();

            try {
                if (stageApplication.getAssets().list(ASSETS_SUB_PATH).length != 0) {
                    copyAllModuleResources();
                    setAssetsFileRelativePath(assetsModulePath);
                }
            } catch (Exception e) {
                ALog.e(LOG_TAG, "get Assets path failed, error: " + e.getMessage());
            }
        }
        // The asset manager and module paths are ready. Start the default process preload
        // before launchApplication without changing dynamic library selection.
        setPackageName();
        setResourcesFilePrefixPath(stageApplication.getApplicationContext().getFilesDir().getPath() +
                                    "/" + ASSETS_SUB_PATH);
        setLocaleInfo();
        Trace.endSection();

        launchApplication();
        initConfiguration();
        File file = stageApplication.getExternalFilesDir((String) null);
        if (file != null) {
            createCacertFile(file.getAbsolutePath());
        }

        initActivity();
        initPlatformCapability(context);
        stageApplication.getContentResolver().registerContentObserver(
                Settings.System.getUriFor(Settings.System.FONT_SCALE), true,
                fontScaleObserver);
        stageApplication.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(ACCESSIBILITY_HIGH_TEXT_CONTRAST_ENABLED), true, highTextContrastObserver);
        onHighContrastChanged();
        Trace.endSection();
    }

    private void initActivity() {
        stageApplication.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
            }

            @Override
            public void onActivityStarted(Activity activity) {
                activityCount.getAndIncrement();
                if (activityCount.get() == COUNT_ONE && isBackground) {
                    isBackground = false;
                    nativeDispatchApplicationOnForeground();
                }
            }

            @Override
            public void onActivityResumed(Activity activity) {
                topActivity = activity;
                onHighContrastChanged();
            }

            @Override
            public void onActivityPaused(Activity activity) {
            }

            @Override
            public void onActivityStopped(Activity activity) {
                activityCount.getAndDecrement();
                if (activityCount.get() <= COUNT_ZERO && !isBackground) {
                    isBackground = true;
                    nativeDispatchApplicationOnBackground();
                }
                if (topActivity == activity) {
                    topActivity = null;
                }
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
            }
        });
    }

    private int getUid(Context context) {
        int uid = 0;
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) {
                ALog.e(LOG_TAG, "get uid when package manager is null");
                return uid;
            }
            ApplicationInfo applicationInfo = pm.getApplicationInfo(
                    stageApplication.getPackageName(), PackageManager.GET_META_DATA);
            uid = applicationInfo.uid;
        } catch (PackageManager.NameNotFoundException e) {
            ALog.e(LOG_TAG, "get uid failed, error: " + e.getMessage());
        }
        return uid;
    }

    private String getAssetsPath(boolean isNewVersion) {
        if (stageApplication == null) {
            ALog.e(LOG_TAG, "stageApplication is null");
            return "";
        }

        if (isNewVersion && cachedAssetsScanPath != null) {
            return cachedAssetsScanPath;
        }

        SharedPreferences sharedPreferences =
                stageApplication.getSharedPreferences(SHARED_PREFERENCES_NAME, Context.MODE_PRIVATE);
        if (sharedPreferences == null) {
            ALog.e(LOG_TAG, "sharedPreferences is null");
            return "";
        }

        String path = sharedPreferences.getString(ASSETS_PATH_KEY, "");
        if (!path.isEmpty() && !isNewVersion) {
            return path;
        }

        SharedPreferences.Editor edit = sharedPreferences.edit();
        if (edit == null) {
            ALog.e(LOG_TAG, "edit is null");
            return "";
        }

        Trace.beginSection("traverseAssets");
        String assetsPath;
        try {
            assetsPath = routerTraverseAssets(ASSETS_SUB_PATH);
        } finally {
            Trace.endSection();
        }
        edit.putString(ASSETS_PATH_KEY, assetsPath);
        edit.commit();
        cachedAssetsScanPath = assetsPath;

        return assetsPath;
    }

    /**
     * Read the relative paths of all files in the assets folder of the android platform
     *
     * @param path the path under the assets folder
     * @return result of method return
     */
    public String routerTraverseAssets(String path) {
        List<String> assetsList = new ArrayList<String>();
        traverseAssets(assetsList, path);
        return assetsList.isEmpty() ? "" : String.join(";", assetsList) + ";";
    }

    /**
     * Read the relative paths of all files in the assets folder of the android platform
     *
     * @param assetsList accepts the files in the assets folder
     * @param path       the path under the assets folder
     */
    private void traverseAssets(List<String> assetsList, String path) {
        AssetManager assetManager = stageApplication.getAssets();
        try {
            String[] list = assetManager.list(path);
            if (list == null || list.length <= 0) {
                return;
            }
            // The file detection (contains(".")) and resources/systemres pruning rules
            // below must stay in sync with findArkuiXJsonPath: it walks the tree with
            // the same order and pruning, so a rule change here needs the same change there.
            for (int i = 0; i < list.length; i++) {
                if (list[i].contains(".")) {
                    // File entry: record it; a file has no children, so do not call
                    // AssetManager.list() on it (one wasted JNI scan per file otherwise).
                    assetsList.add(path + "/" + list[i]);
                    continue;
                }
                String subPath;
                if ("".equals(path)) {
                    subPath = list[i];
                } else if (RESOURCES_DIR.equals(list[i]) || SYSTEMRES_DIR.equals(list[i])) {
                    continue;
                } else {
                    subPath = path + "/" + list[i];
                }
                traverseAssets(assetsList, subPath);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void makeNewDir(String path) {
        File dir = new File(path);
        if (!dir.exists()) {
            dir.mkdirs();
        }
    }

    private void createStagePath() {
        String filesDir = stageApplication.getApplicationContext().getFilesDir().getPath();
        String[] fileDirNames = {TEMP_DIR, FILES_DIR, PREFERENCE_DIR, DATABASE_DIR, "/" + ASSETS_SUB_PATH};
        for (int i = 0; i < fileDirNames.length; i++) {
            makeNewDir(filesDir + fileDirNames[i]);
        }
        setFileDir(filesDir);
        String cacheDir = stageApplication.getApplicationContext().getCacheDir().getPath();
        setCacheDir(cacheDir);
    }

    /**
     * copy the resources from all modules
     */
    private void copyAllModuleResources() {
        // Guard clauses - early return for error conditions
        if (stageApplication == null) {
            ALog.e(LOG_TAG, "stageApplication is null");
            return;
        }

        int versionCode = getAppVersionCode();
        if (versionCode == DEFAULT_VERSION_CODE) {
            ALog.e(LOG_TAG, "Getting app version code failed");
            return;
        }

        SharedPreferences sharedPreferences = getSharedPreferences();
        if (sharedPreferences == null) {
            ALog.e(LOG_TAG, "sharedPreferences is null");
            return;
        }

        // Check if resources need to be copied
        if (shouldSkipResourceCopy(sharedPreferences, versionCode)) {
            return;
        }

        // Perform the actual copy
        doResourceCopy(versionCode, sharedPreferences);
    }

    /**
     * Check if resource copy can be skipped.
     *
     * @param sharedPreferences the shared preferences
     * @param currentVersionCode the current app version code
     * @return true if skip copy, false otherwise
     */
    private boolean shouldSkipResourceCopy(SharedPreferences sharedPreferences, int currentVersionCode) {
        int oldVersionCode = sharedPreferences.getInt(APP_VERSION_CODE, DEFAULT_VERSION_CODE);
        boolean isDebug = isApkInDebug(stageApplication);
        ALog.setApkInDebug(isDebug);
        ALog.i(LOG_TAG, "Version check - old: " + oldVersionCode + ", current: " + currentVersionCode
                + ", debug: " + isDebug);

        if (!isDebug && oldVersionCode >= currentVersionCode) {
            assetsModulePath = getAssetsPath(false);
            ALog.i(LOG_TAG, "Resources already copied, skipping");
            return true;
        }
        return false;
    }

    /**
     * Perform the actual resource copy operation.
     *
     * @param versionCode the current version code
     * @param sharedPreferences the shared preferences
     */
    private void doResourceCopy(int versionCode, SharedPreferences sharedPreferences) {
        isCopyResources = true;
        isCopyNativeLibs = true;
        assetsModulePath = getAssetsPath(true);

        ALog.i(LOG_TAG, "Start copying resources");
        List<String> moduleResources = collectModuleResources();
        if (moduleResources.isEmpty()) {
            ALog.e(LOG_TAG, "No module resources found, abort copy");
            isCopyResources = false;
            return;
        }
        copyModuleResources(moduleResources);
        removeStaleTempFiles(stageApplication.getApplicationContext().getFilesDir());
        saveVersionCode(sharedPreferences, versionCode);
    }

    /**
     * Collect all module resources from assets.
     *
     * @return list of resource paths to copy
     */
    private List<String> collectModuleResources() {
        List<String> moduleResources = new ArrayList<>();
        AssetManager assets = stageApplication.getAssets();
        try {
            String[] list = assets.list(ASSETS_SUB_PATH);
            for (String name : list) {
                if ("systemres".equals(name)) {
                    moduleResources.add(name);
                } else if ("stub".equals(name)) {
                    // The startup stub is extracted separately for ArkVM.
                    // Module resource copying must skip that directory.
                    continue;
                } else {
                    moduleResources.add(name + "/resources");
                    moduleResources.add(name + "/resources.index");
                }
            }
        } catch (IOException e) {
            ALog.e(LOG_TAG, "Failed to list assets: " + e.getMessage());
            isCopyResources = false;
        }

        if (moduleResources.isEmpty()) {
            ALog.e(LOG_TAG, "No module resources found");
        }
        return moduleResources;
    }

    /**
     * Copy module resources from assets to file system.
     *
     * @param moduleResources list of resource paths to copy
     */
    private void copyModuleResources(List<String> moduleResources) {
        String destDir = stageApplication.getApplicationContext().getFilesDir().getPath()
                + "/" + ASSETS_SUB_PATH;
        byte[] buffer = new byte[ASSET_COPY_BUFFER_SIZE];
        for (String resourceName : moduleResources) {
            copyFilesFromAssets(ASSETS_SUB_PATH + "/" + resourceName, destDir + "/" + resourceName, buffer);
        }
    }

    /**
     * Save the version code after successful resource copy.
     *
     * @param sharedPreferences the shared preferences
     * @param versionCode the version code to save
     */
    private void saveVersionCode(SharedPreferences sharedPreferences, int versionCode) {
        if (isCopyResources) {
            ALog.i(LOG_TAG, "Resources copied successfully, saving version code");
            SharedPreferences.Editor editor = sharedPreferences.edit();
            if (editor == null) {
                ALog.e(LOG_TAG, "editor is null");
                return;
            }
            editor.putInt(APP_VERSION_CODE, versionCode);
            editor.commit();
        }
    }

    /**
     * Get the shared preferences instance.
     *
     * @return the shared preferences, or null if failed
     */
    private SharedPreferences getSharedPreferences() {
        return stageApplication.getSharedPreferences(SHARED_PREFERENCES_NAME, Context.MODE_PRIVATE);
    }

    /**
     * copy the file to the destination path
     *
     * @param assetsPath the path in the assets directory
     * @param savePath   the destination path for the copy
     * @param buffer     the buffer shared by this resource copy pass
     */
    private void copyFilesFromAssets(String assetsPath, String savePath, byte[] buffer) {
        copyFilesFromAssets(null, assetsPath, savePath, buffer);
    }

    private void copyFilesFromAssets(AssetManager assets, String assetsPath, String savePath, byte[] buffer) {
        String[] fileNames;
        try {
            AssetManager source = assets == null ? stageApplication.getAssets() : assets;
            fileNames = source.list(assetsPath);
        } catch (FileNotFoundException e) {
            // An absent source does not block recording the version code.
            ALog.w(LOG_TAG, "asset path not found, skip: " + e.getMessage());
            return;
        } catch (IOException e) {
            logAssetCopyFailure(e);
            return;
        }
        File file = new File(savePath);
        if (fileNames.length == 0) {
            copyAssetFile(assets, assetsPath, file, buffer);
            return;
        }
        boolean created = !file.exists() && file.mkdirs();
        if (created && (ASSETS_SUB_PATH + "/" + SYSTEMRES_DIR).equals(assetsPath)
                && copyFreshSystemResources(assetsPath, file, fileNames, buffer)) {
            return;
        }
        copyAssetChildren(assets, assetsPath, file, fileNames, buffer);
    }

    private void copyAssetFile(AssetManager assets, String assetsPath, File file, byte[] buffer) {
        InputStream input;
        try {
            AssetManager source = assets == null ? stageApplication.getAssets() : assets;
            input = source.open(assetsPath);
        } catch (FileNotFoundException e) {
            ALog.w(LOG_TAG, "asset file not found, skip: " + e.getMessage());
            return;
        } catch (IOException e) {
            logAssetCopyFailure(e);
            return;
        }
        FileOutputStream output = null;
        File tempFile = null;
        try {
            tempFile = createTempFile(file);
            output = new FileOutputStream(tempFile);
            int byteCount;
            while ((byteCount = input.read(buffer)) != -1) {
                output.write(buffer, 0, byteCount);
            }
            output.flush();
            output.close();
            output = null;
            replaceFile(tempFile, file);
            tempFile = null;
        } catch (IOException e) {
            logAssetCopyFailure(e);
        } finally {
            closeStreamQuietly(input, "InputStream");
            closeStreamQuietly(output, "FileOutputStream");
            deleteFileQuietly(tempFile);
        }
    }

    private static void logAssetCopyFailure(IOException error) {
        ALog.e(LOG_TAG, "read or write data err: " + error.getMessage());
        isCopyResources = false;
    }

    private void copyAssetChildren(AssetManager assets, String path, File dest, String[] children, byte[] buffer) {
        for (String name : children) {
            copyFilesFromAssets(assets, path + "/" + name, new File(dest, name).getPath(), buffer);
        }
    }

    private static synchronized ThreadPoolExecutor getStartupCopyExecutor() {
        if (startupCopyExecutor == null) {
            // Only stub.an and system resources can overlap. Do not queue work that startup must join.
            startupCopyExecutor = new ThreadPoolExecutor(0, STARTUP_COPY_WORKERS, STARTUP_COPY_IDLE_SECONDS,
                    TimeUnit.SECONDS, new SynchronousQueue<>(), new ThreadPoolExecutor.AbortPolicy());
        }
        return startupCopyExecutor;
    }

    private static void executeStartupCopy(Runnable task) {
        try {
            getStartupCopyExecutor().execute(task);
        } catch (RejectedExecutionException | SecurityException | OutOfMemoryError e) {
            // No worker accepted the copy. Complete it on the caller before publishing its result.
            task.run();
        }
    }

    // On first install, the resource tree and the ICU/font files have independent destinations.
    // Only parallelize newly created directories, so upgrades and existing filesystem aliases
    // retain their original traversal order.
    private boolean copyFreshSystemResources(String path, File dest, String[] children, byte[] buffer) {
        // A custom logger can call back into the host on file errors. Keep it on the caller.
        if (ALog.getLogger() != null || !Arrays.asList(children).contains(RESOURCES_DIR)) {
            return false;
        }
        String resPath = path + "/" + RESOURCES_DIR;
        // A host may synchronize getAssets() while initializing its Application.
        // Obtain the manager on the caller to avoid calling back into that host on the worker.
        AssetManager assets = stageApplication.getAssets();
        if (Thread.holdsLock(assets)) {
            return false;
        }
        String[] entries;
        try {
            entries = assets.list(resPath);
        } catch (IOException e) {
            return false;
        }
        File resDir = new File(dest, RESOURCES_DIR);
        if (entries == null || entries.length == 0 || !resDir.mkdir()) {
            return false;
        }
        Runnable copyResources;
        StartupCopy completion;
        try {
            byte[] resourceBuffer = new byte[ASSET_COPY_BUFFER_SIZE];
            ForkJoinTask<?> resources = ForkJoinTask.adapt(
                    () -> copyAssetChildren(assets, resPath, resDir, entries, resourceBuffer));
            completion = resources::join;
            copyResources = resources::quietlyInvoke;
        } catch (OutOfMemoryError e) {
            return false;
        }
        executeStartupCopy(copyResources);
        // Close joins the worker even if the caller fails. A second exception is suppressed on the first.
        try (StartupCopy pending = completion) {
            for (String name : children) {
                if (!RESOURCES_DIR.equals(name)) {
                    copyFilesFromAssets(path + "/" + name, new File(dest, name).getPath(), buffer);
                }
            }
        } catch (RuntimeException | Error e) {
            isCopyResources = false;
            throw e;
        }
        return true;
    }

    private static File createTempFile(File file) {
        File parent = file.getAbsoluteFile().getParentFile();
        return new File(parent, TEMP_FILE_PREFIX + Process.myPid() + TEMP_FILE_SUFFIX);
    }

    private static void replaceFile(File tempFile, File file) throws IOException {
        if (!tempFile.renameTo(file)) {
            throw new IOException("rename temp file failed: " + file.getPath());
        }
    }

    private static void deleteFileQuietly(File file) {
        if (file == null) {
            return;
        }
        if (file.exists() && !file.delete()) {
            ALog.e(LOG_TAG, "delete temp file failed: " + file.getPath());
        }
    }

    private static void removeStaleTempFiles(File filesDir) {
        long now = System.currentTimeMillis();
        removeStaleTempFiles(new File(filesDir, ASSETS_SUB_PATH), now);
        removeStaleTempFiles(new File(filesDir.getPath() + "/stub"), now);
    }

    private static void removeStaleTempFiles(File dir, long now) {
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (file.isDirectory()) {
                removeStaleTempFiles(file, now);
            } else if (isStaleTempFile(file, now)) {
                deleteFileQuietly(file);
            }
        }
    }

    private static boolean isStaleTempFile(File file, long now) {
        int pid = getTempFilePid(file.getName());
        if (pid < 0 || pid == Process.myPid()) {
            return false;
        }
        return file.lastModified() + STALE_TEMP_FILE_MILLIS <= now;
    }

    private static int getTempFilePid(String name) {
        if (!name.endsWith(TEMP_FILE_SUFFIX)) {
            return -1;
        }
        int end = name.length() - TEMP_FILE_SUFFIX.length();
        int start = end;
        while (start > 0 && Character.isDigit(name.charAt(start - 1))) {
            start--;
        }
        if (start == end) {
            return -1;
        }
        boolean isResourceTemp = name.startsWith(TEMP_FILE_PREFIX) && start == TEMP_FILE_PREFIX.length();
        boolean isModuleTemp = name.charAt(0) == '.' && start > 1 && name.charAt(start - 1) == '.';
        if (!isResourceTemp && !isModuleTemp) {
            return -1;
        }
        try {
            return Integer.parseInt(name.substring(start, end));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void closeStreamQuietly(Closeable stream, String name) {
        if (stream == null) {
            return;
        }
        try {
            stream.close();
        } catch (IOException e) {
            ALog.e(LOG_TAG, name + " close err: " + e.getMessage());
        }
    }

    private void initConfiguration() {
        ALog.i(LOG_TAG, "StageApplication initConfiguration called");
        float fontScale = Settings.System.getFloat(stageApplication.getContentResolver(), Settings.System.FONT_SCALE,
            1.0f);
        lastFontScale = fontScale;
        Configuration cfg = stageApplication.getResources().getConfiguration();
        cfg.fontScale = fontScale;
        double diagonalSize = getDeviceTypeByPhysicalSize();
        JSONObject json = StageConfiguration.convertConfiguration(cfg, diagonalSize);
        nativeInitConfiguration(json.toString());
    }

    private void initPlatformCapability(Context context) {
        platformCapability = new AcePlatformCapability(context);
    }

    private double getDeviceTypeByPhysicalSize() {
        // Find the current window manager, if none is found we default to the current device as a mobile phone.
        WindowManager windowManager = (WindowManager) stageApplication
                .getSystemService(stageApplication.WINDOW_SERVICE);
        if (windowManager == null) {
            return 0;
        }

        DisplayMetrics metrics = new DisplayMetrics();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            windowManager.getDefaultDisplay().getRealMetrics(metrics);
        } else {
            windowManager.getDefaultDisplay().getMetrics(metrics);
        }

        double width = metrics.widthPixels / (double) metrics.xdpi;
        double height = metrics.heightPixels / (double) metrics.ydpi;
        double diagonalSize = Math.sqrt(Math.pow(width, 2) + Math.pow(height, 2));
        return diagonalSize;
    }

    /**
     * Get running process info.
     *
     * @return class RunningProcessInfo in List
     */
    public Object getRunningProcessInfo() {
        List<RunningProcessInfo> processInfos = new ArrayList<RunningProcessInfo>();

        ActivityManager activityMgr =
                (ActivityManager) stageApplication.getSystemService(stageApplication.ACTIVITY_SERVICE);
        if (activityMgr == null) {
            ALog.e(LOG_TAG, "activityMgr is null");
            return processInfos;
        }
        List<ActivityManager.RunningAppProcessInfo> processList = activityMgr.getRunningAppProcesses();
        if (processList == null) {
            ALog.e(LOG_TAG, "processList is null");
            return processInfos;
        }
        for (ActivityManager.RunningAppProcessInfo info : processList) {
            RunningProcessInfo processInfo = new RunningProcessInfo();
            processInfo.pid = info.pid;
            processInfo.processName = info.processName;
            processInfo.pkgList = Arrays.asList(info.pkgList);
            processInfos.add(processInfo);
        }
        return processInfos;
    }

    /**
     * Finish user test.
     *
     * @return Returns ERR_OK on success, others on failure.
     */
    public int finishUserTest() {
        ALog.i(LOG_TAG, "Finish user test called");
        int error = ERR_OK;
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_HOME);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        stageApplication.getApplicationContext().startActivity(intent);
        android.os.Process.killProcess(android.os.Process.myPid());
        System.exit(0);
        return error;
    }

    /**
     * Get the package name and activity name at the top of the stack.
     *
     * @return Return the ability name.
     */
    public String getTopActivity() {
        String topAbility = null;
        if (topActivity != null) {
            if (topActivity instanceof StageActivity) {
                topAbility = ((StageActivity) topActivity).getInstanceName();
            }
        }
        return topAbility;
    }

    /**
     * Print message.
     *
     * @param msg the log msg.
     */
    public void print(String msg) {
        if (msg.length() <= 1000) {
            ALog.i(LOG_TAG, "print message: " + msg);
        } else {
            ALog.w(LOG_TAG, "print: The total length of the message exceed 1000 characters.");
        }
    }

    /**
     * Start a new activity.
     *
     * @param bundleName   the package name.
     * @param activityName the activity name.
     * @param params       the want params.
     * @return Returns ERR_OK on success, others on failure.
     */
    public int startActivity(String bundleName, String activityName, String params) {
        ALog.i(LOG_TAG, "startActivity called, bundleName: " + bundleName + ", activityName: " + activityName);
        int error = ERR_OK;
        try {
            Intent intent = new Intent();
            String packageName = stageApplication.getApplicationContext().getPackageName();
            ComponentName componentName = null;
            if (packageName.equals(bundleName)) {
                componentName = new ComponentName(stageApplication.getApplicationContext(), activityName);
            } else {
                componentName = new ComponentName(bundleName, activityName);
            }
            intent.setComponent(componentName);
            intent.putExtra(WANT_PARAMS, params);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            stageApplication.getApplicationContext().startActivity(intent);
        } catch (ActivityNotFoundException exception) {
            ALog.e("StageApplication", "start activity err.");
            error = ERR_INVALID_PARAMETERS;
        }
        return error;
    }

    /**
     * Set whether to dynamic load libraries.
     *
     * @param isDynamic true:dynamic load libraries,else false.
     */
    public void setIsDynamicLoadLibs(boolean isDynamic) {
        nativeSetIsDynamicLoadLibs(isDynamic);
    }

    /**
     * Set asset manager object to native.
     *
     * @param assetManager the asset manager.
     */
    public void setNativeAssetManager(AssetManager assetManager) {
        nativeSetAssetManager(assetManager);
    }

    /**
     * Set hap path to native.
     *
     * @param hapPath the hap path.
     */
    public void setHapPath(String hapPath) {
        nativeSetHapPath(hapPath);
    }

    /**
     * Set assets file relative path to native.
     *
     * @param path the assets file relative path.
     */
    public void setAssetsFileRelativePath(String path) {
        nativeSetAssetsFileRelativePath(path);
    }

    /**
     * Get the CPU architecture sub-directory name for stub.an selection.
     * Maps the nativeLibraryDir suffix to the stub asset sub-directory:
     *   arm64  -> arm64-v8a
     *   x86_64 -> x86_64
     *
     * @param context application context
     * @return architecture directory name, e.g. "arm64-v8a"
     */
    private String getStubArchDir(Context context) {
        String nativeLibDir = context.getApplicationInfo().nativeLibraryDir;
        int index = nativeLibDir.lastIndexOf('/');
        if (index < 0) {
            ALog.w(LOG_TAG, "getStubArchDir nativeLibraryDir has no '/': " + nativeLibDir);
            return "";
        }
        String arch = nativeLibDir.substring(index + 1);
        if ("arm64".equals(arch)) {
            return ARCH_ARM64;   // "arm64-v8a"
        } else if ("x86_64".equals(arch)) {
            return ARCH_X86;     // "x86_64"
        } else {
            ALog.w(LOG_TAG, "getStubArchDir unsupported ABI");
            return "";
        }
    }

    private interface StartupCopy extends AutoCloseable {
        @Override
        void close();
    }

    /**
     * Extract stub.an from assets to app's filesDir.
     * stub.an is packaged per-architecture under assets/arkui-x/stub/<arch>/stub.an.
     * The file is copied to filesDir so that C++ MmapLoad can load it via a real path.
     *
     * @param context application context
     * @return completion to run on the startup thread before launching the runtime, or null
     */
    private StartupCopy startStubAnExtraction(Context context) {
        String filesDir = context.getFilesDir().getPath();
        String archDir = getStubArchDir(context);
        if (archDir.isEmpty()) {
            return null;
        }

        File destDir = new File(filesDir + "/stub/" + archDir);
        if (!destDir.exists() && !destDir.mkdirs()) {
            ALog.e(LOG_TAG, "extractStubAnFromApk failed to create dir: " + destDir.getPath());
            return null;
        }

        String destPath = filesDir + "/stub/" + archDir + "/stub.an";
        File destFile = new File(destPath);

        // Debuggable builds can update stub.an without changing the version code.
        int versionCode = getAppVersionCode();
        SharedPreferences sharedPreferences = getSharedPreferences();
        if (!isApkInDebug(context) && destFile.exists() && destFile.length() > 0
                && sharedPreferences != null
                && versionCode != DEFAULT_VERSION_CODE
                && sharedPreferences.getInt(STUB_VERSION_CODE, DEFAULT_VERSION_CODE) == versionCode) {
            return () -> nativeSetStubFilePath(destPath);
        }

        File tempFile = new File(destDir, TEMP_FILE_PREFIX + Process.myPid() + TEMP_FILE_SUFFIX);
        String assetPath = ASSETS_SUB_PATH + "/stub/" + archDir + "/stub.an";
        CompletableFuture<Void> copy = new CompletableFuture<>();
        AssetManager assets = context.getAssets();
        InputStream stream;
        try {
            stream = assets.open(assetPath);
        } catch (IOException e) {
            logStubExtractionFailure(tempFile, assetPath, e);
            return null;
        }
        StartupCopy finish = () -> {
            if (!awaitStubCopy(copy, tempFile, assetPath)) {
                return;
            }
            if (sharedPreferences != null && versionCode != DEFAULT_VERSION_CODE) {
                sharedPreferences.edit().putInt(STUB_VERSION_CODE, versionCode).commit();
            }
            nativeSetStubFilePath(destPath);
        };
        startStubCopy(assets, () -> writeStubFile(stream, tempFile, destFile, copy));
        return finish;
    }

    private static void startStubCopy(AssetManager assets, Runnable writeStub) {
        // AssetInputStream.close() can take the AssetManager monitor. Do not join a worker
        // that needs a monitor held by the host throughout initialization.
        if (Thread.holdsLock(assets)) {
            writeStub.run();
            return;
        }
        // The worker performs only file I/O. Preferences and native state are published on the startup thread.
        executeStartupCopy(writeStub);
    }

    private static void writeStubFile(InputStream stream, File tempFile, File destFile, CompletableFuture<Void> copy) {
        try {
            try (InputStream source = stream) {
                Trace.beginSection("copyArkStubFile");
                try {
                    copyStubAn(source, tempFile);
                } finally {
                    Trace.endSection();
                }
            }
            replaceFile(tempFile, destFile);
            copy.complete(null);
        } catch (IOException | RuntimeException | Error e) {
            copy.completeExceptionally(e);
        }
    }

    private boolean awaitStubCopy(CompletableFuture<Void> copy, File tempFile, String assetPath) {
        try {
            copy.join();
            return true;
        } catch (CompletionException e) {
            Throwable cause = e.getCause();
            logStubExtractionFailure(tempFile, assetPath, cause);
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            return false;
        }
    }

    private static void copyStubAn(InputStream input, File tempFile) throws IOException {
        try (FileOutputStream output = new FileOutputStream(tempFile)) {
            byte[] buffer = new byte[ASSET_COPY_BUFFER_SIZE];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
            output.flush();
        }
    }

    private void logStubExtractionFailure(File tempFile, String assetPath, Throwable failure) {
        ALog.e(LOG_TAG, "extractStubAnFromApk failed, assetPath=" + assetPath + ", error: " + failure.getMessage());
        deleteFileQuietly(tempFile);
    }

    /**
     * Launch application.
     */
    public void launchApplication() {
        ALog.i(LOG_TAG, "isCopyNativeLibs is " + isCopyNativeLibs);
        if (stageApplication != null && stageApplication instanceof StageApplication) {
            StageApplication sApplication = (StageApplication) stageApplication;
            this.shouldLoadUI = sApplication.onShouldLoadUI();
        }
        nativeLaunchApplication(isCopyNativeLibs, this.shouldLoadUI);
    }

    /**
     * Set cache dir to native.
     *
     * @param cacheDir the cache dir.
     */
    public void setCacheDir(String cacheDir) {
        nativeSetCacheDir(cacheDir);
    }

    /**
     * Set file dir to native.
     *
     * @param filesDir the file dir.
     */
    public void setFileDir(String filesDir) {
        nativeSetFileDir(filesDir);
    }

    /**
     * Set resources file prefix path to native.
     *
     * @param path the resources file prefix path.
     */
    public void setResourcesFilePrefixPath(String path) {
        nativeSetResourcesFilePrefixPath(path);
    }

    /**
     * Set pid and uid to native.
     *
     * @param pid the process id.
     * @param uid the uid.
     */
    public void setPidAndUid(int pid, int uid) {
        nativeSetPidAndUid(pid, uid);
    }

    /**
     * Called by the system when the system is low on memory.
     *
     * @param level trim memory level.
     */
    public void onTrimMemory(int level) {
        ALog.i(LOG_TAG, "onTrimMemory called, level: " + level);
        nativeOnTrimMemory(level);
    }

    /**
     * Called by the system when the device configuration changes while your component is running.
     *
     * @param newConfig the configuration.
     */
    public void onConfigurationChanged(Configuration newConfig) {
        // Track actual fontScale to prevent fontScaleObserver from triggering
        // a duplicate callback when font scale hasn't actually changed.
        if (stageApplication != null) {
            lastFontScale = Settings.System.getFloat(stageApplication.getContentResolver(),
                    Settings.System.FONT_SCALE, 1.0f);
            newConfig.fontScale = lastFontScale;
        }
        ALog.i(LOG_TAG, "onConfigurationChanged called, fontScale=" + lastFontScale);
        setLocaleInfo();
        JSONObject json = StageConfiguration.convertConfiguration(newConfig, -1.0);
        nativeOnConfigurationChanged(json.toString());
    }

    /**
     * Set locale to native.
     *
     * @param language the language.
     * @param country  the country.
     * @param script   the script.
     */
    public void setLocale(String language, String country, String script) {
        nativeSetLocale(language, country, script);
    }

    /**
     * Attach stage application to native.
     */
    public void attachStageApplication() {
        nativeAttachStageApplicationDelegate(this);
    }

    private void setPackageName() {
        String packageName = stageApplication.getApplicationContext().getPackageName();
        nativeSetPackageName((packageName != null) ? packageName : "");
    }

    private void setLocaleInfo() {
        Locale locale;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            locale = Resources.getSystem().getConfiguration().getLocales().get(0);
        } else {
            locale = Locale.getDefault();
        }
        Context context = stageApplication.getApplicationContext();
        String preferredLanguage = getAppPreferredLanguage(context);
        if (!preferredLanguage.isEmpty()) {
            locale = Locale.forLanguageTag(preferredLanguage);
        }
        String language = locale.getLanguage();
        ALog.i(LOG_TAG, "language: " + language);
        String script;
        switch (language) {
            case "ug": {
                script = "Arab";
                break;
            }
            case "bo": {
                script = "Tibt";
                break;
            }
            default: {
                script = locale.getScript();
                break;
            }
        }
        setLocale(language, locale.getCountry(), script);
    }

    private void readFile(BufferedWriter writer, File file) {
        if (!file.isFile() || !file.canRead()) {
            return;
        }
        try {
            BufferedReader reader = new BufferedReader(new FileReader(file.getPath()));
            try {
                String line;
                while ((line = reader.readLine()) != null) {
                    writer.write(line);
                    writer.newLine();
                }
            } finally {
                reader.close();
            }
        } catch (FileNotFoundException e) {
            ALog.e(LOG_TAG, "read cacert err: " + e.getMessage());
        } catch (IOException e) {
            ALog.e(LOG_TAG, "read cacert err: " + e.getMessage());
        }
    }

    private void createCacertFile(String path) {
        try {
            File file = new File(path + CACERT_FILE);
            if (file.exists()) {
                file.deleteOnExit();
            }
            if (!file.createNewFile()) {
                return;
            }
        } catch (IOException e) {
            ALog.e(LOG_TAG, "write cacert err: " + e.getMessage());
        }

        try {
            BufferedWriter writer = new BufferedWriter(new FileWriter(path + CACERT_FILE));
            try {
                File dir = new File("/system/etc/security/cacerts/");
                File[] files = dir.listFiles();
                if (files == null) {
                    return;
                }
                for (File file : files) {
                    readFile(writer, file);
                }
            } finally {
                writer.close();
            }
        } catch (FileNotFoundException e) {
            ALog.e(LOG_TAG, "read cacert err: " + e.getMessage());
        } catch (IOException e) {
            ALog.e(LOG_TAG, "read cacert err: " + e.getMessage());
        }
    }

    private int getAppVersionCode() {
        int appVersionCode = DEFAULT_VERSION_CODE;
        try {
            PackageInfo packageInfo = stageApplication.getApplicationContext()
                    .getPackageManager()
                    .getPackageInfo(stageApplication.getPackageName(), 0);
            appVersionCode = packageInfo.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            ALog.e(LOG_TAG, "Getting package info err: " + e.getMessage());
        }
        return appVersionCode;
    }

    private boolean isApkInDebug(Context context) {
        try {
            ApplicationInfo info = context.getApplicationInfo();
            return (info.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        } catch (Exception e) {
            ALog.e(LOG_TAG, "Getting is apk in debug err: " + e.getMessage());
            return false;
        }
    }

    /**
     * Set log interface.
     * called before initApplication.
     *
     * @param logger the log interface.
     * @param level the log level.
     * @since 24
     */
    public void setLogger(ILogger logger, int level) {
        if (level < LOG_MIN || level > LOG_MAX) {
            ALog.e(LOG_TAG, "logLevel is invalid.");
            return;
        }
        ALog.setLogger(logger);
        ALog.setLoggerLevel(level);
    }

    /**
     * Set log interface.
     *
     * @param logger the log interface.
     * @deprecated since 24
     */
    public void setLogInterface(ILogger logger) {
        try {
            ALog.setLogger(logger);
            nativeSetLogger(logger);
        } catch (UnsatisfiedLinkError e) {
            ALog.e(LOG_TAG, "logInterface: JNI is not registered.");
        }
    }

    /**
     * Set log level.
     *
     * @param logLevel the log level.
     * @deprecated since 24
     */
    public void setLogLevel(int logLevel) {
        try {
            if (logLevel < LOG_MIN || logLevel > LOG_MAX) {
                ALog.e(LOG_TAG, "logLevel is invalid.");
                return;
            }
            ALog.setLoggerLevel(logLevel);
            nativeSetLogLevel(logLevel);
        } catch (UnsatisfiedLinkError e) {
            ALog.e(LOG_TAG, "logInterface: JNI is not registered.");
        }
    }

    private boolean isDynamicUpdateLibs() {
        Trace.beginSection("isDynamicUpdateLibs");
        try {
            if (!hasSandboxVersionFile()) {
                return false;
            }
            String jsonPath = extractJsonPathsFromAssets();
            if (!jsonPath.isEmpty()) {
                String assetsJsonContent = readAssetsFile(jsonPath);
                String sandBoxJsonContent = readJsonFile(
                        stageApplication.getApplicationContext().getFilesDir().getPath() + "/" + jsonPath);
                if (assetsJsonContent == null || sandBoxJsonContent == null) {
                    ALog.w(LOG_TAG, "File JsonContent is null");
                    return false;
                }
                String assetsVersion = extractVersionFromJson(assetsJsonContent);
                String sandBoxVersion = extractVersionFromJson(sandBoxJsonContent);
                if (!assetsVersion.isEmpty() && !sandBoxVersion.isEmpty()) {
                    return compareVersion(assetsVersion, sandBoxVersion);
                }
            }
            return false;
        } finally {
            Trace.endSection();
        }
    }

    private boolean hasSandboxVersionFile() {
        File filesDir;
        try {
            Context context = stageApplication.getApplicationContext();
            filesDir = context == null ? null : context.getFilesDir();
        } catch (RuntimeException e) {
            // Host overrides can fail before initialization. Preserve the original asset lookup in that case.
            ALog.w(LOG_TAG, "Sandbox version probe fallback: " + android.util.Log.getStackTraceString(e));
            return true;
        }
        if (filesDir == null) {
            return true;
        }
        try {
            File root = new File(filesDir, ASSETS_SUB_PATH);
            return mayContainVersionFile(root, new int[] {MAX_SANDBOX_SEARCH_DIRECTORIES});
        } catch (SecurityException e) {
            ALog.w(LOG_TAG, "Sandbox version probe denied: " + e.getMessage());
            return true;
        }
    }

    private boolean mayContainVersionFile(File directory, int[] remainingDirectories) {
        if (remainingDirectories[0]-- <= 0) {
            // Bound both large sandbox trees and symlink cycles; retain the asset lookup on uncertainty.
            return true;
        }
        String[] entries = directory.list();
        if (entries == null) {
            return directory.exists();
        }
        for (String entry : entries) {
            if (entry.contains(".")) {
                if (entry.contains(ARKUIX_JSON)) {
                    return true;
                }
                continue;
            }
            if (RESOURCES_DIR.equals(entry) || SYSTEMRES_DIR.equals(entry)) {
                continue;
            }
            File child = new File(directory, entry);
            if (child.isDirectory() && mayContainVersionFile(child, remainingDirectories)) {
                return true;
            }
        }
        return false;
    }

    private boolean compareVersion(String assetsVersion, String sandBoxVersion) {
        String[] assetsCode = assetsVersion.split("\\.");
        String[] sandBoxCode = sandBoxVersion.split("\\.");
        int minLength = Math.min(assetsCode.length, sandBoxCode.length);
        for (int i = 0; i < minLength; i++) {
            try {
                int assetsCodeValue = Integer.parseInt(assetsCode[i]);
                int sandBoxCodeValue = Integer.parseInt(sandBoxCode[i]);
                if (assetsCodeValue < sandBoxCodeValue) {
                    return true;
                } else if (assetsCodeValue > sandBoxCodeValue) {
                    return false;
                }
            } catch (NumberFormatException e) {
                ALog.e(LOG_TAG, "Error NumberFormat : " + e.getMessage());
                return false;
            }
        }
        return assetsCode.length < sandBoxCode.length;
    }

    private String extractVersionFromJson(String jsonContent) {
        if (jsonContent == null || jsonContent.isEmpty()) {
            return "";
        }
        try {
            JSONObject jsonObject = new JSONObject(jsonContent);
            String version = jsonObject.optString("version", "");
            if (!version.isEmpty()) {
                return version;
            }
        } catch (JSONException e) {
            ALog.e(LOG_TAG, "Error JSON : " + e.getMessage());
        }
        return "";
    }

    private String extractJsonPathsFromAssets() {
        Trace.beginSection("extractJsonPathsFromAssets");
        try {
            return findArkuiXJsonPath(ASSETS_SUB_PATH);
        } finally {
            Trace.endSection();
        }
    }

    /**
     * Depth-first search for the first asset file whose path contains arkui-x.json,
     * visiting entries in the same order as traverseAssets but stopping at the first
     * match, so the whole assets tree is only walked when no arkui-x.json exists.
     *
     * @param path the directory under the assets folder to search
     * @return the first matched file path, or an empty string when no arkui-x.json exists
     */
    private String findArkuiXJsonPath(String path) {
        AssetManager assetManager = stageApplication.getAssets();
        try {
            String[] list = assetManager.list(path);
            if (list == null || list.length <= 0) {
                return "";
            }
            for (int i = 0; i < list.length; i++) {
                String entryPath = path + "/" + list[i];
                boolean isFile = list[i].contains(".");
                if (isFile && entryPath.contains(ARKUIX_JSON)) {
                    return entryPath;
                }
                if (isFile) {
                    // A file entry has no children; skip the wasted AssetManager.list() call.
                    continue;
                }
                if (RESOURCES_DIR.equals(list[i]) || SYSTEMRES_DIR.equals(list[i])) {
                    continue;
                }
                String found = findArkuiXJsonPath(entryPath);
                if (!found.isEmpty()) {
                    return found;
                }
            }
        } catch (Exception e) {
            ALog.e(LOG_TAG, "findArkuiXJsonPath err: " + e.getMessage());
        }
        return "";
    }

    private String readAssetsFile(String path) {
        try (InputStream inputStream = stageApplication.getAssets().open(path);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            StringBuilder content = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line);
            }
            return content.toString();
        } catch (IOException e) {
            ALog.e(LOG_TAG, "assets reading err: " + e.getMessage());
        }
        return null;
    }

    private String readJsonFile(String path) {
        File file = new File(path);
        if (!file.exists()) {
            ALog.e(LOG_TAG, "File does not exist: " + path);
            return null;
        }
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            StringBuilder content = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line);
            }
            return content.toString();
        } catch (IOException e) {
            ALog.e(LOG_TAG, "reading err: " + e.getMessage());
        }
        return null;
    }

    private void onHighContrastChanged() {
        if (stageApplication == null) {
            ALog.e(LOG_TAG, "stageApplication is null");
            return;
        }
        int isEnable = Settings.Secure.getInt(stageApplication.getContentResolver(),
                ACCESSIBILITY_HIGH_TEXT_CONTRAST_ENABLED, 0);
        boolean isEnableHighTextContrast = isEnable != 0;
        nativeOnHighContrastChanged(isEnableHighTextContrast);
    }

    /**
     * Attach language to context.
     *
     * @param context the application context.
     * @return Context after attach the language
     */
    public static Context attachLanguageContext(Context context) {
        String preferredLanguage = getAppPreferredLanguage(context);
        Resources resources = context.getResources();
        if (resources == null || preferredLanguage.isEmpty()) {
            return context;
        }
        Locale locale = Locale.forLanguageTag(preferredLanguage);
        Configuration configuration;
        int buildVersion = Build.VERSION.SDK_INT;
        if (buildVersion <= Build.VERSION_CODES.N_MR1) {
            configuration = resources.getConfiguration();
            configuration.setLocale(locale);
            configuration.setLocales(new LocaleList(locale));
            resources.updateConfiguration(configuration, resources.getDisplayMetrics());
            return context;
        } else {
            configuration = new Configuration();
            configuration.setLocale(locale);
            configuration.setLocales(new LocaleList(locale));
            return context.createConfigurationContext(configuration);
        }
    }

    private static String getAppPreferredLanguage(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(LANGUAGE_SHARE_PREFERENCE, Context.MODE_PRIVATE);
        String savedLang = prefs.getString(KEY_LANGUAGE, null);
        if (savedLang == null || savedLang.isEmpty()) {
            return "";
        }
        return savedLang;
    }

    /**
     * Initialize stage application.
     *
     * @param application the stage application.
     * @param shouldLoadUI should load UI.
     */
    public void initApplication(Application application, boolean shouldLoadUI) {
        this.shouldLoadUI = shouldLoadUI;
        initApplication(application);
    }

    /**
     * Load module.
     *
     * @param moduleName The module name.
     * @param entryFile The entry file of the module. Example: "./ets/xxx.ets".
     */
    public static void loadModule(String moduleName, String entryFile) {
        if (!isInitialized) {
            ALog.e(LOG_TAG, "Application is not initialized.");
            return;
        }
        if (moduleName == null || moduleName.isEmpty()) {
            ALog.e(LOG_TAG, "moduleName is invalid.");
            return;
        }
        if (entryFile == null || entryFile.isEmpty() || !entryFile.matches(LOAD_MODULE_PATH_REGEX)) {
            ALog.e(LOG_TAG, "entryFile is invalid.");
            return;
        }
        nativeLoadModule(moduleName, entryFile);
    }

    private native void nativeSetAssetManager(Object assetManager);

    private native void nativeSetIsDynamicLoadLibs(boolean isDynamic);

    private native void nativeSetHapPath(String hapPath);

    private native void nativeSetPackageName(String hapPath);

    private native void nativeLaunchApplication(boolean isCopyNativeLibs, boolean shouldLoadUI);

    private native void nativeSetAssetsFileRelativePath(String path);

    private native void nativeSetCacheDir(String cacheDir);

    private native void nativeSetFileDir(String filesDir);

    private native void nativeSetAppLibDir(String libDir);

    private native void nativeSetStubFilePath(String path);

    private native void nativeSetResourcesFilePrefixPath(String path);

    private native void nativeSetPidAndUid(int pid, int uid);

    private native void nativeInitConfiguration(String data);

    private native void nativeOnConfigurationChanged(String data);

    private native void nativeOnTrimMemory(int level);

    private native void nativeSetLocale(String language, String country, String script);

    private native void nativeAttachStageApplicationDelegate(StageApplicationDelegate object);

    private native void nativeSetLogLevel(int level);

    private native void nativeSetLogger(Object logger);

    private native void nativeDispatchApplicationOnForeground();

    private native void nativeDispatchApplicationOnBackground();

    private native void nativeOnHighContrastChanged(boolean isEnabled);

    /**
     * Native calls the Preload the abc file interface.
     *
     * @param moduleName Preload the name of module.
     * @param abilityName Preload the name of ability.
     */
    protected static native void nativePreloadModule(String moduleName, String abilityName);

    /**
     * Native calls the Load module.
     *
     * @param moduleName the module name.
     * @param entryFile the path of load module.
     */
    protected static native void nativeLoadModule(String moduleName, String entryFile);

    /**
     * Check whether the stage application delegate has been initialized.
     *
     * @return true if initialized, false otherwise.
     */
    protected static boolean isInitialized() {
        return isInitialized;
    }

    /**
     * Native calls proactive VM destroy.
     *
     * @return true on success, false on failure.
     */
    protected static native boolean nativeDestroyVm();
}
