#!/usr/bin/env python3
"""List every import of a Windows exe/dll that this runtime does not have yet, all at once, the way the app looks them up.
   python3 tools/missing_imports.py <path to .exe or .dll> [more files...]
It reads the export tables in runtime/src/*.c ({ "DLL", "Function", fn } and R("DLL", "Function", fn)) and the data imports of
w64_data_import, and matches like w64_find() in runtime/src/core.c: same DLL (case and ".dll" ignored); api-ms-win-* also finds
KERNEL32; msvcr*/ucrtbase/vcruntime also find api-ms-win-crt-*/ucrtbase/vcruntime/msvcrt; msvcp* finds any msvcp*.
Imports by number are looked up as "#<number>", like modules.c does. DLLs that the game brings itself are listed apart."""
import pathlib, re, sys
try:
    import pefile
except ImportError:
    sys.exit("pip install pefile")

ROOT = pathlib.Path(__file__).resolve().parent.parent
pair = re.compile(r'(?:\{|\bR\()\s*"([^"]+?\.dll)"\s*,\s*"([^"]+)"', re.I)
reg = {}                                                  # name -> set of dll keys
data_crt, data_cpp = set(), set()

def key(d):
    return d.lower().split(".")[0]

for c in sorted((ROOT / "runtime/src").glob("*.c")):
    src = c.read_text(errors="replace")
    for dll, fn in pair.findall(src):
        reg.setdefault(fn, set()).add(key(dll))
    # tables made by a macro with a DLL parameter: #define XI(dll) { dll, "Name", fn }, ...  then XI("xinput1_3.dll")
    for mname, body in re.findall(r'#define\s+(\w+)\(dll\)((?:.*\\\n)*.*)', src):
        names = re.findall(r'\{\s*dll\s*,\s*"([^"]+)"', body)
        for dll in re.findall(r'\b' + mname + r'\(\s*"([^"]+)"\s*\)', src):
            for fn in names:
                reg.setdefault(fn, set()).add(key(dll))
    m = re.search(r"uint64_t w64_data_import\(const char \*dll, const char \*name\)\s*\{(.*?)\n\}", src, re.S)
    if m:
        body = m.group(1)
        cut = body.find('strncasecmp(dll, "MSVCP", 5)')
        data_crt.update(re.findall(r'strcmp\(name,\s*"([^"]+)"\)', body[:cut]))
        data_cpp.update(re.findall(r'strcmp\(name,\s*"([^"]+)"\)', body[cut:]))

def found(dll, name):
    d, have = key(dll), reg.get(name, set())
    if d in have:
        return True
    if (d.startswith("api-ms-win-") or d.startswith("ext-ms-win-")) and "kernel32" in have:
        return True
    if d.startswith(("msvcr", "ucrtbase", "vcruntime")) and any(h.startswith(("api-ms-win-crt-", "ucrtbase", "vcruntime", "msvcrt")) for h in have):
        return True
    if d.startswith("msvcp") and any(h.startswith("msvcp") for h in have):
        return True
    if d.startswith(("msvcr", "ucrtbase")) and name in data_crt:
        return True
    if d.startswith("msvcp") and name in data_cpp:
        return True
    return False

print(f"runtime: {len(reg)} function names, {len(data_crt) + len(data_cpp)} data imports")
OWN = ("physx", "apex", "nvcloth", "pxfoundation", "pxpvdsdk", "libogg", "libvorbis", "gfsdk", "winpixeventruntime")
bad = 0
for path in sys.argv[1:]:
    pe = pefile.PE(path, fast_load=True)
    pe.parse_data_directories(directories=[pefile.DIRECTORY_ENTRY["IMAGE_DIRECTORY_ENTRY_IMPORT"]])
    total, missing, own = 0, {}, {}
    for e in getattr(pe, "DIRECTORY_ENTRY_IMPORT", []):
        dll = e.dll.decode(errors="replace")
        for i in e.imports:
            total += 1
            name = i.name.decode(errors="replace") if i.name else f"#{i.ordinal}"
            if dll.lower().startswith(OWN):
                own.setdefault(dll, []).append(name)
            elif not found(dll, name):
                missing.setdefault(dll, []).append(name)
    n = sum(len(v) for v in missing.values())
    bad += n
    print(f"\n{path}: {total} imports, {n} missing in the runtime, {sum(len(v) for v in own.values())} from the game's own DLLs")
    for dll in sorted(missing, key=str.lower):
        print(f"  MISSING {dll}: {', '.join(sorted(missing[dll]))}")
    for dll in sorted(own, key=str.lower):
        print(f"  own DLL {dll}: {len(own[dll])} functions")
sys.exit(1 if bad and "--strict" in sys.argv else 0)
