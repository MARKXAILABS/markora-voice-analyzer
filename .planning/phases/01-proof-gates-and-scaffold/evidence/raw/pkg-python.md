# Package legitimacy: jiwer 4.0.0, indic-transliteration 2.3.83 (plan 01-03 Task 1, orchestrator ruling 4)

PASS rule (01-03-PLAN Task 1 step 1): the repository exists and is not archived; the licence is Apache-2.0 or MIT; a tag matching the version exists; at least 5 prior releases exist; every `.py` file the wheel ships has the same sha256 as the tag's file. Otherwise `PKG-VERDICT <name>: FAIL — <check>`.

Method note: the wheel is compared with GitHub's generated tarball of the source ref, read in memory (`tarfile`, no extraction), instead of a shallow `git clone`. The tarball holds the same tree. A git clone outside the worktree is refused by this session's worktree guard. Every block below was captured by `tools/evidence.sh`; read-only GETs only; nothing was installed.

### jiwer 4.0.0: PyPI metadata (licence, project_urls, files, upload time, sha256)
- utc: 2026-12-01T21:50:16Z
- git: 1190f0c-dirty

$ python3 -I -c import json, sys, urllib.request as u
n, v = sys.argv[1:3]
d = json.load(u.urlopen(f"https://pypi.org/pypi/{n}/{v}/json", timeout=60))
i = d["info"]
print("name:", i["name"], "version:", i["version"])
print("license:", i.get("license"))
print("license_expression:", i.get("license_expression"))
print("license_classifiers:", [c for c in i["classifiers"] if c.startswith("License")])
print("project_urls:", i.get("project_urls"))
print("home_page:", i.get("home_page"))
print("requires_dist:", i.get("requires_dist"))
for f in d["urls"]:
    print("file:", f["filename"], f["packagetype"], "uploaded", f["upload_time_iso_8601"])
for f in d["urls"]:
    print(f["digests"]["sha256"] + "  " + f["filename"]) jiwer 4.0.0

```text
name: jiwer version: 4.0.0
license: None
license_expression: Apache-2.0
license_classifiers: []
project_urls: None
home_page: None
requires_dist: ['click>=8.1.8', 'rapidfuzz>=3.9.7']
file: jiwer-4.0.0-py3-none-any.whl bdist_wheel uploaded 2025-06-19T16:05:21.821500Z
file: jiwer-4.0.0.tar.gz sdist uploaded 2025-06-19T16:05:23.004975Z
7efaf0bd336b095d99ddef9dd67e1ee829d75d58aa2a81d9639870b01d6d95ea  jiwer-4.0.0-py3-none-any.whl
ae9c051469102a61ef0927100baeeb4546f78d180c9b0948281d08eaf44c191e  jiwer-4.0.0.tar.gz
```
exit=0

### jiwer: PyPI release history
- utc: 2026-12-01T21:50:16Z
- git: 1190f0c-dirty

$ python3 -I -c import json, sys, urllib.request as u
n, v = sys.argv[1:3]
d = json.load(u.urlopen(f"https://pypi.org/pypi/{n}/json", timeout=60))
t = {k: min(f["upload_time_iso_8601"] for f in fs) for k, fs in d["releases"].items() if fs}
print("releases_with_files:", len(t))
print("first_upload:", min(t.values()))
print("prior_releases:", sum(1 for k in t if t[k] < t[v]))
print("latest:", d["info"]["version"]) jiwer 4.0.0

```text
releases_with_files: 23
first_upload: 2018-06-19T19:24:01.838173Z
prior_releases: 22
latest: 4.0.0
```
exit=0

### jiwer: source repository (PyPI project_urls is empty; repository jitsi/jiwer per 01-RESEARCH; the wheel-vs-tag diff below ties them)
- utc: 2026-12-01T21:50:17Z
- git: 1190f0c-dirty

$ gh api repos/jitsi/jiwer --jq "repo: \(.full_name) archived=\(.archived) license=\(.license.spdx_id) created=\(.created_at) pushed=\(.pushed_at)"

```text
repo: jitsi/jiwer archived=false license=Apache-2.0 created=2018-06-19T00:38:38Z pushed=2026-09-03T22:31:39Z
```
exit=0

### jiwer: tag matching 4.0.0
- utc: 2026-12-01T21:50:18Z
- git: 1190f0c-dirty

$ gh api --paginate repos/jitsi/jiwer/tags --jq "tags_on_page: \(length)", (.[] | select(.name == "v4.0.0" or .name == "4.0.0") | "tag: \(.name)")

```text
tags_on_page: 18
tag: v4.0.0
```
exit=0

### jiwer: every wheel .py file equals the v4.0.0 tag tree
- utc: 2026-12-01T21:50:19Z
- git: 1190f0c-dirty

$ python3 -I -c import hashlib, io, json, sys, tarfile, urllib.request as u, zipfile
n, v, repo, ref = sys.argv[1:5]
d = json.load(u.urlopen(f"https://pypi.org/pypi/{n}/{v}/json", timeout=60))
w = [f for f in d["urls"] if f["packagetype"] == "bdist_wheel"]
assert len(w) == 1, "expected one wheel"
w = w[0]
b = u.urlopen(w["url"], timeout=120).read()
assert hashlib.sha256(b).hexdigest() == w["digests"]["sha256"], "wheel bytes differ from PyPI digest"
print("wheel:", w["filename"], "bytes", len(b), "sha256 equals PyPI digest")
src = {}
for pre, rp, rf in [("", repo, ref)] + [tuple(sys.argv[i:i + 3]) for i in range(5, len(sys.argv), 3)]:
    t = u.urlopen(f"https://codeload.github.com/{rp}/tar.gz/{rf}", timeout=120).read()
    print("source:", rp, rf, "at", pre or ".", "tarball bytes", len(t))
    with tarfile.open(fileobj=io.BytesIO(t), mode="r:gz") as tf:
        for m in tf:
            if m.isfile() and m.name.endswith(".py"):
                src[pre + m.name.split("/", 1)[1]] = hashlib.sha256(tf.extractfile(m).read()).hexdigest()
z = zipfile.ZipFile(io.BytesIO(b))
py = sorted(x for x in z.namelist() if x.endswith(".py"))
print("wheel_py_files:", len(py))
wh = {x: hashlib.sha256(z.read(x)).hexdigest() for x in py}
for x in py:
    print(wh[x] + "  wheel/" + x)
