/*
 * prof.c - every 10 s one line: which threads of this process used how much of a core, on which core they ran last,
 * and the clocks. It answers "what holds the frame rate back" from a player's log. W64_PROF=0 turns it off.
 */
#define _GNU_SOURCE
#include "w64.h"
#include <sys/uio.h>
#include <dirent.h>
#include <signal.h>
#include <dlfcn.h>
#include <sys/syscall.h>
#include <ucontext.h>
#include <pthread.h>
#include <sys/prctl.h>
#include <time.h>
#include <unistd.h>

#define MAXT 512
typedef struct { int tid; unsigned long t; } seen_t;
static seen_t g_old[MAXT];
static int g_nold;

/* The game names its threads (GameThread, RenderThread 1, ...): the host thread gets the name, 15 characters. */
void w64_name_thread(const char *name)
{
    char b[16];
    size_t n = 0;
    for (; name && *name && n < 15; name++) if (*name != ' ') b[n++] = *name;
    b[n] = 0;
    if (n) { void usf_perf_named(const char *); prctl(PR_SET_NAME, b, 0, 0, 0); usf_perf_named(b); }
}

/*
 * Where the game's main thread spends its time: 40 times a second a signal asks it where it is; every 30 s the log gets
 * the game functions (guest addresses) it was found in most often. Time inside the runtime counts for the Windows
 * function that was called last. W64_PROF=1 leaves this part out, 2 (default) has it.
 */
#define MAXS 1300
static volatile uint64_t g_pc[MAXS];
static const char *volatile g_in[MAXS];
static volatile int g_ns;
int32_t usf_main_tid(void);
const char *w64_jit_last_hostfn(void);
void w64_prof_start(void);
/*
 * Which of the game's own scripts the main thread is in, and through which places of the engine it got there: at each look the
 * game's stack is searched for Unreal's script frames (they begin with a known address; +0x10 the function, +0x18 the object) and
 * for return addresses. The names are looked up later. This is what tells a slow script from a slow engine.
 */
#define FRAME_IS 0x147333138ull
#define SITES 48
uint64_t w64_jit_guest_sp(void);
extern const char *w64_script_name(uint64_t fn, uint64_t obj, char *b, size_t n) __attribute__((weak));
static uint64_t g_script[MAXS][4];                        /* first script: function, object; the one that runs: function, object */
static uint32_t g_site[MAXS][SITES];                      /* return addresses, less 0x140000000 */
static volatile int g_look_main = W64_GALVAN_ADDRESSES;   /* the script detector knows GALVAN's exe only */
static void look_at_stack(int i)
{
    static uint64_t st[6144];
    g_script[i][0] = 0; g_site[i][0] = 0;
    const uint64_t sp = w64_jit_guest_sp() & ~7ull;
    if (!g_look_main || sp < 0x10000) return;
    size_t got = 0;                                       /* page by page: the stack may end */
    while (got < sizeof st) {
        size_t n = 4096 - ((sp + got) & 4095);
        if (n > sizeof st - got) n = sizeof st - got;
        struct iovec l = { (char *)st + got, n }, r = { (void *)(uintptr_t)(sp + got), n };
        if (syscall(SYS_process_vm_readv, getpid(), &l, 1UL, &r, 1UL, 0UL) != (long)n) break;
        got += n;
    }
    int k = 0;
    for (size_t j = 0; j + 4 < got / 8; j++) {
        if (st[j] == FRAME_IS) {
            if (!g_script[i][0]) { g_script[i][2] = st[j + 2]; g_script[i][3] = st[j + 3]; }
            g_script[i][0] = st[j + 2]; g_script[i][1] = st[j + 3];
        } else if (k < SITES && st[j] > 0x140001000ull && st[j] < 0x147255000ull) g_site[i][k++] = (uint32_t)(st[j] - 0x140000000ull);
    }
    if (k < SITES) g_site[i][k] = 0;
}

static void on_sample(int sig, siginfo_t *si, void *ucv)
{
    (void)sig; (void)si;
    int i = g_ns;
    if (i >= MAXS) return;
#if defined(__aarch64__)
    g_pc[i] = ((ucontext_t *)ucv)->uc_mcontext.pc;
#elif defined(__x86_64__)
    g_pc[i] = (uint64_t)((ucontext_t *)ucv)->uc_mcontext.gregs[REG_RIP];
#endif
    g_in[i] = w64_jit_last_hostfn();
    look_at_stack(i);
    g_ns = i + 1;
}

