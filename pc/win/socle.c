/* Lanceur de Socle pour Windows : démarre la machine Java fournie avec l'appli, dans ce même processus. */
#ifndef UNICODE
#define UNICODE
#endif
#ifndef _UNICODE
#define _UNICODE
#endif
#define _WIN32_WINNT 0x0A00
#include <windows.h>
#include <setupapi.h>
#include <initguid.h>
#include <devpkey.h>
#include <dwmapi.h>
#include <wchar.h>
#include <stdio.h>
#include <jni.h>

static void fail(const wchar_t *what) {
    BOOL fr = PRIMARYLANGID(GetUserDefaultUILanguage()) == LANG_FRENCH;
    wchar_t m[512];
    swprintf(m, 512, fr ? L"Socle n'a pas pu démarrer (%ls).\nRéinstalle l'appli." : L"Socle couldn't start (%ls).\nReinstall the app.", what);
    MessageBoxW(NULL, m, L"Socle", MB_ICONERROR | MB_SETFOREGROUND);
    ExitProcess(1);
}

/* ---- Fonctions appelées par app.socle.Win ---- */

static void JNICALL win_awake(JNIEnv *e, jclass c, jboolean on) {
    /* L'état appartient au fil appelant, toujours celui de l'interface. */
    SetThreadExecutionState(ES_CONTINUOUS | (on ? ES_SYSTEM_REQUIRED : 0));
}

static BOOL CALLBACK title_bar(HWND w, LPARAM dark) {
    DWORD pid;
    wchar_t cls[64] = L"";
    GetWindowThreadProcessId(w, &pid);
    GetClassNameW(w, cls, 64);
    if (pid == GetCurrentProcessId() && !wcsncmp(cls, L"SunAwt", 6)) {
        BOOL on = (BOOL) dark;
        if (FAILED(DwmSetWindowAttribute(w, 20, &on, sizeof on))) DwmSetWindowAttribute(w, 19, &on, sizeof on);
    }
    return TRUE;
}

static void JNICALL win_dark(JNIEnv *e, jclass c, jboolean on) { EnumWindows(title_bar, on); }

static jboolean JNICALL win_motion(JNIEnv *e, jclass c) {
    BOOL on = TRUE;
    SystemParametersInfoW(SPI_GETCLIENTAREAANIMATION, 0, &on, 0);
    return on ? JNI_TRUE : JNI_FALSE;
}

/* Ajoute un nom à la ligne, séparé par une tabulation. */
static void append(wchar_t *line, size_t max, const wchar_t *s) {
    if (!*s || wcslen(line) + wcslen(s) + 2 > max) return;
    wcscat(line, L"\t");
    wcscat(line, s);
}

/* Un appareil USB branché par ligne : VID, puis les noms que Windows lui connaît. */
static jobjectArray JNICALL win_usb(JNIEnv *e, jclass c) {
    static wchar_t lines[64][512];
    int n = 0;
    HDEVINFO all = SetupDiGetClassDevsW(NULL, L"USB", NULL, DIGCF_PRESENT | DIGCF_ALLCLASSES);
    if (all != INVALID_HANDLE_VALUE) {
        SP_DEVINFO_DATA d = {.cbSize = sizeof d};
        for (DWORD i = 0; n < 64 && SetupDiEnumDeviceInfo(all, i, &d); i++) {
            wchar_t id[256] = L"", s[256];
            SetupDiGetDeviceInstanceIdW(all, &d, id, 255, NULL);
            wchar_t *v = wcsstr(id, L"VID_");
            if (!v || wcslen(v) < 8) continue;
            wcsncpy(lines[n], v + 4, 4);
            lines[n][4] = 0;
            DEVPROPTYPE t;
            ZeroMemory(s, sizeof s);
            if (SetupDiGetDevicePropertyW(all, &d, &DEVPKEY_Device_BusReportedDeviceDesc, &t, (BYTE *) s, sizeof s - 2, NULL, 0)) append(lines[n], 512, s);
            DWORD props[] = {SPDRP_FRIENDLYNAME, SPDRP_DEVICEDESC};
            for (int k = 0; k < 2; k++) {
                ZeroMemory(s, sizeof s);
                if (SetupDiGetDeviceRegistryPropertyW(all, &d, props[k], NULL, (BYTE *) s, sizeof s - 2, NULL)) append(lines[n], 512, s);
            }
            n++;
        }
        SetupDiDestroyDeviceInfoList(all);
    }
    jobjectArray out = (*e)->NewObjectArray(e, n, (*e)->FindClass(e, "java/lang/String"), NULL);
    for (int i = 0; out && i < n; i++) {
        jstring s = (*e)->NewString(e, (const jchar *) lines[i], (jsize) wcslen(lines[i]));
        (*e)->SetObjectArrayElement(e, out, i, s);
        (*e)->DeleteLocalRef(e, s);
    }
    return out;
}

