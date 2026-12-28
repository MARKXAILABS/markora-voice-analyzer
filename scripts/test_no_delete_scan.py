#!/usr/bin/env python3
"""Red/green self-test of scripts/no-delete-scan.sh on throwaway repos (C-16, D-14 layer 4).
Run: python3 -I scripts/test_no_delete_scan.py   (prints `ok <case>` per case; any failure exits non-zero)

Every banned form is planted in its own fresh repo as an UNTRACKED file (the scan's --untracked path),
rotating across the three scanned source-set roots, and must make the scan exit 1 with UNMARKED.
"""
import atexit
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
SCAN = os.path.join(HERE, "no-delete-scan.sh")
TMP = os.path.realpath(tempfile.mkdtemp())
atexit.register(shutil.rmtree, TMP, ignore_errors=True)
ENV = dict(os.environ, GIT_CONFIG_NOSYSTEM="1", GIT_CONFIG_GLOBAL=os.devnull, GIT_CEILING_DIRECTORIES=TMP)

ROOTS = [
    "shared/src/jvmCommonMain/kotlin/p",
    "androidApp/src/main/kotlin/p",
    "desktopApp/src/jvmMain/kotlin/p",
    "shared/src/commonMain/kotlin/p",
    "shared/src/androidMain/kotlin/p",
]
VAULT = "shared/src/jvmCommonMain/kotlin/p/VaultFs.kt"
MARK = "// no-delete-allow: "

# One line per banned pattern of C-16 (and each alternative of the DROP and trashed patterns).
PLANTS = [
    'java.io.File("x").delete()',
    "Files.deleteIfExists(p)",
    "Files.delete(p)",
    "dir.toFile().deleteRecursively()",
    "f.deleteOnExit()",
    "Files.newOutputStream(p, StandardOpenOption.TRUNCATE_EXISTING)",
    "raf.setLength(0)",
    "Files.copy(a, b, StandardCopyOption.REPLACE_EXISTING)",
    "Files.move(a, b, StandardCopyOption.ATOMIC_MOVE)",
    "Files.move(a, b)",
    "src.moveTo(dst)",
    "src.copyTo(dst, overwrite = true)",
    "f.renameTo(g)",
    "@Delete suspend fun drop(r: RecordingEntity)",
    '@Query("DELETE FROM recording") suspend fun wipe()',
    'c.execSQL("DROP TABLE recording")',
    'c.execSQL("DROP TRIGGER no_delete_recording")',
    'c.execSQL("DROP INDEX index_job_kind_dedupeKey")',
    '@Query("delete from audio_blob") suspend fun wipe2()',
    'c.execSQL("drop table job")',
    '@Query("INSERT OR REPLACE INTO recording SELECT * FROM recording") suspend fun r()',
    'c.execSQL("replace into audio_blob values (1)")',
    "@Insert(onConflict = OnConflictStrategy.REPLACE)",
    "db.clearAllTables()",
    "builder.fallbackToDestructiveMigration(true)",
    'ctx.deleteDatabase("vault.db")',
    "DocumentsContract.deleteDocument(cr, uri)",
    "MediaStore.createDeleteRequest(cr, uris)",
    "MediaStore.createTrashRequest(cr, uris, true)",
    "client.request(u) { method = HttpMethod.Delete }",
    'val m = "DELETE"',
    'val body = """{"trashed": true}"""',
    "put(trashed = true)",
    'mapOf("trashed" to true)',
    'val s = "https://www.googleapis.com/auth/drive.readonly"',
    'call("trash_nodes")',
    'call("update_content")',
    'call("trim_recording")',
    'call("rename_node")',
    'call("move_nodes")',
    'call("create_folder")',
    'call("restore_nodes")',
    'call("create_share_link")',
    'call("revoke_share_link")',
    'val scope = "files-write"',
    'val scope = "share-write"',
    # Review P4-CR-03: spellings the first list missed.
    "files.forEach(File::delete)",
    "paths.forEach(Files::delete)",
    "path.deleteExisting()",
    "with(file) { delete() }",
    "file.apply { delete() }",
    "file.run(File::delete)",
    "file.delete ()",
    "Files.newByteChannel(p, StandardOpenOption.DELETE_ON_CLOSE)",
    "android.system.Os.remove(path)",
    "android.system.Os.rename(a, b)",
    'ctx.deleteFile("x")',
    "Desktop.getDesktop().moveToTrash(file)",
    'ProcessBuilder("rm", "-rf", dir).start()',
    "channel.truncate(0)",
    "file.outputStream().use { }",
    "FileOutputStream(file).use { }",
    "file.writeBytes(ByteArray(0))",
    'file.writeText("")',
    "Files.newOutputStream(p).use { }",
    "Files.write(p, bytes)",
    'Files.writeString(p, "")',
    "src.copyTo(dst, true)",
    'ctx.openFileOutput("x", 0)',
    "atomic.startWrite()",
    "@Insert(onConflict = REPLACE)",
    'c.execSQL("ALTER TABLE recording DROP COLUMN title")',
    '@Query("""DELETE\n        FROM recording""") suspend fun wipe3()',
    "*files.map { it.delete() }",
    "*/ file.delete()",
    "/* c */ file.delete()",
]

