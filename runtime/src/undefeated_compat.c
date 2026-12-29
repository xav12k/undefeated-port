/*
 * undefeated_compat.c - Windows functions that UNDEFEATED (Unreal Engine 4.18, 2019 exe) imports and the shared runtime did not have.
 * Found all at once with tools/missing_imports.py (the same list as "[missing-import]" in the phone's log of 0.1.0).
 *  - C runtime: strcpy, strcat, wcslen, towlower (Windows' wchar_t is 16 bits), atol (Windows' long is 32 bits), _getch.
 *  - WININET (Unreal's HTTP module on Windows): "no internet" answers, so the game goes on offline.
 *  - WLDAP32 (libcurl's LDAP, never used by the game): every call fails as "no server", by number like the game imports them.
 * MSVCP140's _Inf (a number, not a function) is in w64_data_import (ue5_compat.c).
 */
#define _GNU_SOURCE
#include "w64.h"
#include <ctype.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <wctype.h>

/* ---- C runtime (api-ms-win-crt-*) ---- */
static void u_strcpy(CPU *c) { if (A(0) && A(1)) strcpy((char *)AP(0), AS(1)); RET(A(0)); }
static void u_strcat(CPU *c) { if (A(0) && A(1)) strcat((char *)AP(0), AS(1)); RET(A(0)); }
static void u_wcslen(CPU *c)
{
    const uint16_t *s = AW(0);
    uint64_t n = 0;
    if (s) while (s[n]) n++;
    RET(n);
}
static void u_towlower(CPU *c)
{
    uint32_t ch = AU(0) & 0xFFFFu;
    if (ch == 0xFFFFu) RET(0xFFFFu);                    /* WEOF */
    if (ch < 0x80) RET((uint32_t)tolower((int)ch));
    RET((uint32_t)towlower((wint_t)ch) & 0xFFFFu);
}
static void u_atol(CPU *c) { RET((uint64_t)(int64_t)(int32_t)(A(0) ? strtol(AS(0), NULL, 10) : 0)); }
static void u_getch(CPU *c) { RET(13); }               /* a console key: Enter (the game has no console here) */

/* ---- WININET: offline ---- */
#define ERROR_INTERNET_CANNOT_CONNECT 12029u
static void wi_fail_null(CPU *c) { w64_set_last_error(ERROR_INTERNET_CANNOT_CONNECT); RET(0); }   /* HINTERNET NULL / BOOL FALSE */
static void wi_attempt(CPU *c) { RET(ERROR_INTERNET_CANNOT_CONNECT); }                           /* DWORD InternetAttemptConnect(DWORD) */
static void wi_status_cb(CPU *c) { RET(0); }            /* InternetSetStatusCallbackW: previous callback NULL */

/* ---- WLDAP32 by number: nothing to connect to ---- */
#define LDAP_SERVER_DOWN 0x51u
static void ld_zero(CPU *c) { RET(0); }                 /* ldap_init / ldap_sslinit / ldap_first_* ...: NULL */
static void ld_down(CPU *c) { RET(LDAP_SERVER_DOWN); }  /* ldap_*_s, ldap_set_option ...: an error code */
static void ld_err2string(CPU *c) { static const char s[] = "LDAP is not available"; RET((uintptr_t)s); }

static const w64_export_t undefeated_exports[] = {
    { "api-ms-win-crt-string-l1-1-0.dll", "strcpy", u_strcpy },
    { "api-ms-win-crt-string-l1-1-0.dll", "strcat", u_strcat },
    { "api-ms-win-crt-string-l1-1-0.dll", "wcslen", u_wcslen },
    { "api-ms-win-crt-string-l1-1-0.dll", "towlower", u_towlower },
    { "api-ms-win-crt-convert-l1-1-0.dll", "atol", u_atol },
    { "api-ms-win-crt-conio-l1-1-0.dll", "_getch", u_getch },
    { "WININET.dll", "InternetQueryOptionW", wi_fail_null },
    { "WININET.dll", "InternetSetOptionW", wi_fail_null },
    { "WININET.dll", "InternetSetStatusCallbackW", wi_status_cb },
    { "WININET.dll", "HttpOpenRequestW", wi_fail_null },
    { "WININET.dll", "HttpSendRequestW", wi_fail_null },
    { "WININET.dll", "HttpQueryInfoW", wi_fail_null },
    { "WININET.dll", "InternetAttemptConnect", wi_attempt },
    /* WLDAP32 numbers as the game imports them (libcurl): 22 ber_free, 26 ldap_err2string ... the error-string one returns text */
    { "WLDAP32.dll", "#22", ld_zero },   { "WLDAP32.dll", "#26", ld_zero },   { "WLDAP32.dll", "#27", ld_zero },
    { "WLDAP32.dll", "#30", ld_zero },   { "WLDAP32.dll", "#32", ld_zero },   { "WLDAP32.dll", "#33", ld_zero },
    { "WLDAP32.dll", "#35", ld_zero },   { "WLDAP32.dll", "#41", ld_zero },   { "WLDAP32.dll", "#46", ld_zero },
    { "WLDAP32.dll", "#50", ld_zero },   { "WLDAP32.dll", "#60", ld_zero },   { "WLDAP32.dll", "#79", ld_zero },
    { "WLDAP32.dll", "#143", ld_zero },  { "WLDAP32.dll", "#200", ld_down },  { "WLDAP32.dll", "#211", ld_down },
    { "WLDAP32.dll", "#301", ld_zero },
    { 0 }
};
__attribute__((constructor)) static void undefeated_compat_init(void) { w64_register_fallback(undefeated_exports); (void)ld_err2string; }
