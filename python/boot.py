"""Starts a script in the sandbox: loads its files into memory, runs it, and hands back what it wrote."""
import sys

ZIP = sys.path[0]
LIBS = ZIP.rsplit("/", 1)[0]


class Finder:
    """Android only unpacks files called lib*.so, so the module a.b is stored as libpy.a.b.so."""
    @staticmethod
    def find_spec(name, path=None, target=None):
        import _frozen_importlib_external as ext
        import _frozen_importlib as imp
        import posix
        file = "%s/libpy.%s.so" % (LIBS, name)
        try:
            posix.stat(file)
        except OSError:
            return None
        return imp.spec_from_loader(name, ext.ExtensionFileLoader(name, file), origin=file)


sys.meta_path.insert(0, Finder)


def charts(changed):
    """A chart that was drawn but not saved would be lost."""
    plt = sys.modules.get("matplotlib.pyplot")
    if plt and plt.get_fignums() and not any(n.lower().endswith((".png", ".jpg", ".svg", ".pdf")) for n in changed):
        for i in plt.get_fignums():
            plt.figure(i).savefig("chart%s.png" % ("" if i == 1 else i), dpi=150, bbox_inches="tight")
        return True


def main(source, result):
    import builtins, os, struct, traceback, types
    with os.fdopen(source, "rb") as f:
        def block(form):
            return f.read(struct.unpack(form, f.read(struct.calcsize(form)))[0])
        code, files = block(">i").decode(), {}
        while name := block(">i").decode():
            files[name] = block(">q")
    # Python for Android sends print to the system log.
    sys.stdout = sys.stderr = sys.__stdout__ = sys.__stderr__ = open(1, "w", encoding="utf-8", errors="replace", buffering=1, closefd=False)
    # A folder without __init__.py is not found inside a zip. Matplotlib's 3D charts are in one.
    toolkits = types.ModuleType("mpl_toolkits")
    toolkits.__path__ = [ZIP + "/mpl_toolkits"]
    sys.modules["mpl_toolkits"] = toolkits
    import vfs
    vfs.install(files, [(ZIP, ZIP, "")])
    del files
    builtins.exit = builtins.quit = sys.exit
    script, status = types.ModuleType("__main__"), 0
    script.__file__ = "/work/script.py"
    sys.modules["__main__"], sys.argv = script, ["script.py"]
    try:
        exec(compile(code, "script.py", "exec"), script.__dict__)
    except SystemExit as e:
        status = e.code if isinstance(e.code, int) else 0 if e.code is None else 1
        if status and not isinstance(e.code, int):
            print(e.code)
    except BaseException as e:
        status = 1
        tb, lines = e.__traceback__.tb_next, code.split("\n")
        for s in traceback.extract_tb(tb):
            if s.filename == "script.py":
                print("line %d: %s" % (s.lineno, lines[s.lineno - 1].strip()))
        print("".join(traceback.format_exception_only(e)).strip())
    changed = vfs.changed()
    try:
        if status == 0 and charts(changed):
            changed = vfs.changed()
    except Exception as e:
        print("The chart was not saved: %s" % e)
    with os.fdopen(result, "wb") as f:
        f.write(struct.pack(">i", status))
        for name, data in changed.items():
            n = name.encode()
            f.write(struct.pack(">i", len(n)) + n + struct.pack(">q", len(data)))
            f.write(data)
        f.write(struct.pack(">i", 0))
