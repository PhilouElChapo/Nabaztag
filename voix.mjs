import { writeFileSync, readFileSync } from "node:fs";
import { execFileSync } from "node:child_process";
const K = process.env.GE, B = "https://generativelanguage.googleapis.com/v1beta/", S = [];
const dit = (...x) => S.push(x.join(" "));
const post = async (u, corps) => { const t = Date.now(); const r = await fetch(B + u, { method: "POST", headers: { "x-goog-api-key": K, "content-type": "application/json" }, body: JSON.stringify(corps) }); const j = await r.json().catch(() => ({})); return { s: (Date.now() - t) / 1000, ok: r.ok, code: r.status, j }; };
const trouver = (o) => { let m = ""; const v = (x) => { if (typeof x === "string") { if (x.length > m.length && x.length > 5000) m = x; } else if (x && typeof x === "object") Object.values(x).forEach(v); }; v(o); return m; };
const F = "gemini-3.8-flash-tts", L = "gemini-3.8-flash-lite-tts";
const TEXTE = [["Bonjour, Philippe.", 0.5], ["Il fait huit degrés trois au salon.", 0.38], ["Neuf degrés un à la lingerie.", 0.38], ["Et neuf degrés et demi au bureau.", 0.5], ["Je crains que le salon ne soit un peu frais.", 0.42], ["Souhaitez-vous que j'allume le radiateur.", 0.55],
  ["Philippe, vous m'avez demandé d'ouvrir le portail.", 0.42], ["Je ne ferai rien sans votre confirmation.", 0.1]];
const TOUT = [["Bonjour, Philippe. Il fait huit degrés trois au salon, neuf degrés un à la lingerie, et neuf degrés et demi au bureau. Je crains que le salon ne soit un peu frais. Souhaitez-vous que j'allume le radiateur ? Philippe, vous m'avez demandé d'ouvrir le portail. Je ne ferai rien sans votre confirmation.", 0.1]];
const FILTRE = "highpass=f=200:p=1,lowpass=f=4200,equalizer=f=1700:t=q:w=1.2:g=2,acompressor=threshold=-20dB:ratio=2:attack=15:release=120,loudnorm=I=-16:TP=-1.5";
const parler = async (modele, voice, texte, style) => { for (let k = 0; k < 3; k++) { const r = await post("interactions", { model: modele, input: [{ type: "user_input", content: [{ type: "text", text: texte, ...(style ? { annotations: [{ type: "speech_metadata", style }] } : {}) }] }], response_format: { type: "audio" }, generation_config: { speech_config: [{ voice }] } }); const son = r.ok ? trouver(r.j) : ""; if (son) return { ...r, son }; dit("RATE", r.code, JSON.stringify(r.j).slice(0, 200)); } return { son: "" }; };
const essai = async (nom, modele, textes, style, tempo) => {
  const r = await Promise.all(textes.map(async ([x], i) => { const p = await parler(modele, "voice_2pqxvgtfhppg", x, style); writeFileSync(`/tmp/${nom}_${i}.wav`, Buffer.from(p.son, "base64")); return p.s; }));
  const e = [], f = []; let c = "";
  textes.forEach(([, p], i) => { e.push("-i", `/tmp/${nom}_${i}.wav`); f.push(`[${i}]aresample=24000,aformat=channel_layouts=mono,silenceremove=start_periods=1:start_threshold=-45dB,areverse,silenceremove=start_periods=1:start_threshold=-45dB,areverse,atempo=${tempo},apad=pad_dur=${p}[p${i}]`); c += `[p${i}]`; });
  f.push(`${c}concat=n=${textes.length}:v=0:a=1,${FILTRE}[o]`);
  const t = Date.now();
  execFileSync("ffmpeg", ["-y", "-v", "error", ...e, "-filter_complex", f.join(";"), "-map", "[o]", "-ar", "24000", "-ac", "1", "-b:a", "48k", `/tmp/fini_${nom}.mp3`]);
  dit("ESSAI", nom, "fabrication", Math.max(...r).toFixed(2) + "s montage", ((Date.now() - t) / 1000).toFixed(2) + "s");
  S.push("SON " + nom + " " + readFileSync(`/tmp/fini_${nom}.mp3`).toString("base64"));
};
for (const a of [["1_d_un_trait", F, TOUT, "", 0.96], ["2_phrases", F, TEXTE, "", 0.96], ["3_plus_froide", F, TEXTE, "froid, calme et distant, débit naturel", 0.98], ["4_rapide", L, TEXTE, "", 0.96]])
  try { await essai(...a); } catch (e) { dit("ERREUR", a[0], String(e).slice(0, 400)); }
writeFileSync("/tmp/s.json", JSON.stringify(S));
