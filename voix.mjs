import { writeFileSync, readFileSync } from "node:fs";
import { execFileSync } from "node:child_process";
const K = process.env.GE, B = "https://generativelanguage.googleapis.com/v1beta/", S = [];
const dit = (...x) => S.push(x.join(" "));
const post = async (u, corps) => { const t = Date.now(); const r = await fetch(B + u, { method: "POST", headers: { "x-goog-api-key": K, "content-type": "application/json" }, body: JSON.stringify(corps) }); const j = await r.json().catch(() => ({})); return { s: (Date.now() - t) / 1000, ok: r.ok, code: r.status, j }; };
const trouver = (o) => { let m = ""; const v = (x) => { if (typeof x === "string") { if (x.length > m.length && x.length > 5000) m = x; } else if (x && typeof x === "object") Object.values(x).forEach(v); }; v(o); return m; };
const F = "gemini-3.8-flash-tts", L = "gemini-3.8-flash-lite-tts";
const DESSIN = {
  D: "Voix masculine française grave et froide, la cinquantaine, celle de l'ordinateur de bord d'un vaisseau. Diction classique impeccable, très lente, parfaitement égale, d'une politesse glaciale. Il parle bas, sans jamais hausser le ton ni montrer d'émotion, et ce calme absolu est légèrement inquiétant. Chutes de phrase nettes et descendantes, prise de son très sèche, sans souffle.",
  E: "Voix masculine française grave, feutrée et presque trop douce, d'une intelligence artificielle qui observe. Débit très lent, monocorde, chaque mot posé, courtoisie glaciale, aucune chaleur, aucune émotion : un calme inhumain et troublant. Articulation parfaite, finales descendantes, prise de son très sèche et proche." };
const STYLE = "très lent, grave, froid, parfaitement calme et égal, poli mais inquiétant, finale descendante";
const TEXTE = [["Bonjour, Philippe.", 1.0], ["Il fait huit degrés trois, au salon.", 0.6], ["Neuf degrés un, à la lingerie.", 0.6], ["Et neuf degrés et demi, au bureau.", 1.0], ["Je crains que le salon ne soit un peu frais.", 0.8], ["Souhaitez-vous que j'allume le radiateur.", 1.2],
  ["Philippe.", 0.8], ["Vous m'avez demandé d'ouvrir le portail.", 0.8], ["Je ne ferai rien, sans votre confirmation.", 0.2]];
const REEL = 6; // les six premières phrases = une vraie réponse d'Optimus
const parler = async (modele, voice, texte) => { for (let k = 0; k < 3; k++) { const r = await post("interactions", { model: modele, input: [{ type: "user_input", content: [{ type: "text", text: texte, annotations: [{ type: "speech_metadata", style: STYLE }] }] }], response_format: { type: "audio" }, generation_config: { speech_config: [{ voice }] } }); const son = r.ok ? trouver(r.j) : ""; if (son) return { ...r, son }; dit("RATE", r.code, JSON.stringify(r.j).slice(0, 200)); } return { son: "" }; };
const monter = (nom, n, ton, tempo) => {
  const e = [], f = []; let c = "";
  for (let i = 0; i < n; i++) { e.push("-i", `/tmp/${nom}_${i}.wav`);
    f.push(`[${i}]aresample=24000,aformat=channel_layouts=mono,silenceremove=start_periods=1:start_threshold=-45dB,areverse,silenceremove=start_periods=1:start_threshold=-45dB,areverse,afade=t=in:d=0.01,apad=pad_dur=${(TEXTE[i][1] * tempo).toFixed(2)}[p${i}]`); c += `[p${i}]`; }
  f.push(`${c}concat=n=${n}:v=0:a=1,asetrate=${Math.round(24000 * ton)},aresample=24000,atempo=${(tempo / ton).toFixed(4)},highpass=f=150:p=1,lowpass=f=5200,equalizer=f=1700:t=q:w=1.2:g=2.5,acompressor=threshold=-20dB:ratio=3:attack=15:release=120,aecho=0.9:0.9:19|37:0.10|0.06,loudnorm=I=-16:TP=-1.5[o]`);
  const t = Date.now();
  execFileSync("ffmpeg", ["-y", "-v", "error", ...e, "-filter_complex", f.join(";"), "-map", "[o]", "-ar", "24000", "-ac", "1", "-b:a", "48k", `/tmp/fini_${nom}.mp3`]);
  return ((Date.now() - t) / 1000).toFixed(2);
};
const essai = async (nom, modele, voice, ton, tempo) => {
  const t = Date.now();
  const r = await Promise.all(TEXTE.map(async ([x], i) => { const p = await parler(modele, voice, x); if (p.son) writeFileSync(`/tmp/${nom}_${i}.wav`, Buffer.from(p.son, "base64")); return p.s; }));
  dit("ESSAI", nom, "les 6 phrases d'une réponse, ensemble :", Math.max(...r.slice(0, REEL)).toFixed(2) + "s", "| tout :", ((Date.now() - t) / 1000).toFixed(2) + "s", "| montage :", monter(nom, TEXTE.length, ton, tempo) + "s");
  S.push("SON " + nom + " " + readFileSync(`/tmp/fini_${nom}.mp3`).toString("base64"));
};
const id = { A: "voice_2pqxvgtfhppg" };
for (const [n, d] of Object.entries(DESSIN)) {
  const c = await post("voices", { store: true, voice: { model: F, type: "prompted", display_name: "HAL 9001 essai " + n, gender: "male", language_code: "fr-FR", prompted: { input: d } } });
  id[n] = c.j.id || (JSON.stringify(c.j).match(/voice_[A-Za-z0-9_-]+/) || [])[0]; dit("CREER", n, c.code, id[n] || JSON.stringify(c.j).slice(0, 300));
}
for (const [nom, m, v, ton, tempo] of [["A_qualite", F, "A", 0.92, 0.92], ["D_qualite", F, "D", 1, 0.93], ["E_qualite", F, "E", 1, 0.93], ["D_rapide", L, "D", 1, 0.93]])
  try { if (id[v]) await essai(nom, m, id[v], ton, tempo); } catch (e) { dit("ERREUR", nom, String(e).slice(0, 400)); }
writeFileSync("/tmp/s.json", JSON.stringify(S));
