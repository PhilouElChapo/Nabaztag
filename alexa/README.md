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
| `VOIX` | texte, facultatif | `Mathieu`, `Celine` ou `Lea` à la place de la voix d'Alexa, ou `HAL` |
| `GEMINI` | secret, pour `HAL` | clef Gemini |
| `VOIX_GEMINI` | texte, pour `HAL` | numéro `voice_…` d'une voix créée avec la même clef, ou le nom d'une voix de Gemini (`Charon` sans réglage) |
| `IMAGE` | texte, facultatif | `animation` pour des barres rouges animées, adresse https d'une image PNG ou JPG, ou `animation https://…` pour les barres par-dessus une image, montrée à l'ouverture sur un appareil à écran |
| `IMAGE_TEL` | texte, facultatif | image de la fiche dans l'appli Alexa du téléphone : `animation` (barres rouges, fixes) ou adresse https ; sans réglage, celle d'`IMAGE`. Une photo envoyée par la page `/voix` remplace les deux |
| `PRENOM` | texte, facultatif | dit dans la phrase d'accueil de `HAL` |
| `METEO` | texte, facultatif | lieux dont on veut la météo, séparés par des virgules ; le premier sert quand la question ne dit pas où |
| `WEB` | texte, facultatif | `non` pour interdire la recherche sur le web, facturée par Anthropic en plus de Claude |
| `TABLEAU` | liaison KV | reçoit le tableau de l'appli |

Seuls les appareils enregistrés dans le tableau sont commandés. Tous demandent un « oui » ; une alarme en demande deux, et seulement si elle est nommée. Une confirmation à la voix peut être donnée par n'importe qui dans la pièce : n'enregistre pas un appareil que tu ne veux pas ouvrir ainsi.

Attention : le simulateur de la console Alexa agit sur la vraie maison, comme une enceinte. Une phrase que la skill ne prend pas est traitée par Alexa elle-même.

## Conversation, météo et actualité

On peut parler librement, sans formule : météo, connaissances, plaisanteries. Pour l'actualité (un résultat sportif, par exemple), Claude fait au plus une recherche sur le web par question ; ce qu'il y lit ne peut jamais proposer un ordre pour la maison. « Déconnecte-toi », « HAL, arrête » ou « au revoir » ferment la conversation.

La météo vient d'[Open-Meteo](https://open-meteo.com/) (licence CC BY 4.0, service gratuit réservé à un usage non commercial).

## Etat des appareils

« L'état du radiateur du salon », « quels radiateurs sont allumés » : l'état est relu chez Tuya au moment de la question. Chez Telldus, les appareils ne répondent pas : Optimus donne le dernier ordre envoyé, et le dit.

## La voix HAL

Claude écrit la réponse, Gemini la dit phrase par phrase, le Worker adoucit le son et Alexa enchaîne les phrases. Dans la console Alexa, active « Alexa Presentation Language » (Build, Interfaces), puis « Save » et « Build skill » : sans cela, Alexa refuse les sons. Si Gemini est trop lent ou en panne, la voix Mathieu dit la même réponse. L'offre gratuite de Cloudflare prévoit 10 ms de calcul par demande : le premier son après une pause peut la dépasser un peu.

Pour régler la voix : ouvre l'adresse d'Optimus suivie de ton code et de `/voix`. La page fait entendre une phrase avec ton prompt de style, crée une nouvelle voix d'après une description, applique le réglage à Alexa et refait les phrases enregistrées. Cette adresse contient ton code : ne la partage pas.

Essais, avec de faux appareils : `node essais/capteurs.mjs`, `node essais/ordres.mjs`, `node essais/hal.mjs` et `node essais/videos.mjs`.

## Vidéos et applis de la télé

« Lance une vidéo de… » : Optimus cherche sur YouTube, annonce trois titres, et ouvre celui qu'on choisit (« oui » pour le premier, « la deuxième », « celle de Berlin », « la suite »). « Ouvre myCANAL », « lance Prime Vidéo », Netflix, Disney+ ou YouTube : il ouvre l'appli après un « oui ». Selon les télés, l'ouverture peut être refusée ; la page /voix le montre.

Variables facultatives :
- `VIDEO` : adresses à essayer pour les vidéos, dans l'ordre, avec `ID` à la place du numéro ; par défaut `vnd.youtube://ID,https://www.youtube.com/watch?v=ID`. Si la télé demande quelle appli utiliser, choisis-la une fois pour toutes.
- `APPLIS` : autres applis, par leur adresse ou leur nom de paquet, comme `Arte=arte://display ; Molotov=tv.molotov.app`. Alexa refuse les adresses `intent:`.
- `PROFIL` : `qui tu es ; ta ville ; ta deuxième ville`, comme `signe Balance ; Annecy ; Lyon`. La première ville sert quand la question n'en nomme aucune ; Optimus propose ensuite l'autre.
- `MODELE_FORT` : le Claude qui reprend une question quand le premier a échoué ; par défaut `claude-sonnet-5-6`.
- `WEB=non` coupe les recherches, les vidéos et cette reprise.

La page /voix garde une semaine les quarante dernières phrases, avec un filtre sur les échecs.
