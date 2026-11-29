import zlib, struct, os, math, numpy as np, nbtlib, io
def chunks(path):
    b = open(path, "rb").read()
    if len(b) < 8192: return
    for i in range(1024):
        off = int.from_bytes(b[i*4:i*4+3], "big"); n = b[i*4+3]
        if not off: continue
        p = off * 4096; ln = struct.unpack(">i", b[p:p+4])[0]; comp = b[p+4]
        data = b[p+5:p+4+ln]
        raw = zlib.decompress(data) if comp == 2 else (__import__("gzip").decompress(data) if comp == 1 else data)
        yield nbtlib.File.parse(io.BytesIO(raw))
def section_blocks(sec):
    bs = sec.get("block_states")
    if bs is None: return None, None
    pal = []
    for e in bs["palette"]:
        if isinstance(e, str):
            pal.append(str(e)); continue
        n = str(e["Name"] if "Name" in e else e["id"] if "id" in e else e[""])
        pr = e.get("Properties", e.get("properties"))
        if pr: n += "[" + ",".join(f"{k}={v}" for k, v in sorted(pr.items())) + "]"
        pal.append(n)
    if "data" not in bs: return pal, np.zeros(4096, np.int64)
    bits = max(4, math.ceil(math.log2(len(pal)))); per = 64 // bits
    longs = np.array(bs["data"], np.int64).view(np.uint64)
    v = ((longs[:, None] >> (np.arange(per, dtype=np.uint64) * np.uint64(bits))) & np.uint64((1 << bits) - 1)).reshape(-1)[:4096]
    return pal, v.astype(np.int64)
