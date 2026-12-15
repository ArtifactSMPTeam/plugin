"""Fuegt die Abschnitte zusammen: Teile je Struktur aneinander, englischer Titel, Blenden, Gesamtvideo 1440p.
Aufruf: assemble.py <segment-dir> <out.mp4>"""
import glob
import json
import os
import subprocess
import sys

SEG, OUTF = sys.argv[1], sys.argv[2]
ORDER = ["frost_scythe", "dragons_crossbow", "poseidons_trident", "shadow_blade", "blood_moon_katana", "thunder_hammer",
         "chronos_zepter", "bergspalter"]
WEAPON = {"frost_scythe": "Frost Scythe", "dragons_crossbow": "Dragon’s Crossbow", "poseidons_trident": "Poseidon’s Trident",
          "shadow_blade": "Shadow Blade", "blood_moon_katana": "Blood Moon Katana", "thunder_hammer": "Thunder Hammer",
          "chronos_zepter": "Chronos Scepter", "bergspalter": "Mountain Cleaver"}
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
FONT2 = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
parts = []
for sid in ORDER:
    files = sorted(glob.glob(os.path.join(SEG, "**", f"seg_{sid}_*.mp4"), recursive=True))
    if not files:
        print("fehlt:", sid); continue
    meta = json.load(open(files[0] + ".json"))
    lst = f"/tmp/{sid}.txt"
    open(lst, "w").write("".join(f"file '{os.path.abspath(f)}'\n" for f in files))
    raw = f"/tmp/{sid}_raw.mp4"
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0", "-i", lst, "-c", "copy", raw], check=True)
    dur = float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", raw],
                               capture_output=True, text=True).stdout.strip())
    t = meta["name"].replace("'", "")
    al = "alpha='if(lt(t,0.6),t/0.6,if(lt(t,4.2),1,if(lt(t,5),(5-t)/0.8,0)))'"
    # Engulfed City: Nachtsicht + Shader faerbt alles gelb -> kuehler, entsaettigter Deep-Dark-Look
    grade = ("eq=saturation=0.45:gamma=0.95,colorbalance=rs=-0.05:gs=-0.02:bs=0.10:rm=-0.06:gm=-0.02:bm=0.10,"
             if sid == "shadow_blade" else "")
    vf = (grade + f"drawtext=fontfile={FONT}:text='{t}':fontcolor=white:fontsize=96:x=110:y=h-280:borderw=5:bordercolor=black@0.6:{al},"
          f"drawtext=fontfile={FONT2}:text='{WEAPON[sid]}':fontcolor=0xFFD86B:fontsize=56:x=114:y=h-165:borderw=3:bordercolor=black@0.6:{al},"
          f"fade=t=in:st=0:d=0.8,fade=t=out:st={max(0, dur - 1.0):.2f}:d=1.0,format=yuv420p")
    out = f"/tmp/{sid}_final.mp4"
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", raw, "-vf", vf, "-c:v", "libx264", "-preset", "slow", "-crf", "22",
                    "-pix_fmt", "yuv420p", out], check=True)
    parts.append(out)
    print(sid, f"{dur:.1f} s")
open("/tmp/all.txt", "w").write("".join(f"file '{p}'\n" for p in parts))
subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0", "-i", "/tmp/all.txt", "-c", "copy",
                "-movflags", "+faststart", OUTF], check=True)
print("Video:", os.path.getsize(OUTF) // (1024 * 1024), "MB")
