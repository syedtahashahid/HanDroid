"""Folders in memory for the sandbox, where Android allows no real file to be opened. /work and /tmp can be written; mounts are parts of a zip.
This is only for convenience: what keeps scripts away from the phone's files is Android's isolated process."""
import builtins, errno, io, os, posixpath, stat as st, sys, time, zipfile

real = {n: getattr(os, n) for n in "open stat lstat listdir scandir mkdir remove rmdir rename access utime chmod getcwd chdir readlink close".split()}
real_open = io.open
nodes, mounts, start = {}, [], {}
cwd, limit = "/work", 0


class Node:
    """A folder (fd None) or a file, whose content is in a memfd."""
    def __init__(self, folder=False, mode=None):
        self.fd = None if folder else os.memfd_create("vfs")
        self.mode, self.mtime = mode or (st.S_IFDIR | 0o755 if folder else st.S_IFREG | 0o644), time.time()

    def size(self): return 0 if self.fd is None else os.fstat(self.fd).st_size
    def bytes(self): return b"" if self.fd is None else os.pread(self.fd, self.size(), 0) if self.size() < 1 << 30 else b""
    def fill(self, data):
        os.ftruncate(self.fd, 0)
        write_all(self.fd, data)
        self.mtime = time.time()


def write_all(fd, data, at=0):
    view = memoryview(data).cast("B") if not isinstance(data, bytes) else memoryview(data)
    while view:
        n = os.pwrite(fd, view, at)
        view, at = view[n:], at + n


def fail(code, path): raise OSError(code, os.strerror(code), path)


def where(path):
    """The full virtual path, or None for a real one."""
    if isinstance(path, int) or path is None: return None if path is not None else cwd
    p = os.fsdecode(path)
    full = posixpath.normpath(p if p.startswith("/") else cwd + "/" + p)
    if full == "/work" or full == "/tmp" or full.startswith(("/work/", "/tmp/")): return full
    return full if any(full == m.root or full.startswith(m.root + "/") for m in mounts) else None


class Mount:
    def __init__(self, root, path, prefix):
        self.root, self.zip, self.names, self.folders = root, zipfile.ZipFile(path), {}, {"": set()}
        for i in self.zip.infolist():
            if not i.filename.startswith(prefix) or i.is_dir(): continue
            name = i.filename[len(prefix):].strip("/")
            self.names[name] = i
            while name:
                up, _, last = name.rpartition("/")
                self.folders.setdefault(up, set()).add(last)
                name = up


def mounted(full):
    for m in mounts:
        if full == m.root or full.startswith(m.root + "/"): return m, full[len(m.root):].strip("/")
    return None, None


def info(full, path):
    m, name = mounted(full)
    if m:
        if name == "" and full == ZIP: return real["stat"](full)
        if name in m.names: mode, size, when = st.S_IFREG | 0o444, m.names[name].file_size, 0
        elif name in m.folders: mode, size, when = st.S_IFDIR | 0o555, 0, 0
        else: fail(errno.ENOENT, path)
    else:
        n = nodes.get(full)
        if n is None:
            up = nodes.get(posixpath.dirname(full))
            fail(errno.ENOTDIR if up and up.fd is not None else errno.ENOENT, path)
        mode, size, when = n.mode, n.size(), n.mtime
    ns = int(when * 1e9)
    return os.stat_result((mode, hash(full) & 0x7fffffff, 1, 1, 0, 0, size, int(when), int(when), int(when), when, when, when, ns, ns, ns))


def writable(full, path):
    if mounted(full)[0]: fail(errno.EACCES, path)
    up = nodes.get(posixpath.dirname(full))
    if up is None and full not in nodes: fail(errno.ENOENT, path)
    if up and up.fd is not None: fail(errno.ENOTDIR, path)


