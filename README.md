<!-- vitrine:debut -->
<p align="center">
  <img src="docs/vitrine/logo.png" width="200" alt="Logo de EZfarming">
</p>

<h1 align="center">EZfarming : la ferme automatique 100 % côté client</h1>

<p align="center"><b>Récolte, resème et ramasse en marchant dans le champ, même sur un serveur sans aucun mod.</b></p>

<p align="center">
  F7 : une rangée comme à la main (cassée à l'aller, resemée au retour). F8 : le champ entier en allers-retours.<br>
  À la houe, avec des gestes de joueur. Minecraft 26.3 et 26.1.2, Fabric. Testé en jeu sur 35 scénarios.<br>
  Widget de barre Omarchy : <a href="https://github.com/PIWI10/omarchy-ezfarming-glass">EZfarming Glass</a>.
</p>

<p align="center">
  <img src="docs/vitrine/badge-1.png" height="24" alt="Minecraft : 26.1.2 · 26.3">
  <img src="docs/vitrine/badge-2.png" height="24" alt="Fabric : côté client">
  <img src="docs/vitrine/badge-3.png" height="24" alt="serveur : aucun mod requis">
  <img src="docs/vitrine/badge-4.png" height="24" alt="licence : CC0 1.0">
</p>

<p align="center">
  <a href="#fonctionnalités">Fonctionnalités</a> ·
  <a href="#humanisation">Humanisation</a> ·
  <a href="#installation">Installation</a> ·
  <a href="#utilisation">Utilisation</a> ·
  <a href="#widget-de-barre-omarchy">Widget de barre</a> ·
  <a href="#réglages">Réglages</a>
</p>

<p align="center">
  <a href="#utilisation"><img src="docs/vitrine/bouton-1.png" height="36" alt="Utilisation"></a>
  <a href="https://github.com/PIWI10/omarchy-ezfarming-glass"><img src="docs/vitrine/bouton-2.png" height="36" alt="EZfarming Glass"></a>
</p>

<p align="center">
  <img src="docs/vitrine/hero.png" width="100%" alt="Le test en jeu : un champ de 15 × 15 coupé par une rigole, récolté et resemé, panneau à gauche.">
</p>
<p align="center"><sub>Le test en jeu : un champ de 15 × 15 coupé par une rigole, récolté et resemé, panneau à gauche.</sub></p>
<!-- vitrine:fin -->

*Anciennement **Moisson**.*

Mod Fabric pour Minecraft **26.3** et **26.1.2**. Une touche, et ton personnage fait ton champ à ta place :
il récolte à la houe, resème et ramasse, avec des gestes de joueur. Le serveur n'a besoin d'aucun mod :
EZfarming n'envoie que des paquets ordinaires de joueur : casser, cliquer, marcher, changer de case.

### Trois façons de récolter

| Touche | Mode | Pour quoi |
|---|---|---|
| **F7** | **La rangée, comme à la main** *(nouveau)* | Tu te places au bout d'une rangée. Il la casse à l'aller, la resème au retour sur la même rangée, puis passe à la voisine d'un pas de côté, jusqu'au bord du champ. Le geste a été relevé sur un vrai joueur. |
| **F8** | **Le champ entier, en allers-retours** | Le champ est détecté jusqu'à ses bords, puis parcouru en couloirs de 5 blocs, d'un bout à l'autre. |
| `/ezfarming rayon` | **La zone autour de toi** | Sans allers-retours : la plante la plus proche dans un carré, pour une petite ferme. |

### Ce qui le rend différent

- **Il marche dans le champ.** Pas de téléportation ni de portée étendue : il avance comme toi, contourne
  l'eau, ne saute jamais sur la terre labourée et ramasse ce qui tombe.
- **Des gestes de joueur.** La caméra accélère puis freine (jamais plus de 25° par tick, aucun à-coup), au
  pas exact d'une vraie souris. Il clique là où le viseur touche vraiment, avec un rythme qui varie.
- **Mesuré, pas promis.** 35 scénarios joués à chaque version par un vrai client contre un serveur vanilla
  sans aucun mod, sur 26.1.2 et 26.3 :

| Test en jeu | Résultat |
|---|---|
| Rangée comme à la main : 4 × 30 blés et une rigole | 120 / 120 cassés à la houe et resemés en **62 s**, aucune visée ratée |
| Champ en longueur, 150 blés, en allers-retours | **1 min 55 à 2 min 45**, 0 à 7 visées ratées |
| Grande ferme 15 × 15, 212 plantes | environ **3 min**, terre labourée intacte |
| Coût | **0,2 à 0,4 ms** par tick en moyenne |

![Le panneau EZfarming pendant la récolte du blé](docs/captures/hud-26.3.png)

## Fonctionnalités

- **Cinq familles de cultures** :
  | Famille | Cultures | Ce que fait le mod |
  |---|---|---|
  | Semis | blé, carottes, pommes de terre, betteraves, verrues du Nether | casse la plante mûre, puis resème la même graine sur la terre dessous |
  | Cacao | cabosses sur tronc de jungle | casse la cabosse mûre, puis resème sur le même flanc du tronc, même orientation |
  | Tiges | canne à sucre, cactus, bambou | coupe au-dessus du premier bloc : la base reste et repousse |
  | Fruits | melon, citrouille | casse le fruit accroché à une tige, jamais la tige (une citrouille posée seule n'est pas touchée) |
  | Baies | buissons de baies sucrées | cueille d'un clic droit quand le buisson est mûr, sans le casser |
- **Allers-retours** (par défaut) : le champ où tu actives est détecté jusqu'à ses bords (terre labourée,
  plantes, rigoles d'eau entre les rangées), même bien plus loin que le rayon. Il le parcourt en couloirs
  parallèles au grand côté, espacés de 5 blocs, en commençant par le coin le plus proche de toi. Il
  suit la rangée : seulement une petite fenêtre devant lui dans son couloir (1 bloc derrière, 3,5 devant),
  puis il avance d'un pas ; il récolte et resème en passant, ramasse ce qui tombe à moins de 3 blocs, puis fait
  demi-tour au bout du champ. Quand le champ a repoussé, il refait une passe. Le panneau affiche le
  couloir en cours (« Couloir 3 / 8 »). Sans ce mode : la plante la plus proche, dans le carré du rayon.
- **Il se déplace dans la ferme** : il marche jusqu'à la plante suivante puis va chercher ce qui est
  tombé. Ainsi rien n'est perdu, et il récupère les graines dont il a besoin même en partant les poches
  vides.
  - Le chemin contourne l'eau d'irrigation ; il s'accroupit dès qu'il marche au bord d'une rigole ou
    d'un trou, quel que soit ce qu'il fait, donc il ne tombe pas dedans.
  - Un couloir qui tomberait sur une rigole est décalé d'un bloc vers la rangée praticable voisine.
  - Il ne saute jamais **sur** de la terre labourée, ce qui l'écraserait. S'il tombe quand même dans une
    rigole, il en sort avant toute autre chose, en se hissant sur le bord sans sauter dessus.
  - Il évite les cactus et les buissons de baies, qui piquent.
- **En continu** : une fois tout récolté, il revient à son point de départ et attend la repousse. Il
  récolte de nouveau sans que tu aies à le réactiver.
- **Semis vérifiés** : chaque semis est contrôlé 1,5 s plus tard. Si le serveur l'a refusé (plugin,
  protection de zone), il réessaie 3 fois, puis le panneau l'affiche en orange (« semis refusés par le
  serveur »).
