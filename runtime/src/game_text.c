/*
 * game_text.c - collects the words of GALVAN's menus, for translating them.
 *
 * The game is in English only and brings no list of its texts. Unreal keeps each one as a small object (FTextHistory_Base): the
 * number of its namespace and of its key, and the English words. Every 90 seconds, on a slow core, the game's memory is looked through
 * for these objects; what is new goes to saves/game_texts.txt as "namespace <tab> key <tab> words". Only reads. Only with W64_GAME_TEXT=1:
 * all the words are known now, and it took a fifth of a core for a while each time.
 *
 * The addresses are those of GALVAN 0.19.4; with another version the check at the start fails and nothing happens.
 */
#define _GNU_SOURCE
#include "w64.h"
#include <errno.h>
#include <pthread.h>
#include <stdarg.h>
#include <sys/mman.h>
#include <sys/prctl.h>
#include <sys/resource.h>
#include <sys/syscall.h>
#include <sys/uio.h>
#include <unistd.h>

#define TEXT_KIND  0x1472b0548ull                         /* the object's table of functions; number 18 writes it out */
#define TEXT_WRITE 0x1412bc670ull
#define TEXT_KEYS  0x1492e8be8ull                         /* +8: tables of 1365 { characters *, int length, ... } of 24 bytes */

static int get(uint64_t at, void *to, size_t n)
{
    struct iovec l = { to, n }, r = { (void *)(uintptr_t)at, n };
    if (at < 0x10000 || syscall(SYS_process_vm_readv, getpid(), &l, 1UL, &r, 1UL, 0UL) != (long)n) { memset(to, 0, n); return 0; }
    return 1;
}
static uint64_t g64(uint64_t a) { uint64_t v; get(a, &v, 8); return v; }

/* UTF-16 to UTF-8 on one line; 0 if it is no text */
static int put(char *b, size_t cap, const uint16_t *w, int n)
{
    size_t o = 0;
    for (int i = 0; i < n; i++) {
        uint32_t c = w[i];
        if (o + 5 > cap || !c) return 0;
        if (c >= 0xD800 && c < 0xDC00 && i + 1 < n && (w[i + 1] & 0xFC00) == 0xDC00) c = 0x10000 + ((c - 0xD800) << 10) + (w[++i] - 0xDC00u);
        else if (c >= 0xD800 && c < 0xE000) return 0;
        if (c == '\n' || c == '\t' || c == '\r' || c == '\\') { b[o++] = '\\'; b[o++] = c == '\n' ? 'n' : c == '\t' ? 't' : c == '\r' ? 'r' : '\\'; }
        else if (c < 32) return 0;
        else if (c < 0x80) b[o++] = (char)c;
        else if (c < 0x800) { b[o++] = (char)(0xC0 | c >> 6); b[o++] = (char)(0x80 | (c & 63)); }
        else if (c < 0x10000) { b[o++] = (char)(0xE0 | c >> 12); b[o++] = (char)(0x80 | (c >> 6 & 63)); b[o++] = (char)(0x80 | (c & 63)); }
        else { b[o++] = (char)(0xF0 | c >> 18); b[o++] = (char)(0x80 | (c >> 12 & 63)); b[o++] = (char)(0x80 | (c >> 6 & 63)); b[o++] = (char)(0x80 | (c & 63)); }
    }
    b[o] = 0;
    return 1;
}
static int key_of(int32_t i, char *b, size_t cap)
{
    b[0] = 0;
    if (i == -1) return 1;
    if (i < 0 || i > 4000000) return 0;
    uint64_t t = g64(g64(TEXT_KEYS + 8) + 8 * (uint64_t)(i / 1365));
    struct { uint64_t p; int32_t n, more; } e;
    if (!t || !get(t + 24 * (uint64_t)(i % 1365), &e, 16) || !e.p) return 0;
    if (e.n < 0) {                                        /* the key is a number of 128 bits */
        uint32_t g[4];
        if (!get(e.p, g, 16)) return 0;
        snprintf(b, cap, "%08X%08X%08X%08X", g[0], g[1], g[2], g[3]);
        return 1;
    }
    uint16_t w[400];
    if (e.n > 400 || (e.n && !get(e.p, w, 2 * (size_t)e.n))) return 0;
    return put(b, cap, w, e.n);
}