class Raw(io.FileIO):
    """An own copy of the file with its own position. Everything written also goes to the file itself."""
    def __init__(self, fd, mode, node, name, append):
        super().__init__(fd, mode)
        self.node, self.append, self.label, self.name = node, append, name, name

    def write(self, data):
        at = os.lseek(self.fileno(), 0, os.SEEK_END if self.append else os.SEEK_CUR)
        if at + len(data) > limit or at + len(data) > self.node.size() and sum(n.size() for n in nodes.values()) + len(data) > limit: fail(errno.ENOSPC, self.label)
        n = super().write(data)
        write_all(self.node.fd, bytes(memoryview(data).cast("B")[:n]), at)
        self.node.mtime = time.time()
        return n

    def truncate(self, size=None):
        size = super().truncate(size)
        os.ftruncate(self.node.fd, size)
        return size

    def close(self):
        # Libraries may have written to the descriptor directly.
        if not self.closed and self.writable() and os.fstat(self.fileno()).st_size != self.node.size():
            self.node.fill(os.pread(self.fileno(), os.fstat(self.fileno()).st_size, 0))
        super().close()


def vopen(file, mode="r", buffering=-1, encoding=None, errors=None, newline=None, closefd=True, opener=None):
    full = None if opener else where(file)
    if isinstance(file, int) or full is None: return real_open(file, mode, buffering, encoding, errors, newline, closefd, opener)
    kinds, text = set(mode), "b" not in mode
    if len(kinds & set("rwax")) != 1 or kinds - set("rwaxbt+") or len(kinds) != len(mode) or {"b", "t"} <= kinds: raise ValueError("invalid mode: %r" % mode)
    if not text and (encoding or errors or newline is not None): raise ValueError("binary mode doesn't take an encoding, errors or newline argument")
    write = bool(kinds & set("wax+"))
    m, name = mounted(full)
    if m:
        if write: fail(errno.EACCES, file)
        if full == ZIP: return real_open(file, mode, buffering, encoding, errors, newline)
        if name not in m.names: fail(errno.EISDIR if name in m.folders else errno.ENOENT, file)
        node = Node()
        node.fill(m.zip.read(m.names[name]))
        fd = node.fd
    else:
        node = nodes.get(full)
        if node and node.fd is None: fail(errno.EISDIR, file)
        if node and "x" in mode: fail(errno.EEXIST, file)
        if not node:
            if "r" in mode: info(full, file)
            writable(full, file)
            node = nodes[full] = Node()
        if "w" in mode: node.fill(b"")
        fd = os.memfd_create("open")
        write_all(fd, node.bytes())
    os.lseek(fd, 0, os.SEEK_END if "a" in mode else os.SEEK_SET)
    raw = Raw(fd, "r+" if "+" in mode else "w" if write else "r", node, file, "a" in mode) if write else Raw(fd, "r", node, file, False)
    if buffering == 0:
        if text: raise ValueError("can't have unbuffered text I/O")
        return raw
    size = buffering if buffering > 1 else io.DEFAULT_BUFFER_SIZE
    f = io.BufferedRandom(raw, size) if "+" in mode else io.BufferedWriter(raw, size) if write else io.BufferedReader(raw, size)
    if not text: return f
    f = io.TextIOWrapper(f, encoding or "utf-8", errors, newline, line_buffering=buffering == 1)
    f.mode = mode
    return f


def vos_open(path, flags, mode=0o777, *, dir_fd=None):
    """For tempfile and similar: a descriptor of the file itself."""
    full = where(path)
    if full is None: return real["open"](path, flags, mode, dir_fd=dir_fd)
    node = nodes.get(full)
    if mounted(full)[0]:
        with vopen(path, "rb") as f: return os.dup(f.fileno())
    if node is None:
        if not flags & os.O_CREAT: fail(errno.ENOENT, path)
        writable(full, path)
        node = nodes[full] = Node()
    elif flags & os.O_EXCL and flags & os.O_CREAT: fail(errno.EEXIST, path)
    if node.fd is None: fail(errno.EISDIR, path)
    if flags & os.O_TRUNC: node.fill(b"")
    fd = os.dup(node.fd)
    os.lseek(fd, 0, os.SEEK_END if flags & os.O_APPEND else os.SEEK_SET)
    return fd