- **Récoltes annulées par le serveur** : si une plante revient mûre juste après la récolte (un plugin
  ou une zone protégée l'a remise), il essaie 3 fois, puis laisse la case 5 minutes. Le panneau
  l'affiche, et il ne s'acharne pas sur une ferme qui n'est pas la tienne.
- **Graines bien gérées** :
  - il prend la graine dans la main secondaire, la barre rapide, ou au fond de l'inventaire (il l'amène
    alors dans la barre rapide) ;
  - si la terre a disparu (piétinée, retournée), il abandonne ce semis sans s'acharner.
- **À la houe** : blé, carottes, pommes de terre, betteraves et verrues sont récoltés avec la houe de ta
  barre rapide (celle qui a le plus de Fortune, jamais une presque cassée). Les graines passent en main
  secondaire (comme la touche F) : un clic droit sur la terre resème sans lâcher la houe.
- **Outil adapté** : il prend la hache de la barre rapide pour un melon ou une citrouille, l'épée pour le
  bambou, puis remet ta case d'origine à l'arrêt.
- **Poudre d'os** (option) : sur les plantes qui poussent encore.
- **Arrêts de sécurité**, chacun avec un petit son et une **notification sur le bureau** (`notify-send`) :
  - inventaire plein (une récolte reste à tes pieds) ;
  - plus de graines pour resemer ;
  - dégâts, vie basse, monstre proche, mort ;
  - téléportation ou changement de monde, déconnexion ;
  - une shulker qui n'a pas pu être reprise (le message dit où elle est) ;
  - en option, « tout est récolté ».
  Si l'arrêt tombe pendant un rangement, le message (chat, notification, widget) donne la position de
  la shulker restée posée.
