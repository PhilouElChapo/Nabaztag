import { writeFileSync, readFileSync } from "node:fs";
import { execFileSync } from "node:child_process";
const K = process.env.GE, B = "https://generativelanguage.googleapis.com/v1beta/", S = [];
const dit = (...x) => S.push(x.join(" "));
const post = async (u, corps) => { const t = Date.now(); const r = await fetch(B + u, { method: "POST", headers: { "x-goog-api-key": K, "content-type": "application/json" }, body: JSON.stringify(corps) }); const j = await r.json().catch(() => ({})); return { s: (Date.now() - t) / 1000, ok: r.ok, code: r.status, j }; };
const trouver = (o) => { let m = ""; const v = (x) => { if (typeof x === "string") { if (x.length > m.length && x.length > 5000) m = x; } else if (x && typeof x === "object") Object.values(x).forEach(v); }; v(o); return m; };
const VOIX = {
  A: "Voix masculine française distinguée, la cinquantaine, diction théâtrale et aristocratique des années 1960. Timbre médium, sec et posé, articulation impeccable, liaisons soignées. Débit calme et maîtrisé, courtoisie froide et légèrement distante, aucune emphase émotionnelle, chute de phrase nette et polie. Prise de son studio très sèche, sans souffle.",
  B: "Distinguished French male voice, 1960s aristocratic theater diction, crisp dry mid-range timbre, impeccable forward articulation, refined liaisons, unhurried yet firm pace, calm diplomatic detachment, flat emotional range with polite final cadence, dry studio recording, no breathiness.",
  C: "Voix masculine française d'ordinateur de bord, calme et parfaitement égale, médium légèrement grave, douce mais froide, très posée, presque sans émotion, articulation précise, prise de son très sèche et proche du micro." };
const COURT = "Il fait huit degrés trois au salon.";
const LONG = "Bonsoir. Il fait huit degrés trois au salon, neuf degrés un à la lingerie, et neuf degrés et demi au bureau. Je crains que le salon ne soit un peu frais. Souhaitez-vous que j'allume le radiateur ?";
const BRUT = "Il fait 8,3 °C au salon et 9,1 °C à la lingerie.";
const parler = async (modele, voice, texte) => { const r = await post("interactions", { model: modele, input: [{ type: "user_input", content: [{ type: "text", text: texte }] }], response_format: { type: "audio" }, generation_config: { speech_config: [{ voice }] } }); return { ...r, son: r.ok ? trouver(r.j) : "" }; };
const garder = (nom, b64) => { writeFileSync(`/tmp/${nom}.wav`, Buffer.from(b64, "base64")); execFileSync("ffmpeg", ["-y", "-v", "error", "-i", `/tmp/${nom}.wav`, "-ac", "1", "-ar", "24000", "-b:a", "48k", `/tmp/${nom}.mp3`]); };
const F = "gemini-3.8-flash-tts", L = "gemini-3.8-flash-lite-tts";
for (const [n, d] of Object.entries(VOIX)) {
  const c = await post("voices", { store: true, voice: { model: F, type: "prompted", display_name: "HAL 9001 essai " + n, gender: "male", language_code: "fr-FR", prompted: { input: d } } });
  const id = c.j.id || c.j.voice?.id || (JSON.stringify(c.j).match(/voice_[A-Za-z0-9_-]+/) || [])[0];
  dit("CREER", n, c.code, c.s.toFixed(1) + "s", id || JSON.stringify(c.j).slice(0, 300));
  if (!id) continue;
  for (const [m, mm] of [["flash", F], ["lite", L]]) for (const [t, tx] of [["court", COURT], ["court2", COURT], ["long", LONG], ["long2", LONG], ...(n === "A" ? [["brut", BRUT]] : [])]) {
    const r = await parler(mm, id, tx);
    const nom = `${n}_${m}_${t}`;
    dit("DIRE", nom, r.code, r.s.toFixed(2) + "s", r.son ? (Buffer.from(r.son, "base64").length / 48000).toFixed(1) + "s de son" : JSON.stringify(r.j).slice(0, 250));
    if (r.son && (t === "long" || t === "brut")) { garder(nom, r.son); S.push("SON " + nom + " " + readFileSync(`/tmp/${nom}.mp3`).toString("base64")); }
  }
}
writeFileSync("/tmp/s.json", JSON.stringify(S));