static int tid_named(const char *name)
{
    DIR *dir = opendir("/proc/self/task");
    struct dirent *e;
    int found = 0;
    while (dir && !found && (e = readdir(dir))) {
        char p[64], b[32] = "";
        if (e->d_name[0] == '.') continue;
        snprintf(p, sizeof p, "/proc/self/task/%.12s/comm", e->d_name);
        FILE *f = fopen(p, "r");
        if (f) { if (fgets(b, sizeof b, f)) b[strcspn(b, "\n")] = 0; fclose(f); }
        if (!strcmp(b, name)) found = atoi(e->d_name);
    }
    if (dir) closedir(dir);
    return found;
}
static char g_look_name[24] = "main thread";
typedef struct { uint64_t va; const char *in; int n; } spot_t;
static int by_n(const void *a, const void *b) { return ((const spot_t *)b)->n - ((const spot_t *)a)->n; }
static void report_samples(void)
{
    extern void w64_jit_lookup_many(const uint64_t *pcs, uint64_t *vas, size_t n);
    static spot_t s[MAXS];
    static uint64_t pcs[MAXS], vas[MAXS];
    int n = g_ns, k = 0;
    for (int i = 0; i < n; i++) pcs[i] = g_pc[i];
    w64_jit_lookup_many(pcs, vas, (size_t)n);
    for (int i = 0; i < n; i++) {
        uint64_t va = vas[i];
        const char *in = va ? NULL : g_in[i];
        int j = 0;
        while (j < k && !(s[j].va == va && (va || s[j].in == in || (s[j].in && in && !strcmp(s[j].in, in))))) j++;
        if (j == k) { s[k].va = va; s[k].in = in; s[k++].n = 0; }
        s[j].n++;
    }
    g_ns = 0;
    if (n < 100) return;
    qsort(s, (size_t)k, sizeof s[0], by_n);
    char line[1200];
    int len = snprintf(line, sizeof line, "[spots] %s, %d looks:", g_look_name, n);
    for (int j = 0; j < k && j < 28 && len < 1100; j++) {
        double p = 100.0 * s[j].n / n;
        if (p < 0.6) break;
        if (s[j].va) len += snprintf(line + len, sizeof line - (size_t)len, " %llx %.1f", (unsigned long long)s[j].va, p);
        else len += snprintf(line + len, sizeof line - (size_t)len, " %.40s %.1f", s[j].in ? s[j].in : "?", p);
    }
    w64_log("%s", line);
    /* and the places in the app's own code (offsets in libmain.so, 64 bytes each) */
    Dl_info me;
    if (!dladdr((void *)(uintptr_t)w64_prof_start, &me) || !me.dli_fbase) return;
    uint64_t base = (uint64_t)(uintptr_t)me.dli_fbase;
    int host = 0, guest = 0;
    k = 0;
    for (int i = 0; i < n; i++) {
        if (vas[i]) { guest++; continue; }
        uint64_t o = pcs[i] - base;
        if (pcs[i] < base || o > 0x4000000) o = 0; else { host++; o = (o >> 6 << 6) + 1; }
        int j = 0;
        while (j < k && s[j].va != o) j++;
        if (j == k) { s[k].va = o; s[k++].n = 0; }
        s[j].n++;
    }
    qsort(s, (size_t)k, sizeof s[0], by_n);
    len = snprintf(line, sizeof line, "[spots] game code %.1f, app %.1f, system %.1f:", 100.0 * guest / n, 100.0 * host / n, 100.0 * (n - guest - host) / n);
    for (int j = 0; j < k && j < 24 && len < 1100; j++) if (s[j].va) len += snprintf(line + len, sizeof line - (size_t)len, " +%llx %.1f", (unsigned long long)(s[j].va - 1), 100.0 * s[j].n / n);
    w64_log("%s", line);
    /* the game's code by megabytes: neighbours belong to the same part of the engine */
    k = 0;
    for (int i = 0; i < n; i++) {
        uint64_t o = vas[i] >> 20;
        int j = 0;
        if (!o) continue;
        while (j < k && s[j].va != o) j++;
        if (j == k) { s[k].va = o; s[k++].n = 0; }
        s[j].n++;
    }
    qsort(s, (size_t)k, sizeof s[0], by_n);
    len = snprintf(line, sizeof line, "[spots] game code by megabyte:");
    for (int j = 0; j < k && j < 40 && len < 1100; j++) len += snprintf(line + len, sizeof line - (size_t)len, " %llx %.1f", (unsigned long long)s[j].va, 100.0 * s[j].n / n);
    w64_log("%s", line);
}
/* before report_samples: it empties the list */
static void report_scripts(void)
{
    static struct { uint64_t f; char s[120]; int n; } t[400];
    static struct { uint32_t a; int n; } q[6000];
    const int n = g_ns;
    char line[3000], b[120];
    if (n < 100 || !w64_script_name) return;
    for (int in = 0; in < 2; in++) {
        int k = 0, any = 0;
        for (int i = 0; i < n; i++) {
            if (!g_script[i][0]) continue;
            any++;
            w64_script_name(g_script[i][in * 2], g_script[i][in * 2 + 1], b, sizeof b);
            int j = 0;
            while (j < k && strcmp(t[j].s, b)) j++;
            if (j == k) { if (k == 400) continue; snprintf(t[k].s, sizeof t[k].s, "%s", b); t[k++].n = 0; }
            t[j].n++;
        }
        int len = snprintf(line, sizeof line, "[scripts] %s, in %.1f of 100 looks:", in ? "the one that runs" : "begun by", 100.0 * any / n);
        for (int r = 0; r < 28; r++) {
            int m = 0;
            for (int j = 1; j < k; j++) if (t[j].n > t[m].n) m = j;
            if (!k || t[m].n < 3 || len > (int)sizeof line - 160) break;
            len += snprintf(line + len, sizeof line - (size_t)len, " %s %.1f;", t[m].s, 100.0 * t[m].n / n);
            t[m].n = 0;
        }
        w64_log("%s", line);
    }
    int k = 0;
    for (int i = 0; i < n; i++) for (int s = 0; s < SITES && g_site[i][s]; s++) {
        const uint32_t a = g_site[i][s];
        int j = 0, twice = 0;
        for (int e = 0; e < s; e++) twice |= g_site[i][e] == a;
        if (twice) continue;
        while (j < k && q[j].a != a) j++;
        if (j == k) { if (k == 6000) continue; q[k].a = a; q[k++].n = 0; }
        q[j].n++;
    }
    int len = snprintf(line, sizeof line, "[scripts] places on the way:");
    for (int r = 0; r < 110; r++) {
        int m = 0;
        for (int j = 1; j < k; j++) if (q[j].n > q[m].n) m = j;
        if (!k || q[m].n * 100 < n * 2) break;
        len += snprintf(line + len, sizeof line - (size_t)len, " %x %.0f", q[m].a, 100.0 * q[m].n / n);
        q[m].n = 0;
    }
    w64_log("%s", line);
}
static int g_look_tid;
static void nap10(int look)
{
    if (!look) { sleep(10); return; }
    for (int i = 0; i < 400; i++) {
        struct timespec t = { 0, 25000000 };
        nanosleep(&t, NULL);
        int tid = g_look_tid ? g_look_tid : usf_main_tid();
        if (tid > 0) syscall(SYS_tgkill, getpid(), tid, SIGPROF);
    }
}

