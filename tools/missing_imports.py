#!/usr/bin/env python3
"""List every import of a Windows exe/dll that this runtime does not have yet, all at once.
   python3 tools/missing_imports.py <path to .exe or .dll> [more files...]
Reads the export tables in runtime/src/*.c ({ "DLL", "Function", fn }) and compares by function name, ignoring case of the DLL.
DLLs that the game brings itself (found next to it) are loaded as modules, so their imports are listed as "own DLL"."""
import pathlib, re, sys
try:
    import pefile
except ImportError:
    sys.exit("pip install pefile")

ROOT = pathlib.Path(__file__).resolve().parent.parent
pair = re.compile(r'(?:\{|\bR\()\s*"([^"]+?\.dll)"\s*,\s*"([^"]+)"', re.I)
data = re.compile(r'strcmp\(name,\s*"([^"]+)"\)')      # data imports (w64_data_import)
have, have_dll = set(), {}
for c in sorted((ROOT / "runtime/src").glob("*.c")):
    for dll, fn in pair.findall(c.read_text(errors="replace")):
        have.add(fn); have_dll.setdefault(fn, set()).add(dll.lower())
    have.update(data.findall(c.read_text(errors="replace")))
print(f"runtime: {len(have)} function names")
OWN = ("physx", "apex", "nvcloth", "pxfoundation", "pxpvdsdk", "libogg", "libvorbis", "gfsdk", "winpixeventruntime")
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
            elif name not in have:
                missing.setdefault(dll, []).append(name)
    n = sum(len(v) for v in missing.values())
    print(f"\n{path}: {total} imports, {n} missing in the runtime, {sum(len(v) for v in own.values())} from the game's own DLLs")
    for dll in sorted(missing, key=str.lower):
        print(f"  MISSING {dll}: {', '.join(sorted(missing[dll]))}")
    for dll in sorted(own, key=str.lower):
        print(f"  own DLL {dll}: {len(own[dll])} functions")