- **Gestes humains** (voir [Humanisation](#humanisation)) : caméra qui accélère puis freine jusqu'à un
  point au hasard de la plante, clic là où le viseur touche vraiment, rythme en cloche, rangées suivies
  dans l'ordre, chemin en ligne droite, regard qui varie, caméra vivante quand il attend.
- **Rangement en shulker** : inventaire plein et quelque chose par terre qui ne rentre plus → il pose
  une shulker de son inventaire à côté de lui (jamais sur la terre labourée ni sur une plante), y range
  la récolte (en gardant 64 graines de chaque sorte pour resemer), la casse, la reprend, et continue.
- **Écran de réglages** (Cloth Config) : `/ezfarming reglages`, ou le bouton de Mod Menu (que Lunar cache).
- **Journal des sessions** (`moisson/sessions.jsonl`) et **état pour le widget de barre**
  [EZfarming Glass](https://github.com/PIWI10/omarchy-ezfarming-glass) (`$XDG_RUNTIME_DIR/moisson/etat.json`).
- **Panneau** à gauche de l'écran : ce qu'il fait, récoltes, cadence par heure, semis, shulkers,
  buissons cueillis, butin.
- Un écran ouvert (inventaire, chat, pause) met la ferme **en pause**, sans l'arrêter.

![La grande ferme du test en jeu (15 × 15, rigole d'eau au milieu) en cours de récolte](docs/captures/grande-ferme-26.1.2.png)

## Humanisation

Ce qu'un administrateur ou un anti-triche peut observer, rendu plus humain :

| Avant | Maintenant |
|---|---|
| clic construit à la main, sur le centre exact du bloc, dans le même tick que la rotation | la caméra va sur un **point au hasard** de la plante (loin des bords), puis le clic part **un tick plus tard** (le serveur a reçu l'orientation), **là où le rayon des yeux touche vraiment** ; si le rayon touche autre chose (une plante devant, le tronc), il essaie un autre point, puis il change de place, **jamais de clic à l'aveugle** |
| caméra à vitesse fixe | geste qui **accélère puis freine** (la vitesse ne change que de 2 à 5° d'un tick à l'autre, sans dépasser la cible), un peu différent à chaque fois ; une seule « main » pour toutes les visées, donc pas d'à-coup en passant de l'une à l'autre ; jamais plus de 25° par tick (mesuré dans le test en jeu) |
| délais tirés uniformément | délais **en cloche** entre deux gestes, petites hésitations de temps en temps, **jamais de pause** |
| la plante la plus proche, même derrière lui | il **suit la rangée** : ce qui est devant passe avant ce qui est derrière |
| marche de case en case, regard fixé à 30° vers le bas | **chemin lissé en ligne droite** (le corps entier passe), arrêt à une distance qui varie, **regard qui change** de temps en temps |
| retour pile sur le bloc de départ, immobile | retour **près** du départ, et **caméra vivante** pendant l'attente (comme Hameçon, ±0,75°) |
| cacao visé à travers le tronc | il se place **du bon côté** du tronc |
| angles quelconques | chaque rotation est un **nombre entier de « points » de souris** à ta sensibilité : (sensibilité × 0,6 + 0,2)³ × 8 × 0,15°, comme une vraie souris (certains anti-triche mesurent ce pas) |
| marche qui frôle les buissons | **garde-fou** : il n'avance jamais si son corps, un demi-bloc plus loin, toucherait un buisson de baies ou un cactus |

Ça réduit la signature, ça ne rend pas le mod invisible : un joueur qui récolte pendant des heures
reste repérable.

## Installation

1. Télécharger le jar de ta version dans les [Releases](https://github.com/PIWI10/EZfarming/releases/latest)
   (`ezfarming-<version>+mc26.3.jar` ou `+mc26.1.2.jar`), ou le construire (voir [Compiler](#compiler)).
2. Copier le jar qui correspond à ta version dans le dossier de mods :
   - Lunar Client : `~/.lunarclient/profiles/26/mods/fabric-26.3/` (ou `fabric-26.1.2/`) ;
   - Fabric classique : `~/.minecraft/mods/`.
3. Fabric API doit être installé (Lunar l'a déjà).

## Utilisation

Deux façons de lancer, avec une houe dans la barre rapide et la main secondaire libre (les graines y
vont toutes seules) :

| Touche | Commande | Ce qu'il fait |
|---|---|---|
| **F8** | `/ezfarming go` | **le champ entier** : détecté jusqu'à ses bords depuis l'endroit où tu es, parcouru en allers-retours (couloirs parallèles au grand côté, en commençant par le coin le plus proche) |
| **F7** | `/ezfarming ligne` | **la rangée sous tes pieds, comme à la main** : dans la direction où tu regardes, il la casse à l'aller (houe), la resème au retour sur la même rangée en trottant, puis passe à la rangée voisine d'un pas de côté, jusqu'au bord du champ (réglage « une rangée à la fois » ; sinon l'ancien mode : une bande de 5, aller puis retour à côté) |

La même touche, ou `/ezfarming stop`, arrête. (`/moisson …` marche toujours : c'est l'ancien nom du mod.) Les touches se changent dans Options → Controls → Key Binds →
EZfarming (jamais une touche morte comme ^ en AZERTY : la méthode de saisie l'avale et le jeu ne la voit
pas).

**La rangée comme à la main (F7)** reprend le geste d'un joueur relevé sur un enregistrement Rewind : 94
cultures d'une rangée cassées à l'aller (8 par seconde, sans rien semer), resemées au retour (5 par seconde),
soit environ 2,9 par seconde. Le mod fait pareil : regard fixe un peu devant soi (34–42° à l'aller, 42–50°
au retour, qui change de temps en temps), la marche amène chaque case sous le viseur, un clic régulier (2 à
4 ticks, un peu plus vif pour semer). Il ne vise exprès qu'une case ratée, et ne s'arrête que pour elle. Au
bout, il se retourne sans s'arrêter (la case du demi-tour est semée en se retournant) ; revenu au départ, un
pas de côté vers la rangée voisine (une rigole entre deux est sautée). Le long d'une rigole il marche debout,
et ne s'accroupit que s'il dérive à moins de 15 cm du bord.

Dans un couloir (F8), il **parcourt la rangée du regard** : la tête va de la plante à faire à la suivante, celle
que le viseur atteint le plus vite (plutôt près de lui), sans balayer le vide, et il clique sur ce
qui passe sous le viseur : plante mûre cassée à la houe, case vide resemée de la main gauche, par
rafales de 4 à 7 clics par seconde comme un clic tenu. Il avance dans l'axe du couloir (en pas de côté
quand il regarde ailleurs) dès qu'il n'y a plus rien juste devant. Ce qui lui échappe derrière lui est
repris par une visée précise, et ce qui tombe est ramassé en passant.

Commandes (côté client, le serveur ne les voit pas) :

| Commande | Effet |
|---|---|
| `/ezfarming` | bilan de la session (récoltes, semis, butin, raison de l'arrêt) |
| `/ezfarming go`, `/ezfarming stop` | lancer ou couper la ferme (quelle que soit la touche) |
| `/ezfarming reglages` | écran de réglages (Cloth Config) |
| `/ezfarming rayon <2-64>` | taille de la zone, à la prochaine activation (50 pour une rangée de 100 : place-toi au milieu) |
| `/ezfarming hud [on\|off]` | afficher ou masquer le panneau |
| `/ezfarming trace` | journal détaillé dans `latest.log` (étapes, cases laissées, ticks lents), pour comprendre un souci |
| `/ezfarming perf` | ce que coûte le mod, en ms par tick et par image |

Pour faire tourner la ferme en arrière-plan : **F3 + P** en jeu, sinon le jeu se met en pause dès qu'il
perd le focus.

## Widget de barre (Omarchy)

[EZfarming Glass](https://github.com/PIWI10/omarchy-ezfarming-glass) affiche la ferme dans la barre, sans
ouvrir le jeu, à partir de l'état que le mod écrit chaque seconde
(`$XDG_RUNTIME_DIR/moisson/etat.json`) :
- **la pastille** : un épi, le nombre de récoltes et la cadence ; verte au champ, ambre à l'arrêt, grise
  si le jeu est figé ;
- **la carte, au clic** : anneau des semis, tuiles, activité des 30 dernières minutes, récolte.

![Pastille](docs/captures/widget-pastille.png)

![Carte du widget](docs/captures/widget-carte.png)

Chaque session est aussi ajoutée au journal `moisson/sessions.jsonl`, dans le dossier du jeu
(`~/.minecraft` avec Lunar) : dates, serveur, récoltes, semis, refus, cadence, raison de l'arrêt et
récolte par objet.

## Réglages

Dans `config/moisson.json` (`~/.minecraft/config/moisson.json` avec Lunar). Le fichier est relu tout
seul quand tu l'enregistres. Une faute de frappe ne fait rien perdre : le mod le dit, garde les réglages
précédents, et copie ton fichier dans `config/moisson.json.bak` avant de le réécrire.

| Réglage | Défaut | Rôle |
|---|---|---|
| `rayon`, `hauteur` | 12, 3 | taille de la zone autour du point d'activation |
| `allersRetours`, `ecartCouloirs`, `tailleChampMax` | oui, 5, 96 | F8 : le champ entier en couloirs, l'écart entre deux couloirs, et jusqu'où le champ est cherché |
| `balayage` | oui | F8 : cliquer sur ce qui passe sous le viseur le long du couloir, au lieu de viser chaque plante |
| `rangee`, `ligneRetour` | oui | F7 : une rangée à la fois comme à la main (sinon une bande large d'un couloir) ; continuer sur les rangées voisines |
| `houe` | oui | la houe de la barre rapide (le plus de Fortune) pour les semis |
| `semis`, `cacao`, `tiges`, `fruits`, `baies` | oui | familles de cultures à récolter |
| `replanter` | oui | resemer chaque case récoltée |
| `poudreDOs` | non | poudre d'os sur les plantes qui poussent |
| `ramasser` | oui | aller chercher ce qui tombe (coupé, l'arrêt « inventaire plein » marche quand même) |
| `meilleurOutil` | oui | hache ou épée de la barre rapide pour les fruits, le cacao et le bambou, jamais un outil presque cassé (5 points) |
| `delaiMin`, `delaiMax` | 2, 6 | ticks entre deux gestes, tirés en cloche (en rangée et en couloir, le maximum est raccourci de 2 à 3 ticks) |
| `cameraVivante`, `amplitudeCamera` | oui, 0,75 | petits mouvements de caméra quand il attend la repousse |
| `remplirShulkers` | oui | ranger la récolte dans une shulker de l'inventaire quand il est plein |
| `grainesGardees` | 64 | graines gardées sur soi par sorte (le surplus va dans la shulker) |
| `vitesseRegard` | 25 | vitesse maximale de la caméra, en degrés par tick (elle ralentit en arrivant) |
| `portee` | 4.0 | distance de travail (Minecraft permet 4,5) |
| `arreterQuandFini` | non | s'arrêter quand tout est récolté au lieu d'attendre la repousse |
| `retourAuDepart` | oui | revenir au point d'activation quand il n'y a rien à faire |
| `arretInventairePlein`, `arretSansGraines`, `arretDegats`, `arretTeleportation` | oui | arrêts de sécurité (un changement de monde arrête toujours) |
| `vieMin` | 6 | arrêt à ce niveau de vie, en demi-cœurs (0 = jamais) |
| `rayonMonstres` | 8 | arrêt si un monstre est à moins de ce nombre de blocs (0 = jamais) |
| `notificationBureau`, `sonArret`, `hud` | oui | notifications, son et panneau |

## Compiler

Il faut un JDK 25.

```bash
./gradlew build -Pminecraft_version=26.3     # build/libs/ezfarming-1.0.0+mc26.3.jar
scripts/tout.sh --sans-jeu                   # toutes les versions + tests JUnit, jars dans dist/
```

Ajouter une version de Minecraft : créer `versions/<mc>.properties` (Fabric API, dossier `compat`), et
`src/compat/mc<mc>/` si l'API a changé.

## Tests

- **60 tests JUnit** sur la logique pure (sans Minecraft) et les traductions :
  - le chemin : eau contournée sans couper les coins, mur, saut d'un bloc, jamais de chute sur de la
    terre labourée, plusieurs buts, 400 champs tirés au hasard ;
  - le choix de la tâche à portée (et son rangement par carrés, comparé à la méthode directe sur
    10 000 cas), la caméra, les arrêts de sécurité ;
  - l'humanisation : visée sans à-coup ni dépassement qui démarre en douceur, gestes différents, points de
    visée jamais répétés, rythme en cloche sans pause, caméra vivante bornée, rangée suivie, cacao du bon
    côté, chemin lissé qui ne coupe pas l'eau ;
  - les couloirs des allers-retours : serpentin d'un bord à l'autre, départ du côté le plus proche,
    fenêtre de travail limitée au couloir ;
  - le rangement en shulker (machine à états, échecs : terrain protégé, coffre qui ne s'ouvre pas,
    shulker jamais ramassée) ;
  - les traductions : mêmes clés et paramètres en français et en anglais, aucune clé oubliée.
- **Test en jeu** : un vrai client avec EZfarming se connecte à un serveur dédié **sans aucun mod**.
  - Tout est vérifié **côté serveur** : âge et espèce de chaque plante, orientation du cacao,
    inventaire, terre labourée intacte.
  - Croissance aléatoire coupée : seul le mod change les plantes.
  - 35 scénarios, joués avec les gestes humains et les allers-retours par défaut :
    1. blé 5 × 5, poches vides, sur 2 cycles (la repousse est récoltée sans réactiver), plantes pas
       mûres laissées, rien ne bouge après l'arrêt ;
    2. grande ferme 15 × 15 (212 plantes) coupée par une rigole d'eau à contourner, avec mesure du coût
       (moyenne < 1 ms par tick, aucun tick à plus de 50 ms) et de la caméra à chaque tick (jamais plus
       de 25° d'un coup, regard qui varie) ;
    3. champ en longueur (25 × 7) coupé par une rigole, joueur au bord : champ détecté en entier,
       parcouru en allers-retours (2 couloirs, d'un bout à l'autre) **à la houe**, graines passées en
       main secondaire, il avance le long du couloir (au moins 4 blocs en 15 s), tout récolté et resemé ;
    4. rangée de 100 blés le long d'une rigole, rayon 50, filmable (`MOISSON_VIDEO=1`) : 100 récoltes,
       100 semis, tout ramassé en 1 min 57 de jeu, 0,18 ms par tick ;
    5. ligne droite, ancien mode (bande de 5 × 30) : jusqu'au bout puis arrêt, la rangée voisine intacte ;
    6. ligne droite, ancien mode avec retour automatique, sur un champ de 30 × 13 : aller, décalage,
       retour à côté, jusqu'au bord ;
    7. **rangée comme à la main** (F7, par défaut) : 4 rangées de 30 blés, une rigole au milieu ; chaque
       rangée cassée à l'aller et resemée au retour, la rigole sautée, tout à la houe, tout ramassé, terre
       intacte, en 64 s (13 à 18 s par rangée), aucune visée ratée, caméra douce (un seul tick à plus de 6°
       de changement de vitesse) ;
    8. **rangée avec des trous** (terre nue laissée par un arrêt précédent, devant et derrière le point de
       départ) : les trous semés avec la plante de la rangée, la partie derrière le départ finie avant de
       changer de rangée ;
    9. **rangée, inventaire presque plein** : plus rien ne rentre, il fait demi-tour, resème tout ce qu'il a
       cassé (confirmé par le serveur), puis s'arrête (INVENTAIRE) ; aucune case de terre nue ;
    10. **rangée avec des obstacles** : un champ 9 × 9 avec la source d'eau au milieu, un muret et un buisson
       de baies ; il en fait le tour, finit les 9 rangées (78 blés) et ne se pique pas ;
    11. **rangée, bonne graine** : les trous d'une rangée de carottes reçoivent des carottes, pas le blé de la
       rangée d'avant ; avec `replanter` coupé, rien n'est semé ;
    12. **shulker en plein champ** : 13 × 13 de terre labourée, shulker au fond du sac ; posée au bord, reprise,
       il revient finir le champ, et la houe est de retour dans la barre ;
    13. **sac plein, shulker posée** : il ne la casse pas, elle reste posée, le message dit où ;
    14. **outil presque cassé** : une hache à trois points de la casse n'est pas utilisée ;
    15. **quinze chutes dans la rigole** : il en ressort en 6 ticks, sans écraser une case (il retombe de 0,41
       bloc au plus, sous le demi-bloc à partir duquel la terre labourée peut casser) ;
    16. **très grand champ** (121 × 121, 14 641 blés), activé au centre : premier couloir rejoint au coin, à
       85 blocs, sans en sauter, 14 ms au pire sur un tick ;
    17. carottes, pommes de terre, betteraves, chacune resemée avec la sienne ;
    18. verrues du Nether, avec l'arrêt « tout est récolté » ;
    19. cacao sur 4 flancs d'un tronc, resemé avec la même orientation ;
    20. canne à sucre, cactus, bambou : base intacte, sans se piquer ;
    21. melon et citrouille avec une hache : tiges intactes, citrouille seule laissée ;
    22. baies sucrées cueillies (âge 3 → 1), buisson pas mûr laissé, sans se piquer ;
    23. poudre d'os ;
    24. barre rapide pleine, graines au fond de l'inventaire ;
    25. aucune graine : arrêt GRAINES ;
    26. terre retournée après la récolte : semis abandonné, aucune graine dépensée ;
    27. un « plugin » qui annule chaque récolte : 3 essais puis case laissée, sans arrêt ;
    28. un « plugin » qui refuse chaque semis : 3 essais, 3 graines dépensées, « semis refusé » au panneau ;
    29. rangement en shulker : récolte rangée, shulker reprise avec le blé dedans, aucune posée sur la
        terre ni oubliée dans le monde ;
    30. journal des sessions et état pour le widget ;
    31. un coup reçu pendant le rangement : arrêt DÉGÂTS, et le message donne la position de la shulker ;
    32. écran de réglages par `/ezfarming reglages` et par Mod Menu ;
    33. inventaire plein sans shulker : arrêt INVENTAIRE ;
    34. arrêts DÉGÂTS, MONSTRE, TÉLÉPORTATION ;
    35. `/ezfarming go` et `/ezfarming stop` sans la touche.

```bash
scripts/ingame.sh                              # toutes les versions, sans fenêtre (sway headless)
MOISSON_SCENARIOS=tiges,fruits scripts/ingame.sh 26.3   # seulement certains scénarios
MOISSON_SCENARIOS=ligne MOISSON_VIDEO=1 scripts/ingame.sh 26.3   # filmer la rangée de 100 (images dans build/ingame/26.3/)
# puis : ffmpeg -framerate 10 -pattern_type glob -i 'build/ingame/26.3/*_ligne-*.png' -pix_fmt yuv420p ligne.mp4
```

Dernière validation (22/12/2026, 1.2.1) : **les 35 scénarios passent sur 26.1.2 et sur 26.3**, en une passe
complète avec le code publié ; les allers-retours et la shulker en plein champ, les plus longs, joués trois
fois sur chaque version.
- La rangée comme à la main : 4 × 30 blés en 61 s, 0 visée ratée.
- La grande ferme : 212 récoltes, 212 semis confirmés par le serveur, en 3 min environ, 0 à 3 visées ratées.
- Le champ en longueur en allers-retours : 150 récoltes, 150 semis, en 1 min 55 à 2 min 45, 0 à 7 visées ratées.
- La caméra : jamais plus de 25° par tick ; il reste 5 à 15 ticks par champ où sa vitesse change de plus de 6°.
- Un champ de 121 × 121 : 0,8 à 1 ms par tick en moyenne, 14 ms au pire.
- La rangée de 100 : 100 récoltes, 100 semis, en 2 min 30 à 3 min 15.
- Le coût : 0,2 à 0,4 ms par tick en moyenne sur les champs ordinaires.
- Le rangement en plein champ : la shulker n'est jamais posée sur la terre labourée, donc il marche jusqu'au
  bord le plus proche, la pose où il voit vraiment le sol (le blé mûr le cache), puis revient où il en
  était. Une pose ratée est réessayée, trois fois au plus. Si le sac s'est rempli entre-temps, la shulker
  reste **posée** (elle ne peut pas disparaître) et l'arrêt dit où.

Les journaux et captures de chaque version vont dans `build/ingame/<mc>/`. Le serveur de test écoute
sur le port 25593 (`MOISSON_TEST_PORT` pour en changer).

## Attention

- **Politicraft l'interdit explicitement.** Rappel affiché par le serveur le 19/12/2026 : « Il est
  interdit d'automatiser quoi que ce soit, tout doit être farmé à la main. » Ne t'en sers pas là-bas.

- **Règlement du serveur** : beaucoup de serveurs interdisent les fermes automatiques et les macros, et
  un joueur qui récolte pendant des heures en traçant des lignes parfaites se remarque. Lis le règlement
  avant de l'utiliser ; tu risques un bannissement.
- **Pas encore essayé sur un vrai serveur** : les tests tournent contre un serveur vanilla. Les cultures
  personnalisées d'un plugin (métiers, plantes sur mesure) peuvent se comporter autrement. Si les
  semis ne prennent pas, le panneau le dit (« semis refusés par le serveur »).
- Un cactus qui retombe sur un autre cactus brûle (c'est vanilla) : une partie de cette récolte se perd.

## Fonctionnement technique

```
src/main/java/fr/piwi/moisson/
  logique/            sans Minecraft, testé par JUnit
    Chemin            plus court chemin à pied (Dijkstra multi-buts) sur un Terrain abstrait
    Planificateur     tâche à portée de bras (resemer > récolter > cueillir > poudre d'os), cases d'où on l'atteint
    Tache             une chose à faire : bloc à casser/semer/cliquer, ou objet à ramasser
    Regard            angles de caméra
    Visee             visée à accélération bornée (une main partagée), points au hasard sur la cible
    Souris            pas d'un « point » de souris à la sensibilité du joueur
    Rythme            délais en cloche, petites hésitations, jamais de pause
    RegardVivant      caméra vivante pendant l'attente
    Dechargement      machine à états du rangement en shulker
    Garde, Raison     arrêts de sécurité
  Session             l'adaptateur Minecraft : relit la zone toutes les 10 ticks, vise (rayon), casse, sème, marche
  Rangement           la shulker : emplacement sûr, pose, transfert, casse, ramassage
  Fichiers, Rapport   journal des sessions et état pour le widget (écrits hors du thread de rendu)
  reglages/           écran Cloth Config (Mod Menu, /ezfarming reglages)
  Cultures            familles, maturité, graine, support et face à cliquer pour resemer
  EZfarmingClient       touche, tick, panneau, commandes
  mixin/MinecraftMixin  coupe continueAttack pendant la ferme (sinon le jeu annule la casse d'un melon)
src/compat/mc<ver>/   les quelques appels qui changent entre 26.1.2 et 26.3
src/gametest/         le test en jeu (client + serveur dédié)
```

- **Casser** : `MultiPlayerGameMode.startDestroyBlock`, puis `continueDestroyBlock` à chaque tick pour
  un bloc qui ne part pas d'un coup, suivi du geste du bras. Ce sont les paquets d'un clic gauche.
- **Semer, cueillir** : `useItemOn` sur la face du support (dessus de la terre, flanc du tronc pour le
  cacao), comme un clic droit.
- **Amener une graine dans la barre** : un échange (`SWAP`) dans le menu de l'inventaire, comme la
  touche 1-9 sur une case.
- **Marcher** : les touches avancer, sauter et s'accroupir sont pressées par le mod, la caméra tournée
  vers la case suivante du chemin. Le terrain du chemin regarde les formes de collision : pieds et tête
  libres, un sol dessous entre 0,5 et 1 de haut, ni eau ni bloc qui pique.
- **Coût** : mesuré par `/ezfarming perf` et vérifié par le test en jeu (moins de 1 ms par tick en
  moyenne, recherche de chemin comprise).

<!-- vitrine:avis:debut -->
## Avertissement

Beaucoup de serveurs interdisent toute automatisation (Politicraft, par exemple) : lis le règlement avant de t'en servir ailleurs qu'en solo ou sur ton serveur.
<!-- vitrine:avis:fin -->

## Licence

CC0 1.0 (domaine public).

<!-- vitrine:famille:debut -->
---

<p align="center"><sub>
  <b>Mods Minecraft</b>, dans la même famille :<br>
  <a href="https://github.com/PIWI10/VeinMine">VeinMine</a>
</sub></p>
<!-- vitrine:famille:fin -->
