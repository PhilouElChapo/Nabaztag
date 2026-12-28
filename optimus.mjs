// Optimus : lit les capteurs Tuya et Telldus, et commande les appareils du tableau envoye par l'appli Nabaztag+.
// Un ordre ne part que de la fonction confirmer(), appelee seulement quand la personne repond « oui » a la question posee juste avant.
// Secrets a saisir dans Cloudflare : CODE, CLAUDE, TUYA, TELLDUS. Facultatifs : SURNOMS et ACCUEIL, en texte libre ; VOIX : Mathieu, Celine ou Lea.
// Espace de stockage (KV) a relier sous le nom TABLEAU.
const REGIONS = { AY: "openapi.tuyacn.com", AZ: "openapi.tuyaus.com", EU: "openapi.tuyaeu.com", IN: "openapi.tuyain.com", UE: "openapi-ueaz.tuyaus.com", WE: "openapi-weaz.tuyaeu.com" };
const CAPTEURS_TUYA = ["wsdcg"];                          // capteurs de temperature et d'humidite
const nombre = n => n.toFixed(1).replace(/\.0$/, "").replace(".", ",");
// l'alarme demande deux « oui », et seulement si on l'a nommee
const ALARME = /alarme|sir[èe]ne/i;
const VOIX = { mathieu: "Mathieu", celine: "Celine", céline: "Celine", lea: "Lea", léa: "Lea" };
let voix = "";
const VERBES = { Allume: "allume", Eteins: "éteins", Coupe: "coupe", Mets: "mets", Passe: "passe", Regle: "règle", Baisse: "baisse", Monte: "monte", Active: "active", Desactive: "désactive", Ouvre: "ouvre", Ferme: "ferme", Lance: "lance", Arrete: "arrête", Remonte: "remonte", Descends: "descends", Arme: "arme", Desarme: "désarme" };
const vus = new Map(), modeles = new Map();
let listeQuand = 0;
let garde = { quand: 0, capteurs: [], pannes: [] };

