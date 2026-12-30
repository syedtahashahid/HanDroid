"""Tests for vfs.py; runs each test group in a fresh subprocess."""

from __future__ import annotations

import csv
import errno
import glob
import io
import json
import mmap
import os
import pathlib
import shutil
import subprocess
import sys
import tempfile
import zipfile

import os.path as _p
sys.path.insert(0, _p.join(_p.dirname(_p.abspath(__file__)), "..", "python"))
import vfs


def test_basic_io() -> None:
    vfs.install({"init.txt": b"hello", "sub/nested.txt": b"world"})
    assert os.getcwd() == "/work"
    assert os.path.abspath("a.txt") == "/work/a.txt"

    with open("/work/init.txt", "r", encoding="utf-8") as f:
        assert f.name == "/work/init.txt"
        assert f.read() == "hello"

    with io.open("/work/sub/nested.txt", "rb") as f:
        assert f.name == "/work/sub/nested.txt"
        assert f.read() == b"world"

    # r+ preserves existing content and allows overwriting from start
    with open("/work/init.txt", "r+b") as f:
        assert f.read() == b"hello"
        f.seek(0)
        f.write(b"HELLO")
        f.flush()
        with open("/work/init.txt", "rb") as f2:
            assert f2.read() == b"HELLO"

    # w+ truncates and reads back
    with open("/work/new.txt", "w+", encoding="utf-8", newline="\n") as f:
        f.write("line1\nline2\n")
        f.seek(0)
        assert f.read() == "line1\nline2\n"

    # x / x+ raises FileExistsError if file exists
    try:
        open("/work/new.txt", "x")
        raise AssertionError("expected FileExistsError")
    except FileExistsError:
        pass

    with open("/work/excl.txt", "x+") as f:
        f.write("created")
        f.seek(0)
        assert f.read() == "created"

    # mmap via fileno()
    with open("/work/mmap.bin", "w+b") as f:
        f.write(b"abcdef")
        f.flush()
        with mmap.mmap(f.fileno(), 0) as mm:
            assert mm[:] == b"abcdef"

    # Errors: missing file, IsADirectoryError, NotADirectoryError
    for bad, exc in [
        (lambda: open("/work/missing.txt", "r"), FileNotFoundError),
        (lambda: open("/work/sub", "r"), IsADirectoryError),
        (lambda: open("/work/new.txt/child", "w"), NotADirectoryError),
    ]:
        try:
            bad()
            raise AssertionError(f"expected {exc.__name__}")
        except exc:
            pass

    # /tmp excluded from changed(), unmodified initial files excluded
    with open("/tmp/scratch.txt", "w") as f:
        f.write("temp")
    ch = vfs.changed()
    assert "sub/nested.txt" not in ch
    assert "/tmp/scratch.txt" not in ch
    assert "scratch.txt" not in ch
    assert ch["init.txt"] == b"HELLO"
    assert ch["new.txt"] == b"line1\nline2\n"
    assert ch["excl.txt"] == b"created"
    assert ch["mmap.bin"] == b"abcdef"


def test_file_left_open() -> None:
    vfs.install({})
    f = open("/work/open.txt", "w", encoding="utf-8")
    f.write("part1")
    ch = vfs.changed()
    assert ch == {"open.txt": b"part1"}
    f.write("-part2")
    f.close()
    assert open("/work/open.txt", "r").read() == "part1-part2"


def test_append_mode() -> None:
    vfs.install({"log.txt": b"start:"})
    with open("/work/log.txt", "a", encoding="utf-8") as f:
        f.write("one:")
    with open("/work/log.txt", "a+", encoding="utf-8") as f:
        f.seek(0)
        assert f.read() == "start:one:"
        f.seek(0)
        f.write("two")
    assert open("/work/log.txt", "rb").read() == b"start:one:two"

    with open("/work/fresh_app.txt", "a") as f:
        f.write("first")
    assert open("/work/fresh_app.txt").read() == "first"