static void *prof_main(void *u)
{
    (void)u;
    const char *lv = getenv("W64_PROF");
    int look = !(lv && *lv == '1'), round = 0;
    if (look) {
        struct sigaction sa;
        memset(&sa, 0, sizeof sa);
        sa.sa_sigaction = on_sample;
        sa.sa_flags = SA_SIGINFO | SA_RESTART | SA_ONSTACK;
        sigaction(SIGPROF, &sa, NULL);
    }
    prctl(PR_SET_NAME, "w64-prof", 0, 0, 0);
    double hz = (double)sysconf(_SC_CLK_TCK);
    struct timespec a, b;
    clock_gettime(CLOCK_MONOTONIC, &a);
    for (;;) {
        nap10(look);
        if (look && ++round % 3 == 0) {
            if (g_look_main) report_scripts();
            report_samples();
            /* next: the main thread again, or (every third time) one of the engine's workers */
            g_look_tid = 0; snprintf(g_look_name, sizeof g_look_name, "main thread");
            if (round / 3 % 3 == 2) {
                static const char *const who[] = { "ForegroundWorke", "BackgroundWorke", "RenderThread 0" };
                g_look_tid = tid_named(who[round / 9 % 3]);
                if (g_look_tid) snprintf(g_look_name, sizeof g_look_name, "%s", who[round / 9 % 3]);
            }
        }
        g_look_main = W64_GALVAN_ADDRESSES && !g_look_tid;
        static struct { int tid, cpu; unsigned long t, d; char name[24]; } now[MAXT];
        int n = 0;
        DIR *dir = opendir("/proc/self/task");
        if (!dir) return NULL;
        for (struct dirent *e; (e = readdir(dir)) && n < MAXT; ) {
            int tid = atoi(e->d_name);
            char p[64], s[1024];
            if (tid <= 0) continue;
            snprintf(p, sizeof p, "/proc/self/task/%d/stat", tid);
            FILE *f = fopen(p, "r");
            if (!f) continue;
            size_t k = fread(s, 1, sizeof s - 1, f);
            fclose(f);
            s[k] = 0;
            char *o = strchr(s, '('), *c = strrchr(s, ')');
            if (!o || !c) continue;
            *c = 0;
            snprintf(now[n].name, sizeof now[n].name, "%s", o + 1);
            unsigned long ut = 0, st = 0;
            int field = 3, cpu = -1;
            for (char *q = strtok(c + 1, " "); q; q = strtok(NULL, " "), field++) {
                if (field == 14) ut = strtoul(q, NULL, 10);
                else if (field == 15) st = strtoul(q, NULL, 10);
                else if (field == 39) cpu = atoi(q);
            }
            now[n].tid = tid; now[n].t = ut + st; now[n].cpu = cpu; now[n].d = ut + st;
            for (int i = 0; i < g_nold; i++) if (g_old[i].tid == tid) { now[n].d = ut + st - g_old[i].t; break; }
            n++;
        }
        closedir(dir);
        clock_gettime(CLOCK_MONOTONIC, &b);
        double sec = (double)(b.tv_sec - a.tv_sec) + (double)(b.tv_nsec - a.tv_nsec) / 1e9;
        a = b;
        unsigned long sum = 0;
        for (int i = 0; i < n; i++) { g_old[i].tid = now[i].tid; g_old[i].t = now[i].t; sum += now[i].d; }
        g_nold = n;
        char line[700];
        int len = snprintf(line, sizeof line, "[prof] %d threads %.0f%%:", n, 100.0 * (double)sum / hz / sec);
        for (int r = 0; r < 9; r++) {
            int m = -1;
            for (int i = 0; i < n; i++) if (now[i].d && (m < 0 || now[i].d > now[m].d)) m = i;
            if (m < 0 || 100.0 * (double)now[m].d / hz / sec < 2) break;
            len += snprintf(line + len, sizeof line - (size_t)len, " %s %.0f%%/c%d", now[m].name, 100.0 * (double)now[m].d / hz / sec, now[m].cpu);
            now[m].d = 0;
        }
        len += snprintf(line + len, sizeof line - (size_t)len, " | MHz");
        for (int i = 0; i < 8 && len < (int)sizeof line - 12; i++) {
            char p[96];
            int khz = 0;
            snprintf(p, sizeof p, "/sys/devices/system/cpu/cpu%d/cpufreq/scaling_cur_freq", i);
            FILE *f = fopen(p, "r");
            if (f) { if (fscanf(f, "%d", &khz) != 1) khz = 0; fclose(f); }
            len += snprintf(line + len, sizeof line - (size_t)len, " %d", khz / 1000);
        }
        w64_log("%s", line);
    }
}

void w64_prof_start(void)
{
    static int once;
    const char *e = getenv("W64_PROF");
    pthread_t t;
    if (once++ || (e && *e == '0')) return;
    if (!pthread_create(&t, NULL, prof_main, NULL)) pthread_detach(t);
}

/* HRESULT SetThreadDescription(HANDLE, PCWSTR): only a thread that names itself (that is what Unreal does) */
static void SetThreadDescription_(CPU *c)
{
    if ((int64_t)A(0) == -2 && AW(1)) { char *u = w16_to_utf8(AW(1), -1); w64_name_thread(u); free(u); }
    RET(0);
}
const w64_export_t w64_prof_exports[] = { { "KERNEL32.dll", "SetThreadDescription", SetThreadDescription_ }, { 0 } };