const parole = t => voix ? { type: "SSML", ssml: '<speak><voice name="' + voix + '">' + t.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;") + "</voice></speak>" } : { type: "PlainText", text: t };

function reponse(texte, attendre, relance) {
  const r = { outputSpeech: parole(texte), shouldEndSession: !attendre };
  if (relance) r.reprompt = { outputSpeech: parole(relance) };      // rouvre le micro une seconde fois
  return Response.json({ version: "1.0", response: r });
}

async function lire(url, clef, corps) {
  const o = { headers: { Authorization: "Bearer " + clef, Accept: "application/json" }, signal: AbortSignal.timeout(corps ? 5000 : 3000) };
  if (corps) { o.method = "POST"; o.headers["Content-Type"] = "application/json"; o.body = JSON.stringify(corps); }
  const r = await fetch(url, o);
  if (!r.ok) throw new Error("erreur " + r.status);
  const j = await r.json();
  if (j.error || j.success === false) throw new Error(String(j.error || j.msg || j.code));
  return j;
}

/** Tuya refuse les demandes trop rapprochees : on attend un peu et on recommence, au lieu d'oublier un appareil. */
async function tenace(url, clef) {
  for (let i = 0; ; i++) {
    try { return await lire(url, clef); } catch (e) {
      if (i >= 3) throw e;
      await new Promise(f => setTimeout(f, 250 * (i + 1) + Math.random() * 200));
    }
  }
}

function baseTuya(clef) {
  const hote = REGIONS[clef.replace(/^sk-/, "").slice(0, 2)];
  if (!hote) throw new Error("clef non reconnue");
  return "https://" + hote + "/v1.0/end-user/devices/";
}

async function tuya(clef) {
  const base = baseTuya(clef);
  // la liste est gardee 1 heure ; Tuya annonce le total, donc une liste incomplete se voit et se relit
  if (Date.now() - listeQuand > 3600000) {
    let complet = false;
    for (let i = 0; i < 3 && !complet; i++) {
      const x = (await tenace(base + "all", clef)).result || {}, l = x.devices || [];
      l.forEach(d => vus.set(d.device_id, d));
      complet = l.length > 0 && vus.size >= (x.total || 0);
    }
    if (complet) listeQuand = Date.now();
  }
  const liste = [...vus.values()];
  return Promise.all(liste.filter(d => CAPTEURS_TUYA.includes(d.category)).map(async d => {
    const nom = (d.name || "Sans nom").trim();
    try {
      const [etat, modele] = await Promise.all([tenace(base + d.device_id + "/detail", clef), modeles.get(d.device_id) || tenace(base + d.device_id + "/model", clef)]);
      modeles.set(d.device_id, modele);
      if (etat.result.online === false) return nom + " : hors ligne";
      const p = etat.result.properties || {};
      const props = (JSON.parse(modele.result.model).services || []).flatMap(s => s.properties || []);
      const val = (codes, unite) => {
        const c = codes.find(x => x in p);
        if (!c) return null;
        const t = (props.find(x => x.code === c) || {}).typeSpec || {};
        return nombre(Number(p[c]) / 10 ** (t.scale || 0)) + unite;
      };
      const t = val(["temp_current", "va_temperature"], " degrés"), h = val(["humidity_value", "va_humidity"], " %");
      return nom + " : " + ([t && "température " + t, h && "humidité " + h].filter(Boolean).join(", ") || "aucune mesure") + (p.battery_state === "low" ? ", pile faible" : "");
    } catch (e) { return nom + " : illisible pour l'instant"; }
  }));
}

async function telldus(clef) {
  const j = await tenace("https://pa-api.telldus.com/oauth2/sensors/list?includeValues=1&includeScale=1", clef);
  return (j.sensor || []).map(s => {
    const m = (s.data || []).map(x => x.name === "temp" ? "température " + nombre(Number(x.value)) + " degrés" : x.name === "humidity" ? "humidité " + nombre(Number(x.value)) + " %" : "").filter(Boolean);
    if (!m.length) return null;
    const heures = (Date.now() / 1000 - Number(s.lastUpdated)) / 3600;
    return (s.name || "Sans nom").trim() + (s.clientName ? " (lieu : " + s.clientName + ")" : "") + " : " + m.join(", ") + (heures > 3 ? ", mesure ancienne, il y a " + Math.round(heures) + " heures" : "");
  }).filter(Boolean);
}

async function capteurs(env) {
  if (Date.now() - garde.quand < 60000) return garde;
  const pannes = [];
  const un = async (nom, clef, f) => {
    if (!clef) return [];
    try { return await f(clef.trim()); } catch (e) { console.log(nom + " : " + e.message); pannes.push(nom); return []; }
  };
  const l = (await Promise.all([un("Tuya", env.TUYA, tuya), un("Telldus", env.TELLDUS, telldus)])).flat();
  const r = { quand: Date.now(), capteurs: l, pannes };
  if (l.length && !pannes.length) garde = r;
  return r;
}

async function claude(consigne, env, depart) {
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST", signal: AbortSignal.timeout(Math.max(1000, 7000 - (Date.now() - depart))),
    headers: { "x-api-key": (env.CLAUDE || "").trim(), "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: env.MODELE || "claude-haiku-5-5", max_tokens: 1500, messages: [{ role: "user", content: consigne }] })
  });
  if (!r.ok) { console.log("Claude : erreur " + r.status); throw new Error(r.status === 401 ? "La clef Claude est refusée." : "Claude ne répond pas pour l'instant."); }
  return ((await r.json()).content || []).filter(x => x.type === "text").map(x => x.text).join(" ").trim();
}

// ---- le tableau « Je dis », envoye par l'appli

const fil = f => f.modes.includes("comfortable1");
const MODES_FIL = { hot: "confort", eco: "éco", cold: "hors gel", comfortable1: "confort moins 1", comfortable2: "confort moins 2", auto: "programme" };
const MODES = { hot: "chaud", eco: "éco", cold: "froid", auto: "automatique", manual: "manuel", wet: "déshumidification", wind: "ventilation" };
const nomMode = (m, f) => (fil(f) ? MODES_FIL : MODES)[m] || m;
const bouton = f => /^(allume|éteins|eteins|ouvre|ferme|lance|active|coupe)(?![a-zà-ÿ])/i.test(f.dire);