def test_os_ops_and_cwd() -> None:
    vfs.install({"a.txt": b"123"})
    os.mkdir("/work/dir1")
    os.makedirs("/work/dir1/dir2/dir3", exist_ok=True)
    os.chdir("/work/dir1")
    assert os.getcwd() == "/work/dir1"
    assert os.getcwdb() == b"/work/dir1"
    assert os.path.realpath(".") == "/work/dir1"

    with open("rel.txt", "wb") as f:
        f.write(b"rel")

    assert os.path.isfile("/work/dir1/rel.txt")
    assert os.path.isdir("/work/dir1/dir2")
    assert os.path.exists("/work/dir1/rel.txt")
    assert os.path.lexists("/work/dir1/rel.txt")
    assert os.path.samefile("rel.txt", "/work/dir1/rel.txt")
    assert sorted(os.listdir("/work/dir1")) == ["dir2", "rel.txt"]

    with os.scandir("/work/dir1") as it:
        entries = {e.name: e for e in it}
        assert set(entries) == {"dir2", "rel.txt"}
        assert entries["rel.txt"].path == "/work/dir1/rel.txt"
        assert entries["rel.txt"].is_file() and not entries["rel.txt"].is_dir()
        assert not entries["rel.txt"].is_symlink()
        assert entries["rel.txt"].stat().st_size == 3
        assert entries["rel.txt"].inode() == os.stat("/work/dir1/rel.txt").st_ino
        assert entries["dir2"].is_dir()

    os.utime("/work/dir1/rel.txt", (1000.0, 2000.0))
    os.chmod("/work/dir1/rel.txt", 0o600)
    st = os.lstat("/work/dir1/rel.txt")
    assert int(st.st_mtime) == 2000
    assert (st.st_mode & 0o777) == 0o600
    assert os.access("/work/dir1/rel.txt", os.R_OK | os.W_OK)

    try:
        os.readlink("/work/dir1/rel.txt")
        raise AssertionError("expected OSError(EINVAL)")
    except OSError as e:
        assert e.errno == errno.EINVAL

    os.rename("/work/dir1/rel.txt", "/tmp/moved.txt")
    assert not os.path.exists("/work/dir1/rel.txt")
    os.replace("/tmp/moved.txt", "/work/a.txt")
    assert open("/work/a.txt", "rb").read() == b"rel"

    # Non-VFS path falls through
    assert os.path.exists(sys.executable)

    os.unlink("/work/a.txt")
    try:
        os.rmdir("/work/dir1")
        raise AssertionError("expected OSError(ENOTEMPTY)")
    except OSError as e:
        assert e.errno == errno.ENOTEMPTY


def test_pathlib_glob() -> None:
    vfs.install({})
    base = pathlib.Path("/work/pkg")
    (base / "sub").mkdir(parents=True, exist_ok=True)
    (base / "a.py").write_text("x = 1", encoding="utf-8")
    (base / "sub" / "b.py").write_bytes(b"y = 2")
    assert (base / "a.py").read_text(encoding="utf-8") == "x = 1"
    assert sorted(p.name for p in base.rglob("*.py")) == ["a.py", "b.py"]
    assert sorted(glob.glob("/work/pkg/**/*.py", recursive=True)) == [
        "/work/pkg/a.py",
        "/work/pkg/sub/b.py",
    ]
    (base / "a.py").rename(base / "a2.py")
    assert (base / "a2.py").exists()
    (base / "a2.py").unlink()
    assert not (base / "a2.py").exists()


def test_shutil_ops() -> None:
    vfs.install({"src/f.txt": b"copyme"})
    shutil.copy("/work/src/f.txt", "/work/src/f2.txt")
    shutil.copy2("/work/src/f.txt", "/work/src/f3.txt")
    shutil.copytree("/work/src", "/work/dst")
    assert open("/work/dst/f2.txt", "rb").read() == b"copyme"
    shutil.move("/work/dst/f3.txt", "/work/moved.txt")
    assert os.path.isfile("/work/moved.txt")
    shutil.rmtree("/work/dst")
    assert not os.path.exists("/work/dst")


def test_tempfile_ops() -> None:
    vfs.install({})
    with tempfile.NamedTemporaryFile("w+b", delete=False) as tf:
        name = tf.name
        assert name.startswith("/tmp/")
        tf.write(b"tmpdata")
        tf.flush()
        assert open(name, "rb").read() == b"tmpdata"
    assert open(name, "rb").read() == b"tmpdata"
    os.unlink(name)

    with tempfile.TemporaryDirectory() as td:
        p = pathlib.Path(td) / "x.txt"
        p.write_text("inside")
        assert p.read_text() == "inside"
    assert not os.path.exists(td)
    assert vfs.changed() == {}


