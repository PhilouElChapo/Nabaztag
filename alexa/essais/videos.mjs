// Videos : recherche, annonce, « oui », ouverture. Tout est simule, rien ne sort.
import fs from "fs";
const ici = fs.existsSync("./worker.mjs") ? "./worker.mjs" : "./optimus-cloudflare.js";
fs.writeFileSync("./videos-essai.mjs", fs.readFileSync(ici, "utf8") + "\nexport { demandeVideo, titreDit, lanceur };");
const m = await import(process.cwd() + "/videos-essai.mjs"), w = m.default, log = console.log; console.log = () => {};
const ok = (n, c, x = "") => { log(c ? "ok  " : "RATE", n, c ? "" : x); if (!c) process.exitCode = 1; };
for (const x of ["peux tu trouver des extraits sur youtube de film 2001 l'odyssée de l'espace et me les faire afficher", "lance une vidéo de la patrouille de france", "montre moi la bande annonce de dune", "mets un clip de queen", "une vidéo de chat", "je veux voir un extrait de rocky"]) ok("video : " + x, m.demandeVideo(x));
for (const x of ["ouvre le volet", "allume le salon", "lance la scène cinéma", "que ces liens aillent dans ma playlist de youtube", "comment on pourrait lancer ces films à l'écran", "montre la caméra vidéo", "qui a inventé youtube", "allume le vidéoprojecteur", "quel film ce soir"]) ok("pas video : " + x, !m.demandeVideo(x));
ok("titre nettoye", m.titreDit("🔥 DUNE | Bande-annonce (VF) #1 [4K] - YouTube") === "DUNE Bande-annonce VF 1 4K", m.titreDit("🔥 DUNE | Bande-annonce (VF) #1 [4K] - YouTube"));
let texteClaude = "", vus = [], lent = 0, ordre = "Voici : [3,1,2,4]", sites = ["https://www.youtube.com/watch?v=aaaaaaaaaaa", "https://www.youtube.com/playlist?list=PL1", "https://www.youtube.com/watch?v=bbbbbbbbbbb&x=1", "https://pirate.dev/watch?v=ccccccccccc", "https://youtu.be/ddddddddddd"];
globalThis.fetch = async (u, o) => {
  u = String(u); vus.push(u);
  if (u.includes("anthropic") && texteClaude && !JSON.parse(o.body).tools?.[0]?.allowed_domains) return Response.json({ content: [{ type: "text", text: JSON.parse(o.body).max_tokens === 60 ? '{"sujet":"conversation"}' : texteClaude }] });
  if (u.includes("anthropic")) { await new Promise(f => setTimeout(f, lent)); globalThis.demande = JSON.parse(o.body); return Response.json({ content: [{ type: "web_search_tool_result", content: sites.map(url => ({ url, title: "T" })) }, { type: "text", text: ordre }] }); }
  if (u.includes("oembed")) return u.includes("ddddddddddd") ? new Response("non", { status: 401 }) : Response.json({ title: u.includes("aaaaa") ? "Film A" : "Film B", author_name: "Chaîne" });
  if (/device|properties/.test(u)) throw new Error("ORDRE INTERDIT");
  return Response.json({});
};
const reseau = globalThis.fetch;
const kv = new Map(), env = { CODE: "abcdefghijklmnop1234", CLAUDE: "c", PRENOM: "", TABLEAU: { get: async (k, t) => { const v = kv.get(k); return v == null ? null : t === "json" ? JSON.parse(v) : v; }, put: async (k, v) => { kv.set(k, v); } } };
kv.set("fiches", JSON.stringify([{ source: "TELLDUS", id: "1", nom: "Volet", dire: "volet", enregistree: true, ordres: ["ALLUMER"] }]));
const tele = { System: { device: { supportedInterfaces: { "Alexa.Presentation.APL": {} } } } };
let ses = {}, fond = [];
const post = async (r, c = tele, e = env) => { const x = await (await w.fetch(new Request("https://m.dev/abcdefghijklmnop1234", { method: "POST", body: JSON.stringify({ context: c, session: { attributes: ses }, request: r }) }), e, { waitUntil: p => fond.push(p) })).json(); await Promise.allSettled(fond); if (x.sessionAttributes) ses = x.sessionAttributes; return x.response; };
const I = (n, k, v) => ({ type: "IntentRequest", intent: { name: n, slots: v ? { [k]: { value: v } } : {} } }), dit = x => x.outputSpeech.text || x.outputSpeech.ssml.replace(/<[^>]+>/g, ""), OUI = I("AMAZON.YesIntent");
const ouvre = x => JSON.stringify(x.directives || "").includes("OpenURL");
for (const style of ["", "HAL"]) {
  const e = { ...env, VOIX: style }, n = style || "Optimus"; ses = {};
  let x = await post(I("OrdreLance", "phrase", "une vidéo de test"), tele, e);
  ok(n + " : liste annoncee, sans rien ouvrir", /(2|deux) vidéos/.test(dit(x)) && dit(x).includes("La première, Film B") && dit(x).includes("La deuxième, Film A") && !ouvre(x) && x.shouldEndSession === false, dit(x));
  ok(n + " : recherche limitee a YouTube", demande.tools[0].allowed_domains.join() === "youtube.com" && demande.tool_choice.name === "web_search");
  ok(n + " : adresses de YouTube seulement", ses.videos.l.map(v => v.id).join() === "bbbbbbbbbbb,aaaaaaaaaaa", JSON.stringify(ses.videos));
  if (style) ok(n + " : sans reponse, rien n'est fait", !!x.reprompt);
  x = await post(OUI, tele, e);
  const d = x.directives && x.directives.find(y => y.type === "Alexa.Presentation.APL.RenderDocument"), s = JSON.stringify(d || "");
  ok(n + " : oui, la premiere s'ouvre", s.includes("vnd.youtube://bbbbbbbbbbb") && s.indexOf("vnd.youtube://") < s.indexOf('"https://www.youtube.com/watch?v=bbbbbbbbbbb') && !s.includes("intent:") && !("shouldEndSession" in x), s.slice(0, 300));
  ok(n + " : attend la fin de la phrase", d && d.document.onMount[0].commands[0].delay > 1500);
  x = await post(OUI, tele, e); ok(n + " : un deuxieme oui ne relance rien", !ouvre(x));
}
const V = (l, i = 0) => ({ videos: { l: l.map((t, k) => ({ id: "abcdefghij" + k, titre: t, chaine: "Metallica" })), i, attend: true, quand: Date.now() } });
const M = ["Live in Manchester England 2019", "Concert de Berlin 2006", "Montréal 11 août 2023", "Paris 8 septembre 2017", "Nîmes 2009"];
let x;
for (const [p, k] of [["de montréal", 2], ["celle de berlin", 1], ["la troisième", 2], ["je veux la deuxième", 1], ["numéro 4", 3], ["la dernière", 2], ["lance celle de nîmes", 4], ["la première", 0]]) { ses = V(M); x = await post(I("DemandeIntent", "phrase", p)); ok("choix : " + p, JSON.stringify(x.directives || "").includes("abcdefghij" + k), dit(x)); }
ses = V(M); x = await post(I("Conversation", "libre", "la suite")); ok("la suite", dit(x).includes("La quatrième, Paris") && dit(x).includes("La cinquième, Nîmes") && !ouvre(x), dit(x));
x = await post(OUI); ok("oui apres la suite : la quatrieme", JSON.stringify(x.directives || "").includes("abcdefghij3"));
ses = V(M, 3); x = await post(I("Conversation", "libre", "la suite")); ok("plus rien apres", dit(x).includes("pas d'autre") && ses.videos.attend, dit(x));
ses = V(M); x = await post(I("Conversation", "libre", "redis moi les vidéos")); ok("redis : la liste", dit(x).includes("La première, Live"), dit(x));
ses = V(M); vus = []; x = await post(I("DemandeIntent", "phrase", "la température du salon")); ok("autre question : rien ne s'ouvre, la liste reste", !ouvre(x) && ses.videos && !ses.videos.attend);
x = await post(OUI); ok("puis oui : rien a confirmer", !ouvre(x)); x = await post(I("Conversation", "libre", "celle de berlin")); ok("puis celle de Berlin : elle s'ouvre", ouvre(x), dit(x));
ses = V(M); x = await post(I("OrdreLance", "phrase", "la vidéo")); ok("lance la video = oui", ouvre(x));
ses = V(M); x = await post(I("AMAZON.NoIntent")); ok("non : rien, et HAL reste", !x.directives && x.shouldEndSession === false && !ses.videos.attend);
ses = V(M); x = await post(OUI, { System: { device: { supportedInterfaces: {} } } }); ok("sans ecran : le dit", dit(x).includes("pas d'écran") && !x.directives, dit(x));
ses = V(M); ses.videos.quand -= 121000; x = await post(OUI); ok("oui trop tard : rien", !x.directives && dit(x).includes("rien à confirmer"), dit(x));
ses = V(["a"]); ses.videos.l[0].id = "x;rm"; x = await post(OUI); ok("adresse malformee refusee", !x.directives, JSON.stringify(x));
// HAL propose lui-meme une video : elle est vraiment cherchee
texteClaude = '{"dire":"Le troisième concert est celui de Montréal. Je le lance sur la télévision ?","actions":[]}'; ses = {}; x = await post(I("DemandeIntent", "phrase", "celui de montréal")); ok("fausse proposition : vraie recherche", ses.videos && ses.videos.l.length === 2, dit(x));
// applis
texteClaude = "";
for (const [nm, k, p, q] of [["Conversation", "libre", "peux tu lancer amazon prime", "amzn://firebat/landing"], ["OrdreLance", "phrase", "mycanal", "mycanaltvlauncher://com.canal.android.canal/startapp"], ["OrdreOuvre", "phrase", "canal plus", "tvchannels://com.canal.android.canal"], ["OrdreLance", "phrase", "prime vidéo", "amzn://firebat/landing"], ["OrdreLance", "phrase", "canal", "mycanaltvlauncher://"], ["OrdreOuvre", "phrase", "netflix", "netflix://"], ["OrdreOuvre", "phrase", "youtube", "vnd.youtube.launch://"]]) {
  ses = {}; x = await post(I(nm, k, p)); const q1 = !ouvre(x) && /lance .*\?/.test(dit(x)) && ses.appli; x = await post(OUI); ok("appli : " + p, q1 && JSON.stringify(x.directives || "").includes(q), dit(x));
}
for (const [p, d] of [["prime vidéo essai deux", "firebat://landing-v2"], ["prime vidéo essai 3", "https://app.primevideo.com/landing"], ["netflix essai trois", "https://www.netflix.com/title"]]) { ses = {}; x = await post(I("OrdreLance", "phrase", p)); ok("autre adresse : " + p, ses.appli && ses.appli.adresses.startsWith(d), JSON.stringify(ses.appli)); }
ses = {}; await post(I("OrdreLance", "phrase", "mycanal")); x = await post(I("AMAZON.NoIntent")); ok("appli : non", !ouvre(x) && !ses.appli);
ses = {}; x = await post(I("OrdreLance", "phrase", "molotov"), tele, { ...env, APPLIS: "Molotov=tv.molotov.app" }); ok("appli ajoutee", ses.appli && ses.appli.adresses === "tv.molotov.app", dit(x));
x = await post(OUI, tele, { ...env, APPLIS: "Molotov=tv.molotov.app" }); ok("appli par paquet : sa page", JSON.stringify(x.directives).includes("amzn://apps/android?p=tv.molotov.app"));
ses = {}; x = await post(I("OrdreLance", "phrase", "une vidéo")); ok("sans sujet : quelle video", dit(x).includes("Quelle vidéo") && ses.quelle && !ses.videos, dit(x));
x = await post(I("DemandeIntent", "phrase", "la patrouille de france")); ok("puis le sujet : cherche", demande.messages[0].content.includes("une vidéo sur la patrouille de france") && ses.videos && !ses.quelle, dit(x));
ses = {}; x = await post(I("OrdreLance", "phrase", "une vidéo de moto")); ok("avec sujet : cherche tout de suite", !!ses.videos);
ses = { appli: { nom: "X", adresses: "intent:#Intent;end,javascript:alert(1),file:///x,https://ok.fr", quand: Date.now() } }; x = await post(OUI); { const s = JSON.stringify(x.directives); ok("adresses dangereuses ecartees", s.includes("https://ok.fr") && !/intent:|javascript|file:/.test(s), s); }
sites = []; ses = {}; x = await post(I("Conversation", "libre", "trouve une vidéo de test")); ok("rien trouve : le dit", dit(x).includes("aucune vidéo") && !ses.videos, dit(x));
ses = {}; x = await post({ type: "Alexa.Presentation.APL.UserEvent", arguments: ["video", "refus", "org.smarttube.stable", "404"] }); ok("refus note, sans parler", JSON.stringify(x) === "{}" && JSON.parse(kv.get("entendu"))[0].reponse === "refusé : org.smarttube.stable (404)" && JSON.parse(kv.get("entendu"))[0].rate === 1, kv.get("entendu"));
x = await post({ type: "Alexa.Presentation.APL.UserEvent", arguments: ["video", "echec"] }); ok("tout refuse : le dit", dit(x).includes("Aucune application"), JSON.stringify(x));
x = await post({ type: "Alexa.Presentation.APL.UserEvent", arguments: ["video", "interdit"] }); ok("tele qui interdit : le dit", dit(x).includes("ne m'autorise pas"));
// reprise par un modele plus puissant, profil et deuxieme ville
const P = { ...env, PROFIL: "signe Verseau ; Annecy ; Pays Vert" }; let modeles = [];
globalThis.fetch = (ancien => async (u, o) => { u = String(u); if (!u.includes("anthropic")) return ancien(u, o); const b = JSON.parse(o.body); if (b.max_tokens === 60) return Response.json({ content: [{ type: "text", text: '{"sujet":"actualite","ville":""}' }] }); modeles.push(b.model); globalThis.vu = b.messages[0].content; return Response.json({ content: [{ type: "text", text: modeles.length === 1 ? premier : second }] }); })(globalThis.fetch);
let premier = '{"dire":"L\'horoscope n\'est pas une mesure de la maison.","actions":[]}', second = '{"dire":"Journée calme pour le Verseau.","actions":[],"ville":false}';
ses = {}; x = await post(I("DemandeIntent", "phrase", "l'horoscope du jour"), tele, P); ok("echec : le modele plus puissant reprend", modeles.join() === "claude-haiku-5-5,claude-sonnet-5-6" && dit(x).includes("Verseau") && vu.includes("signe Verseau"), modeles.join() + dit(x));
modeles = []; premier = "Voici {\"dire\":\"Le 3, le 12 et le 40.\"} voila"; ses = {}; x = await post(I("DemandeIntent", "phrase", "les numéros du loto"), tele, P); ok("JSON entoure de texte : lu quand meme", modeles.length === 1 && dit(x).includes("Le 3"), dit(x));
modeles = []; premier = '{"dire":"La pharmacie du port.","actions":[],"ville":true}'; ses = {}; x = await post(I("DemandeIntent", "phrase", "la pharmacie de garde"), tele, P); ok("depend de la ville : propose l'autre", dit(x).includes("aussi la réponse pour Pays Vert") && ses.propose.endsWith("à Pays Vert"), dit(x));
modeles = []; x = await post(OUI, tele, P); ok("oui : l'autre ville, sans reproposer", vu.includes("à Pays Vert »") && !ses.propose, dit(x));
modeles = []; premier = second = '{"dire":"Je ne peux pas consulter cela.","actions":[]}'; ses = {}; x = await post(I("DemandeIntent", "phrase", "les numéros du loto"), tele, P); ok("deux echecs : pas de boucle", modeles.length <= 3, modeles.join());
globalThis.fetch = reseau;
sites = ["https://www.youtube.com/watch?v=aaaaaaaaaaa"]; ordre = "1"; ses = {}; x = await post(I("Conversation", "libre", "trouve une vidéo de test")); ok("sans numeros : premier resultat", ses.videos.l[0].id === "aaaaaaaaaaa");
ok("aucun ordre vers la maison", !vus.some(u => /telldus|tuya/.test(u)), vus.filter(u => /telldus|tuya/.test(u))[0]);
fs.unlinkSync("./videos-essai.mjs");
