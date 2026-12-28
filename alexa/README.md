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
| `VOIX` | texte, facultatif | `Mathieu`, `Celine` ou `Lea` à la place de la voix d'Alexa |
| `TABLEAU` | liaison KV | reçoit le tableau de l'appli |

Seuls les appareils enregistrés dans le tableau sont commandés. Tous demandent un « oui » ; une alarme en demande deux, et seulement si elle est nommée. Une confirmation à la voix peut être donnée par n'importe qui dans la pièce : n'enregistre pas un appareil que tu ne veux pas ouvrir ainsi.

Attention : le simulateur de la console Alexa agit sur la vraie maison, comme une enceinte. Une phrase que la skill ne prend pas est traitée par Alexa elle-même.

Essais, avec de faux appareils : `node essais/capteurs.mjs` et `node essais/ordres.mjs`.
