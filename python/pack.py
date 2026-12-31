#!/usr/bin/env python3
"""Fetches Python for Android and its libraries (exact files, checked by hash) and lays them out in libs/py for the APK.
Usage: pack.py [--lock]. Set ANDROID_NDK to a folder of Android NDK (tested with r30). --lock writes sources.lock from sources.txt."""
import concurrent.futures, glob, hashlib, io, os, re, subprocess, sys, tarfile, urllib.request, zipfile

HERE = os.path.dirname(os.path.abspath(__file__)); LIBS = os.path.join(HERE, "..", "libs"); OUT = os.path.join(LIBS, "py"); CACHE = os.path.join(LIBS, "py-dl")

def fetch(url, want=None):
    path = os.path.join(CACHE, urllib.request.unquote(url.rsplit("/", 1)[1]))
    if not os.path.exists(path):
        data = urllib.request.urlopen(url, timeout=120).read()
        with open(path + ".part", "wb") as f: f.write(data)
        os.replace(path + ".part", path)
    with open(path, "rb") as f: got = hashlib.sha256(f.read()).hexdigest()
    if want and got != want: os.remove(path); sys.exit("Wrong checksum: " + url)
    return path, got

SKIP = re.compile(r"(^|/)(tests?|testing/tests|sample_data|idlelib|turtledemo|ensurepip|tkinter|lib2to3|pydoc_data|include|_pyrepl|f2py|distutils|pyinstaller|__pycache__|sphinxext|web_backend|images|toolbar)/|\.(pyx|pxd|pyi|h|c|cpp|a|exe|pxi|typed)$|^(turtle|this|antigravity)\.py$")
SKIP_SO = re.compile(r"((?<!_multiarray)_test|xxlimited|xxsubtype|_ctypes_test|(?<!_multiarray)_tests|_simd\.|_operand_flag|_rational|_struct_ufunc|_umath_tests)")

def main():
    os.makedirs(CACHE, exist_ok=True); os.makedirs(OUT, exist_ok=True)
    if "--lock" in sys.argv:
        urls = [l.strip() for l in open(os.path.join(HERE, "sources.txt")) if l.strip()]
        with concurrent.futures.ThreadPoolExecutor(6) as p: got = list(p.map(fetch, urls))
        with open(os.path.join(HERE, "sources.lock"), "w") as f:
            for u, (_, h) in zip(urls, got): f.write(h + "  " + u + "\n")
    lines = [l.split() for l in open(os.path.join(HERE, "sources.lock"))]
    key = hashlib.sha256(b"".join(open(os.path.join(HERE, n), "rb").read() for n in ("sources.lock", "pack.py", "pybox.c", "tidy.c", "boot.py", "vfs.py", "handdocs.py"))).hexdigest()
    stamp = os.path.join(OUT, "stamp")
    if os.path.exists(stamp) and open(stamp).read() == key: return
    ndk = os.environ.get("ANDROID_NDK") or sys.exit("Set ANDROID_NDK to your Android NDK folder (tested with r30)")
    clang = glob.glob(ndk + "/toolchains/llvm/prebuilt/*/bin/aarch64-linux-android30-clang")[0]
    strip = os.path.join(os.path.dirname(clang), "llvm-strip")
    with concurrent.futures.ThreadPoolExecutor(6) as p: paths = [x[0] for x in p.map(lambda l: fetch(l[1], l[0]), lines)]
    for f in glob.glob(OUT + "/*"): os.remove(f)
    # The same Python version on this computer, to compile the libraries ahead: they then start much faster.
    host = os.path.join(CACHE, "host")
    if not os.path.exists(host + "/python/bin/python3.13"):
        with tarfile.open(next(p for p in paths if p.endswith(".tar.gz"))) as t: t.extractall(host, filter="tar")
    work = os.path.join(CACHE, "tree")
    subprocess.run(["rm", "-rf", work], check=True); os.makedirs(work)
    head = os.path.join(CACHE, "include"); native = {}
    for path in paths:
        if path.endswith(".tar.gz"): continue
        target = os.path.basename(path).startswith("target-")
        with zipfile.ZipFile(path) as z:
            for n in z.namelist():
                if n.endswith("/") or ".." in n or n.startswith("/"): continue
                if target and n.startswith("include/"): dst = os.path.join(head, n[8:])
                elif ".so" in os.path.basename(n):
                    data = z.read(n); base = os.path.basename(n)
                    if n.startswith(("jniLibs/", "chaquopy/lib/")): name = base.replace("libgfortran.so.3", "libgfortran_3.so")
                    else:
                        if SKIP_SO.search(n): continue
                        mod = base.split(".")[0] if n.startswith("lib-dynload/") else n[:-len(base)].replace("/", ".") + base.split(".")[0]
                        name = "libpy." + mod + ".so"
                    # Android only unpacks names ending in .so, so this one is renamed inside the files as well (same length).
                    native[name] = data.replace(b"libgfortran.so.3\0", b"libgfortran_3.so\0"); continue
                elif n.startswith("chaquopy/") or ".dist-info/" in n and not n.endswith(("METADATA", "LICENSE", "LICENSE.txt")) or ".data/" in n or SKIP.search(n) and "dist-info" not in n: continue
                else: dst = os.path.join(work, n)
                os.makedirs(os.path.dirname(dst), exist_ok=True)
                with open(dst, "wb") as f: f.write(z.read(n))
    for name, data in native.items():
        if not name.endswith(".so"): sys.exit("Cannot be packed: " + name)
        with open(os.path.join(OUT, name), "wb") as f: f.write(data)
    subprocess.run([strip, "--strip-unneeded"] + glob.glob(OUT + "/*.so"), check=True)
    # In a file of their own, so an update of these does not change the large one.
    with zipfile.ZipFile(os.path.join(OUT, "libpyboot.so"), "w", zipfile.ZIP_STORED) as z:
        for n in ("boot.py", "vfs.py", "handdocs.py"): z.writestr(zipfile.ZipInfo(n), open(os.path.join(HERE, n), "rb").read())
    subprocess.run([host + "/python/bin/python3.13", "-I", "-m", "compileall", "-q", "-b", "-j", "0", "-s", work, "--invalidation-mode", "unchecked-hash", work], stdout=subprocess.DEVNULL)
    count = 0
    # Not compressed inside: the APK compresses the whole file, and imports are quicker.
    with zipfile.ZipFile(os.path.join(OUT, "libpydata.so"), "w", zipfile.ZIP_STORED) as z:
        for folder, dirs, files in os.walk(work):
            dirs.sort()
            for n in sorted(files):
                p = os.path.join(folder, n)
                if n.endswith(".py") and os.path.exists(p + "c"): continue
                z.writestr(zipfile.ZipInfo(os.path.relpath(p, work)), open(p, "rb").read()); count += 1
    subprocess.run([clang, "-O2", "-shared", "-fPIC", "-Wall", "-I" + glob.glob(head + "/python3*")[0], "-o", OUT + "/libpybox.so", HERE + "/pybox.c", "-L" + OUT, "-lpython3.13"], check=True)
    subprocess.run([clang, "-O2", "-shared", "-fPIC", "-Wall", "-o", OUT + "/libtidy.so", HERE + "/tidy.c"], check=True)
    with open(stamp, "w") as f: f.write(key)
    print("Python packed: %d native files, %d others, %d MB" % (len(native) + 1, count, sum(os.path.getsize(f) for f in glob.glob(OUT + "/*")) >> 20))

main()
