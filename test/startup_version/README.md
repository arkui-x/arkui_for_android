# Startup version lookup regression fixture

This standalone Android fixture invokes the actual private `isDynamicUpdateLibs`
method from each supplied production adapter JAR. It does not copy the lookup
implementation or initialize the native engine. All packaged inputs are synthetic.

The candidate also checks two startup copy fallbacks using a synthetic stub
and a custom host logger. It verifies that closing the asset stream needs
no worker while the caller holds the asset manager monitor. It stops before
native stub publication because this fixture does not start a VM.

The cases cover missing metadata, newer/equal/older and malformed versions,
nested and suffix matches, first-match ordering, stale sandbox metadata,
ignored resource/dotted directories, extensionless files, unreadable directories,
deep and wide trees, and a sandbox symlink cycle. Timing cohorts compare a small
asset tree, 4,800 unrelated resources, and the configured dynamic-update path.
`Debug.threadCpuTimeNanos()` measures CPU on the calling main thread.

Requirements: Python 3, a JDK with `javac`/`keytool`, Android SDK platform 33,
build-tools 36.0.0, and an attached Android device. Override the SDK versions
with `--platform` and `--build-tools` if required. The target-28 probe uses
`AssetManager.addAssetPath` reflectively to emulate an existing host's resource
view; it is a local test and is not intended for distribution.

Build both JARs from the same Release 7.0 checkout/build graph, with only the
candidate production change differing, then run:

```sh
python3 test/startup_version/run.py \
  --sdk "$ANDROID_HOME" --java-home "$JAVA_HOME" \
  --baseline /absolute/path/baseline/arkui_android_adapter.jar \
  --candidate /absolute/path/candidate/arkui_android_adapter.jar \
  --out /absolute/path/new-result-directory --serial DEVICE_SERIAL
```

The output directory must be new. Omitting `--serial` only builds and verifies
the two APKs. The device run uses ABBA ordering, verifies every decision, writes
raw logs and structured timings, and uninstalls only the isolated probe package
on success. An interrupted run leaves its logs and probe installed for diagnosis.
The script wakes the screen for Activity execution; restore the prior screen
state after the run. It does not clear data belonging to any business application.

These method tests are separate from full SDK, rendering, startup presentation,
and application compatibility acceptance. Measure those with the same old ArkTS
app and internally consistent SDK on each side.