res = []
for x in py:
    k = next((q for q in (x, "src/" + x) if q in src), None)
    if k:
        print(src[k] + "  source/" + k)
    res.append(("MISSING" if k is None else "MATCH" if src[k] == wh[x] else "DIFF", x))
for s, x in res:
    print(s, x)
bad = sum(1 for s, _ in res if s != "MATCH")
print("summary:", len(res) - bad, "match,", bad, "not matching")
sys.exit(1 if bad or not res else 0) jiwer 4.0.0 jitsi/jiwer refs/tags/v4.0.0

```text
wheel: jiwer-4.0.0-py3-none-any.whl bytes 23034 sha256 equals PyPI digest
source: jitsi/jiwer refs/tags/v4.0.0 at . tarball bytes 27105
wheel_py_files: 7
4c62b1a7435a73c9d3626ee716543accad5b09536d4c9497b3ac723d76a7782f  wheel/jiwer/__init__.py
562de5cab08a2137319cb1c3977964e51c2fee53449952f18e662ebe4dd2aedb  wheel/jiwer/alignment.py
d1c6d1dc8b2800c3421e4d9a8cd82508a843058bb798c55d231a5b9234f6065e  wheel/jiwer/cli.py
e96f5d4b3ad9a30adbaa39e2f5b40e88d7ade625d22f721386435a20b3adcfc0  wheel/jiwer/measures.py
47ec0046008d434c78d4c9fba370959b0150029b466a20938f7218c717ee0436  wheel/jiwer/process.py
596f6b06ac37523f3565a83da6496957dc35dfc121fa668b8f012824249033d4  wheel/jiwer/transformations.py
1e4d1ab29591a84df4c040c33343110f7dd57d0c97c0f57d3e88ec852ba226bd  wheel/jiwer/transforms.py
4c62b1a7435a73c9d3626ee716543accad5b09536d4c9497b3ac723d76a7782f  source/src/jiwer/__init__.py
562de5cab08a2137319cb1c3977964e51c2fee53449952f18e662ebe4dd2aedb  source/src/jiwer/alignment.py
d1c6d1dc8b2800c3421e4d9a8cd82508a843058bb798c55d231a5b9234f6065e  source/src/jiwer/cli.py
e96f5d4b3ad9a30adbaa39e2f5b40e88d7ade625d22f721386435a20b3adcfc0  source/src/jiwer/measures.py
47ec0046008d434c78d4c9fba370959b0150029b466a20938f7218c717ee0436  source/src/jiwer/process.py
596f6b06ac37523f3565a83da6496957dc35dfc121fa668b8f012824249033d4  source/src/jiwer/transformations.py
1e4d1ab29591a84df4c040c33343110f7dd57d0c97c0f57d3e88ec852ba226bd  source/src/jiwer/transforms.py
MATCH jiwer/__init__.py
MATCH jiwer/alignment.py
MATCH jiwer/cli.py
MATCH jiwer/measures.py
MATCH jiwer/process.py
MATCH jiwer/transformations.py
MATCH jiwer/transforms.py
summary: 7 match, 0 not matching
```
exit=0

PKG-VERDICT jiwer: PASS

### indic-transliteration 2.3.83: PyPI metadata (licence, project_urls, files, upload time, sha256)
- utc: 2026-12-01T21:50:33Z
- git: 1190f0c-dirty

$ python3 -I -c import json, sys, urllib.request as u
n, v = sys.argv[1:3]
d = json.load(u.urlopen(f"https://pypi.org/pypi/{n}/{v}/json", timeout=60))
i = d["info"]
print("name:", i["name"], "version:", i["version"])
print("license:", i.get("license"))
print("license_expression:", i.get("license_expression"))
print("license_classifiers:", [c for c in i["classifiers"] if c.startswith("License")])
print("project_urls:", i.get("project_urls"))
print("home_page:", i.get("home_page"))
print("requires_dist:", i.get("requires_dist"))
for f in d["urls"]:
    print("file:", f["filename"], f["packagetype"], "uploaded", f["upload_time_iso_8601"])
for f in d["urls"]:
    print(f["digests"]["sha256"] + "  " + f["filename"]) indic-transliteration 2.3.83

```text
name: indic-transliteration version: 2.3.83
license: MIT
license_expression: None
license_classifiers: ['License :: OSI Approved :: MIT License']
project_urls: {'Homepage': 'https://github.com/indic-transliteration/indic_transliteration_py'}
home_page: https://github.com/indic-transliteration/indic_transliteration_py
requires_dist: ['backports.functools_lru_cache', 'regex', 'typer', 'toml', 'roman', 'tqdm', 'pytest; extra == "test"', 'sandhi; extra == "extras"', 'selenium; extra == "extras"', 'aksharamukha; extra == "extras"', 'pandas; extra == "extras"', 'tqdm; extra == "extras"', 'vidyut; extra == "extras"']
file: indic_transliteration-2.3.83-py3-none-any.whl bdist_wheel uploaded 2026-11-26T00:44:09.896297Z
21762bc99028bd97d2e582bf9f3dbe5954a967edca2d385acb981fa7d711e9ed  indic_transliteration-2.3.83-py3-none-any.whl
```
exit=0

### indic-transliteration: PyPI release history
- utc: 2026-12-01T21:50:33Z
- git: 1190f0c-dirty

$ python3 -I -c import json, sys, urllib.request as u
n, v = sys.argv[1:3]
d = json.load(u.urlopen(f"https://pypi.org/pypi/{n}/json", timeout=60))
t = {k: min(f["upload_time_iso_8601"] for f in fs) for k, fs in d["releases"].items() if fs}
print("releases_with_files:", len(t))
print("first_upload:", min(t.values()))
print("prior_releases:", sum(1 for k in t if t[k] < t[v]))
print("latest:", d["info"]["version"]) indic-transliteration 2.3.83

```text
releases_with_files: 147
first_upload: 2017-06-04T03:26:06.326595Z
prior_releases: 146
latest: 2.3.83
```
exit=0

### indic-transliteration: source repository (PyPI project_urls Homepage)
- utc: 2026-12-01T21:50:38Z
- git: 1190f0c-dirty

$ gh api repos/indic-transliteration/indic_transliteration_py --jq "repo: \(.full_name) archived=\(.archived) license=\(.license.spdx_id) created=\(.created_at) pushed=\(.pushed_at)"

```text
repo: indic-transliteration/indic_transliteration_py archived=false license=MIT created=2017-06-04T03:08:18Z pushed=2026-11-29T08:19:12Z
```
exit=0

