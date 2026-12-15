# Copyright (c) 2026 Huawei Device Co., Ltd.
# SPDX-License-Identifier: Apache-2.0
"""Synthetic metadata fixtures; no application or SDK implementation is copied."""
import io
import zipfile

V1 = '{"version":"1.0"}'
V2 = '{"version":"2.0"}'
V0 = '{"version":"0.5"}'

scenarios = []
packs = {}


def pack(name, entries):
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, 'w', zipfile.ZIP_DEFLATED) as archive:
        archive.writestr('assets/probe_sentinel', 'local experiment')
        for key, value in entries.items():
            archive.writestr('assets/arkui-x/' + key, value)
    packs[name] = buffer.getvalue()


def scenario(name, assets, sandbox, expected):
    pack(name, assets)
    scenarios.append(dict(id=name, pack=name, sandbox=sandbox, expected=expected))


for case_id, metadata, decision in [
    ('newer', V2, True),
    ('equal', V1, False),
    ('older', V0, False),
    ('invalid', 'oops', False),
    ('missing-version', '{}', False),
]:
    scenario(case_id, {'arkui-x.json': V1}, {'arkui-x.json': metadata}, decision)
scenario('missing-sandbox', {'arkui-x.json': V1}, {}, False)
scenario('missing-asset', {}, {'arkui-x.json': V2}, False)
# Empty assets keep the baseline away from getApplicationContext; the candidate must fall back and log.
scenario('runtime-fallback', {}, {}, False)
scenario('nested', {'module/nested/arkui-x.json': V1}, {'module/nested/arkui-x.json': V2}, True)
scenario('suffix', {'module/my-arkui-x.json.extra': V1}, {'module/my-arkui-x.json.extra': V2}, True)
scenario('first-unmatched', {'a/arkui-x.json': V1, 'b/arkui-x.json': V1}, {'b/arkui-x.json': V2}, False)
scenario('first-older', {'a/arkui-x.json': V1, 'b/arkui-x.json': V1},
         {'a/arkui-x.json': V0, 'b/arkui-x.json': V2}, False)
scenario('dotted-dir', {'module.dot/arkui-x.json': V1}, {'module.dot/arkui-x.json': V2}, False)
scenario('resources-ignored', {'resources/arkui-x.json': V1}, {'resources/arkui-x.json': V2}, False)
scenario('systemres-ignored', {'systemres/arkui-x.json': V1}, {'systemres/arkui-x.json': V2}, False)
scenario('extensionless', {'module/LICENSE': 'text'}, {'module/LICENSE': 'text'}, False)
scenario('stale-sandbox', {'module/other.json': '{}'}, {'unused/arkui-x.json': V2}, False)
scenario('deep', {'a/' * 36 + 'arkui-x.json': V1}, {'a/' * 36 + 'arkui-x.json': V2}, True)
scenario('symlink-loop', {'plain/asset.bin': 'x'}, {}, False)
scenario('unreadable', {'arkui-x.json': V1}, {}, False)
scenario('wide', {'z/arkui-x.json': V1},
         {**{f'd{i:03d}/plain.bin': 'fixture' for i in range(48)}, 'z/arkui-x.json': V2}, True)
for tree, count in [('small', 30), ('large', 4800)]:
    tree_assets = {f'module{i}/ets/modules.abc': 'x' for i in range(7)}
    tree_assets.update({f'entry/resources/rawfile/media/f{i:05d}.bin': 'x' for i in range(count)})
    pack('none-' + tree, tree_assets)
