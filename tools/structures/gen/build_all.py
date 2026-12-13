"""Baut alle Strukturen: python3 build_all.py [id ...] [--preview DIR]
Schreibt structures-plugin/src/main/resources/structures/<id>.sgz und structures.json."""
import importlib
import json
import os
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
OUT = os.path.join(ROOT, "structures-plugin", "src", "main", "resources", "structures")
MODULES = ["s_frost", "s_volcano", "s_sea", "s_deepcity", "s_sakura", "s_thunder", "s_chronos", "s_rift"]


def main():
    args = sys.argv[1:]
    prev = None
    if "--preview" in args:
        i = args.index("--preview"); prev = args[i + 1]; del args[i:i + 2]
        os.makedirs(prev, exist_ok=True)
    os.makedirs(OUT, exist_ok=True)
    manifest_path = os.path.join(OUT, "structures.json")
    manifest = json.load(open(manifest_path)) if os.path.exists(manifest_path) else {}
    for mod in MODULES:
        if not os.path.exists(os.path.join(HERE, mod + ".py")):
            continue
        m = importlib.import_module(mod)
        if args and m.META["id"] not in args and mod not in args:
            continue
        t = time.time()
        v, meta = m.build()
        if getattr(v, "fill_slits", True):
            n = v.close_slits()
            print(f"  {n} Spaltbloecke gefuellt")
        gl = meta.get("ground", 0) if meta.get("anchor") != "absolute" else 6
        f = v.remove_floating(gl)
        p = v.cleanup_plants()
        lt = v.fix_lanterns()
        print(f"  {lt} Laternen ohne Halt korrigiert")
        print(f"  {f} lose Bloecke entfernt, {p} Pflanzen ohne Halt entfernt")
        extra = meta.pop("extra_pieces", [])
        size, npal = v.save(os.path.join(OUT, meta["id"] + ".sgz"))
        pieces = [dict(file=meta["id"] + ".sgz", dx=0, dz=0)]
        saved = set()
        for name, pv, pmeta in extra:
            pieces.append(dict(pmeta, file=name + ".sgz"))
            if name in saved:
                continue
            saved.add(name)
            pv.fix_lanterns()
            pv.save(os.path.join(OUT, name + ".sgz"), require_gold=False)
            if prev:
                pv.render(os.path.join(prev, name + ".png"), size=500)
        meta.pop("gold", None)
        meta["size"] = [v.W, v.H, v.L]
        meta["pieces"] = pieces
        manifest[meta["id"]] = meta
        print(f"{meta['id']}: {v.W}x{v.H}x{v.L}, {int((v.a > 1).sum())} Bloecke, {npal} Typen, {size // 1024} KB, {time.time() - t:.1f}s")
        if prev:
            wb = meta.get("sea_level_layer")
            v.render(os.path.join(prev, meta["id"] + ".png"), size=1000, water_below=wb)
            v.render(os.path.join(prev, meta["id"] + "_b.png"), size=1000, az=225, el=30, water_below=wb)
    json.dump(manifest, open(manifest_path, "w"), indent=1, ensure_ascii=False)


if __name__ == "__main__":
    main()