/** Ne garde que ce qui sert, et refuse ce qui n'a pas la bonne forme. */
function nettoyer(l) {
  if (!Array.isArray(l) || l.length > 500) return null;
  const t = x => String(x == null ? "" : x).slice(0, 200), o = {};
  return l.filter(f => f && (f.source === "TUYA" || f.source === "TELLDUS") && f.id && t(f.dire).trim() && f.enregistree === true).map(f => ({
    source: f.source, id: t(f.id), nom: t(f.nom), dire: t(f.dire).trim(), ordres: (f.ordres || []).map(t), codes: f.codes || o,
    modes: (f.modes || []).map(t), bornes: f.bornes || o, temperature: f.temperature === true, inverse: f.inverse === true
  }));
}

const alarme = f => ALARME.test(f.nom + " " + f.dire);
const volet = f => /volet|store|rideau/i.test(f.nom) && f.ordres.includes("ALLUMER") && !bouton(f);
const passage = f => /portail|garage|porte(?![a-zà-ÿ])|porti[lè]|serrure/i.test(f.nom + " " + f.dire) && !bouton(f);
const ORDRES = [["ALLUMER", "on"], ["ETEINDRE", "off"], ["VARIER", "dim"], ["MODE", "mode"], ["MONTER", "up"], ["DESCENDRE", "down"], ["ARRETER", "stop"]];
const commandable = f => f.ordres.some(o => ORDRES.some(x => x[0] === o));

/** Ce que l'ordre fait vraiment : un volet s'ouvre ou se ferme, un portail s'actionne. */
function geste(o, f) {
  if (o === "up") return "ouvrir";
  if (o === "down") return "fermer";
  if (o === "stop") return "arrêter";
  if (o !== "on" && o !== "off") return o;
  if (volet(f)) return (o === "on") !== f.inverse ? "ouvrir" : "fermer";
  if (alarme(f) && !bouton(f)) return o === "on" ? "activer" : "désactiver";
  if (passage(f)) return o === "on" ? "actionner" : "couper";
  return o === "on" ? "allumer" : "éteindre";
}
const JE = { ouvrir: "j'ouvre", fermer: "je ferme", arrêter: "j'arrête", activer: "j'active", désactiver: "je désactive", actionner: "j'actionne", couper: "je coupe", allumer: "j'allume", éteindre: "j'éteins" };

async function tableau(env) {
  const l = env.TABLEAU ? await env.TABLEAU.get("fiches", "json") : null;
  return { envoye: Array.isArray(l), fiches: (l || []).filter(commandable) };
}

const permis = f => bouton(f) ? ["on"] : ORDRES.filter(x => f.ordres.includes(x[0])).map(x => x[1]).concat(f.temperature && f.ordres.includes("TEMPERATURE") ? ["temp"] : []);

/** Reglages Tuya a envoyer ; null si l'ordre est impossible. Choisir un mode allume aussi l'appareil. */
function proprietes(f, a) {
  const c = f.codes, b = f.bornes, j = {};
  if (a.ordre === "on" || a.ordre === "off") { if (!c.ALLUMER) return null; j[c.ALLUMER] = a.ordre === "on"; return j; }
  const s = { up: ["MONTER", "open"], down: ["DESCENDRE", "close"], stop: ["ARRETER", "stop"] }[a.ordre];
  if (s) { if (!c[s[0]]) return null; j[c[s[0]]] = s[1]; return j; }
  if (a.ordre === "mode") { if (!c.MODE || !f.modes.includes(a.mode)) return null; if (c.ALLUMER) j[c.ALLUMER] = true; j[c.MODE] = a.mode; return j; }
  if (a.ordre === "dim") { const x = b.VARIER; if (!c.VARIER || !x) return null; if (c.ALLUMER) j[c.ALLUMER] = true; j[c.VARIER] = x[0] + Math.trunc((x[1] - x[0]) * a.valeur / 100); return j; }
  if (a.ordre === "temp") { const x = b.TEMPERATURE; if (!c.TEMPERATURE || !x) return null; const v = Math.round(a.valeur * 10 ** x[2]); if (v < x[0] || v > x[1]) return null; j[c.TEMPERATURE] = v; return j; }
  return null;
}