failures = []


def git(d, *args):
    subprocess.run(["git", "-c", "user.name=t", "-c", "user.email=t@example.com", "-c", "commit.gpgsign=false", *args],
                   cwd=d, env=ENV, check=True, capture_output=True)


def write(d, rel, text):
    p = os.path.join(d, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w") as f:
        f.write(text)


def repo(allow="", files=None):
    """A committed repo holding the scan, an allowlist and [files]; nothing untracked."""
    d = tempfile.mkdtemp(dir=TMP)
    git(d, "init", "-q")
    os.makedirs(os.path.join(d, "scripts"))
    shutil.copy(SCAN, os.path.join(d, "scripts", "no-delete-scan.sh"))
    write(d, "scripts/no-delete-allowlist.txt", "# test allowlist\n" + allow)
    write(d, "shared/src/jvmCommonMain/kotlin/p/Clean.kt", "package p\n\nfun ok() = 1\n")
    for rel, text in (files or {}).items():
        write(d, rel, text)
    git(d, "add", "-A")
    git(d, "commit", "-q", "-m", "c")
    return d


def scan(d):
    p = subprocess.run(["bash", os.path.join(d, "scripts", "no-delete-scan.sh")], cwd=d, env=ENV,
                       capture_output=True, text=True)
    return p.returncode, p.stdout + p.stderr


def case(name, d, rc, *lines):
    got, out = scan(d)
    problems = []
    if got != rc:
        problems.append(f"exit {got}, want {rc}")
    for line in lines:
        if line not in out.splitlines():
            problems.append(f"missing line {line!r}")
    if problems:
        failures.append(name)
        print(f"FAIL {name}: {'; '.join(problems)}\n{out}", file=sys.stderr)
    else:
        print(f"ok {name}")


for i, plant in enumerate(PLANTS, 1):
    d = repo()
    rel = f"{ROOTS[i % len(ROOTS)]}/Plant.kt"
    write(d, rel, f"package p\n\nprivate fun plant() {{\n    {plant}\n}}\n")  # untracked, not ignored
    case(f"plant_{i}", d, 1, f"UNMARKED {rel}:4")

d = repo()
rel = f"{ROOTS[0]}/Split.kt"
write(d, rel, "package p\n\nprivate fun plant() {\n    Files\n        .move(a, b)\n}\n")
case("plant_move_split_over_two_lines", d, 1, f"UNMARKED {rel}:5")

d = repo(files={"shared/src/jvmCommonMain/kotlin/p/T.kt":
                'val t = """CREATE TRIGGER IF NOT EXISTS no_delete_recording BEFORE DELETE ON recording\n'
                '    BEGIN SELECT RAISE(ABORT, \'no delete\'); END"""\n/** Soft delete: the row stays. */\n'})
case("trigger_definition_and_kdoc_line_allowed", d, 0, "no-delete: ok (0 allowed hits, 0 pending)")

d = repo()
case("clean_tree", d, 0, "no-delete: ok (0 allowed hits, 0 pending)")

d = repo(f"move-site {VAULT} 1\n", {VAULT: f"fun m() = Files.move(a, b, StandardCopyOption.ATOMIC_MOVE) {MARK}move-site\n"})
case("registered_marker_allowed", d, 0, "no-delete: ok (1 allowed hits, 0 pending)")

d = repo(files={VAULT: f"fun m() = Files.move(a, b, StandardCopyOption.ATOMIC_MOVE) {MARK}nobody-registered-me\n"})
case("unregistered_marker", d, 1, f"FOREIGN nobody-registered-me {VAULT}")

d = repo(f"move-site {VAULT} 2\n", {VAULT: f"fun m() = Files.move(a, b, StandardCopyOption.ATOMIC_MOVE) {MARK}move-site\n"})
case("stale_count", d, 1, "STALE move-site")

d = repo(f"move-site {VAULT} 1\n", {VAULT: f"fun m() = 1 {MARK}move-site\n"})
case("stale_marker_on_non_hit", d, 1, "STALE move-site")

other = "desktopApp/src/jvmMain/kotlin/p/Other.kt"
d = repo(f"move-site {VAULT} 1\n", {
    VAULT: f"fun m() = Files.move(a, b, StandardCopyOption.ATOMIC_MOVE) {MARK}move-site\n",
    other: f"fun n() = Files.move(a, b, StandardCopyOption.ATOMIC_MOVE) {MARK}move-site\n",
})
case("foreign_file", d, 1, f"FOREIGN move-site {other}")

d = repo(f"later-site {VAULT} 1\n")
case("pending_missing_file", d, 0, "PENDING later-site", "no-delete: ok (0 allowed hits, 1 pending)")

d = repo(files={"shared/src/jvmCommonMain/kotlin/p/C.kt":
                'package p\n// java.io.File("x").delete() in a line comment\n/**\n * Files.deleteIfExists(p) in KDoc\n */\n'})
case("comment_line_ignored", d, 0, "no-delete: ok (0 allowed hits, 0 pending)")

d = repo(files={"desktopApp/src/jvmMain/java/org/concentus/V.java": 'class V { void f() { new java.io.File("x").delete(); } }\n',
                "desktopApp/src/jvmMain/java/sonic/S.java": 'class S { void f() { new java.io.File("x").delete(); } }\n'})
case("vendored_decoders_excluded", d, 0, "no-delete: ok (0 allowed hits, 0 pending)")

d = repo(files={"shared/src/jvmTest/kotlin/p/MainTest.kt": 'fun t() = java.io.File("x").delete()\n',
                "androidApp/src/test/kotlin/p/MainTest.kt": 'fun t() = java.io.File("x").delete()\n'})
case("test_source_sets_out_of_scope", d, 0, "no-delete: ok (0 allowed hits, 0 pending)")

d = repo(files={"shared/src/jvmCommonMain/kotlin/p/Tracked.kt": 'fun t() = java.io.File("x").delete()\n'})
case("tracked_hit", d, 1, "UNMARKED shared/src/jvmCommonMain/kotlin/p/Tracked.kt:1")

d = repo()
os.remove(os.path.join(d, "scripts", "no-delete-allowlist.txt"))
case("missing_allowlist_is_error", d, 2)

if failures:
    print(f"FAILED {len(failures)} case(s): {' '.join(failures)}", file=sys.stderr)
    sys.exit(1)
