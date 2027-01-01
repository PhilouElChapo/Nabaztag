// Videos : recherche, annonce, « oui », ouverture. Tout est simule, rien ne sort.
import fs from "fs";
const ici = fs.existsSync("./worker.mjs") ? "./worker.mjs" : "./optimus-cloudflare.js";
fs.writeFileSync("./videos-essai.mjs", fs.readFileSync(ici, "utf8") + "\nexport { demandeVideo, titreDit, lanceur };");
const m = await import(process.cwd() + "/videos-essai.mjs"), w = m.default, log = console.log; console.log = () => {};
const ok = (n, c, x = "") => { log(c ? "ok  " : "RATE", n, c ? "" : x); if (!c) process.exitCode = 1; };
for (const x of ["peux tu trouver des extraits sur youtube de film 2001 l'odyssée de l'espace et me les faire afficher", "lance une vidéo de la patrouille de france", "montre moi la bande annonce de dune", "mets un clip de queen", "une vidéo de chat", "je veux voir un extrait de rocky"]) ok("video : " + x, m.demandeVideo(x));
for (const x of ["ouvre le volet", "allume le salon", "lance la scène cinéma", "que ces liens aillent dans ma playlist de youtube", "comment on pourrait lancer ces films à l'écran", "montre la caméra vidéo", "qui a inventé youtube", "allume le vidéoprojecteur", "quel film ce soir"]) ok("pas video : " + x, !m.demandeVideo(x));
ok("titre nettoye", m.titreDit("🔥 DUNE | Bande-annonce (VF) #1 [4K] - YouTube") === "DUNE Bande-annonce VF 1 4K", m.titreDit("🔥 DUNE | Bande-annonce (VF) #1 [4K] - YouTube"));
let vus = [], lent = 0, ordre = "Voici : [3,1,2,4]", sites = ["https://www.youtube.com/watch?v=aaaaaaaaaaa", "https://www.youtube.com/playlist?list=PL1", "https://www.youtube.com/watch?v=bbbbbbbbbbb&x=1", "https://pirate.dev/watch?v=ccccccccccc", "https://youtu.be/ddddddddddd"];
globalThis.fetch = async (u, o) => {
  u = String(u); vus.push(u);
  if (u.includes("anthropic")) { await new Promise(f => setTimeout(f, lent)); globalThis.demande = JSON.parse(o.body); return Response.json({ content: [{ type: "web_search_tool_result", content: sites.map(url => ({ url, title: "T" })) }, { type: "text", text: ordre }] }); }
  if (u.includes("oembed")) return u.includes("ddddddddddd") ? new Response("non", { status: 401 }) : Response.json({ title: u.includes("aaaaa") ? "Film A" : "Film B", author_name: "Chaîne" });
  if (/device|properties/.test(u)) throw new Error("ORDRE INTERDIT");
  return Response.json({});
};
const kv = new Map(), env = { CODE: "abcdefghijklmnop1234", CLAUDE: "c", PRENOM: "", TABLEAU: { get: async (k, t) => { const v = kv.get(k); return v == null ? null : t === "json" ? JSON.parse(v) : v; }, put: async (k, v) => { kv.set(k, v); } } };
kv.set("fiches", JSON.stringify([{ source: "TELLDUS", id: "1", nom: "Volet", dire: "volet", enregistree: true, ordres: ["ALLUMER"] }]));
const tele = { System: { device: { supportedInterfaces: { "Alexa.Presentation.APL": {} } } } };
let ses = {}, fond = [];
const post = async (r, c = tele, e = env) => { const x = await (await w.fetch(new Request("https://m.dev/abcdefghijklmnop1234", { method: "POST", body: JSON.stringify({ context: c, session: { attributes: ses }, request: r }) }), e, { waitUntil: p => fond.push(p) })).json(); await Promise.allSettled(fond); if (x.sessionAttributes) ses = x.sessionAttributes; return x.response; };
const I = (n, k, v) => ({ type: "IntentRequest", intent: { name: n, slots: v ? { [k]: { value: v } } : {} } }), dit = x => x.outputSpeech.text || x.outputSpeech.ssml.replace(/<[^>]+>/g, ""), OUI = I("AMAZON.YesIntent");
for (const style of ["", "HAL"]) {
  const e = { ...env, VOIX: style }, n = style || "Optimus"; ses = {};
  let x = await post(I("OrdreLance", "phrase", "une vidéo de test"), tele, e);
  ok(n + " : annonce, sans rien ouvrir", /(2|deux) vidéos/.test(dit(x)) && dit(x).includes("Film B") && /lance/.test(dit(x)) && !(x.directives || []).some(d => JSON.stringify(d).includes("OpenURL")) && x.shouldEndSession === false, dit(x));
  ok(n + " : recherche limitee a YouTube", demande.tools[0].allowed_domains.join() === "youtube.com" && demande.tool_choice.name === "web_search");
  ok(n + " : adresses de YouTube seulement", ses.videos.l.map(v => v.id).join() === "bbbbbbbbbbb,aaaaaaaaaaa", JSON.stringify(ses.videos));
  if (style) ok(n + " : sans reponse, rien n'est fait", !!x.reprompt);
  x = await post(OUI, tele, e);
  const d = x.directives && x.directives.find(y => y.type === "Alexa.Presentation.APL.RenderDocument"), s = JSON.stringify(d || "");
  ok(n + " : oui, la video s'ouvre", s.includes("watch?v=bbbbbbbbbbb") && s.indexOf("org.smarttube.stable") < s.indexOf("com.teamsmart") && s.indexOf("com.teamsmart") < s.indexOf('"https://www.youtube') && !("shouldEndSession" in x), s.slice(0, 300));
  ok(n + " : attend la fin de la phrase", d && d.document.onMount[0].commands[0].delay > 1500);
  x = await post(OUI, tele, e); ok(n + " : un deuxieme oui ne relance rien", !(x.directives || []).some(y => JSON.stringify(y).includes("OpenURL")));
}
ses = {}; await post(I("Conversation", "libre", "trouve une vidéo de test")); let x = await post(I("Conversation", "libre", "la suivante")); ok("la suivante", dit(x).includes("Film A"), dit(x));
x = await post(I("OrdreLance", "phrase", "la vidéo")); ok("lance la video = oui", JSON.stringify(x.directives || "").includes("aaaaaaaaaaa"), JSON.stringify(x).slice(0, 200));
ses = {}; await post(I("Conversation", "libre", "trouve une vidéo de test")); x = await post(I("AMAZON.NoIntent")); ok("non : rien, et HAL reste", !x.directives && x.shouldEndSession === false && !ses.videos);
ses = {}; await post(I("Conversation", "libre", "trouve une vidéo de test")); x = await post(OUI, { System: { device: { supportedInterfaces: {} } } }); ok("sans ecran : le dit", dit(x).includes("pas d'écran") && !x.directives, dit(x));
ses = {}; await post(I("Conversation", "libre", "trouve une vidéo de test")); ses.videos.quand -= 61000; x = await post(OUI); ok("oui trop tard : rien", !x.directives && dit(x).includes("rien à confirmer"), dit(x));
ses = { videos: { l: [{ id: "x;rm", titre: "a" }], i: 0, quand: Date.now() } }; x = await post(OUI); ok("adresse malformee refusee", !x.directives, JSON.stringify(x));
sites = []; ses = {}; x = await post(I("Conversation", "libre", "trouve une vidéo de test")); ok("rien trouve : le dit", dit(x).includes("aucune vidéo") && !ses.videos, dit(x));
ses = {}; x = await post({ type: "Alexa.Presentation.APL.UserEvent", arguments: ["video", "refus", "org.smarttube.stable", "404"] }); ok("refus note, sans parler", JSON.stringify(x) === "{}" && JSON.parse(kv.get("entendu"))[0].reponse === "refusé : org.smarttube.stable (404)", kv.get("entendu"));
x = await post({ type: "Alexa.Presentation.APL.UserEvent", arguments: ["video", "echec"] }); ok("tout refuse : le dit", dit(x).includes("Aucune application"), JSON.stringify(x));
x = await post({ type: "Alexa.Presentation.APL.UserEvent", arguments: ["video", "interdit"] }); ok("tele qui interdit : le dit", dit(x).includes("ne m'autorise pas"));
sites = ["https://www.youtube.com/watch?v=aaaaaaaaaaa"]; ordre = "1"; ses = {}; x = await post(I("Conversation", "libre", "trouve une vidéo de test")); ok("sans numeros : premier resultat", ses.videos.l[0].id === "aaaaaaaaaaa");
ok("aucun ordre vers la maison", !vus.some(u => /telldus|tuya/.test(u)), vus.filter(u => /telldus|tuya/.test(u))[0]);
fs.unlinkSync("./videos-essai.mjs");