/** L'IA propose, le tableau decide : tout ce qui n'y figure pas est ecarte. */
function valider(actions, fiches, dit) {
  const deja = new Set(), l = [];
  for (const x of Array.isArray(actions) ? actions.slice(0, 60) : []) {
    const f = fiches[Number(x && x.appareil) - 1];
    if (!f || !permis(f).includes(x.ordre) || deja.has(f.source + f.id)) continue;
    if (alarme(f) && !ALARME.test(dit) && !/(^| )(dés)?arme /i.test(dit) && !dit.toLowerCase().includes(f.dire.toLowerCase())) continue;
    const a = { cle: f.source + ":" + f.id, ordre: x.ordre };
    if (x.ordre === "mode") a.mode = x.mode;
    if (x.ordre === "dim" || x.ordre === "temp") { a.valeur = Number(x.valeur); if (!Number.isFinite(a.valeur) || (x.ordre === "dim" && (a.valeur < 0 || a.valeur > 100))) continue; }
    if (f.source === "TUYA" ? !proprietes(f, a) : (x.ordre === "mode" || x.ordre === "temp")) continue;
    deja.add(f.source + f.id); l.push(a);
  }
  return l;
}

const liste = l => l.length < 2 ? l.join("") : l.slice(0, -1).join(", ") + " et " + l[l.length - 1];

/** La question posee vient des actions retenues, jamais du texte de l'IA : on confirme exactement ce qui partira. */
function question(actions, fiches) {
  const groupes = new Map();
  for (const a of actions) {
    const f = fiches.find(x => x.source + ":" + x.id === a.cle);
    const q = bouton(f) ? "je lance" : JE[geste(a.ordre, f)] ? JE[geste(a.ordre, f)] : a.ordre === "mode" ? "je mets en " + nomMode(a.mode, f) : a.ordre === "dim" ? "je règle à " + a.valeur + " pour cent" : "je règle à " + a.valeur + " degrés";
    groupes.set(q, [...(groupes.get(q) || []), f.dire]);
  }
  const t = [...groupes].map(([q, n]) => q + (n.length > 1 ? " " + n.length + " appareils : " : " : ") + liste(n)).join(". Et ");
  return t[0].toUpperCase() + t.slice(1) + ". Tu confirmes ?";
}

