package com.example.head_war;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.MotionEvent;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;


import com.google.android.filament.TransformManager;
import com.google.android.filament.gltfio.FilamentAsset;
import com.google.ar.core.Anchor;
import com.google.ar.core.Frame;
import com.google.ar.core.Pose;
import com.google.ar.core.Session;
import com.google.ar.core.TrackingState;
import com.google.ar.sceneform.AnchorNode;
import com.google.ar.sceneform.HitTestResult;
import com.google.ar.sceneform.Node;
import com.google.ar.sceneform.Scene;
import com.google.ar.sceneform.collision.Ray;
import com.google.ar.sceneform.collision.Box;
import com.google.ar.sceneform.math.Quaternion;
import com.google.ar.sceneform.math.Vector3;
import com.google.ar.sceneform.rendering.FixedWidthViewSizer;
import com.google.ar.sceneform.rendering.ModelRenderable;
import com.google.ar.sceneform.rendering.RenderableInstance;
import com.google.ar.sceneform.rendering.ViewRenderable;
import com.google.ar.sceneform.ux.ArFragment;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import android.media.SoundPool;

public class GameActivity extends AppCompatActivity implements SensorEventListener {

    private static final String TAG = "GameActivity";

    // Fichier présent dans app/src/main/assets/
    private static final String MODEL_ASSET = "tete.glb";
    // Visage par défaut (app/src/main/assets/) quand aucune photo n'a été validée
    private static final String DEFAULT_FACE_ASSET = "alien.jpg";
    private static final float MODEL_SCALE = 0.15f;
    private static final int MODEL_COUNT = 5;          // nombre de têtes
    private static final float MIN_RADIUS = 2.5f;        // distance min autour de l'utilisateur (m)
    private static final float MAX_RADIUS = 3.5f;        // distance max autour de l'utilisateur (m)
    private static final float PHONE_HEIGHT = 1.4f;    // hauteur estimée du téléphone au-dessus du sol (m)
    private static final float MIN_HEIGHT = 1f;        // hauteur min des têtes au-dessus du sol (m)
    private static final float MAX_HEIGHT = 2f;        // hauteur max des têtes au-dessus du sol (m)
    private static final float HEALTH_BAR_HEIGHT = 0.25f; // hauteur de la barre au-dessus du centre de la tête (m)
    private static final float HEALTH_BAR_WIDTH = 0.3f;   // largeur de la barre dans le monde AR (m)
    // Hitbox = boîte englobante exacte du modèle tete.glb (valeurs lues dans le fichier, en unités du modèle)
    private static final Vector3 HITBOX_SIZE = new Vector3(1.805f, 2.1f, 1.113f);
    private static final Vector3 HITBOX_CENTER = new Vector3(-0.0025f, -0.0050f, -0.0052f);
    private static final int DAMAGE = 10;                 // points de vie perdus par tir (vie max = 100, dans health_bar.xml)
    private static final float ORBIT_SPEED = 22.5f;       // vitesse de rotation autour du joueur (degrés/s, 22.5 = 1 tour en 16 s)
    // Visière noire de tete.glb, mesurée dans le modèle (unités du modèle, avant MODEL_SCALE) :
    // creux de 1.23 x 1.05, centré en y = -0.325, fond incliné d'environ 10° (le bas est plus en retrait)
    private static final float FACE_WIDTH = 1.23f;
    private static final Vector3 FACE_CENTER = new Vector3(-0.003f, -0.325f, 0.205f);
    private static final float FACE_TILT = 10f;              // inclinaison du visage autour de l'axe X (degrés)
    private static final String MODEL_MESH_NAME = "geometry_0"; // nœud animé dans tete.glb

    // (9.3 = moins d'environ 18° d'inclinaison, écran vers le haut ou vers le bas)
    private static final float FLAT_THRESHOLD = 9.3f;
    // Le téléphone doit rester à plat pendant 2 s avant de mettre en pause (évite les fausses détections)
    private static final long FLAT_DURATION_NS = 2_000_000_000L;

    private final Random random = new Random();

    private ArFragment arFragment;
    private ModelRenderable casqueRenderable;
    private final List<RenderableInstance> instancesToAnimate = new ArrayList<>();
    private boolean isModelPlaced = false;

    // Pivot invisible placé sur le joueur : toutes les têtes y sont attachées et tournent avec lui
    private Node pivotNode;
    private float orbitAngle = 0f;

