import glob, json
from faster_whisper import WhisperModel
m = WhisperModel("small", device="cpu", compute_type="int8")
s = json.load(open("/tmp/s.json"))
for f in sorted(glob.glob("/tmp/*_long.mp3") + glob.glob("/tmp/*_brut.mp3")):
    s.append("ENTENDU " + f[5:-4] + " " + " ".join(x.text.strip() for x in m.transcribe(f, language="fr")[0]))
json.dump(s, open("/tmp/s.json", "w"))
