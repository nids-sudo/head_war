# HEAD WAR

Projet de Mobile Computing : jeu Android en réalité augmentée.

## Auteurs

| Nom | Adresse e-mail |
|---|---|
| OUARDANI Nidhal | nidhal.ouardani@etu.cyu.fr |
| BOUGHATF Bilal | bilal.boughatf@etu.cyu.fr |

---

## 1. Description de l'application

**HEAD WAR** est un jeu de tir en réalité augmentée (ARCore + Sceneform).

1. Le joueur choisit des photos dans sa galerie, ou prend un selfie. Chaque photo est découpée à la forme de la visière d'un casque 3D.
2. Il lance la partie. Des casques 3D animés, avec les visages choisis, apparaissent autour de lui.
3. Les casques tournent lentement autour du joueur. Il vise avec le viseur au centre de l'écran et touche l'écran pour tirer.
4. Chaque tir réussi enlève 10 points de vie (barre de vie au-dessus de chaque casque). À 0 point de vie, le casque est détruit.
5. Poser le téléphone à plat met le jeu en pause.

Une musique de fond est jouée pendant la partie, avec un volume réglable dans les paramètres.

Pour le bon fonctionnement d'AR Core il est préférable de jouer au jeu dans un environnement plat et sans obstacles pour faciliter la détection de l'entourage et la sécurité de l'utilisateur.

## 2. Activités

| Activité | Layout | Rôle |
|---|---|---|
| `MainActivity` | `activity_main.xml` | Menu principal, avec la caméra arrière en fond d'écran (CameraX). Boutons Jouer, Photos et Paramètres. |
| `GameActivity` | `game_activity.xml` | Le jeu en réalité augmentée : placement des casques, animation, rotation autour du joueur, tir par lancer de rayon (raycast), barres de vie, visages. |
| `PauseActivity` | `pause_activity.xml` | Écran de pause, ouvert quand le téléphone est posé à plat. Boutons Reprendre et Paramètres. |
| `PhotoActivity` | `photo_activity.xml` | Galerie du téléphone (de la plus récente à la plus ancienne), avec sélection de plusieurs photos. Le bouton Valider découpe les photos choisies en visages. |
| `SelfieActivity` | `selfie_activity.xml` | Prise d'un selfie avec la caméra frontale (CameraX), enregistré dans la galerie (`Pictures/HeadWar`). |
| `ParametreActivity` | `parametre_activity.xml` | Réglage du volume de la musique (SeekBar), enregistré dans les `SharedPreferences`. |

Navigation :

```
MainActivity ──► GameActivity ──(téléphone à plat)──► PauseActivity ──► ParametreActivity
     │
     ├──► PhotoActivity ──► SelfieActivity
     └──► ParametreActivity
```

## 3. Intents

Tous les intents sont **explicites** : ils ciblent directement une classe de l'application.

