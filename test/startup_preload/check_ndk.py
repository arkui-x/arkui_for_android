# Copyright (c) 2026 Huawei Device Co., Ltd.
# SPDX-License-Identifier: Apache-2.0
"""Read a running Android test process. The fixture must extract its native libraries and ship Ace NDK."""
import argparse
from pathlib import PurePosixPath
import re
import shlex
import subprocess
import time


def shell(serial, *args):
    return subprocess.check_output(['adb', '-s', serial, 'shell', shlex.join(args)], text=True, timeout=15).strip()


def check(serial, package, expected):
    if not re.fullmatch(r'[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+', package):
        raise ValueError('expected an Android package name')
    pid = shell(serial, 'pidof', package)
    if not pid.isdigit():
        raise ValueError('start one main process before checking its mappings')
    proc = '/proc/' + pid
    # Require an actual engine mapping and an installed NDK file, so lack of access or a missing library
    # cannot produce a false pass for a lazy build. Use a device with permission to read the fixture maps.
    maps = shell(serial, 'cat', proc + '/maps')
    engines = {line.split()[-1] for line in maps.splitlines() if line.endswith('/libarkui_android.so')}
    if len(engines) != 1:
        raise ValueError('expected exactly one extracted engine in a running Stage fixture')
    library = str(PurePosixPath(engines.pop()).with_name('libace_ndk.so'))
    shell(serial, 'test', '-f', library)

    # Start after the main page is ready. The preload thread also owns the startup cache expiry timer.
    for attempt in range(30):
        threads = shell(serial, 'ps', '-T', '-p', pid, '-o', 'TID,NAME')
        if len(threads.splitlines()) < 2:
            raise RuntimeError('thread list unavailable')
        if 'ArkUIXAbcPreld' not in threads:
            break
        time.sleep(1)
    else:
        raise RuntimeError('preload worker did not exit')
    maps = shell(serial, 'cat', proc + '/maps')
    if shell(serial, 'pidof', package) != pid:
        raise RuntimeError('fixture restarted during the check')
    mapped = any(line.endswith('/libace_ndk.so') for line in maps.splitlines())
    if mapped != expected:
        raise RuntimeError('unexpected NDK mapping state')
    print('Ace NDK is packaged and ' + ('mapped.' if mapped else 'unmapped.'))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--package', required=True, help='running fixture with extracted libraries')
    parser.add_argument('--expect', choices=['unmapped', 'mapped'], required=True,
                        help='unmapped for the default SDK and an unused NDK, mapped after explicit loading or opt-in')
    args = parser.parse_args()
    check(args.serial, args.package, args.expect == 'mapped')


if __name__ == '__main__':
    main()