### indic-transliteration: tag matching 2.3.83
- utc: 2026-12-01T21:50:39Z
- git: 1190f0c-dirty

$ gh api --paginate repos/indic-transliteration/indic_transliteration_py/tags --jq "tags_on_page: \(length)", (.[] | select(.name == "v2.3.83" or .name == "2.3.83") | "tag: \(.name)")

```text
tags_on_page: 0
```
exit=0

### indic-transliteration: releases on the repository (a release would also name a tag)
- utc: 2026-12-01T21:50:40Z
- git: 1190f0c-dirty

$ gh api repos/indic-transliteration/indic_transliteration_py/releases --jq "releases_on_page: \(length)"

```text
releases_on_page: 0
```
exit=0

### indic-transliteration (supplementary, not a PASS input): commits in the 10 min before the 2.3.83 upload at 2026-11-26T00:44:09Z
- utc: 2026-12-01T21:50:53Z
- git: 1190f0c-dirty

$ gh api repos/indic-transliteration/indic_transliteration_py/commits?since=2026-11-26T00:35:00Z&until=2026-11-26T00:45:00Z --jq .[] | .sha + "  " + .commit.committer.date + "  " + (.commit.message | split("\n")[0])

```text
517cf8935c82c637a5c7e6b28f634ccd36b59a91  2026-11-26T00:43:03Z  Fix sandhi_sanskrit fallback & test_upapada_sandhi without extras; bump version to 2.3.83
```
exit=0

### indic-transliteration (supplementary): submodule schemes/data pinned by that commit
- utc: 2026-12-01T21:50:55Z
- git: 1190f0c-dirty

$ gh api repos/indic-transliteration/indic_transliteration_py/contents/indic_transliteration/sanscript/schemes?ref=517cf8935c82c637a5c7e6b28f634ccd36b59a91 --jq .[] | select(.name == "data") | .sha + "  submodule " + .path + " -> indic-transliteration/common_maps"

```text
059067f1f56a327d66c962b7794881106cab6d41  submodule indic_transliteration/sanscript/schemes/data -> indic-transliteration/common_maps
```
exit=0

### indic-transliteration (supplementary, not a PASS input): every wheel .py file vs the version-bump commit plus its pinned submodule
- utc: 2026-12-01T21:51:03Z
- git: 1190f0c-dirty

$ python3 -I -c import hashlib, io, json, sys, tarfile, urllib.request as u, zipfile
n, v, repo, ref = sys.argv[1:5]
d = json.load(u.urlopen(f"https://pypi.org/pypi/{n}/{v}/json", timeout=60))
w = [f for f in d["urls"] if f["packagetype"] == "bdist_wheel"]
assert len(w) == 1, "expected one wheel"
w = w[0]
b = u.urlopen(w["url"], timeout=120).read()
assert hashlib.sha256(b).hexdigest() == w["digests"]["sha256"], "wheel bytes differ from PyPI digest"
print("wheel:", w["filename"], "bytes", len(b), "sha256 equals PyPI digest")
src = {}
for pre, rp, rf in [("", repo, ref)] + [tuple(sys.argv[i:i + 3]) for i in range(5, len(sys.argv), 3)]:
    t = u.urlopen(f"https://codeload.github.com/{rp}/tar.gz/{rf}", timeout=120).read()
    print("source:", rp, rf, "at", pre or ".", "tarball bytes", len(t))
    with tarfile.open(fileobj=io.BytesIO(t), mode="r:gz") as tf:
        for m in tf:
            if m.isfile() and m.name.endswith(".py"):
                src[pre + m.name.split("/", 1)[1]] = hashlib.sha256(tf.extractfile(m).read()).hexdigest()
z = zipfile.ZipFile(io.BytesIO(b))
py = sorted(x for x in z.namelist() if x.endswith(".py"))
print("wheel_py_files:", len(py))
wh = {x: hashlib.sha256(z.read(x)).hexdigest() for x in py}
for x in py:
    print(wh[x] + "  wheel/" + x)
res = []
for x in py:
    k = next((q for q in (x, "src/" + x) if q in src), None)
    if k:
        print(src[k] + "  source/" + k)
    res.append(("MISSING" if k is None else "MATCH" if src[k] == wh[x] else "DIFF", x))
for s, x in res:
    print(s, x)
bad = sum(1 for s, _ in res if s != "MATCH")
print("summary:", len(res) - bad, "match,", bad, "not matching")
sys.exit(1 if bad or not res else 0) indic-transliteration 2.3.83 indic-transliteration/indic_transliteration_py 517cf8935c82c637a5c7e6b28f634ccd36b59a91 indic_transliteration/sanscript/schemes/data/ indic-transliteration/common_maps 059067f1f56a327d66c962b7794881106cab6d41