class Entry:
    def __init__(self, folder, name): self.name, self.path = name, posixpath.join(folder, name)
    def __fspath__(self): return self.path
    def __repr__(self): return "<DirEntry %r>" % self.name
    def stat(self, *, follow_symlinks=True): return vstat(self.path)
    def is_dir(self, *, follow_symlinks=True): return st.S_ISDIR(vstat(self.path).st_mode)
    def is_file(self, *, follow_symlinks=True): return not self.is_dir()
    def is_symlink(self): return False
    def is_junction(self): return False
    def inode(self): return vstat(self.path).st_ino


class Scan(list):
    def __iter__(self): return self
    def __next__(self):
        if not self: raise StopIteration
        return self.pop(0)
    def __enter__(self): return self
    def __exit__(self, *a): self.clear()
    def close(self): self.clear()


def vstat(path, *, dir_fd=None, follow_symlinks=True):
    full = where(path)
    return info(full, path) if full else real["stat"](path, dir_fd=dir_fd, follow_symlinks=follow_symlinks)


def vlistdir(path="."):
    full = where(path)
    if full is None: return real["listdir"](path)
    if not st.S_ISDIR(info(full, path).st_mode): fail(errno.ENOTDIR, path)
    m, name = mounted(full)
    return sorted(m.folders[name]) if m else sorted(p[len(full) + 1:] for p in nodes if p.startswith(full + "/") and "/" not in p[len(full) + 1:])


def vscandir(path="."):
    return real["scandir"](path) if where(path) is None else Scan(Entry(os.fspath(path or "."), n) for n in vlistdir(path))


def vmkdir(path, mode=0o777, *, dir_fd=None):
    full = where(path)
    if full is None: return real["mkdir"](path, mode)
    if full in nodes: fail(errno.EEXIST, path)
    writable(full, path)
    nodes[full] = Node(True)


def vremove(path, *, dir_fd=None):
    full = where(path)
    if full is None: return real["remove"](path)
    if mounted(full)[0]: fail(errno.EACCES, path)
    if st.S_ISDIR(info(full, path).st_mode): fail(errno.EISDIR, path)
    real["close"](nodes.pop(full).fd)


def vrmdir(path, *, dir_fd=None):
    full = where(path)
    if full is None: return real["rmdir"](path)
    if mounted(full)[0] or full in ("/work", "/tmp"): fail(errno.EACCES, path)
    if vlistdir(path): fail(errno.ENOTEMPTY, path)
    del nodes[full]


def vrename(src, dst, **_):
    a, b = where(src), where(dst)
    if a is None and b is None: return real["rename"](src, dst)
    if a is None or b is None: fail(errno.EXDEV, src)
    folder = st.S_ISDIR(info(a, src).st_mode)
    writable(a, src); writable(b, dst)
    if b in nodes and a != b:
        if nodes[b].fd is None and not folder: fail(errno.EISDIR, dst)
        if nodes[b].fd is None and vlistdir(dst): fail(errno.ENOTEMPTY, dst)
    for p in [p for p in nodes if p == a or p.startswith(a + "/")]: nodes[b + p[len(a):]] = nodes.pop(p)


def vaccess(path, mode, **_):
    full = where(path)
    if full is None: return real["access"](path, mode)
    try: return bool(info(full, path)) and not (mode & os.W_OK and mounted(full)[0])
    except OSError: return False


def vutime(path, times=None, **k):
    full, ns = where(path), k.get("ns")
    if full is None: return real["utime"](path, times, **k) if times or not ns else real["utime"](path, **k)
    info(full, path)
    if mounted(full)[0]: fail(errno.EACCES, path)
    nodes[full].mtime = ns[1] / 1e9 if ns else times[1] if times else time.time()


def vchmod(path, mode, **k):
    full = where(path)
    if full is None: return real["chmod"](path, mode, **k)
    info(full, path)
    if mounted(full)[0]: fail(errno.EACCES, path)
    nodes[full].mode = st.S_IFMT(nodes[full].mode) | mode & 0o7777