def test_zipfile_csv_json() -> None:
    vfs.install({})
    with zipfile.ZipFile("/work/arch.zip", "w") as zf:
        zf.writestr("hello.txt", "zip-content")
    with zipfile.ZipFile("/work/arch.zip", "r") as zf:
        assert zf.read("hello.txt") == b"zip-content"

    with open("/work/data.csv", "w", newline="") as f:
        w = csv.writer(f)
        w.writerow(["k", "v"])
        w.writerow(["a", "1"])
    with open("/work/data.csv", "r", newline="") as f:
        rows = list(csv.reader(f))
        assert rows == [["k", "v"], ["a", "1"]]

    with open("/work/data.json", "w") as f:
        json.dump({"ok": True}, f)
    with open("/work/data.json", "r") as f:
        assert json.load(f) == {"ok": True}


def test_limits() -> None:
    vfs.install({}, max_bytes=100)
    with open("/work/ok.bin", "wb") as f:
        f.write(b"x" * 60)
    try:
        with open("/work/too_big.bin", "wb") as f:
            f.write(b"y" * 50)
        raise AssertionError("expected OSError(ENOSPC)")
    except OSError as e:
        assert e.errno == errno.ENOSPC


def test_mounts() -> None:
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as zf:
        zf.writestr("assets/readme.txt", "mounted")
        zf.writestr("assets/sub/data.bin", b"\x00\x01\x02")
        zf.writestr("other/skip.txt", "ignored")
    fd = os.memfd_create("reszip")
    os.write(fd, buf.getvalue())
    os.lseek(fd, 0, os.SEEK_SET)

    vfs.install({}, resources=[("/res", f"/proc/self/fd/{fd}", "assets")])

    assert os.path.isdir("/res")
    assert os.path.isdir("/res/sub")
    assert os.path.isfile("/res/readme.txt")
    assert not os.path.exists("/res/skip.txt")
    assert open("/res/readme.txt", "r").read() == "mounted"
    assert pathlib.Path("/res/sub/data.bin").read_bytes() == b"\x00\x01\x02"
    assert sorted(os.listdir("/res")) == ["readme.txt", "sub"]
    assert not os.access("/res/readme.txt", os.W_OK)
    assert os.access("/res/readme.txt", os.R_OK)

    for write_op in [
        lambda: open("/res/readme.txt", "w"),
        lambda: open("/res/new.txt", "w"),
        lambda: os.mkdir("/res/newdir"),
        lambda: os.unlink("/res/readme.txt"),
        lambda: os.rmdir("/res/sub"),
        lambda: os.rename("/res/readme.txt", "/work/r.txt"),
        lambda: os.chmod("/res/readme.txt", 0o777),
        lambda: os.utime("/res/readme.txt"),
    ]:
        try:
            write_op()
            raise AssertionError("expected PermissionError")
        except PermissionError:
            pass

    assert vfs.changed() == {}


TESTS = {
    "basic_io": test_basic_io,
    "file_left_open": test_file_left_open,
    "append_mode": test_append_mode,
    "os_ops_and_cwd": test_os_ops_and_cwd,
    "pathlib_glob": test_pathlib_glob,
    "shutil_ops": test_shutil_ops,
    "tempfile_ops": test_tempfile_ops,
    "zipfile_csv_json": test_zipfile_csv_json,
    "limits": test_limits,
    "mounts": test_mounts,
}


def main() -> int:
    if len(sys.argv) == 3 and sys.argv[1] == "--run":
        TESTS[sys.argv[2]]()
        return 0

    failed = 0
    for name in TESTS:
        proc = subprocess.run(
            [sys.executable, __file__, "--run", name],
            capture_output=True,
            text=True,
        )
        if proc.returncode == 0:
            print(f"pass {name}")
        else:
            failed += 1
            print(f"FAIL {name}")
            if proc.stdout:
                print(proc.stdout, end="")
            if proc.stderr:
                print(proc.stderr, end="")
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
