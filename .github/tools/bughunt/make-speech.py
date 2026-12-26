#!/usr/bin/env python3
"""Meeting-notes audio from real read speech (LibriSpeech dummy set, fetched by fetch-real-photos.py into REAL/speech):
each clip in M4A, MP3, Opus (.ogg/.opus), AMR, WAV, plus a ~2 min and a ~10 min recording made of many clips.
Usage: make-speech.py REAL_DIR OUT_DIR  ->  OUT/speech/<name> + OUT/speech/truth.tsv (file, seconds, words)"""
import glob, os, subprocess, sys
src, out = os.path.join(sys.argv[1], "speech"), os.path.join(sys.argv[2], "speech"); os.makedirs(out, exist_ok=True)
clips = sorted(glob.glob(os.path.join(src, "*.flac")))
def ff(a, o): return subprocess.run(["ffmpeg", "-v", "error", "-y"] + a + [o], capture_output=True).returncode == 0
def dur(p): return float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", p], capture_output=True, text=True).stdout or 0)
rows = []
fmts = [("m4a", ["-c:a", "aac"]), ("mp3", ["-c:a", "libmp3lame"]), ("ogg", ["-c:a", "libopus"]), ("opus", ["-c:a", "libopus"]),
        ("amr", ["-ar", "8000", "-ac", "1", "-c:a", "libopencore_amrnb", "-b:a", "12.2k"]), ("wav", [])]
for i, c in enumerate(clips[:6]):
    words = open(c[:-5] + ".txt").read().strip()
    ext, args = fmts[i % len(fmts)]
    o = os.path.join(out, f"clip{i}.{ext}")
    if ff(["-i", c] + args, o): rows.append((os.path.basename(o), f"{dur(o):.1f}", words))
lst = os.path.join(out, "list.txt"); open(lst, "w").write("".join(f"file '{c}'\n" for c in clips))
alltext = " ".join(open(c[:-5] + ".txt").read().strip() for c in clips)
if ff(["-f", "concat", "-safe", "0", "-i", lst, "-c:a", "aac"], os.path.join(out, "meeting-long.m4a")):
    rows.append(("meeting-long.m4a", f"{dur(os.path.join(out, 'meeting-long.m4a')):.1f}", alltext))
loop = os.path.join(out, "loop.txt"); open(loop, "w").write("".join(f"file '{c}'\n" for _ in range(5) for c in clips))
if ff(["-f", "concat", "-safe", "0", "-i", loop, "-c:a", "aac", "-b:a", "64k"], os.path.join(out, "meeting-10min.m4a")):
    rows.append(("meeting-10min.m4a", f"{dur(os.path.join(out, 'meeting-10min.m4a')):.1f}", " ".join([alltext] * 5)))
os.remove(lst); os.remove(loop)
open(os.path.join(out, "truth.tsv"), "w").write("".join("\t".join(r) + "\n" for r in rows))
print(f"SPEECH| {len(rows)} recordings: " + ", ".join(f"{r[0]} {r[1]}s" for r in rows))
