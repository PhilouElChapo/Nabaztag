import { writeFileSync, readFileSync } from "node:fs";
import { execFileSync } from "node:child_process";
const K = process.env.GE, B = "https://generativelanguage.googleapis.com/v1beta/", S = [];
const dit = (...x) => S.push(x.join(" "));
const post = async (u, corps) => { const t = Date.now(); const r = await fetch(B + u, { method: "POST", headers: { "x-goog-api-key": K, "content-type": "application/json" }, body: JSON.stringify(corps) }); const j = await r.json().catch(() => ({})); return { s: (Date.now() - t) / 1000, ok: r.ok, code: r.status, j }; };
const trouver = (o) => { let m = ""; const v = (x) => { if (typeof x === "string") { if (x.length > m.length && x.length > 5000) m = x; } else if (x && typeof x === "object") Object.values(x).forEach(v); }; v(o); return m; };
const F = "gemini-3.8-flash-tts", L = "gemini-3.8-flash-lite-tts";
const THEATRE = "Parle comme un comédien français de théâtre des années 1960, diction très nette et tenue, courtoisie distante, ton neutre sans chaleur ni emphase. Articulation ferme des consonnes finales, liaisons soignées, débit régulier à peine retenu, finale sèche et posée.";
const TEXTE = [["Bonjour Philippe, c'est Hal neuf mille deux.", 0.5], ["Il fait huit degrés trois au salon.", 0.38], ["Neuf degrés un à la lingerie.", 0.38], ["Et neuf degrés et demi au bureau.", 0.5], ["Je crains que le salon ne soit un peu frais.", 0.42], ["Souhaitez-vous que j'allume le radiateur ?", 1.0],
  ["Philippe, vous m'avez demandé d'ouvrir le portail.", 0.42], ["Je ne ferai rien sans votre confirmation.", 0.2]];
const BANDE = "highpass=f=170,lowpass=f=4400,equalizer=f=2000:t=q:w=1.8:g=2,acompressor=threshold=-16dB:ratio=2.5:attack=10:release=100";
// attaque gardée (80 ms de marge) et chaque phrase mise au même niveau
const propre = (b64, blanc, sec) => { const w = Buffer.from(b64, "base64"); let p = 12; while (w.toString("latin1", p, p + 4) !== "data") p += 8 + w.readUInt32LE(p + 4); const dispo = w.length - p - 8, annonce = w.readUInt32LE(p + 4), taille = Math.min(dispo, annonce) & ~1;
  if (dispo - annonce > 9000) dit("WAV", "annonce", annonce, "present", dispo, "en trop", dispo - annonce, JSON.stringify(w.toString("latin1", p + 8 + taille, p + 8 + taille + 8)));
  const x = new Int16Array(taille / 2); for (let i = 0; i < x.length; i++) x[i] = w.readInt16LE(p + 8 + 2 * i);
  let a = 0, b = x.length - 1; while (a < b && Math.abs(x[a]) < 200) a++; while (b > a && Math.abs(x[b]) < 200) b--; a = Math.max(0, a - (sec ? 480 : 1920)); b = Math.min(x.length, b + (sec ? 240 : 2880));
  let s = 0, n = 0; for (let i = a; i + 480 < b; i += 480) { let e = 0; for (let k = 0; k < 480; k++) e += x[i + k] ** 2; e /= 480; if (e > 400 ** 2) { s += e; n++; } }
  const g = 3000 / Math.sqrt(s / Math.max(1, n)); const o = new Int16Array(b - a + Math.round(blanc * 24000)); for (let i = a; i < b; i++) { const f = Math.min(1, (i - a) / (sec ? 120 : 960), (b - 1 - i) / (sec ? 720 : 1440)); o[i - a] = Math.max(-32000, Math.min(32000, x[i] * g * (0.5 - 0.5 * Math.cos(Math.PI * f)))); } return Buffer.from(o.buffer); };
