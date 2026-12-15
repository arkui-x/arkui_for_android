/*
 * Copyright (c) 2026 Huawei Device Co., Ltd.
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
package dev.arkuix.startup;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.res.AssetManager;
import android.os.Bundle;
import android.os.Debug;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.util.Log;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;

import ohos.ace.adapter.ALog;
import ohos.ace.adapter.ILogger;
import ohos.stage.ability.adapter.StageApplicationDelegate;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Checks startup version selection and resource copying against the supplied platform adapter.
 *
 * @since 2026-12-15
 */
public final class VersionProbeActivity extends Activity {
    private static final String TAG = "AXVersionProbe";

    private static final class Host extends Application {
        final File root;
        final AssetManager assets;
        int lookups;
        boolean throwOnGetApplicationContext;

        Host(Context base, File root, AssetManager assets) {
            attachBaseContext(base);
            this.root = root;
            this.assets = assets;
        }

        @Override
        public ApplicationInfo getApplicationInfo() {
            ApplicationInfo info = new ApplicationInfo(super.getApplicationInfo());
            info.nativeLibraryDir = root + "/lib/arm64";
            return info;
        }

        @Override
        public Context getApplicationContext() {
            if (throwOnGetApplicationContext) {
                throw new IllegalStateException("Injected sandbox probe failure");
            }
            return this;
        }

        @Override
        public File getFilesDir() {
            return root;
        }

        @Override
        public AssetManager getAssets() {
            lookups++;
            return assets;
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        TextView text = new TextView(this);
        text.setText("ArkUI-X startup version lookup experiment");
        setContentView(text);
        try {
            String mode = getIntent().getStringExtra("mode");
            if (mode == null) {
                mode = "checks";
            }
            if (mode.equals("perf")) {
                runPerformanceCase(getIntent().getStringExtra("tree"));
            } else {
                runScenarios();
            }
            if (getIntent().getBooleanExtra("copyChecks", false)) {
                checkStartupCopies();
                Log.i(TAG, "PASS startup copy guards");
            }
            Log.i(TAG, "DONE " + mode);
        } catch (IOException | JSONException | ReflectiveOperationException | ErrnoException
                | IllegalArgumentException | IllegalStateException | AssertionError failure) {
            Log.e(TAG, "FAILED", failure);
        }
    }

    private void runPerformanceCase(String tree)
            throws IOException, JSONException, ReflectiveOperationException, ErrnoException {
        if (!"small".equals(tree) && !"large".equals(tree) && !"configured".equals(tree)) {
            throw new IllegalArgumentException("Unknown resource tree");
        }
        JSONObject sandbox = new JSONObject();
        for (int i = 0; i < 7; i++) {
            sandbox.put("module" + i + "/resources/rawfile/data.bin", "fixture");
        }
        if ("configured".equals(tree)) {
            sandbox.put("arkui-x.json", "{\"version\":\"2.0\"}");
            runCase("perf-configured", "newer", sandbox, true, 8);
        } else {
            runCase("perf-" + tree, "none-" + tree, sandbox, false, 8);
        }
    }

    private void runScenarios() throws IOException, JSONException, ReflectiveOperationException, ErrnoException {
        try (InputStream in = getAssets().open("scenarios.json")) {
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) {
                data.write(buffer, 0, count);
            }
            JSONArray cases = new JSONArray(data.toString("UTF-8"));
            for (int i = 0; i < cases.length(); i++) {
                JSONObject item = cases.getJSONObject(i);
                runCase(item.getString("id"), item.getString("pack"), item.getJSONObject("sandbox"),
                    item.getBoolean("expected"), 1);
            }
        }
    }

    // Exercise the real adapter without starting a VM. Check completion before releasing
    // the host monitor so a broken adapter fails the test instead of hanging in join().
    private void checkStartupCopies() throws IOException, ReflectiveOperationException {
        File root = new File(getFilesDir(), "copy-" + SystemClock.elapsedRealtimeNanos());
        Host host = new Host(this, root, getAssets());
        StageApplicationDelegate delegate = new StageApplicationDelegate();
        Class<?> type = delegate.getClass();
        Field application = type.getDeclaredField("stageApplication");
        application.setAccessible(true);
        application.set(delegate, host);
        Method extract = type.getDeclaredMethod("startStubAnExtraction", Context.class);
        extract.setAccessible(true);
        synchronized (host.assets) {
            File stub = new File(root, "stub/arm64-v8a/stub.an");
            if (extract.invoke(delegate, host) == null || !stub.isFile()
                    || !java.util.Arrays.equals(Files.readAllBytes(stub.toPath()), new byte[] {1, 2, 3})) {
                throw new AssertionError("stub copy did not complete under the host AssetManager lock");
            }
        }
        // Do not invoke the native publication step on this Java-only host.
        Method copy = type.getDeclaredMethod("copyFreshSystemResources", String.class, File.class,
            String[].class, byte[].class);
        copy.setAccessible(true);
        File dest = new File(root, "systemres");
        if (!dest.mkdir()) {
            throw new AssertionError("cannot create test directory");
        }
        InvocationHandler logger = new InvocationHandler() {
            @Override
            public Object invoke(Object proxy, Method method, Object[] args) {
                return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
            }
        };
        Object proxy = Proxy.newProxyInstance(ILogger.class.getClassLoader(), new Class<?>[] {ILogger.class}, logger);
        if (!(proxy instanceof ILogger)) {
            throw new AssertionError("Missing logger interface");
        }
        ALog.setLogger((ILogger) proxy);
        Object started = copy.invoke(delegate, "arkui-x/systemres", dest, new String[] {"resources"}, new byte[4096]);
        if (!Boolean.FALSE.equals(started) || new File(dest, "resources").exists()) {
            throw new AssertionError("custom logger must stay on the startup thread");
        }
    }

