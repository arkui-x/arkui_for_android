# Copyright (c) 2026 Huawei Device Co., Ltd.
# SPDX-License-Identifier: Apache-2.0
"""Synthetic metadata fixtures; no application or SDK implementation is copied."""
import io
import zipfile

scenarios = []
packs = {}

def pack(name, entries):
    b = io.BytesIO()
    with zipfile.ZipFile(b, 'w', zipfile.ZIP_DEFLATED) as z:
        z.writestr('assets/probe_sentinel', 'local experiment')
        for key,value in entries.items(): z.writestr('assets/arkui-x/'+key, value)
    packs[name] = b.getvalue()

def scenario(name, assets, sandbox, expected):
    pack(name, assets)
    scenarios.append(dict(id=name,pack=name,sandbox=sandbox,expected=expected))

v1 = '{"version":"1.0"}'
v2 = '{"version":"2.0"}'
v0 = '{"version":"0.5"}'
for name,value,expected in [('newer',v2,True),('equal',v1,False),('older',v0,False),
                            ('invalid','oops',False),('missing-version','{}',False)]:
    scenario(name, {'arkui-x.json':v1}, {'arkui-x.json':value},expected)
scenario('missing-sandbox', {'arkui-x.json':v1},{},False)
scenario('missing-asset', {},{'arkui-x.json':v2},False)
# Empty assets keep the baseline away from getApplicationContext; the candidate must fall back and log.
scenario('runtime-fallback', {},{},False)
scenario('nested', {'module/nested/arkui-x.json':v1},{'module/nested/arkui-x.json':v2},True)
scenario('suffix', {'module/my-arkui-x.json.extra':v1},{'module/my-arkui-x.json.extra':v2},True)
scenario('first-unmatched', {'a/arkui-x.json':v1,'b/arkui-x.json':v1},{'b/arkui-x.json':v2},False)
scenario('first-older', {'a/arkui-x.json':v1,'b/arkui-x.json':v1},
         {'a/arkui-x.json':v0,'b/arkui-x.json':v2},False)
scenario('dotted-dir', {'module.dot/arkui-x.json':v1},{'module.dot/arkui-x.json':v2},False)
scenario('resources-ignored', {'resources/arkui-x.json':v1},{'resources/arkui-x.json':v2},False)
scenario('systemres-ignored', {'systemres/arkui-x.json':v1},{'systemres/arkui-x.json':v2},False)
scenario('extensionless', {'module/LICENSE':'text'},{'module/LICENSE':'text'},False)
scenario('stale-sandbox', {'module/other.json':'{}'},{'unused/arkui-x.json':v2},False)
scenario('deep', {'a/'*36+'arkui-x.json':v1},{'a/'*36+'arkui-x.json':v2},True)
scenario('symlink-loop',{'plain/asset.bin':'x'}, {},False)
scenario('unreadable',{'arkui-x.json':v1}, {},False)
scenario('wide',{'z/arkui-x.json':v1},
         {**{f'd{i:03d}/plain.bin':'fixture' for i in range(48)},'z/arkui-x.json':v2},True)
for tree,count in [('small',30),('large',4800)]:
    assets = {f'module{i}/ets/modules.abc':'x' for i in range(7)}
    assets.update({f'entry/resources/rawfile/media/f{i:05d}.bin':'x' for i in range(count)})
    pack('none-'+tree,assets)