/* ---- Démarrage ---- */

static BOOL CALLBACK raise(HWND w, LPARAM found) {
    wchar_t cls[64] = L"", name[64] = L"";
    GetClassNameW(w, cls, 64);
    GetWindowTextW(w, name, 64);
    if (wcscmp(cls, L"SunAwtFrame") || wcscmp(name, L"Socle")) return TRUE;
    if (IsIconic(w)) ShowWindow(w, SW_RESTORE);
    SetForegroundWindow(w);
    *(BOOL *) found = TRUE;
    return FALSE;
}

typedef jint (JNICALL *Create)(JavaVM **, void **, void *);

/* Java demande plus de pile que le fil principal n'en a. */
static DWORD WINAPI start(LPVOID dll) {
    HMODULE jvm = LoadLibraryW(dll);
    if (!jvm) fail(L"jvm.dll");
    Create create = (Create) (void *) GetProcAddress(jvm, "JNI_CreateJavaVM");
    if (!create) fail(L"JNI_CreateJavaVM");
    JavaVMOption o[] = {
        {"-Djava.class.path=app\\socle.jar", NULL},
        {"-Dsocle.exe=1", NULL},
        {"-Xmx512m", NULL},
        {"-XX:+UseSerialGC", NULL},
        {"-XX:TieredStopAtLevel=1", NULL},
        {"-Xshare:auto", NULL},
        {"-XX:-UsePerfData", NULL},
    };
    JavaVMInitArgs a = {JNI_VERSION_10, sizeof o / sizeof *o, o, JNI_FALSE};
    JavaVM *vm;
    JNIEnv *e;
    if (create(&vm, (void **) &e, &a) != JNI_OK) fail(L"Java");
    JNINativeMethod m[] = {
        {"usb0", "()[Ljava/lang/String;", (void *) win_usb},
        {"awake0", "(Z)V", (void *) win_awake},
        {"dark0", "(Z)V", (void *) win_dark},
        {"motion0", "()Z", (void *) win_motion},
    };
    jclass win = (*e)->FindClass(e, "app/socle/Win");
    if (!win || (*e)->RegisterNatives(e, win, m, 4)) fail(L"Win");
    jclass pc = (*e)->FindClass(e, "app/socle/Pc");
    jmethodID go = pc ? (*e)->GetStaticMethodID(e, pc, "main", "([Ljava/lang/String;)V") : NULL;
    if (!go) fail(L"Pc");
    (*e)->CallStaticVoidMethod(e, pc, go, (*e)->NewObjectArray(e, 0, (*e)->FindClass(e, "java/lang/String"), NULL));
    if ((*e)->ExceptionCheck(e)) fail(L"main");
    (*vm)->DestroyJavaVM(vm); /* Attend la fermeture de la fenêtre. */
    return 0;
}

int WINAPI wWinMain(HINSTANCE i, HINSTANCE p, PWSTR args, int show) {
    CreateMutexW(NULL, FALSE, L"Local\\app.socle");
    if (GetLastError() == ERROR_ALREADY_EXISTS) {
        BOOL found = FALSE;
        for (int t = 0; t < 30 && !found; t++) {
            EnumWindows(raise, (LPARAM) &found);
            if (!found) Sleep(100);
        }
        return 0;
    }
    wchar_t dir[32768], bin[32768 + 32];
    DWORD n = GetModuleFileNameW(NULL, dir, 32768);
    while (n && dir[n - 1] != L'\\') n--;
    dir[n] = 0;
    /* Java ne lit que les chemins de la page de code : sinon, on passe par le nom court. */
    BOOL lost = FALSE;
    WideCharToMultiByte(CP_ACP, WC_NO_BEST_FIT_CHARS, dir, -1, NULL, 0, NULL, &lost);
    if (lost) GetShortPathNameW(dir, dir, 32768);
    SetCurrentDirectoryW(dir);
    swprintf(bin, 32768 + 32, L"%lsruntime\\bin", dir);
    SetDllDirectoryW(bin); /* Remplace aussi le dossier courant dans la recherche des DLL. */
    wcscat(bin, L"\\server\\jvm.dll");
    /* Des réglages Java destinés à d'autres logiciels ne doivent pas s'appliquer ici. */
    SetEnvironmentVariableW(L"JAVA_TOOL_OPTIONS", NULL);
    SetEnvironmentVariableW(L"_JAVA_OPTIONS", NULL);
    SetEnvironmentVariableW(L"JDK_JAVA_OPTIONS", NULL);
    HANDLE t = CreateThread(NULL, 8 << 20, start, bin, STACK_SIZE_PARAM_IS_A_RESERVATION, NULL);
    if (!t) fail(L"thread");
    WaitForSingleObject(t, INFINITE);
    return 0;
}