| Émetteur | Intent | Cible |
|---|---|---|
| `MainActivity` | `startActivity` | `GameActivity`, `PhotoActivity`, `ParametreActivity` |
| `PhotoActivity` | `startActivity` | `SelfieActivity` |
| `GameActivity` | `startActivity` (déclenché par l'accéléromètre) | `PauseActivity` |
| `PauseActivity` | `startActivity` | `ParametreActivity` |
| `PauseActivity` | `finish()` (bouton Reprendre) | retour à `GameActivity` |
| `GameActivity` | `startService` avec l'action `ACTION_PLAY` ou `ACTION_PAUSE` | `MusicService` |
| `GameActivity` | `stopService` | `MusicService` |

## 4. Service et threads en arrière-plan

### `MusicService` (service en arrière-plan)
Il est déclaré dans `AndroidManifest.xml` et joue `res/raw/music_game.wav` en boucle avec un `MediaPlayer`.
- `ACTION_PLAY` : relit le volume enregistré dans les paramètres, puis lance ou reprend la musique.
- `ACTION_PAUSE` : met la musique en pause, sans revenir au début.
- `stopService()` : libère le `MediaPlayer` dans `onDestroy()`.
- Il renvoie `START_NOT_STICKY` : si Android le tue, c'est `GameActivity` qui le relance.

### Threads
- **`PhotoActivity.valider()`** : un `Thread` en arrière-plan découpe les photos choisies et enregistre les PNG dans `files/faces/`, sans bloquer l'interface. À la fin, il revient au menu avec `runOnUiThread(this::finish)`.
- **Sceneform** : le modèle 3D (`ModelRenderable`) et les vues 3D (`ViewRenderable`) sont chargés de façon asynchrone (`CompletableFuture`).
- **CameraX** : la caméra est initialisée de façon asynchrone (`ListenableFuture`), et la photo du selfie est enregistrée par un callback.

## 5. Capteurs utilisés

| Capteur | Utilisation |
|---|---|
| **Accéléromètre** (`SensorManager`, `TYPE_ACCELEROMETER`) | Dans `GameActivity` : quand l'axe Z mesure plus de 9,3 m/s² (téléphone à plat, écran vers le haut ou vers le bas), le jeu ouvre `PauseActivity`. Il faut relever le téléphone avant qu'une nouvelle pause puisse se déclencher. Le listener est enregistré dans `onResume` et retiré dans `onPause`. |
| **Caméra arrière** | Fond d'écran du menu (CameraX) et image de la réalité augmentée (ARCore). |
| **Caméra frontale** | Selfie (CameraX). |
| **Capteurs de mouvement (IMU)** | ARCore les utilise, avec la caméra, pour suivre la position du téléphone dans la pièce. |

## 6. Gestion du cycle de vie

| Activité | Gestion |
|---|---|
| `GameActivity` | `onResume` : relance la musique et écoute l'accéléromètre. `onPause` : met la musique en pause et arrête l'écoute du capteur. `onDestroy` : arrête `MusicService`. `ArFragment` met en pause et reprend lui-même la session ARCore. L'activité est bloquée en portrait : une rotation la recréerait et effacerait la partie. |
| `PhotoActivity` | La sélection est sauvegardée dans `onSaveInstanceState`, puis restaurée dans `onCreate` (rotation, activité tuée par le système). La galerie est rechargée dans `onResume`, par exemple au retour d'un selfie. |
| `ParametreActivity` | Le volume est enregistré dans `onPause`. |
| `MainActivity`, `SelfieActivity` | CameraX est lié au cycle de vie (`bindToLifecycle`) : la caméra s'arrête et redémarre automatiquement. |

## 7. Données enregistrées

| Donnée | Stockage |
|---|---|
| Volume de la musique | `SharedPreferences` `"audio"`, clé `volume_musique` |
| Photos choisies (URI) | `SharedPreferences` `"photo"`, clé `photos_choisies` |
| Visages découpés | `files/faces/face_N.png` (stockage interne) |
| Selfies | Galerie, dossier `Pictures/HeadWar` (`MediaStore`) |

## 8. Permissions

- `CAMERA` : menu, réalité augmentée et selfie.
- `READ_MEDIA_IMAGES` et `READ_MEDIA_VISUAL_USER_SELECTED` (Android 13+), ou `READ_EXTERNAL_STORAGE` (Android 12 et avant) : lecture de la galerie.
- `android.hardware.camera.ar` (obligatoire) : l'appareil doit être compatible ARCore.

## 9. Structure du projet

```
app/src/main/
├── AndroidManifest.xml
├── assets/tete.glb                  # Modèle 3D animé du casque
├── java/com/example/head_war/
│   ├── MainActivity.java
│   ├── GameActivity.java
│   ├── PauseActivity.java
│   ├── PhotoActivity.java
│   ├── SelfieActivity.java
│   ├── ParametreActivity.java
│   └── MusicService.java
└── res/
    ├── layout/                      # Un layout par activité + health_bar.xml et view_face.xml (vues 3D)
    ├── drawable/                    # crosshair.webp, crosshairg.png (viseurs)
    └── raw/music_game.wav           # Musique du jeu
```

## 10. Bibliothèques

- **ARCore** `com.google.ar:core` 1.57.0
- **Sceneform** (version maintenue) `com.gorisse.thomas.sceneform:ux` 1.24.0
- **CameraX** `androidx.camera:*` 1.7.0
- AndroidX AppCompat, ConstraintLayout, Material Components

Configuration : `minSdk` 30, `targetSdk` 37, Java 11.

## 11. Code réutilisé et références

Moins de 50 % du code provient de sources externes. Les parties inspirées ou adaptées viennent de :

- ARCore, placement d'ancres : https://developers.google.com/ar/develop/java/quickstart
- Sceneform (version maintenue), `ArFragment`, `ModelRenderable`, `ViewRenderable` et animations : https://github.com/SceneView/sceneform-android
- CameraX, aperçu et prise de photo : https://developer.android.com/media/camera/camerax
- Capteurs de mouvement (`SensorManager`) : https://developer.android.com/develop/sensors-and-location/sensors/sensors_motion
- Services : https://developer.android.com/develop/background-work/services
- MediaStore, lecture de la galerie : https://developer.android.com/training/data-storage/shared/media
- Généré par IA : Découpe et collage des photos sur le modèle 3d
- Généré par IA : origine du modèle `tete.glb` et de la musique `music_game.wav`_

## 12. Lancer le projet

1. Télécharger le fichier head_war.apk
2. Lancer l'installation en passant la vérification de Google Play Protect.
3. Lancer l'application lorsqu'elle est installée.
4. Pour le bon fonctionnement d'AR Core il est préférable de jouer au jeu dans un environnement plat et sans obstacles pour faciliter la détection de l'entourage et la sécurité de l'utilisateur.
