#!/usr/bin/env python3
"""Replace an APK's v2/v3 signing block with an APK Signature Scheme v2 block made with our own key.
usage: resign.py in.apk out.apk key.p12 pass-file
The zip entries are not touched (alignment stays), only the signing block is swapped."""
import struct, sys, hashlib
from cryptography.hazmat.primitives.serialization import pkcs12, Encoding, PublicFormat
from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.asymmetric import padding

MAGIC = b"APK Sig Block 42"
V2_ID = 0x7109871A
ALGO = 0x0103  # RSASSA-PKCS1-v1_5 with SHA2-256


def lp(b):
    return struct.pack("<I", len(b)) + b


def split(apk):
    eocd = apk.rfind(b"PK\x05\x06", len(apk) - 65557)
    assert eocd > 0, "no end of central directory"
    cd_size, cd_off = struct.unpack_from("<II", apk, eocd + 12)
    assert cd_off + cd_size == eocd, "zip has data between central directory and its end"
    start = cd_off
    if apk[cd_off - 16:cd_off] == MAGIC:
        size = struct.unpack_from("<Q", apk, cd_off - 24)[0]
        start = cd_off - size - 8
        assert struct.unpack_from("<Q", apk, start)[0] == size, "broken signing block"
    return apk[:start], apk[cd_off:eocd], apk[eocd:]


def digest(entries, cd, eocd):
    chunks = []
    for sec in (entries, cd, eocd):
        for i in range(0, len(sec), 1 << 20):
            c = sec[i:i + (1 << 20)]
            chunks.append(hashlib.sha256(b"\xa5" + struct.pack("<I", len(c)) + c).digest())
    return hashlib.sha256(b"\x5a" + struct.pack("<I", len(chunks)) + b"".join(chunks)).digest()


def eocd_with(eocd, off):
    return eocd[:16] + struct.pack("<I", off) + eocd[20:]


def main(src, dst, p12, passfile):
    key, cert, _ = pkcs12.load_key_and_certificates(open(p12, "rb").read(), open(passfile, "rb").read().strip())
    entries, cd, eocd = split(open(src, "rb").read())
    d = digest(entries, cd, eocd_with(eocd, len(entries)))
    signed = lp(lp(struct.pack("<I", ALGO) + lp(d))) + lp(lp(cert.public_bytes(Encoding.DER))) + lp(b"")
    sig = key.sign(signed, padding.PKCS1v15(), hashes.SHA256())
    pub = key.public_key().public_bytes(Encoding.DER, PublicFormat.SubjectPublicKeyInfo)
    signer = lp(signed) + lp(lp(struct.pack("<I", ALGO) + lp(sig))) + lp(pub)
    value = lp(lp(signer))
    pair = struct.pack("<QI", len(value) + 4, V2_ID) + value
    size = len(pair) + 8 + 16
    block = struct.pack("<Q", size) + pair + struct.pack("<Q", size) + MAGIC
    out = entries + block + cd + eocd_with(eocd, len(entries) + len(block))
    open(dst, "wb").write(out)


if __name__ == "__main__":
    main(*sys.argv[1:5])
