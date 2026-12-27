// Optimus, essai 2 : lit les capteurs Tuya et Telldus, Claude redige la reponse.
// Lecture seule : aucune fonction de ce fichier ne sait envoyer un ordre a un appareil.
// Secrets a saisir dans Cloudflare : CODE, CLAUDE, TUYA, TELLDUS. Facultatif : SURNOMS, en texte libre.
const REGIONS = { AY: "openapi.tuyacn.com", AZ: "openapi.tuyaus.com", EU: "openapi.tuyaeu.com", IN: "openapi.tuyain.com", UE: "openapi-ueaz.tuyaus.com", WE: "openapi-weaz.tuyaeu.com" };
const CAPTEURS_TUYA = ["wsdcg"];                          // capteurs de temperature et d'humidite
const nombre = n => n.toFixed(1).replace(/\.0$/, "").replace(".", ",");
const vus = new Map(), modeles = new Map();
let listeQuand = 0;
let garde = { quand: 0, capteurs: [], pannes: [] };

function reponse(texte, attendre) {
  return Response.json({ version: "1.0", response: { outputSpeech: { type: "PlainText", text: texte }, shouldEndSession: !attendre } });
}

async function lire(url, clef) {
  const r = await fetch(url, { headers: { Authorization: "Bearer " + clef, Accept: "application/json" }, signal: AbortSignal.timeout(3000) });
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

async function tuya(clef) {
  const hote = REGIONS[clef.replace(/^sk-/, "").slice(0, 2)];
  if (!hote) throw new Error("clef non reconnue");
  const base = "https://" + hote + "/v1.0/end-user/devices/";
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

async function repondre(phrase, avant, env, depart) {
  const c = await capteurs(env);
  if (!c.capteurs.length) return c.pannes.length ? "Je n'arrive pas à lire les capteurs " + c.pannes.join(" et ") + "." : "Je n'ai trouvé aucun capteur. Vérifie les clefs dans Cloudflare.";
  const consigne = "Tu es Optimus, l'assistant vocal d'une maison. Ta réponse sera lue à voix haute par une enceinte.\n" +
    "Mesures des capteurs, à l'instant :\n" + c.capteurs.map(x => "- " + x).join("\n") + "\n" +
    (c.pannes.length ? "Illisibles pour l'instant : les capteurs " + c.pannes.join(" et ") + ".\n" : "") +
    (env.SURNOMS ? "Surnoms utilisés dans cette maison : " + env.SURNOMS + "\n" : "") +
    avant.map((e, i) => (i === avant.length - 1 ? "Juste avant" : "Plus tôt") + ", on t'a dit : « " + e[0] + " ». Tu as répondu : « " + e[1] + " ».\n").join("") +
    "On te dit maintenant : « " + phrase + " »\n" +
    "Réponds en français, directement, en deux phrases courtes au plus, sans liste ni symbole. Reprends exactement les valeurs ci-dessus. " +
    "Réponds seulement à ce qui est demandé, sans parler des autres capteurs. Une question courte, comme « et l'humidité », porte sur la pièce et le lieu de la question posée juste avant, pas des plus anciennes. " +
    "Si le nom d'une pièce existe dans plusieurs lieux et que la demande ne précise pas, donne chacun. S'il n'y a pas de capteur correspondant, dis-le simplement. " +
    "Tu ne peux que lire des capteurs : si on te demande une action, réponds que tu ne sais pas encore commander les appareils.";
  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST", signal: AbortSignal.timeout(Math.max(1000, 7000 - (Date.now() - depart))),
    headers: { "x-api-key": (env.CLAUDE || "").trim(), "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify({ model: env.MODELE || "claude-haiku-5-5", max_tokens: 1000, messages: [{ role: "user", content: consigne }] })
  });
  if (!r.ok) { console.log("Claude : erreur " + r.status); return r.status === 401 ? "La clef Claude est refusée." : "Claude ne répond pas pour l'instant."; }
  const t = ((await r.json()).content || []).filter(x => x.type === "text").map(x => x.text).join(" ").trim();
  return t || "Claude n'a rien répondu.";
}

export default {
  async fetch(request, env) {
    const depart = Date.now();
    if (request.method !== "POST") return new Response("Optimus est en ligne.");
    // seul Amazon connait l'adresse complete, avec le code : sans lui, rien n'est lu
    if (!env.CODE || env.CODE.trim().length < 16 || new URL(request.url).pathname !== "/" + env.CODE.trim()) return new Response("Refusé", { status: 403 });
    let a;
    try { a = await request.json(); } catch (e) { return new Response("Demande illisible", { status: 400 }); }
    const r = a.request || {};
    if (r.type === "LaunchRequest") return reponse("Oui ?", true);
    if (r.type === "SessionEndedRequest") { console.log("Fin : " + (r.reason || "") + " " + ((r.error || {}).message || "")); return Response.json({ version: "1.0", response: {} }); }
    if (r.type !== "IntentRequest") return reponse("Je n'ai pas compris.", false);
    const nom = r.intent.name;
    if (nom === "DemandeIntent") {
      const phrase = (((r.intent.slots || {}).phrase || {}).value || "").trim();
      if (!phrase) return reponse("Je n'ai rien entendu. Répète ?", true);
      const avant = (((a.session || {}).attributes || {}).avant || []).slice(-3);
      let t;
      try { t = await repondre(phrase, avant, env, depart); } catch (e) { console.log("Echec : " + e.message); t = "C'est trop long, réessaie."; }
      console.log("Entendu : " + phrase + " | Réponse : " + t + " | " + (Date.now() - depart) + " ms");
      return Response.json({ version: "1.0", sessionAttributes: { avant: [...avant, [phrase, t]] }, response: { outputSpeech: { type: "PlainText", text: t }, shouldEndSession: false } });
    }
    if (nom === "AMAZON.StopIntent" || nom === "AMAZON.CancelIntent" || nom === "AMAZON.NavigateHomeIntent") return reponse("Au revoir.", false);
    if (nom === "AMAZON.HelpIntent") return reponse("Dis par exemple : donne-moi la température du salon.", true);
    return reponse("Commence par : dis-moi, ou donne-moi.", true);
  }
};