def vchdir(path):
    global cwd
    full = where(path)
    if full is None: fail(errno.EACCES, path)
    if not st.S_ISDIR(info(full, path).st_mode): fail(errno.ENOTDIR, path)
    cwd = full


def vreadlink(path, *, dir_fd=None):
    full = where(path)
    if full is None: return real["readlink"](path)
    info(full, path)
    fail(errno.EINVAL, path)


def changed():
    """New and changed files under /work, by their name there."""
    sys.stdout.flush()
    for o in list(io_open_files()):
        try: o.flush()
        except (OSError, ValueError): pass
    out = {}
    for p, n in nodes.items():
        if p.startswith("/work/") and n.fd is not None:
            data = n.bytes()
            if start.get(p) != hash(data): out[p[6:]] = data
    return out


def io_open_files():
    """Files a script forgot to close."""
    import gc
    return (o for o in gc.get_objects() if type(o) in (io.TextIOWrapper, io.BufferedWriter, io.BufferedRandom) and o not in (sys.stdout, sys.stderr) and not o.closed and o.writable())


ZIP = None


def install(files, resources=(), max_bytes=100 << 20):
    global limit, ZIP
    limit = max_bytes
    for root, path, prefix in resources:
        if root == path: ZIP = root
        mounts.append(Mount(root, path, prefix))
    nodes["/work"], nodes["/tmp"] = Node(True), Node(True)
    for name, data in files.items():
        full = posixpath.normpath("/work/" + name)
        up = posixpath.dirname(full)
        while up not in nodes:
            nodes[up] = Node(True)
            up = posixpath.dirname(up)
        nodes[full] = Node()
        nodes[full].fill(data)
        start[full] = hash(data)
    builtins.open = io.open = vopen
    for n, f in dict(open=vos_open, stat=vstat, lstat=lambda p, *, dir_fd=None: vstat(p) if where(p) else real["lstat"](p, dir_fd=dir_fd), listdir=vlistdir, scandir=vscandir, mkdir=vmkdir,
                     remove=vremove, unlink=vremove, rmdir=vrmdir, rename=vrename, replace=vrename, access=vaccess, utime=vutime, chmod=vchmod,
                     getcwd=lambda: cwd, getcwdb=lambda: cwd.encode(), chdir=vchdir, readlink=vreadlink).items():
        setattr(os, n, f)
    # Everything goes through the functions above, without shortcuts based on folder descriptors.
    os.supports_dir_fd, os.supports_fd, os.supports_follow_symlinks = set(), set(), {vstat}
    if "shutil" in sys.modules: sys.modules["shutil"]._use_fd_functions = False
    if hasattr(os, "listxattr"):
        names = os.listxattr
        os.listxattr = lambda p=None, **k: [] if where(p) else names(p, **k)
    if "shutil" in sys.modules: sys.modules["shutil"]._copyxattr = lambda *a, **k: None
    kind = lambda test: lambda p: _is(p, test)
    os.path.isfile, os.path.isdir = kind(st.S_ISREG), kind(st.S_ISDIR)
    os.path.exists = os.path.lexists = kind(lambda m: True)
    os.path.islink = kind(st.S_ISLNK) if not mounts else lambda p: where(p) is None and st.S_ISLNK(real["lstat"](p).st_mode) if _is(p, lambda m: True) else False
    # glob keeps its own references to these.
    import glob
    for c in [c for c in vars(glob).values() if isinstance(c, type)]:
        for n, f in (("lstat", os.lstat), ("scandir", vscandir), ("lexists", os.path.lexists), ("exists", os.path.exists)):
            if n in vars(c): setattr(c, n, staticmethod(f))
    old = os.path.realpath
    os.path.realpath = lambda p, *, strict=False: where(p) or old(p, strict=strict)


def _is(path, test):
    try: return test(os.stat(path).st_mode)
    except (OSError, ValueError): return False
