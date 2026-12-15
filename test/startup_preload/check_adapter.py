# Copyright (c) 2026 Huawei Device Co., Ltd.
# SPDX-License-Identifier: Apache-2.0
"""Check engine choice and preload ordering in a compiled Android adapter, without starting an app."""
import argparse
from pathlib import Path
import re
import subprocess

DELEGATE = 'ohos.stage.ability.adapter.StageApplicationDelegate'


def instructions(jar):
    dump = subprocess.check_output(['javap', '-classpath', str(jar), '-p', '-c', DELEGATE], text=True)
    methods = dump.split('public void initApplication(android.app.Application);')
    if len(methods) != 2:
        raise ValueError('expected one initApplication(Application)')
    return methods[1].split('\n\n', 1)[0]


def verify(code):
    calls = re.findall(r'// Method ([^:]+):', code)
    required = ['isDynamicUpdateLibs', 'loadLibraryFromAppData', 'ohos/ace/adapter/AceEnv.getInstance',
                'setIsDynamicLoadLibs', 'setNativeAssetManager', 'setAssetsFileRelativePath',
                'setPackageName', 'launchApplication']
    if any(name not in calls for name in required):
        raise ValueError('missing startup call in initApplication')
    if any(calls.count(name) != 1 for name in ('setPackageName', 'isDynamicUpdateLibs', 'launchApplication')):
        raise ValueError('duplicate startup side effect')
    positions = [calls.index(name) for name in required]
    if positions != sorted(positions):
        raise ValueError('unexpected engine selection or module preload order')


def engine_choice(code):
    # Normalize constant pool indices only. Compare the actual conditional branches as well as the calls.
    prefix, marker, _ = code.partition('// String initApplication')
    if not marker:
        raise ValueError('missing engine selection boundary')
    return re.sub(r'\s+', ' ', re.sub(r'#\d+', '#', prefix))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--baseline', required=True, type=Path, help='unmodified Release adapter JAR')
    parser.add_argument('--candidate', required=True, type=Path, help='adapter JAR including the preload change')
    args = parser.parse_args()
    base = instructions(args.baseline)
    candidate = instructions(args.candidate)
    verify(candidate)
    if engine_choice(candidate) != engine_choice(base):
        raise ValueError('the dynamic-library choice differs from the Release baseline')
    print('Engine choice matches the baseline. Module paths and package are set before launch.')


if __name__ == '__main__':
    main()