const parler = async (modele, voice, texte, style) => { for (let k = 0; k < 3; k++) { const r = await post("interactions", { model: modele, input: [{ type: "user_input", content: [{ type: "text", text: texte, ...(style ? { annotations: [{ type: "speech_metadata", style }] } : {}) }] }], response_format: { type: "audio" }, generation_config: { speech_config: [{ voice }] } }); const son = r.ok ? trouver(r.j) : ""; if (son) return { ...r, son }; dit("RATE", r.code, JSON.stringify(r.j).slice(0, 200)); } return { son: "" }; };
const SEC = "Diction sèche et nette, liaisons propres, aucune émotion, finale brève.";
const MAISON = [["Bonjour Philippe, je suis Hal neuf mille.", 0.6, ""], ["Il fait huit degrés trois au salon.", 0.38, ""], ["Neuf degrés un à la lingerie.", 0.38, ""], ["Et neuf degrés et demi au bureau.", 0.5, ""], ["Je crains que le salon ne soit un peu frais.", 0.42, ""], ["Souhaitez-vous que j'allume le radiateur ?", 1.0, ""],
  ["Philippe, vous m'avez demandé d'ouvrir le portail.", 0.42, "", 1], ["Je ne ferai rien sans votre confirmation.", 0.3, "", 1]];
const D = "Je suis désolé Dave, j'ai bien peur de ne pas pouvoir faire ça.";
const essai = async (nom, textes, tempo) => {
  const r = await Promise.all(textes.map(([x, , s]) => parler(F, "voice_2pqxvgtfhppg", x, s)));
  const pcm = Buffer.concat([Buffer.alloc(24000 * 2 * 0.4), ...r.map((p, i) => propre(p.son, textes[i][1], textes[i][3]))]);
  writeFileSync("/tmp/b.pcm", pcm); const E = ["-y", "-v", "error", "-f", "s16le", "-ar", "24000", "-ac", "1", "-i", "/tmp/b.pcm"];
  execFileSync("ffmpeg", [...E, "-af", `atempo=${tempo},${BANDE},volume=10dB,alimiter=limit=0.84:level=0`, "-ar", "24000", "-b:a", "48k", `/tmp/fini_${nom}.mp3`]);
  dit("ESSAI", nom, Math.max(...r.map((p) => p.s)).toFixed(2) + "s");
  S.push("SON " + nom + " " + readFileSync(`/tmp/fini_${nom}.mp3`).toString("base64"));
};
const S9 = "Un ordinateur intelligent et omniscient qui parle calmement, sans émotion apparente, avec une précision parfaite. Ton égal, courtois et distant.";
const P1 = "Je suis désolé, Dave.", P2 = "J'ai bien peur de ne pas pouvoir faire ça.";
for (const a of [["V9_Dave_1_pause", [[P1 + " <short pause> " + P2, 0.3, S9, 1]], 1], ["V9_Dave_2_points", [["Je suis désolé, Dave... J'ai bien peur de ne pas pouvoir faire ça.", 0.3, S9, 1]], 1], ["V9_Dave_3_silence", [[P1, 0.55, S9, 1], [P2, 0.3, S9, 1]], 1], ["V9_Dave_4_calme", [[P1, 0.55, "Voix calme, égale, sans émotion apparente, précision parfaite.", 1], [P2, 0.3, "Voix calme, égale, sans émotion apparente, précision parfaite.", 1]], 0.97],
  ["instant", [["Un instant, Philippe.", 0.2, ""]], 0.96], ["poursuivre", [["Souhaitez-vous que je poursuive ?", 0.2, ""]], 0.96], ["attente", [["Ma réponse est presque prête.", 0.42, ""], ["Souhaitez-vous l'entendre ?", 0.2, ""]], 0.96]])
  try { await essai(...a); } catch (e) { dit("ERREUR", a[0], String(e.stack).slice(0, 400)); }
writeFileSync("/tmp/s.json", JSON.stringify(S));