function consigne(phrase, avant, env, mesures, tab) {
  const l = tab.fiches.map((f, i) => (i + 1) + " = « " + f.dire + " » [" + permis(f).map(o => o === "mode" ? "mode : " + f.modes.map(m => m + "=" + nomMode(m, f)).join(", ") : !bouton(f) && JE[geste(o, f)] ? o + "=" + geste(o, f) : o).join(" ; ") + "]").join("\n");
  return "Tu es Optimus, l'assistant vocal d'une maison. Tu tutoies. Ta réponse sera lue à voix haute par une enceinte.\n" +
    (mesures ? "Mesures des capteurs, à l'instant :\n" + mesures.capteurs.map(x => "- " + x).join("\n") + "\n" + (mesures.pannes.length ? "Illisibles pour l'instant : les capteurs " + mesures.pannes.join(" et ") + ".\n" : "") : "") +
    (l ? "Appareils que tu peux commander, avec ce que la personne dit pour chacun :\n" + l + "\n" : "Aucun appareil n'est réglé : dis-le si on te demande une commande.\n") +
    (env.SURNOMS ? "Surnoms utilisés dans cette maison : " + env.SURNOMS + "\n" : "") +
    avant.map((e, i) => (i === avant.length - 1 ? "Juste avant" : "Plus tôt") + ", on t'a dit : « " + e[0] + " ». Tu as répondu : « " + e[1] + " ».\n").join("") +
    "On te dit maintenant : « " + phrase + " »\n" +
    "Réponds uniquement par ce JSON : {\"dire\":\"ta réponse\",\"actions\":[{\"appareil\":numéro,\"ordre\":\"on|off|dim|up|down|stop|mode|temp\",\"mode\":\"code du mode\",\"valeur\":nombre}]}\n" +
    "Pour une question : « actions » reste vide et « dire » répond en français, directement, en deux phrases courtes au plus, sans liste ni symbole, avec exactement les valeurs ci-dessus. " +
    "Réponds seulement à ce qui est demandé, sans parler des autres capteurs. Une question courte, comme « et l'humidité », porte sur la pièce et le lieu de la question posée juste avant, pas des plus anciennes. " +
    "Si le nom d'une pièce existe dans plusieurs lieux et que la demande ne précise pas, donne chacun. S'il n'y a pas de capteur correspondant, dis-le simplement.\n" +
    "Pour une commande : remplis « actions », la confirmation sera demandée à ta place. Quand le nom dit correspond exactement à un appareil, prends celui-là seul, même si d'autres noms commencent pareil. " +
    "Pour « tous les… », mets une action par appareil concerné, du même genre seulement. Une alarme n'est concernée que si la personne la nomme. Choisir un mode allume aussi l'appareil. Si le nom contient déjà un verbe, comme « allume entrée », l'ordre est « on ». " +
    "Si plusieurs appareils peuvent convenir, laisse « actions » vide, demande lequel, et termine par un exemple de réponse qui commence par « le », « la » ou « celui », comme : Dis par exemple, celui de la cuisine. Si l'appareil ou l'ordre n'existe pas ci-dessus, laisse « actions » vide et dis-le.";
}

/** Rend ce qu'il faut dire et, pour une commande, les actions qui attendent le « oui ». */
async function comprendre(phrase, avant, env, depart, ordre) {
  const [tab, mesures] = await Promise.all([tableau(env), ordre ? null : capteurs(env)]);
  if (ordre && !tab.envoye) return { dire: "Je n'ai pas encore ton tableau d'appareils. Envoie-le depuis l'appli du lapin, onglet Maison." };
  if (mesures && !mesures.capteurs.length && !tab.fiches.length) return { dire: mesures.pannes.length ? "Je n'arrive pas à lire les capteurs " + mesures.pannes.join(" et ") + "." : "Je n'ai trouvé aucun capteur. Vérifie les clefs dans Cloudflare." };
  const brut = await claude(consigne(phrase, avant, env, mesures, tab), env, depart);
  let o;
  try { o = JSON.parse(brut.slice(brut.indexOf("{"), brut.lastIndexOf("}") + 1)); } catch (e) { return { dire: /[{}]/.test(brut) || !brut ? "Je n'ai pas bien compris, répète." : brut }; }
  const actions = valider(o.actions, tab.fiches, [...avant.slice(-1).map(e => e[0]), phrase].join(" | "));
  if (actions.length) return { dire: question(actions, tab.fiches), actions, alarme: actions.some(a => alarme(tab.fiches.find(f => f.source + ":" + f.id === a.cle))) };
  if (Array.isArray(o.actions) && o.actions.length) return { dire: "Je ne peux pas faire ça avec cet appareil." };
  return { dire: String(o.dire || "").trim() || "Je n'ai pas bien compris, répète." };
}

// ---- execution, apres le « oui »

async function envoyer(f, a, env) {
  if (f.source === "TELLDUS") {
    const fonction = { on: "turnOn", off: "turnOff" }[a.ordre] || a.ordre;
    await lire("https://pa-api.telldus.com/oauth2/device/" + fonction + "?id=" + encodeURIComponent(f.id) + (fonction === "dim" ? "&level=" + Math.trunc(a.valeur * 255 / 100) : ""), env.TELLDUS.trim());
    return "";
  }
  const p = proprietes(f, a), url = baseTuya(env.TUYA.trim()) + f.id.split("#")[0];
  for (let i = 0; ; i++) {
    try { await lire(url + "/shadow/properties/issue", env.TUYA.trim(), { properties: JSON.stringify(p) }); return p; } catch (e) {
      if (i >= 8 || !/frequent|429/.test(e.message)) throw e;                    // on n'insiste que si Tuya demande de patienter
      await new Promise(f => setTimeout(f, 300 * (i + 1) + Math.random() * 300));
    }
  }
}

