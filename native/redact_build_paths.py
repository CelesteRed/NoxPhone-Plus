"""Redact the local account name from known unsigned Windows audio builds.

This tool is for the original .29 audio DLLs only. It changes fixed-width
build-path prefixes in .rdata and recomputes the PE checksum. It does not
change executable sections, bypass signatures or establish binary provenance.
Prefer rebuilding the native libraries with compiler path remapping.
"""
import hashlib
import re
import struct
import sys
from pathlib import Path

REPLACEMENT = b'C:\\Build\\local'

def sha(data):
    return hashlib.sha256(data).hexdigest()

def checksum(data, offset):
    total = 0
    for i in range(0, len(data), 2):
        if offset <= i < offset + 4:
            continue
        total += data[i] + ((data[i + 1] << 8) if i + 1 < len(data) else 0)
        total = (total & 0xffff) + (total >> 16)
    total = (total & 0xffff) + (total >> 16)
    return (total & 0xffff) + len(data)

def redact(original, expected_count):
    assert original[:2] == b'MZ'
    pe = struct.unpack_from('<I', original, 60)[0]
    assert original[pe:pe+4] == b'PE\0\0'
    n = struct.unpack_from('<H', original, pe + 6)[0]
    opt_size = struct.unpack_from('<H', original, pe + 20)[0]
    opt = pe + 24
    assert struct.unpack_from('<H', original, opt)[0] == 0x20b
    assert struct.unpack_from('<II', original, opt + 112 + 8*4) == (0, 0), 'Signed PE: refuse modification'
    checksum_offset = opt + 64
    assert checksum(original, checksum_offset) == struct.unpack_from('<I', original, checksum_offset)[0], 'Original PE checksum mismatch'
    regions = []
    for i in range(n):
        off = opt + opt_size + i*40
        name = original[off:off+8].split(b'\0')[0]
        size, start = struct.unpack_from('<II', original, off+16)
        flags = struct.unpack_from('<I', original, off+36)[0]
        if name == b'.rdata':
            assert not flags & 0x20000000
            regions.append((start,start+size))
    matches = list(re.finditer(rb'C:\\Users\\[^\\/\x00]{5}(?=\\)', original))
    assert len(matches) == expected_count
    assert len({m.group() for m in matches}) == 1
    assert all(any(a <= m.start() and m.end() <= b for a,b in regions) for m in matches)
    out = bytearray(original)
    for m in matches:
        assert len(REPLACEMENT) == len(m.group())
        out[m.start():m.end()] = REPLACEMENT
    struct.pack_into('<I', out, checksum_offset, checksum(out, checksum_offset))
    # Reconstruct the original exactly from the declared edits.
    inverse = bytearray(out)
    for m in matches:
        inverse[m.start():m.end()] = m.group()
    inverse[checksum_offset:checksum_offset+4] = original[checksum_offset:checksum_offset+4]
    assert bytes(inverse) == original
    return bytes(out)

EXPECTED = {'noxphone_df.dll': ('9830d138fd5d609965fc397b582f22142001831d53bb0c1bad35226236ac8375', '3388a41174e2ad6ae9aa609ed16dda1f4969e04e76607dc48c8ad0475932579d', 1138), 'noxphone_nn.dll': ('74e9f63afb0ae031eddab1300552a8325ed817ca8df9728e19019008c2cfee0b', 'ecd0514e44ca488181f8f0d3f60177d05f694a6005cbf7682f0742109dca495d', 35)}

def main():
    if len(sys.argv) != 3:
        raise SystemExit('Usage: python redact_build_paths.py ORIGINAL_DLL_DIR OUTPUT_DLL_DIR')
    src, dst = map(Path, sys.argv[1:])
    assert src.resolve() != dst.resolve(), 'Use a separate output directory'
    dst.mkdir(parents=True, exist_ok=True)
    for name, (before, after, count) in EXPECTED.items():
        original = (src/name).read_bytes()
        assert sha(original) == before, 'Unexpected input DLL'
        result = redact(original, count)
        assert sha(result) == after, 'Unexpected redacted DLL'
        (dst/name).write_bytes(result)
        print(name, count, 'paths redacted; SHA-256', after)

if __name__ == '__main__':
    main()
