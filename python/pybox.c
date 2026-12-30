/* Runs one Python script inside Android's isolated process (see PyService). The process ends afterwards. */
#define _GNU_SOURCE
#include <Python.h>
#include <jni.h>
#include <stdlib.h>
#include <sys/mman.h>
#include <unistd.h>

static int fail(PyStatus s) { dprintf(1, "Python could not start: %s\n", s.err_msg ? s.err_msg : "unknown"); return 70; }

/* Python is built for older Android versions, which do not have this call yet. */
static PyObject *memfd(PyObject *self, PyObject *name) {
    const char *n = PyUnicode_AsUTF8(name);
    if (!n) return NULL;
    int fd = memfd_create(n, MFD_CLOEXEC);
    return fd < 0 ? PyErr_SetFromErrno(PyExc_OSError) : PyLong_FromLong(fd);
}
static PyMethodDef memfd_def = {"memfd_create", memfd, METH_O, NULL};

JNIEXPORT jint JNICALL Java_com_phoneagent_app_PyService_run(JNIEnv *env, jclass c, jstring dir, jint in, jint out, jint res) {
    const char *d = (*env)->GetStringUTFChars(env, dir, NULL);
    char zip[1024], own[1024], start[256];
    snprintf(zip, sizeof zip, "%s/libpydata.so", d);
    snprintf(own, sizeof own, "%s/libpyboot.so", d);
    dup2(out, 1); dup2(out, 2);
    setenv("HOME", "/work", 1); setenv("TMPDIR", "/tmp", 1); setenv("MPLBACKEND", "Agg", 1); setenv("MPLCONFIGDIR", "/tmp/mpl", 1);
    PyPreConfig pre; PyPreConfig_InitIsolatedConfig(&pre); pre.utf8_mode = 1;
    PyStatus s = Py_PreInitialize(&pre);
    if (PyStatus_Exception(s)) return fail(s);
    PyConfig k; PyConfig_InitIsolatedConfig(&k);
    k.site_import = 0; k.buffered_stdio = 0; k.write_bytecode = 0; k.install_signal_handlers = 0; k.module_search_paths_set = 1;
    wchar_t *w = Py_DecodeLocale(zip, NULL), *b = Py_DecodeLocale(own, NULL);
    s = PyWideStringList_Append(&k.module_search_paths, w);
    if (!PyStatus_Exception(s)) s = PyWideStringList_Append(&k.module_search_paths, b);
    if (!PyStatus_Exception(s)) s = PyConfig_SetString(&k, &k.home, w);
    if (!PyStatus_Exception(s)) s = PyConfig_SetString(&k, &k.program_name, L"python3");
    if (!PyStatus_Exception(s)) s = Py_InitializeFromConfig(&k);
    if (PyStatus_Exception(s)) return fail(s);
    PyObject *os = PyImport_ImportModule("os"), *f = PyCFunction_New(&memfd_def, NULL);
    if (!os || !f || PyObject_SetAttrString(os, "memfd_create", f)) PyErr_Print();
    snprintf(start, sizeof start, "import boot\nboot.main(%d, %d)\n", in, res);
    return PyRun_SimpleString(start) == 0 ? 0 : 1;
}