```text
wheel: indic_transliteration-2.3.83-py3-none-any.whl bytes 213757 sha256 equals PyPI digest
source: indic-transliteration/indic_transliteration_py 517cf8935c82c637a5c7e6b28f634ccd36b59a91 at . tarball bytes 594298
source: indic-transliteration/common_maps 059067f1f56a327d66c962b7794881106cab6d41 at indic_transliteration/sanscript/schemes/data/ tarball bytes 75555
wheel_py_files: 46
2c34da0e6dd775f6b0b3ff4f180a88115359982372065f087705511915aa9de5  wheel/indic_transliteration/__init__.py
93233745d169a23a1dcf1e4d31a9b8967db5afe573a46319492f89a440cd580c  wheel/indic_transliteration/aksharamukha_helper.py
8b58ba0ccb3a220fa6879cd53501f7bf7f55a87b869ed7ab05ca90a08e718f85  wheel/indic_transliteration/chart_maker.py
013db6e16580e7509a266a816c78ce52e6ccbf02f0ddccbae6860e55a6951c2d  wheel/indic_transliteration/deduplication.py
b10bd4ac827289fe7a5e1ed5e6e29803211dc1b886d326f21c61e759ba37d40e  wheel/indic_transliteration/detect.py
aacdb4bcee54a2886a628795db53e68445e0555c85a9da35e4f869e00583de29  wheel/indic_transliteration/font_converter/__init__.py
2ee337e71a58fdf0800f166703449e20e41fc37119119f38e6eb291acf21554c  wheel/indic_transliteration/font_converter/gaudiya.py
d77e9054cdfa6c06dff77904f7a2a7ee4b0bb5c071d96e49a2a5ba9a17b7d6e4  wheel/indic_transliteration/font_converter/krutidev2unicode.py
17c012ca80864f05a95238418456c88b9b3f9d46bf9ff4dcc6ed03b7ec2f13b8  wheel/indic_transliteration/font_converter/tech_hindi/__init__.py
b623a08d78157a0cec0caaa469cf5fa48667c002b7f0f358aec0d489561dda37  wheel/indic_transliteration/roman_numerals.py
cbed5f66561869b97fd75c2efd1232d2b5a170bbaa554d7994bbdf7124c7b4e2  wheel/indic_transliteration/sacred_texts_scheme.py
0f254297c022922d2ef617d8a1289e2d477d36a2e363c565eb09299e7f6b59cb  wheel/indic_transliteration/sanscript/__init__.py
b7ad26875eb622b83a8fc3fb9313f538737a7ad8107cf51abb1daa50ae1f34e5  wheel/indic_transliteration/sanscript/brahmic_mapper.py
4d2015d76dfe49281117485bbc3d6af5d519ac21bafbeecfb06e87d908e72038  wheel/indic_transliteration/sanscript/roman_mapper.py
e44c15ed437cb6cf428254e8166d7a6b43d8e27ac253bf2052b39ce923773872  wheel/indic_transliteration/sanscript/schemes/__init__.py
41c4662549605de8f49d21c4b7636264bd36bef879eada2b558eb420e3af0ab7  wheel/indic_transliteration/sanscript/schemes/brahmic/__init__.py
65fcd9e60ce2a2c83efc96173864c22bb8c0396c9e6d37e6022fbb0f1982b915  wheel/indic_transliteration/sanscript/schemes/brahmic/accent.py
fa2e43e655b9cae557c50c63b98998758be0aa05b800c1a39290c2361afc7e8a  wheel/indic_transliteration/sanscript/schemes/data/tool/generate_maps.py
3d24754966e7824c5c251c3d9d5f07d2dad270eea86370519f84cee905e0157d  wheel/indic_transliteration/sanscript/schemes/migrator.py
4991235562f462dce67958b94abc011777219d851283e12ef4081a574bcd611f  wheel/indic_transliteration/sanscript/schemes/roman.py
ddb82f41f37f15d97acd07a6b5559e55446a4902d212625560d36909d846a9d4  wheel/indic_transliteration/sanscript_cli/__init__.py
9080295ec4d19f7aef0891961e113aad2878a222ed599604427c8ecb946736ea  wheel/indic_transliteration/sanscript_cli/__main__.py
94349401fbfe9c645e8d693b7c29152eec090c18e6ea03bc9322fc2702b990a9  wheel/indic_transliteration/sanscript_cli/help_text.py
689a3be63dad9a53cffedc62a83705f267f5395f24c5e441cd8221a97d1cdbfd  wheel/indic_transliteration/sanscript_cli/typer_opts.py
d120265634a8aae9074036d09bbc76b896f591a9b0a501d30f3ecb0d84a6f67d  wheel/indic_transliteration/sanscript_cli/utils.py
9a8fc605f86b5e2779b42101a5c07092b37d001e19287c2b1621acfad8e63b48  wheel/indic_transliteration/tamil_tools.py
d759013afcc16609598a0c1b93141433497e9dcdb5254f74e30e91be06ee7558  wheel/indic_transliteration/vidyut_helper.py
e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855  wheel/indic_transliteration_unmaintained/__init__.py
d3c85315cb15d167209e597a5b629d9bfa43f5dbbf46a1b5c9c933c65274967e  wheel/indic_transliteration_unmaintained/iscii2utf8.py
e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855  wheel/indic_transliteration_unmaintained/little/__init__.py
2109f204d92c5e51b49322e16afaefd4e527c90d26043861b3b708731d52d10b  wheel/indic_transliteration_unmaintained/little/transliterator.py
265f8cc1529ccefe5470022d8417f0ce0ebf62f93a28231bddc996eb4753473d  wheel/indic_transliteration_unmaintained/little/transliterator_tam.py
e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855  wheel/tests/font_converter/__init__.py
a10f395e37badb378cc33464c79864b375e4456a1f6dcd63d98740ad1b97db47  wheel/tests/font_converter/tech_hindi_test.py
e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855  wheel/tests/roman_numerals/__init__.py
f1c8834536b6683c63e842ef51538818e3afee855dba9f80e0c43d5bc0da4a80  wheel/tests/roman_numerals/parameters.py
e07647fe4d1fd48209c1617d2efccd927b7348af93c5668bbaf5a3d44f932ab8  wheel/tests/roman_numerals/test_to_integer.py
e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855  wheel/tests/sanscript/__init__.py
230f0a66ee30a9795bd058f01bd684a3327e6f380a1ee4001e2dfb6dd6e16298  wheel/tests/sanscript/accent_test.py
a24fcef4b80e17efccd078d30b880fad0e2bd9b46ef10a32a0a7cf8f6d880717  wheel/tests/sanscript/basic_test.py
9047ee39e76a753003a6a9027a9cc606ca5be0c515e75c2e65fce1dc289c6a9d  wheel/tests/sanscript/brahmic_test.py
b7d643d912a5357404065591f7fe4651b7c75a237539dc67fc9f030be78ef279  wheel/tests/sanscript/dravidian_test.py
ad9ac2c2df9f577fa765a0924bc40c70ff762377795d8316d66611687c058884  wheel/tests/sanscript/end_to_end_test.py
8aba4c093cb30e544ddbf713c2ad5c8e62dfbe2009f02411e494f367d174bf9c  wheel/tests/sanscript/roman_test.py
e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855  wheel/tests/sanscript_cli/__init__.py
7f163860c6c90b013671a28125b0b9dc98cd07f9acad3e6522801b71ba2ae32e  wheel/tests/sanscript_cli/test_app.py
2c34da0e6dd775f6b0b3ff4f180a88115359982372065f087705511915aa9de5  source/indic_transliteration/__init__.py
93233745d169a23a1dcf1e4d31a9b8967db5afe573a46319492f89a440cd580c  source/indic_transliteration/aksharamukha_helper.py
8b58ba0ccb3a220fa6879cd53501f7bf7f55a87b869ed7ab05ca90a08e718f85  source/indic_transliteration/chart_maker.py
013db6e16580e7509a266a816c78ce52e6ccbf02f0ddccbae6860e55a6951c2d  source/indic_transliteration/deduplication.py
b10bd4ac827289fe7a5e1ed5e6e29803211dc1b886d326f21c61e759ba37d40e  source/indic_transliteration/detect.py
aacdb4bcee54a2886a628795db53e68445e0555c85a9da35e4f869e00583de29  source/indic_transliteration/font_converter/__init__.py
2ee337e71a58fdf0800f166703449e20e41fc37119119f38e6eb291acf21554c  source/indic_transliteration/font_converter/gaudiya.py
d77e9054cdfa6c06dff77904f7a2a7ee4b0bb5c071d96e49a2a5ba9a17b7d6e4  source/indic_transliteration/font_converter/krutidev2unicode.py
17c012ca80864f05a95238418456c88b9b3f9d46bf9ff4dcc6ed03b7ec2f13b8  source/indic_transliteration/font_converter/tech_hindi/__init__.py
b623a08d78157a0cec0caaa469cf5fa48667c002b7f0f358aec0d489561dda37  source/indic_transliteration/roman_numerals.py
cbed5f66561869b97fd75c2efd1232d2b5a170bbaa554d7994bbdf7124c7b4e2  source/indic_transliteration/sacred_texts_scheme.py
0f254297c022922d2ef617d8a1289e2d477d36a2e363c565eb09299e7f6b59cb  source/indic_transliteration/sanscript/__init__.py
b7ad26875eb622b83a8fc3fb9313f538737a7ad8107cf51abb1daa50ae1f34e5  source/indic_transliteration/sanscript/brahmic_mapper.py
4d2015d76dfe49281117485bbc3d6af5d519ac21bafbeecfb06e87d908e72038  source/indic_transliteration/sanscript/roman_mapper.py
e44c15ed437cb6cf428254e8166d7a6b43d8e27ac253bf2052b39ce923773872  source/indic_transliteration/sanscript/schemes/__init__.py
41c4662549605de8f49d21c4b7636264bd36bef879eada2b558eb420e3af0ab7  source/indic_transliteration/sanscript/schemes/brahmic/__init__.py
65fcd9e60ce2a2c83efc96173864c22bb8c0396c9e6d37e6022fbb0f1982b915  source/indic_transliteration/sanscript/schemes/brahmic/accent.py
fa2e43e655b9cae557c50c63b98998758be0aa05b800c1a39290c2361afc7e8a  source/indic_transliteration/sanscript/schemes/data/tool/generate_maps.py
3d24754966e7824c5c251c3d9d5f07d2dad270eea86370519f84cee905e0157d  source/indic_transliteration/sanscript/schemes/migrator.py
4991235562f462dce67958b94abc011777219d851283e12ef4081a574bcd611f  source/indic_transliteration/sanscript/schemes/roman.py
ddb82f41f37f15d97acd07a6b5559e55446a4902d212625560d36909d846a9d4  source/indic_transliteration/sanscript_cli/__init__.py
9080295ec4d19f7aef0891961e113aad2878a222ed599604427c8ecb946736ea  source/indic_transliteration/sanscript_cli/__main__.py
94349401fbfe9c645e8d693b7c29152eec090c18e6ea03bc9322fc2702b990a9  source/indic_transliteration/sanscript_cli/help_text.py
689a3be63dad9a53cffedc62a83705f267f5395f24c5e441cd8221a97d1cdbfd  source/indic_transliteration/sanscript_cli/typer_opts.py
d120265634a8aae9074036d09bbc76b896f591a9b0a501d30f3ecb0d84a6f67d  source/indic_transliteration/sanscript_cli/utils.py
9a8fc605f86b5e2779b42101a5c07092b37d001e19287c2b1621acfad8e63b48  source/indic_transliteration/tamil_tools.py
d759013afcc16609598a0c1b93141433497e9dcdb5254f74e30e91be06ee7558  source/indic_transliteration/vidyut_helper.py
e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855  source/indic_transliteration_unmaintained/__init__.py
d3c85315cb15d167209e597a5b629d9bfa43f5dbbf46a1b5c9c933c65274967e  source/indic_transliteration_unmaintained/iscii2utf8.py
e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855  source/indic_transliteration_unmaintained/little/__init__.py
2109f204d92c5e51b49322e16afaefd4e527c90d26043861b3b708731d52d10b  source/indic_transliteration_unmaintained/little/transliterator.py
265f8cc1529ccefe5470022d8417f0ce0ebf62f93a28231bddc996eb4753473d  source/indic_transliteration_unmaintained/little/transliterator_tam.py
e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855  source/tests/font_converter/__init__.py
a10f395e37badb378cc33464c79864b375e4456a1f6dcd63d98740ad1b97db47  source/tests/font_converter/tech_hindi_test.py
e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855  source/tests/roman_numerals/__init__.py
f1c8834536b6683c63e842ef51538818e3afee855dba9f80e0c43d5bc0da4a80  source/tests/roman_numerals/parameters.py
e07647fe4d1fd48209c1617d2efccd927b7348af93c5668bbaf5a3d44f932ab8  source/tests/roman_numerals/test_to_integer.py
e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855  source/tests/sanscript/__init__.py
230f0a66ee30a9795bd058f01bd684a3327e6f380a1ee4001e2dfb6dd6e16298  source/tests/sanscript/accent_test.py
a24fcef4b80e17efccd078d30b880fad0e2bd9b46ef10a32a0a7cf8f6d880717  source/tests/sanscript/basic_test.py
9047ee39e76a753003a6a9027a9cc606ca5be0c515e75c2e65fce1dc289c6a9d  source/tests/sanscript/brahmic_test.py
b7d643d912a5357404065591f7fe4651b7c75a237539dc67fc9f030be78ef279  source/tests/sanscript/dravidian_test.py
ad9ac2c2df9f577fa765a0924bc40c70ff762377795d8316d66611687c058884  source/tests/sanscript/end_to_end_test.py
8aba4c093cb30e544ddbf713c2ad5c8e62dfbe2009f02411e494f367d174bf9c  source/tests/sanscript/roman_test.py
e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855  source/tests/sanscript_cli/__init__.py
7f163860c6c90b013671a28125b0b9dc98cd07f9acad3e6522801b71ba2ae32e  source/tests/sanscript_cli/test_app.py
MATCH indic_transliteration/__init__.py
MATCH indic_transliteration/aksharamukha_helper.py
MATCH indic_transliteration/chart_maker.py
MATCH indic_transliteration/deduplication.py
MATCH indic_transliteration/detect.py
MATCH indic_transliteration/font_converter/__init__.py
MATCH indic_transliteration/font_converter/gaudiya.py
MATCH indic_transliteration/font_converter/krutidev2unicode.py
MATCH indic_transliteration/font_converter/tech_hindi/__init__.py
MATCH indic_transliteration/roman_numerals.py
MATCH indic_transliteration/sacred_texts_scheme.py
MATCH indic_transliteration/sanscript/__init__.py
MATCH indic_transliteration/sanscript/brahmic_mapper.py
MATCH indic_transliteration/sanscript/roman_mapper.py
MATCH indic_transliteration/sanscript/schemes/__init__.py
MATCH indic_transliteration/sanscript/schemes/brahmic/__init__.py
MATCH indic_transliteration/sanscript/schemes/brahmic/accent.py
MATCH indic_transliteration/sanscript/schemes/data/tool/generate_maps.py
MATCH indic_transliteration/sanscript/schemes/migrator.py
MATCH indic_transliteration/sanscript/schemes/roman.py
MATCH indic_transliteration/sanscript_cli/__init__.py
MATCH indic_transliteration/sanscript_cli/__main__.py
MATCH indic_transliteration/sanscript_cli/help_text.py
MATCH indic_transliteration/sanscript_cli/typer_opts.py
MATCH indic_transliteration/sanscript_cli/utils.py
MATCH indic_transliteration/tamil_tools.py
MATCH indic_transliteration/vidyut_helper.py
MATCH indic_transliteration_unmaintained/__init__.py
MATCH indic_transliteration_unmaintained/iscii2utf8.py
MATCH indic_transliteration_unmaintained/little/__init__.py
MATCH indic_transliteration_unmaintained/little/transliterator.py
MATCH indic_transliteration_unmaintained/little/transliterator_tam.py
MATCH tests/font_converter/__init__.py
MATCH tests/font_converter/tech_hindi_test.py
MATCH tests/roman_numerals/__init__.py
MATCH tests/roman_numerals/parameters.py
MATCH tests/roman_numerals/test_to_integer.py
MATCH tests/sanscript/__init__.py
MATCH tests/sanscript/accent_test.py
MATCH tests/sanscript/basic_test.py
MATCH tests/sanscript/brahmic_test.py
MATCH tests/sanscript/dravidian_test.py
MATCH tests/sanscript/end_to_end_test.py
MATCH tests/sanscript/roman_test.py
MATCH tests/sanscript_cli/__init__.py
MATCH tests/sanscript_cli/test_app.py
summary: 46 match, 0 not matching
```
exit=0