    // Barre de vie de chaque tête, retrouvée via le nœud parent de la tête (= casqueNode.getParentNode())
    private final Map<Node, ProgressBar> healthBars = new HashMap<>();
    private final List<Node> healthBarNodes = new ArrayList<>();

    // Toutes les têtes (casqueNode) présentes dans la scène, pour savoir si un tir en touche une
    private final Set<Node> casqueNodes = new HashSet<>();

    // Visage de chaque tête -> instance du modèle dont il doit suivre l'animation
    private final Map<Node, RenderableInstance> faceNodes = new HashMap<>();
    private final float[] meshTransform = new float[16];

    // Viseur : crosshairg par défaut, crosshair quand il vise une tête
    private ImageView crosshair;
    private boolean isAimingAtHead = false;

    // Accéléromètre : met le jeu en pause quand le téléphone est posé à plat
    private SensorManager sensorManager;
    private Sensor accelerometer;
    // false tant que le téléphone n'a pas été relevé : évite de remettre en pause dès le retour en jeu
    private boolean pauseArmed = false;
    // Moment où le téléphone a été posé à plat, 0 s'il ne l'est pas
    private long flatSince = 0;
    //Gestion des SFX
    private SoundPool soundPool;
    private int sonTir;
    private boolean sonPret = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.game_activity);
        //jusqu'a 5 sons simultanés
        soundPool = new SoundPool.Builder().setMaxStreams(5).build();
        //Verification si le sfx est chargé
        soundPool.setOnLoadCompleteListener((pool,id,status)->{
            if(id == sonTir && status ==0){
                sonPret = true;
            }
        });
        sonTir  = soundPool.load(this,R.raw.shoot_sfx,1);
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);

        crosshair = findViewById(R.id.crosshair);
        crosshair.setImageResource(R.drawable.crosshairg);

        arFragment = (ArFragment) getSupportFragmentManager().findFragmentById(R.id.arFragment);
        if (arFragment == null) return;

        // 1. Charger le modèle .glb depuis app/src/main/assets/
        ModelRenderable.builder()
                .setSource(this, Uri.parse(MODEL_ASSET))
                .setIsFilamentGltf(true)
                .build()
                .thenAccept(renderable -> {
                    // Pas d'ombres
                    renderable.setShadowCaster(false);
                    renderable.setShadowReceiver(false);
                    casqueRenderable = renderable;
                })
                .exceptionally(throwable -> {
                    Toast.makeText(this, "Erreur chargement 3D : " + throwable.getMessage(), Toast.LENGTH_LONG).show();
                    return null;
                });

        // 2. Placer les têtes autour de l'utilisateur dès que le tracking est prêt
        arFragment.setOnViewCreatedListener(arSceneView -> {
            // Désactive l'animation de la main qui bouge
            arFragment.getInstructionsController().setEnabled(false);

            // Les plans détectés (sol, tables) n'affichent plus d'ombres
            arSceneView.getPlaneRenderer().setShadowReceiver(false);

            // Un tir à chaque appui sur l'écran
            arSceneView.getScene().addOnPeekTouchListener((hitTestResult, motionEvent) -> {
                if (motionEvent.getAction() == MotionEvent.ACTION_DOWN) {
                    tirer();
                }
            });

            arSceneView.getScene().addOnUpdateListener(frameTime -> {
                    if (isModelPlaced) {
                        tryStartAnimations(); // l'animation peut n'être prête qu'après quelques frames
                        faceHealthBarsToCamera(arSceneView.getScene().getCamera().getWorldPosition());
                        updateCrosshair();
                        followModelAnimation();

                        // Fait tourner le pivot (et donc toutes les têtes) autour de l'axe vertical
                        // dt limité : après une pause, la première frame ne doit pas faire "sauter" les têtes
                        float dt = Math.min(frameTime.getDeltaSeconds(), 0.1f);
                        orbitAngle = (orbitAngle + ORBIT_SPEED * dt) % 360f;
                        pivotNode.setLocalRotation(Quaternion.axisAngle(Vector3.up(), orbitAngle));
                        return;
                    }
                    if (casqueRenderable == null) return;

                    Frame frame = arSceneView.getArFrame();
                    Session session = arSceneView.getSession();

                    if (frame != null && session != null
                            && frame.getCamera().getTrackingState() == TrackingState.TRACKING) {

                        Vector3 user = arSceneView.getScene().getCamera().getWorldPosition();
                        float floorY = user.y - PHONE_HEIGHT;

                        // 1. Ancre à la position de départ du joueur (sans rotation = axe Y vertical)
                        Anchor anchor = session.createAnchor(Pose.makeTranslation(user.x, user.y, user.z));
                        AnchorNode anchorNode = new AnchorNode(anchor);
                        anchorNode.setParent(arSceneView.getScene());

                        // 2. Pivot central invisible
                        pivotNode = new Node();
                        pivotNode.setParent(anchorNode);

                        // Charge tous les visages détourés et mélange leur ordre
                        List<Bitmap> faceBitmaps = loadFaceBitmaps();
                        Collections.shuffle(faceBitmaps, random);

                        for (int i = 0; i < MODEL_COUNT; i++) {
                            // Position aléatoire autour de l'utilisateur
                            double angle = random.nextDouble() * 2 * Math.PI;
                            float distance = MIN_RADIUS + random.nextFloat() * (MAX_RADIUS - MIN_RADIUS);
                            float x = user.x + distance * (float) Math.cos(angle);
                            float z = user.z + distance * (float) Math.sin(angle);
                            float y = floorY + MIN_HEIGHT + random.nextFloat() * (MAX_HEIGHT - MIN_HEIGHT);

                            // 3. Nœud de la tête attaché au pivot (regroupe la tête et sa barre de vie)
                            Node headNode = new Node();
                            headNode.setParent(pivotNode);
                            headNode.setLocalPosition(new Vector3(x - user.x, y - user.y, z - user.z));

                            Node casqueNode = new Node();
                            casqueNode.setParent(headNode);
                            casqueNode.setLocalScale(new Vector3(MODEL_SCALE, MODEL_SCALE, MODEL_SCALE));

                            // Tourner la tête vers l'utilisateur (horizontalement)
                            Vector3 direction = new Vector3(x - user.x, 0f, z - user.z);
                            casqueNode.setLookDirection(direction, Vector3.up());

                            RenderableInstance instance = casqueNode.setRenderable(casqueRenderable);
                            if (instance != null) {
                                disableShadows(instance);
                                instancesToAnimate.add(instance);
                            }

                            // Hitbox de la taille exacte du casque (en coordonnées du modèle :
                            // l'échelle MODEL_SCALE du nœud lui est appliquée automatiquement)
                            casqueNode.setCollisionShape(new Box(HITBOX_SIZE, HITBOX_CENTER));
                            casqueNodes.add(casqueNode);

                            // Attribue un visage à chaque casque (boucle sur la liste s'il y a moins de photos que de têtes)
                            if (!faceBitmaps.isEmpty()) {
                                addFaceToCasque(casqueNode, instance, faceBitmaps.get(i % faceBitmaps.size()));
                            }

                            addHealthBar(headNode);
                        }

                        isModelPlaced = true;
                        tryStartAnimations();
                    }
            });
        });
    }

    /** Tir : enlève DAMAGE points de vie à la tête visée. */
    private void tirer() {
        //Joue le sfx
        if(sonPret){
            soundPool.play(sonTir,1f,1f,1,0,1f);
        }
        Node casqueNode = getTargetedCasqueNode();
        if (casqueNode == null) return;

        Node headNode = casqueNode.getParentNode();
        ProgressBar healthBar = healthBars.get(headNode);
        if (healthBar == null) return;

        healthBar.setProgress(healthBar.getProgress() - DAMAGE); // ne descend jamais sous 0

        // Plus de vie : on détruit la cible (tête + barre de vie)
        if (healthBar.getProgress() == 0) {
            casqueNodes.remove(casqueNode);
            healthBars.remove(headNode);
            healthBarNodes.removeIf(barNode -> barNode.getParentNode() == headNode);
            faceNodes.keySet().removeIf(faceNode -> faceNode.getParentNode() == casqueNode);
            headNode.setParent(null);
            if(casqueNodes.isEmpty()){
                new AlertDialog.Builder(this)
                        .setTitle("VICTOIRE !")
                        .setMessage("Tu as éliminé toutes les têtes")
                        .setPositiveButton("Retour au menu",((dialog, which) -> finish()))
                        .setCancelable(false)
                        .show();
            }
        }
    }

    /** Change l'image du viseur selon qu'il vise une tête ou non (appelé à chaque frame). */
    private void updateCrosshair() {
        boolean aiming = getTargetedCasqueNode() != null;
        if (aiming != isAimingAtHead) { // ne change l'image que si l'état change
            isAimingAtHead = aiming;
            crosshair.setImageResource(aiming ? R.drawable.crosshair : R.drawable.crosshairg);
        }
    }

    /** Lance un rayon depuis le viseur (centre de l'écran) et renvoie la tête touchée, ou null. */
    private Node getTargetedCasqueNode() {
        Scene scene = arFragment.getArSceneView().getScene();

        // Coordonnées exactes du centre de l'écran (position du viseur)
        float centerX = arFragment.getArSceneView().getWidth() / 2f;
        float centerY = arFragment.getArSceneView().getHeight() / 2f;

        // Projette un rayon 3D depuis la caméra à travers le centre de l'écran
        Ray ray = scene.getCamera().screenPointToRay(centerX, centerY);

        // Objet 3D le plus proche touché par le rayon
        HitTestResult result = scene.hitTest(ray, false);
        return findCasqueNode(result.getNode());
    }

    /** Remonte depuis le nœud touché jusqu'à trouver la tête (casqueNode) à laquelle il appartient. */
    private Node findCasqueNode(Node hitNode) {
        Node node = hitNode;
        while (node != null) {
            if (casqueNodes.contains(node)) return node;
            node = node.getParentNode();
        }
        return null;
    }

    /** Charge tous les PNG détourés depuis files/faces/, ou une image par défaut si aucun n'a été choisi. */
    private List<Bitmap> loadFaceBitmaps() {
        List<Bitmap> bitmaps = new ArrayList<>();
        File facesDir = new File(getFilesDir(), "faces");
        File[] files = facesDir.listFiles();

        if (files != null) {
            for (File file : files) {
                Bitmap bmp = BitmapFactory.decodeFile(file.getAbsolutePath());
                if (bmp != null) bitmaps.add(bmp);
            }
        }

        // Image par défaut (assets/alien.jpg) si le joueur lance la partie sans avoir validé de photo
        if (bitmaps.isEmpty()) {
            try (InputStream in = getAssets().open(DEFAULT_FACE_ASSET)) {
                bitmaps.add(PhotoActivity.decouperVisiere(BitmapFactory.decodeStream(in)));
            } catch (IOException e) {
                Log.e(TAG, "Impossible de charger " + DEFAULT_FACE_ASSET, e);
            }
        }
        return bitmaps;
    }

    /**
     * Fait suivre à chaque visage l'animation Blender du casque : on lit, dans Filament, le déplacement
     * actuel du nœud animé du modèle et on l'applique au visage.
     */
    private void followModelAnimation() {
        for (Map.Entry<Node, RenderableInstance> entry : faceNodes.entrySet()) {
            FilamentAsset asset = entry.getValue().getFilamentAsset();
            if (asset == null) continue;

            int meshEntity = asset.getFirstEntityByName(MODEL_MESH_NAME);
            if (meshEntity == 0) continue;

            TransformManager tm = asset.getEngine().getTransformManager();
            tm.getTransform(tm.getInstance(meshEntity), meshTransform);

            // meshTransform[12..14] = translation actuelle du mesh due à l'animation
            entry.getKey().setLocalPosition(new Vector3(
                    FACE_CENTER.x + meshTransform[12],
                    FACE_CENTER.y + meshTransform[13],
                    FACE_CENTER.z + meshTransform[14]));
        }
    }

    /**
     * Colle le visage détouré dans la visière de casqueNode.
     * Attaché à casqueNode pour hériter de son orientation et de son échelle MODEL_SCALE.
     */
    private void addFaceToCasque(Node casqueNode, RenderableInstance instance, Bitmap faceBitmap) { //AI
        if (faceBitmap == null) return;

        ViewRenderable.builder()
                .setView(this, R.layout.view_face)
                .setSizer(new FixedWidthViewSizer(FACE_WIDTH))
                // Le centre de l'image est placé sur le centre de la visière
                .setVerticalAlignment(ViewRenderable.VerticalAlignment.CENTER)
                .setHorizontalAlignment(ViewRenderable.HorizontalAlignment.CENTER)
                .build()
                .thenAccept(viewRenderable -> {
                    viewRenderable.setShadowCaster(false);
                    viewRenderable.setShadowReceiver(false);
                    viewRenderable.setCollisionShape(null); // Ne perturbe pas la Box hitbox

                    ImageView faceView = (ImageView) viewRenderable.getView();
                    faceView.setImageBitmap(faceBitmap);

                    Node faceNode = new Node();
                    faceNode.setParent(casqueNode);
                    faceNode.setLocalPosition(FACE_CENTER);
                    faceNode.setLocalRotation(Quaternion.axisAngle(Vector3.right(), FACE_TILT));
                    faceNode.setRenderable(viewRenderable);

                    if (instance != null) faceNodes.put(faceNode, instance);
                })
                .exceptionally(throwable -> {
                    Log.e(TAG, "Erreur création visage", throwable);
                    return null;
                });
    }

    /**
     * Crée une barre de vie (layout health_bar.xml) au-dessus d'une tête.
     * Elle est attachée à l'AnchorNode (non réduit) et pas à casqueNode : sinon l'échelle 0.15
     * de la tête réduirait aussi la barre et sa position.
     */
    private void addHealthBar(Node parent) {
        ViewRenderable.builder()
                .setView(this, R.layout.health_bar)
                .setSizer(new FixedWidthViewSizer(HEALTH_BAR_WIDTH))
                .build()
                .thenAccept(viewRenderable -> {
                    // Pas d'ombres ni de hitbox sur la barre de vie
                    viewRenderable.setShadowCaster(false);
                    viewRenderable.setShadowReceiver(false);
                    viewRenderable.setCollisionShape(null);

                    // La racine de health_bar.xml est directement la ProgressBar
                    ProgressBar healthBar = (ProgressBar) viewRenderable.getView();

                    Node healthBarNode = new Node();
                    healthBarNode.setParent(parent);
                    healthBarNode.setLocalPosition(new Vector3(0f, HEALTH_BAR_HEIGHT, 0f));
                    healthBarNode.setRenderable(viewRenderable);

                    healthBars.put(parent, healthBar);
                    healthBarNodes.add(healthBarNode);
                })
                .exceptionally(throwable -> {
                    Log.e(TAG, "Erreur création barre de vie", throwable);
                    return null;
                });
    }

    /** Oriente chaque barre de vie vers la caméra (évite l'effet miroir sur les ViewRenderable). */
    private void faceHealthBarsToCamera(Vector3 cameraPos) {
        for (Node healthBarNode : healthBarNodes) {
            Vector3 direction = Vector3.subtract(healthBarNode.getWorldPosition(), cameraPos);
            healthBarNode.setWorldRotation(Quaternion.lookRotation(direction, Vector3.up()));
        }
    }

    private void disableShadows(RenderableInstance instance) {
        instance.setShadowCaster(false);
        instance.setShadowReceiver(false);
    }

    private void tryStartAnimations() {
        for (int i = instancesToAnimate.size() - 1; i >= 0; i--) {
            RenderableInstance instance = instancesToAnimate.get(i);
            if (instance.getAnimationCount() > 0) {
                // Le modèle est maintenant complètement chargé : on réapplique "pas d'ombre"
                disableShadows(instance);
                instance.animate(true).start();
                instancesToAnimate.remove(i);
                Log.d(TAG, "Animation démarrée");
            }
        }
    }
    // Lance (ou reprend) la musique via MusicService quand l'écran du jeu est actif
    @Override
    public void onResume(){
        super.onResume();
        startService(new Intent(this, MusicService.class).setAction(MusicService.ACTION_PLAY));

        // Écoute l'accéléromètre seulement quand le jeu est visible (économise la batterie)
        pauseArmed = false;
        flatSince = 0;
        if (accelerometer != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
        }
    }
    // Met la musique en pause quand l'écran du jeu n'est plus au premier plan
    @Override
    public void onPause(){
        super.onPause();
        startService(new Intent(this, MusicService.class).setAction(MusicService.ACTION_PAUSE));
        sensorManager.unregisterListener(this);
    }

    /** Appelé à chaque nouvelle mesure de l'accéléromètre (values[2] = axe Z, perpendiculaire à l'écran). */
    @Override
    public void onSensorChanged(SensorEvent event) {
        boolean aPlat = Math.abs(event.values[2]) > FLAT_THRESHOLD;

        if (!aPlat) {
            pauseArmed = true; // le téléphone est relevé : la prochaine mise à plat mettra en pause
            flatSince = 0;     // on remet le chrono à zéro
        } else if (pauseArmed) {
            if (flatSince == 0) {
                flatSince = event.timestamp; // début de la mise à plat
            } else if (event.timestamp - flatSince >= FLAT_DURATION_NS) {
                // À plat sans interruption depuis 2 s : pause
                pauseArmed = false;
                flatSince = 0;
                startActivity(new Intent(this, PauseActivity.class));
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // Rien à faire
    }
    // Arrête le service (et libère le lecteur) quand la partie est fermée
    @Override
    protected void onDestroy(){
        //libère le sfx
        if(soundPool != null){
            soundPool.release();
            soundPool = null;
        }
        stopService(new Intent(this, MusicService.class));
        super.onDestroy();
    }
}