    private void runCase(String id, String pack, JSONObject files, boolean expected, int repetitions)
            throws IOException, JSONException, ReflectiveOperationException, ErrnoException {
        File root = new File(getFilesDir(), "case-" + id + "-" + SystemClock.elapsedRealtimeNanos());
        root.mkdirs();
        java.util.Iterator<String> keys = files.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            File path = new File(root, "arkui-x/" + key);
            path.getParentFile().mkdirs();
            try (FileOutputStream out = new FileOutputStream(path)) {
                out.write(files.getString(key).getBytes("UTF-8"));
            }
        }
        if (id.equals("symlink-loop")) {
            File loop = new File(root, "arkui-x/loop");
            loop.getParentFile().mkdirs();
            android.system.Os.symlink(".", loop.getPath());
        }
        if (id.equals("unreadable")) {
            File dir = new File(root, "arkui-x/unreadable");
            dir.mkdirs();
            android.system.Os.chmod(dir.getPath(), 0);
        }
        try (AssetManager manager = AssetManager.class.getConstructor().newInstance()) {
            loadPack(manager, pack);
            checkVersion(id, root, manager, expected, repetitions);
        }
    }

    private void loadPack(AssetManager manager, String pack) throws IOException, ReflectiveOperationException {
        File cache = getCacheDir().getCanonicalFile();
        String filename = pack + ".apk";
        File apk = new File(cache, filename).getCanonicalFile();
        if (!cache.equals(apk.getParentFile()) || !filename.equals(apk.getName())) {
            throw new IOException("Invalid resource pack path");
        }
        try (InputStream in = getAssets().open("packs/" + filename);
             FileOutputStream out = new FileOutputStream(apk)) {
            byte[] buf = new byte[65536];
            int count;
            while ((count = in.read(buf)) != -1) {
                out.write(buf, 0, count);
            }
        }
        Method add = AssetManager.class.getMethod("addAssetPath", String.class);
        Object cookie = add.invoke(manager, apk.getCanonicalPath());
        if (!(cookie instanceof Integer) || (Integer) cookie == 0) {
            throw new IllegalStateException("No asset path " + apk.getName());
        }
    }

    private void checkVersion(String id, File root, AssetManager manager, boolean expected, int repetitions)
            throws JSONException, ReflectiveOperationException {
        Host host = new Host(this, root, manager);
        host.throwOnGetApplicationContext = id.equals("runtime-fallback");
        StageApplicationDelegate delegate = new StageApplicationDelegate();
        Field field = StageApplicationDelegate.class.getDeclaredField("stageApplication");
        field.setAccessible(true);
        field.set(delegate, host);
        Method method = StageApplicationDelegate.class.getDeclaredMethod("isDynamicUpdateLibs");
        method.setAccessible(true);
        for (int n = 0; n < repetitions; n++) {
            host.lookups = 0;
            long cpu = Debug.threadCpuTimeNanos();
            long start = SystemClock.elapsedRealtimeNanos();
            Object value = method.invoke(delegate);
            long wall = SystemClock.elapsedRealtimeNanos() - start;
            cpu = Debug.threadCpuTimeNanos() - cpu;
            if (!(value instanceof Boolean)) {
                throw new IllegalStateException("Expected a boolean version decision");
            }
            boolean result = (Boolean) value;
            JSONObject row = new JSONObject();
            row.put("case", id);
            row.put("iteration", n);
            row.put("actual", result);
            row.put("expected", expected);
            row.put("wall_ns", wall);
            row.put("cpu_ns", cpu);
            row.put("asset_manager_lookups", host.lookups);
            Log.i(TAG, "RESULT " + row);
            if (result != expected) {
                throw new IllegalStateException(row.toString());
            }
        }
    }
}
