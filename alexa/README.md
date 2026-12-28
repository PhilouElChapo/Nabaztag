# Optimus pour Alexa

Une skill Alexa personnelle, hébergée gratuitement sur un Worker Cloudflare : elle lit les capteurs Tuya et Telldus, et commande les appareils du tableau « Je dis » envoyé par l'appli Nabaztag+. Claude comprend la demande ; un ordre ne part qu'après un « oui » à voix haute.

- `optimus-cloudflare.js` : le code du Worker.
- `optimus-vocabulaire.json` : le modèle à coller dans la console Alexa (Build, JSON Editor).

## Réglages du Worker

| Nom | Type | Rôle |
|---|---|---|
| `CODE` | secret | 16 lettres et chiffres au moins. L'adresse à donner à Alexa et à l'appli est `https://…workers.dev/CODE` |
| `CLAUDE` | secret | clef Claude |
| `TUYA`, `TELLDUS` | secrets | jetons, selon ce qu'on utilise |
| `SURNOMS`, `ACCUEIL` | texte, facultatifs | autres noms des lieux, phrase d'accueil |
| `TABLEAU` | liaison KV | reçoit le tableau de l'appli |

Volets, portails, portes et alarmes ne sont pas commandés, même s'ils figurent dans le tableau.

Attention : le simulateur de la console Alexa agit sur la vraie maison, comme une enceinte. Une phrase que la skill ne prend pas est traitée par Alexa elle-même.

Essais, avec de faux appareils : `node essais/capteurs.mjs` et `node essais/ordres.mjs`.