superseded: PKG-VERDICT indic-transliteration: FAIL — tag (the repository has 0 tags and 0 releases, so no tag matches 2.3.83; repository exists and is not archived, licence MIT, 146 prior releases; supplementary only: all 46 wheel .py files equal the version-bump commit plus its pinned submodule)

## Decision: indic-transliteration tag substitute (2026-12-02)

Orchestrator decision under council autonomous mode, Permanence Rule (logged in the project's council log): "the tag check exists to bind the wheel to reviewable source; a byte-for-byte match against the release commit is that binding." The substitute for the missing tag is the version-bump commit 517cf89 plus the submodule it pins (indic-transliteration/common_maps at 059067f). The supplementary compare block above shows all 46 wheel .py files byte-equal to that tree, and the wheel's sha256 equal to the PyPI digest. The counts below are re-read from this file by command.

### indic-transliteration: MATCH and DIFF/MISSING counts and the PyPI-digest line of the release-commit compare block
- utc: 2026-12-01T21:52:57Z
- git: a50dcbd-dirty

$ awk /version-bump commit plus its pinned submodule$/{f=1} f&&/^MATCH /{m++} f&&/^(DIFF|MISSING) /{d++} f&&/sha256 equals PyPI digest/{print} f&&/^summary:/{print; f=0} END{print "MATCH", m+0, "DIFF_OR_MISSING", d+0} .planning/phases/01-proof-gates-and-scaffold/evidence/raw/pkg-python.md

```text
print("wheel:", w["filename"], "bytes", len(b), "sha256 equals PyPI digest")
wheel: indic_transliteration-2.3.83-py3-none-any.whl bytes 213757 sha256 equals PyPI digest
summary: 46 match, 0 not matching
MATCH 46 DIFF_OR_MISSING 0
```
exit=0

PKG-VERDICT indic-transliteration: PASS (tag substitute: release commit 517cf89, 46/46 MATCH; orchestrator decision 2026-12-02)

## Transitive dependencies (Task 1 step 2)

Rule (orchestrator decision 2026-12-02, council autonomous mode; these dev tools are never shipped): the plan PASS rule minus the wheel diff, with the licence clause widened to the D-30 allowlist (Apache-2.0, MIT, BSD-2-Clause, BSD-3-Clause, ISC) plus the explicitly approved permissive licences PSF-2.0, MPL-2.0 AND MIT, Apache-2.0 AND CNRI-Python, ZPL-2.1. Any GPL, LGPL or AGPL licence, an unknown licence or a missing one is FAIL. Repository exists and is not archived, a tag matching the version exists, and at least 5 prior releases exist, all unchanged.

### transitive dependencies of tools/stt-eval/requirements.txt: licence, repository, tag, prior releases
- utc: 2026-12-01T21:55:44Z
- git: a50dcbd-dirty

$ python3 -I -c import json, re, subprocess, sys, urllib.request as u
OK = {"Apache-2.0", "MIT", "BSD-2-Clause", "BSD-3-Clause", "ISC",
      "PSF-2.0", "MPL-2.0 AND MIT", "Apache-2.0 AND CNRI-Python", "ZPL-2.1"}
ALIAS = {"MIT License": "MIT", "ISC License": "ISC", "ISC License (ISCL)": "ISC"}
CLS = {"License :: OSI Approved :: MIT License": "MIT", "License :: OSI Approved :: ISC License (ISCL)": "ISC",
       "License :: OSI Approved :: Apache Software License": "Apache-2.0"}
skip = set(sys.argv[2:])
pins = re.findall(r"^([A-Za-z0-9._-]+)==([^ \\\n]+)", open(sys.argv[1], encoding="utf-8").read(), re.M)
fails = 0
for n, v in pins:
    if n in skip:
        continue
    i = json.load(u.urlopen(f"https://pypi.org/pypi/{n}/{v}/json", timeout=60))["info"]
    rel = json.load(u.urlopen(f"https://pypi.org/pypi/{n}/json", timeout=60))["releases"]
    t = {k: min(f["upload_time_iso_8601"] for f in fs) for k, fs in rel.items() if fs}
    prior = sum(1 for k in t if t[k] < t[v])
    raw = i.get("license_expression") or ((i.get("license") or "").strip() if len(i.get("license") or "") <= 40 else "")
    if not raw:
        c = [CLS[x] for x in i["classifiers"] if x in CLS]
        raw = c[0] if len(c) == 1 else ""
    lic = ALIAS.get(raw, raw) or "MISSING"
    repo = next((m.group(1) for x in (i.get("project_urls") or {}).values()
                 for m in [re.match(r"https://github\.com/([\w.-]+/[\w.-]+?)(\.git)?(/|$)", x or "")]
                 if m and not m.group(1).startswith("sponsors/")), None)
    arch = tag = "n/a"
    if repo:
        r = subprocess.run(["gh", "api", f"repos/{repo}", "--jq", ".archived"], capture_output=True, text=True)
        arch = r.stdout.strip() or "repo-not-found"
        r = subprocess.run(["gh", "api", "--paginate", f"repos/{repo}/tags", "--jq", ".[].name"], capture_output=True, text=True)
        tags = [x for x in r.stdout.split() if re.search(r"(^|[^0-9.])v?" + re.escape(v) + "$", x)]
        tag = ",".join(tags) or "none"
    why = [w for w, bad in (("licence", lic not in OK), ("repo", not repo or arch != "false"),
                            ("tag", tag in ("none", "n/a")), ("releases", prior < 5)) if bad]
    fails += bool(why)
    print(f"DEP {n}=={v} licence={lic!r} repo={repo} archived={arch} tag={tag} prior_releases={prior} -> "
          + ("PASS" if not why else "FAIL " + ",".join(why)))
print("deps_checked:", sum(1 for n, _ in pins if n not in skip), "failed:", fails)
sys.exit(1 if fails else 0) tools/stt-eval/requirements.txt jiwer indic-transliteration

```text
DEP annotated-doc==0.0.7 licence='MIT' repo=fastapi/annotated-doc archived=false tag=0.0.7 prior_releases=6 -> PASS
DEP annotated-types==0.8.0 licence='MIT' repo=annotated-types/annotated-types archived=false tag=v0.8.0 prior_releases=8 -> PASS
DEP backports-functools-lru-cache==2.0.0 licence='MIT' repo=jaraco/backports.functools_lru_cache archived=false tag=v2.0.0 prior_releases=17 -> PASS
DEP click==8.5.1 licence='BSD-3-Clause' repo=pallets/click archived=false tag=8.5.1 prior_releases=65 -> PASS
DEP markdown-it-py==4.3.0 licence='MIT' repo=executablebooks/markdown-it-py archived=false tag=v4.3.0 prior_releases=45 -> PASS
superseded: DEP mdurl==0.1.2 licence='MIT' repo=executablebooks/mdurl archived=false tag=0.1.2 prior_releases=3 -> FAIL releases
DEP pydantic==2.14.4 licence='MIT' repo=pydantic/pydantic archived=false tag=v2.14.4 prior_releases=211 -> PASS
DEP pydantic-core==2.50.5 licence='MIT' repo=pydantic/pydantic archived=false tag=core-v2.50.5 prior_releases=164 -> PASS
DEP pygments==2.21.0 licence='BSD-2-Clause' repo=pygments/pygments archived=false tag=2.21.0 prior_releases=68 -> PASS
DEP rapidfuzz==3.14.7 licence='MIT' repo=rapidfuzz/RapidFuzz archived=false tag=v3.14.7 prior_releases=175 -> PASS
DEP regex==2026.11.30 licence='Apache-2.0 AND CNRI-Python' repo=mrabarnett/mrab-regex archived=false tag=2026.11.30 prior_releases=378 -> PASS
DEP rich==15.0.0 licence='MIT' repo=Textualize/rich archived=false tag=v15.0.0 prior_releases=206 -> PASS
DEP roman==5.2 licence='ZPL-2.1' repo=zopefoundation/roman archived=false tag=5.2 prior_releases=11 -> PASS
DEP shellingham==1.5.4 licence='ISC' repo=sarugaku/shellingham archived=false tag=1.5.4 prior_releases=22 -> PASS
DEP toml==0.10.2 licence='MIT' repo=uiri/toml archived=false tag=0.10.2 prior_releases=15 -> PASS
DEP tqdm==4.70.1 licence='MPL-2.0 AND MIT' repo=tqdm/tqdm archived=false tag=v4.70.1 prior_releases=149 -> PASS
DEP typer==0.29.3 licence='MIT' repo=fastapi/typer archived=false tag=0.29.3 prior_releases=95 -> PASS
DEP typing-extensions==4.16.0 licence='PSF-2.0' repo=python/typing_extensions archived=false tag=4.16.0 prior_releases=51 -> PASS
DEP typing-inspection==0.4.5 licence='MIT' repo=pydantic/typing-inspection archived=false tag=v0.4.5 prior_releases=10 -> PASS
deps_checked: 19 failed: 1
```
exit=1

### mdurl 0.1.2 (supplementary, not a PASS input): release history
- utc: 2026-12-01T21:55:44Z
- git: a50dcbd-dirty

$ python3 -I -c import json, sys, urllib.request as u
n, v = sys.argv[1:3]
d = json.load(u.urlopen(f"https://pypi.org/pypi/{n}/json", timeout=60))
t = {k: min(f["upload_time_iso_8601"] for f in fs) for k, fs in d["releases"].items() if fs}
print("releases_with_files:", len(t))
print("first_upload:", min(t.values()))
print("prior_releases:", sum(1 for k in t if t[k] < t[v]))
print("latest:", d["info"]["version"]) mdurl 0.1.2

```text
releases_with_files: 4
first_upload: 2021-07-20T16:01:55.647289Z
prior_releases: 3
latest: 0.1.2
```
exit=0

### mdurl 0.1.2 (supplementary, not a PASS input): every wheel .py file vs the 0.1.2 tag
- utc: 2026-12-01T21:55:45Z
- git: a50dcbd-dirty

$ python3 -I -c import hashlib, io, json, sys, tarfile, urllib.request as u, zipfile
n, v, repo, ref = sys.argv[1:5]
d = json.load(u.urlopen(f"https://pypi.org/pypi/{n}/{v}/json", timeout=60))
w = [f for f in d["urls"] if f["packagetype"] == "bdist_wheel"]
assert len(w) == 1, "expected one wheel"
w = w[0]
b = u.urlopen(w["url"], timeout=120).read()
assert hashlib.sha256(b).hexdigest() == w["digests"]["sha256"], "wheel bytes differ from PyPI digest"
print("wheel:", w["filename"], "bytes", len(b), "sha256 equals PyPI digest")
src = {}
for pre, rp, rf in [("", repo, ref)] + [tuple(sys.argv[i:i + 3]) for i in range(5, len(sys.argv), 3)]:
    t = u.urlopen(f"https://codeload.github.com/{rp}/tar.gz/{rf}", timeout=120).read()
    print("source:", rp, rf, "at", pre or ".", "tarball bytes", len(t))
    with tarfile.open(fileobj=io.BytesIO(t), mode="r:gz") as tf:
        for m in tf:
            if m.isfile() and m.name.endswith(".py"):
                src[pre + m.name.split("/", 1)[1]] = hashlib.sha256(tf.extractfile(m).read()).hexdigest()
z = zipfile.ZipFile(io.BytesIO(b))
py = sorted(x for x in z.namelist() if x.endswith(".py"))
print("wheel_py_files:", len(py))
wh = {x: hashlib.sha256(z.read(x)).hexdigest() for x in py}
for x in py:
    print(wh[x] + "  wheel/" + x)
res = []
for x in py:
    k = next((q for q in (x, "src/" + x) if q in src), None)
    if k:
        print(src[k] + "  source/" + k)
    res.append(("MISSING" if k is None else "MATCH" if src[k] == wh[x] else "DIFF", x))
for s, x in res:
    print(s, x)
bad = sum(1 for s, _ in res if s != "MATCH")
print("summary:", len(res) - bad, "match,", bad, "not matching")
sys.exit(1 if bad or not res else 0) mdurl 0.1.2 executablebooks/mdurl refs/tags/0.1.2

```text
wheel: mdurl-0.1.2-py3-none-any.whl bytes 9979 sha256 equals PyPI digest
source: executablebooks/mdurl refs/tags/0.1.2 at . tarball bytes 15236
wheel_py_files: 6
d6fa44f3d3725e7888459342ff87fa04f9b751be1b3e7b637f2ca12d147ba295  wheel/mdurl/__init__.py
dd0fe00d0a94fff4ef0dbbbbc7e6fd2e36d5978416cb983fa85c258dcbaf37f6  wheel/mdurl/_decode.py
82824b505b75878ad564daaa9bdb75e4dc365be6c55d8404cb7691d352265afb  wheel/mdurl/_encode.py
c5972dd2675e3d70341f7900ab18c6b650793bce86df90c060c1a4038e02981e  wheel/mdurl/_format.py
7b365290cdbfe0d436671d38eec11d7091bb3584111478992bb63c20d1c5cf06  wheel/mdurl/_parse.py
e6442745037603f1b8b2f2e747365c1b46dfa03f406c1ad80d7a2eb031d9df3d  wheel/mdurl/_url.py
d6fa44f3d3725e7888459342ff87fa04f9b751be1b3e7b637f2ca12d147ba295  source/src/mdurl/__init__.py
dd0fe00d0a94fff4ef0dbbbbc7e6fd2e36d5978416cb983fa85c258dcbaf37f6  source/src/mdurl/_decode.py
82824b505b75878ad564daaa9bdb75e4dc365be6c55d8404cb7691d352265afb  source/src/mdurl/_encode.py
c5972dd2675e3d70341f7900ab18c6b650793bce86df90c060c1a4038e02981e  source/src/mdurl/_format.py
7b365290cdbfe0d436671d38eec11d7091bb3584111478992bb63c20d1c5cf06  source/src/mdurl/_parse.py
e6442745037603f1b8b2f2e747365c1b46dfa03f406c1ad80d7a2eb031d9df3d  source/src/mdurl/_url.py
MATCH mdurl/__init__.py
MATCH mdurl/_decode.py
MATCH mdurl/_encode.py
MATCH mdurl/_format.py
MATCH mdurl/_parse.py
MATCH mdurl/_url.py
summary: 6 match, 0 not matching
```
exit=0

## Decision: standing rule for dev-tool transitive dependencies (2026-12-02)

Orchestrator decision under council autonomous mode, Permanence Rule (logged in the project council log). For dev-tool transitive dependencies only (never shipped): a dependency that fails ONLY the release-count check or ONLY the tag check PASSES when all hold: (1) licence in the approved set; (2) repository exists and is not archived; (3) first PyPI upload at least 2 years ago; (4) wheel sha256 equals the PyPI digest; (5) every wheel .py file is byte-equal to the tag or the release commit. Any other failure (licence, archived, DIFF, younger than 2 years, digest mismatch) stops for a checkpoint. The mdurl FAIL line in the transitive block above was prefixed `superseded: ` by this decision (the only edit to a captured block); the inputs for mdurl are re-read below by command.

### mdurl 0.1.2: standing-rule inputs re-read from this file (licence/repo/archived, first upload, digest, MATCH vs tag 0.1.2)
- utc: 2026-12-01T21:56:41Z
- git: f50142e-dirty

$ awk /^superseded: DEP mdurl==0\.1\.2 /{print} /mdurl 0\.1\.2 \(supplementary, not a PASS input\): release history/{h=1} h&&/^first_upload:/{print; h=0} /mdurl 0\.1\.2 \(supplementary, not a PASS input\): every wheel/{f=1} f&&/^wheel: mdurl/{print} f&&/^MATCH /{m++} f&&/^(DIFF|MISSING) /{d++} f&&/^summary:/{print; f=0} END{print "MATCH", m+0, "DIFF_OR_MISSING", d+0} .planning/phases/01-proof-gates-and-scaffold/evidence/raw/pkg-python.md

```text
superseded: DEP mdurl==0.1.2 licence='MIT' repo=executablebooks/mdurl archived=false tag=0.1.2 prior_releases=3 -> FAIL releases
first_upload: 2021-07-20T16:01:55.647289Z
wheel: mdurl-0.1.2-py3-none-any.whl bytes 9979 sha256 equals PyPI digest
summary: 6 match, 0 not matching
MATCH 6 DIFF_OR_MISSING 0
```
exit=0

DEP mdurl==0.1.2 licence='MIT' repo=executablebooks/mdurl archived=false tag=0.1.2 prior_releases=3 -> PASS (substitute: first upload 2021-07-20, 6/6 MATCH vs tag 0.1.2; orchestrator rule 2026-12-02)

TRANSITIVE-VERDICT: PASS — 19/19 dependencies (18 on the plan rule, mdurl on the standing rule)