/** Seule porte de sortie vers les appareils. */
async function confirmer(attente, env, ctx, depart) {
  const { fiches } = await tableau(env);
  // le tableau est relu : un appareil retire ou change entre-temps ne part pas
  const l = attente.actions.map(a => [fiches.find(f => f.source + ":" + f.id === a.cle), a]).filter(([f, a]) => f && permis(f).includes(a.ordre) && (f.source === "TELLDUS" || proprietes(f, a)));
  if (!l.length) return "Le tableau a changé, je n'ai rien envoyé.";
  const hors = [], rates = [], faits = [];
  let enLigne = new Map();
  if (l.some(([f]) => f.source === "TUYA")) try {
    enLigne = new Map((((await tenace(baseTuya(env.TUYA.trim()) + "all", env.TUYA.trim())).result || {}).devices || []).map(d => [d.device_id, d.online]));
  } catch (e) { console.log("Tuya : " + e.message); }
  const file = l.filter(([f]) => { if (f.source === "TUYA" && enLigne.get(f.id.split("#")[0]) === false) { hors.push(f.dire); return false; } return true; });
  const total = file.length;
  const ouvrier = async () => { for (let x; (x = file.shift());) try { faits.push([x[0], await envoyer(x[0], x[1], env)]); } catch (e) { console.log("Echec " + x[0].nom + " : " + e.message); rates.push(x[0].dire); } };
  const tout = Promise.all([ouvrier(), ouvrier()]).then(() => { garde.quand = 0; console.log("Ordres : " + faits.length + " acceptés, " + rates.length + " ratés, " + hors.length + " hors ligne"); });
  ctx.waitUntil(tout);
  const reste = () => Math.max(0, 6500 - (Date.now() - depart));
  await Promise.race([tout, new Promise(f => setTimeout(f, reste()))]);
  const phrases = [];
  const enCours = total - faits.length - rates.length;
  if (total === 1 && faits.length === 1 && faits[0][0].source === "TUYA" && reste() > 2300) {
    // un seul appareil : on relit son etat avant d'annoncer une reussite
    await new Promise(f => setTimeout(f, 1300));
    try {
      const p = ((await lire(baseTuya(env.TUYA.trim()) + faits[0][0].id.split("#")[0] + "/detail", env.TUYA.trim())).result || {}).properties || {};
      phrases.push(Object.entries(faits[0][1]).every(([k, v]) => !(k in p) || String(p[k]) === String(v)) ? "C'est fait." : "L'ordre est envoyé, mais l'appareil ne l'a pas encore confirmé.");
    } catch (e) { phrases.push("L'ordre est envoyé, je n'ai pas pu vérifier."); }
  } else if (faits.length) phrases.push(faits.length === 1 && !enCours ? "L'ordre est envoyé." : "Ordre envoyé à " + faits.length + (faits.length > 1 ? " appareils." : " appareil."));
  if (enCours) phrases.push("Je termine les " + enCours + " autres.");
  if (rates.length) phrases.push("Ça n'a pas marché pour " + liste(rates) + ".");
  if (hors.length) phrases.push((hors.length > 1 ? "Hors ligne : " : "Il est hors ligne : ") + liste(hors) + ".");
  return phrases.join(" ");
}

