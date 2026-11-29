# list command blocks (with type/facing from block state), signs, and pressure plates in a world folder
import glob, sys, json, collections
from anv import chunks, section_blocks
W = sys.argv[1]
out = {"command_blocks": [], "signs": [], "plates": [], "be_counts": collections.Counter()}
want = ("command_block", "pressure_plate")
for f in sorted(glob.glob(f"{W}/region/*.mca")):
    for c in chunks(f):
        c = c.get("", c) if hasattr(c, "get") else c
        states = {}
        for sec in c.get("sections", []):
            pal, v = section_blocks(sec)
            if not pal or not any(any(w in p for w in want) for p in pal): continue
            sy = int(sec["Y"]); cx, cz = int(c["xPos"]), int(c["zPos"])
            for i, idx in enumerate(v):
                n = pal[idx]
                if any(w in n for w in want):
                    x = cx*16 + (i & 15); z = cz*16 + ((i >> 4) & 15); y = sy*16 + (i >> 8)
                    states[(x, y, z)] = n
                    if "pressure_plate" in n: out["plates"].append([x, y, z, n])
        for b in c.get("block_entities", []):
            bid = str(b["id"]); out["be_counts"][bid] += 1
            x, y, z = int(b["x"]), int(b["y"]), int(b["z"])
            if bid == "minecraft:command_block":
                out["command_blocks"].append({"pos": [x, y, z], "block": states.get((x, y, z)), "cmd": str(b.get("Command", "")),
                    "auto": int(b.get("auto", 0)), "cond": int(b.get("conditionMet", 0)), "name": str(b.get("CustomName", ""))})
            elif "sign" in bid:
                def lines(side):
                    s = b.get(side)
                    return [str(m) for m in s["messages"]] if s and "messages" in s else []
                out["signs"].append({"pos": [x, y, z], "front": lines("front_text"), "back": lines("back_text")})
out["be_counts"] = dict(out["be_counts"])
json.dump(out, open(sys.argv[2], "w"), indent=1)
print(len(out["command_blocks"]), "command blocks,", len(out["signs"]), "signs,", len(out["plates"]), "plates", out["be_counts"])
