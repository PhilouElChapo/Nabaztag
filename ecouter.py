import glob, json, subprocess, numpy as np
from faster_whisper import WhisperModel
m = WhisperModel("small", device="cpu", compute_type="int8")
s = json.load(open("/tmp/s.json"))
for f in sorted(glob.glob("/tmp/fini_*.mp3")):
    a = np.frombuffer(subprocess.check_output(["ffmpeg", "-v", "error", "-i", f, "-ar", "16000", "-ac", "1", "-f", "f32le", "-"]), np.float32)
    s.append(f"ENTENDU {f[10:-4]} ({len(a)/16000:.1f}s) " + " ".join(x.text.strip() for x in m.transcribe(a, language="fr")[0]))
json.dump(s, open("/tmp/s.json", "w"))
