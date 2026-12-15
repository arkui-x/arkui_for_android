# Copyright (c) 2026 Huawei Device Co., Ltd.
# SPDX-License-Identifier: Apache-2.0
"""Build and optionally run real StageApplicationDelegate decision tests on Android."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import time
import zipfile

from fixtures import packs, scenarios

HERE = Path(__file__).resolve().parent
PACKAGE = 'dev.arkuix.startup.versionprobe'
ACTIVITY = PACKAGE + '/dev.arkuix.startup.VersionProbeActivity'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', required=True, type=Path)
    parser.add_argument('--baseline', required=True, type=Path)
    parser.add_argument('--candidate', required=True, type=Path)
    parser.add_argument('--out', required=True, type=Path)
    parser.add_argument('--build-tools', default='36.0.0')
    parser.add_argument('--platform', default='android-33')
    parser.add_argument('--java-home', type=Path, default=os.environ.get('JAVA_HOME'))
    parser.add_argument('--serial', help='Run ABBA checks and timings on this Android device')
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=False)
    env = os.environ.copy()
    if args.java_home:
        env['JAVA_HOME'] = str(args.java_home)
        env['PATH'] = str(args.java_home / 'bin') + os.pathsep + env.get('PATH', '')

    def run(command, **kwargs):
        result = subprocess.run(list(map(str, command)), env=env, capture_output=True,
                                text=True, timeout=90, **kwargs)
        if result.returncode:
            raise RuntimeError(result.stdout + result.stderr)
        return result.stdout

    builds = build_apks(args, run)
    if args.serial:
        run_device_tests(args, env, run, builds)


def build_apks(args, run):
    tools = args.sdk / 'build-tools' / args.build_tools
    android = args.sdk / 'platforms' / args.platform / 'android.jar'
    classes = args.out / 'classes'
    classes.mkdir()
    run(['javac', '-source', '8', '-target', '8', '-bootclasspath', android,
         '-cp', args.baseline, '-d', classes, HERE / 'VersionProbeActivity.java'])
    host = args.out / 'host.jar'
    with zipfile.ZipFile(host, 'w') as jar:
        for item in classes.rglob('*.class'):
            jar.write(item, item.relative_to(classes))
    key = args.out / 'local-test.p12'
    run(['keytool', '-genkeypair', '-storetype', 'PKCS12', '-keystore', key,
         '-storepass', 'local-startup-test', '-keypass', 'local-startup-test',
         '-alias', 'probe', '-keyalg', 'RSA', '-keysize', '2048', '-validity', '30',
         '-dname', 'CN=Local startup test'])
    builds = {}
    for variant, adapter in [('baseline', args.baseline), ('candidate', args.candidate)]:
        folder = args.out / variant
        folder.mkdir()
        dex = folder / 'dex'
        dex.mkdir()
        run([tools / 'd8', '--min-api', '26', '--lib', android, '--output', dex, host, adapter])
        manifest = folder / 'AndroidManifest.xml'
        manifest.write_text(f'''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{PACKAGE}">
<uses-sdk android:minSdkVersion="26" android:targetSdkVersion="28"/>
<application android:allowBackup="false" android:label="ArkUI-X version test">
<activity android:name="dev.arkuix.startup.VersionProbeActivity" android:exported="true"/>
</application></manifest>''')
        raw = folder / 'raw.apk'
        run([tools / 'aapt2', 'link', '-I', android, '--manifest', manifest, '-o', raw])
        with zipfile.ZipFile(raw, 'a', zipfile.ZIP_DEFLATED) as apk:
            for item in dex.glob('*.dex'):
                apk.write(item, item.name)
            apk.writestr('assets/arkui-x/stub/arm64-v8a/stub.an', bytes([1, 2, 3]))
            apk.writestr('assets/arkui-x/systemres/resources/sample', b'asset')
            apk.writestr('assets/scenarios.json', json.dumps(scenarios))
            for name, data in packs.items():
                apk.writestr('assets/packs/' + name + '.apk', data)
        aligned = folder / 'aligned.apk'
        run([tools / 'zipalign', '-f', '4', raw, aligned])
        signed = folder / 'probe.apk'
        run([tools / 'apksigner', 'sign', '--ks', key, '--ks-pass', 'pass:local-startup-test',
             '--v4-signing-enabled', 'false', '--out', signed, aligned])
        run([tools / 'apksigner', 'verify', '--verbose', signed])
        builds[variant] = {'apk': str(signed), 'sha256': hashlib.sha256(signed.read_bytes()).hexdigest(),
                           'adapter_sha256': hashlib.sha256(adapter.read_bytes()).hexdigest()}
    (args.out / 'build.json').write_text(json.dumps(builds, indent=2) + '\n')
    return builds


def run_device_tests(args, env, run, builds):
    def adb(*parts):
        return run([args.sdk / 'platform-tools/adb', '-s', args.serial, *parts])

    if adb('shell', 'pm', 'list', 'packages', PACKAGE).strip():
        raise RuntimeError('Probe already installed. Use a clean test device.')
    results = []
    adb('shell', 'input', 'keyevent', '224')
    adb('shell', 'wm', 'dismiss-keyguard')
    log_command = [str(args.sdk / 'platform-tools/adb'), '-s', args.serial,
                   'logcat', '-T', '1', '-v', 'threadtime', 'AXVersionProbe:I',
                   'StageApplicationDelegate:W', '*:S']
    for block, variant in enumerate(['baseline', 'candidate', 'candidate', 'baseline']):
        if 'Success' not in adb('install', '-r', builds[variant]['apk']):
            raise RuntimeError('Probe installation did not succeed')
        for mode, tree in [('checks', ''), ('perf', 'small'), ('perf', 'large'), ('perf', 'configured')]:
            name = f'{block}-{variant}-{mode}-{tree}'
            path = args.out / (name + '.log')
            text = run_probe(adb, log_command, env, variant, mode, tree, path)
            rows = validate_probe(text, mode, variant, path)
            results.append({'block': block, 'variant': variant, 'mode': mode, 'tree': tree, 'rows': rows})
            (args.out / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
            print(name, 'PASS', len(rows), flush=True)
        # Replacing a foreground package may relaunch the previous activity without the new extras.
        adb('shell', 'am', 'force-stop', PACKAGE)
    (args.out / 'uninstall.txt').write_text(adb('uninstall', PACKAGE))


def run_probe(adb, log_command, env, variant, mode, tree, path):
    with path.open('w') as log:
        logger = subprocess.Popen(log_command, stdout=log, stderr=subprocess.STDOUT, env=env)
        try:
            command = ['shell', 'am', 'start', '-S', '-W', '-n', ACTIVITY, '--es', 'mode', mode]
            if mode == 'checks' and variant == 'candidate':
                command += ['--ez', 'copyChecks', 'true']
            if tree:
                command += ['--es', 'tree', tree]
            response = adb(*command)
            path.with_name(path.stem + '-am.txt').write_text(response)
            if 'Activity not started' in response or 'Status: ok' not in response:
                raise RuntimeError('Probe did not start a fresh activity: ' + str(path))
            pid = adb('shell', 'pidof', PACKAGE).strip()
            if not pid.isdigit():
                raise RuntimeError('Expected a single probe process')

            def current_text():
                return '\n'.join(line for line in path.read_text().splitlines()
                                 if len(line.split()) > 2 and line.split()[2] == pid)

            deadline = time.monotonic() + 30
            while time.monotonic() < deadline:
                text = current_text()
                if 'DONE ' + mode in text or 'FAILED' in text:
                    break
                time.sleep(0.2)
        finally:
            logger.terminate()
            logger.wait(timeout=5)
    return current_text()


def validate_probe(text, mode, variant, path):
    if 'DONE ' + mode not in text or 'FAILED' in text:
        raise RuntimeError('Probe failed: ' + str(path))
    rows = [json.loads(line.split('RESULT ', 1)[1]) for line in text.splitlines() if 'RESULT ' in line]
    expected_count = len(scenarios) if mode == 'checks' else 8
    if len(rows) != expected_count or any(r['actual'] != r['expected'] for r in rows):
        raise RuntimeError('Incomplete or unexpected decisions: ' + str(path))
    if mode == 'checks':
        if variant == 'candidate' and 'PASS startup copy guards' not in text:
            raise RuntimeError('Missing startup copy checks: ' + str(path))
        fallback_rows = [r for r in rows if r['case'] == 'runtime-fallback']
        if len(fallback_rows) != 1 or fallback_rows[0]['asset_manager_lookups'] <= 0:
            raise RuntimeError('Runtime fallback did not retain original lookup: ' + str(path))
    expected_warnings = 1 if variant == 'candidate' and mode == 'checks' else 0
    warning_count = text.count('Sandbox version probe fallback:')
    if warning_count != expected_warnings:
        raise RuntimeError('Unexpected runtime fallback warning count: ' + str(path))
    if expected_warnings and 'Injected sandbox probe failure' not in text:
        raise RuntimeError('Runtime fallback warning lacks the injected exception: ' + str(path))
    return rows


if __name__ == '__main__':
    main()