static uint64_t g_seen[1 << 17];
static int g_num;
static int is_new(const char *s)
{
    uint64_t h = 1469598103934665603ull;
    for (; *s && *s != '\n'; s++) h = (h ^ (uint8_t)*s) * 1099511628211ull;
    if (!h) h = 1;
    size_t mask = sizeof g_seen / sizeof *g_seen - 1, i = h & mask;
    while (g_seen[i]) { if (g_seen[i] == h) return 0; i = (i + 1) & mask; }
    if (g_num > 100000) return 0;
    g_seen[i] = h; g_num++;
    return 1;
}
static int look_at(uint64_t at, FILE *f)
{
    struct { uint64_t kind, a, b; int32_t space, key; uint64_t words; int32_t num, max; uint64_t shown; } o;
    if (!get(at, &o, sizeof o) || o.kind != TEXT_KIND) return 0;
    uint16_t w[4096];
    if (o.num < 2) {                                      /* no English words kept: those shown */
        struct { uint64_t p; int32_t n, m; } s;
        if (!get(o.shown, &s, 16)) return 0;
        o.words = s.p; o.num = s.n; o.max = s.m;
    }
    if (o.num < 2 || o.num > o.max || o.num > 4096 || !get(o.words, w, 2 * (size_t)o.num) || w[o.num - 1]) return 0;
    static char ns[1300], key[1300], text[13000], line[16000];
    if (!key_of(o.space, ns, sizeof ns) || !key_of(o.key, key, sizeof key) || !key[0] || !put(text, sizeof text, w, o.num - 1)) return 0;
    snprintf(line, sizeof line, "%s\t%s\t%s\n", ns, key, text);
    if (!is_new(line)) return 0;
    fputs(line, f);
    return 1;
}
#define PART (1u << 16)
#define STEP (1u << 24)
int game_text_once(const char *file)
{
    static uint64_t buf[PART / 8];
    static unsigned char in[STEP / 4096];
    FILE *f = fopen(file, "a"), *m = fopen("/proc/self/maps", "r");
    int found = 0;
    unsigned parts = 0;
    char l[600];
    while (f && m && fgets(l, sizeof l, m)) {
        uint64_t a, e; char p[8]; int at = 0;
        if (sscanf(l, "%lx-%lx %7s %*s %*s %*s %n", (unsigned long *)&a, (unsigned long *)&e, p, &at) < 3 || p[0] != 'r' || p[1] != 'w') continue;
        /* the game's memory: without a name, Android's names for such memory, or k32_sync.c's arena of 48 GB (mostly empty) */
        const char *name = l + at;
        if (*name && *name != '\n' && strncmp(name, "[anon", 5) && strncmp(name, "[heap", 5) && !strstr(name, "w64heap")) continue;
        for (; a < e; a += STEP) {
            size_t n = e - a < STEP ? (size_t)(e - a) : STEP;
            if (mincore((void *)(uintptr_t)a, n, in)) continue;
            for (size_t o = 0; o < n; o += PART) {
                size_t k = n - o < PART ? n - o : PART;
                int any = 0;                              /* (what Android has put away stays there) */
                for (size_t i = o / 4096; i < (o + k + 4095) / 4096; i++) any |= in[i] & 1;
                if (!any) continue;
                struct iovec to = { buf, k }, from = { (void *)(uintptr_t)(a + o), k };
                long got = syscall(SYS_process_vm_readv, getpid(), &to, 1UL, &from, 1UL, 0UL);
                for (long i = 0; i < got / 8; i++) if (buf[i] == TEXT_KIND) found += look_at(a + o + 8 * (uint64_t)i, f);
                if (++parts % 16 == 0) usleep(1500);
            }
        }
    }
    if (f) fclose(f);
    if (m) fclose(m);
    return found;
}
static void *text_main(void *u)
{
    (void)u;
    prctl(PR_SET_NAME, "game-text", 0, 0, 0);
    setpriority(PRIO_PROCESS, (id_t)syscall(SYS_gettid), 19);
    const char *d = getenv("W64_SAVEDIR");
    char f[1024], l[16000];
    snprintf(f, sizeof f, "%s/game_texts.txt", d && *d ? d : w64_userdir);
    FILE *old = fopen(f, "r");
    if (old) { while (fgets(l, sizeof l, old)) is_new(l); fclose(old); }
    sleep(40);
    if (g64(TEXT_KIND + 18 * 8) != TEXT_WRITE) { w64_log("[text] another version of the game: texts are not collected"); return NULL; }
    for (int i = 0; ; i++) {
        int n = game_text_once(f);
        if (n || !i) w64_log("[text] %d new texts of the game, %d in all: game_texts.txt", n, g_num);
        sleep(90);
    }
}
void text_start(void)
{
    const char *e = getenv("W64_GAME_TEXT");
    pthread_t t;
    if (e && *e == '1' && pthread_create(&t, NULL, text_main, NULL) == 0) pthread_detach(t);
}