export default {
  async fetch(request, env, ctx) {
    const depart = Date.now();
    if (request.method !== "POST") return new Response("Optimus est en ligne.");
    // seul Amazon connait l'adresse complete, avec le code : sans lui, rien n'est lu
    const code = (env.CODE || "").trim(), chemin = new URL(request.url).pathname;
    if (code.length < 16 || (chemin !== "/" + code && chemin !== "/" + code + "/tableau")) return new Response("Refusé", { status: 403 });
    let a;
    try { a = await request.json(); } catch (e) { return new Response("Demande illisible", { status: 400 }); }
    if (chemin.endsWith("/tableau")) {
      if (!env.TABLEAU) return Response.json({ erreur: "Il manque l'espace de stockage TABLEAU dans Cloudflare" }, { status: 503 });
      const l = nettoyer(a.fiches);
      if (!l) return Response.json({ erreur: "Tableau illisible" }, { status: 400 });
      await env.TABLEAU.put("fiches", JSON.stringify(l));
      return Response.json({ recus: l.length, commandables: l.filter(commandable).length, exclus: [] });
    }
    voix = VOIX[(env.VOIX || "").trim().toLowerCase()] || "";
    const r = a.request || {};
    if (r.type === "LaunchRequest") return reponse((env.ACCUEIL || "Oui ?").trim(), true, "Je t'écoute toujours.");
    if (r.type === "SessionEndedRequest") { console.log("Fin : " + (r.reason || "") + " " + ((r.error || {}).message || "")); return Response.json({ version: "1.0", response: {} }); }
    if (r.type !== "IntentRequest") return reponse("Je n'ai pas compris.", false);
    const nom = r.intent.name;
    const att = (a.session || {}).attributes || {}, avant = (att.avant || []).slice(-3);
    const dire = (t, plus, ouvert) => Response.json({ version: "1.0", sessionAttributes: { avant, ...plus }, response: { outputSpeech: parole(t), shouldEndSession: !ouvert } });
    if (nom === "AMAZON.YesIntent") {
      const x = att.attente;
      if (!x || !Array.isArray(x.actions) || Date.now() - x.quand > 60000) return dire("Il n'y a rien à confirmer.", {}, true);
      if (x.alarme && !x.deuxieme) return dire("Attention, c'est l'alarme. " + x.texte.replace(/Tu confirmes \?$/, "Tu confirmes une deuxième fois ?"), { attente: { ...x, deuxieme: true, quand: Date.now() } }, true);
      let t;
      try { t = await confirmer(x, env, ctx, depart); } catch (e) { console.log("Echec : " + e.message); t = "Ça n'a pas marché, vérifie tes appareils."; }
      console.log("Oui | " + x.texte + " | " + t + " | " + (Date.now() - depart) + " ms");
      return dire(t, {}, false);
    }
    if (nom === "AMAZON.NoIntent") return att.attente ? dire("D'accord, je ne fais rien.", {}, false) : dire("D'accord.", {}, false);
    const verbe = nom.startsWith("Ordre") ? VERBES[nom.slice(5)] : null;
    if (nom === "DemandeIntent" || verbe) {
      const v = (((r.intent.slots || {}).phrase || {}).value || "").trim(), phrase = verbe && v ? verbe + " " + v : v;
      if (!phrase) return dire("Je n'ai rien entendu. Répète ?", {}, true);
      let p;
      try { p = await comprendre(phrase, avant, env, depart, !!verbe); } catch (e) { console.log("Echec : " + e.message); p = { dire: /^(La clef Claude|Claude ne)/.test(e.message) ? e.message : "C'est trop long, réessaie." }; }
      console.log("Entendu : " + phrase + " | Réponse : " + p.dire + " | " + (Date.now() - depart) + " ms");
      return dire(p.dire, { avant: [...avant, [phrase, p.dire]], ...(p.actions ? { attente: { actions: p.actions, alarme: p.alarme, texte: p.dire, quand: Date.now() } } : {}) }, true);
    }
    if (nom === "AMAZON.StopIntent" || nom === "AMAZON.CancelIntent" || nom === "AMAZON.NavigateHomeIntent") return reponse("Au revoir.", false);
    if (nom === "AMAZON.HelpIntent") return reponse("Dis par exemple : donne-moi la température du salon.", true);
    return reponse("Je n'ai pas compris. Commence par : dis-moi, ou donne-moi.", true);
  }
};
