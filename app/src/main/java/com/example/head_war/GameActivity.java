package com.example.head_war;

import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.MotionEvent;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;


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
import com.google.ar.sceneform.collision.Sphere;
import com.google.ar.sceneform.math.Quaternion;
import com.google.ar.sceneform.math.Vector3;
import com.google.ar.sceneform.rendering.FixedWidthViewSizer;
import com.google.ar.sceneform.rendering.ModelRenderable;
import com.google.ar.sceneform.rendering.RenderableInstance;
import com.google.ar.sceneform.rendering.ViewRenderable;
import com.google.ar.sceneform.ux.ArFragment;

//pour la musique
import android.media.MediaPlayer;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public class GameActivity extends AppCompatActivity {

    private static final String TAG = "GameActivity";

    // Fichier présent dans app/src/main/assets/
    private static final String MODEL_ASSET = "tete.glb";
    private static final float MODEL_SCALE = 0.15f;
    private static final int MODEL_COUNT = 4;          // nombre de têtes
    private static final float MIN_RADIUS = 1f;        // distance min autour de l'utilisateur (m)
    private static final float MAX_RADIUS = 2f;        // distance max autour de l'utilisateur (m)
    private static final float PHONE_HEIGHT = 1.4f;    // hauteur estimée du téléphone au-dessus du sol (m)
    private static final float MIN_HEIGHT = 1f;        // hauteur min des têtes au-dessus du sol (m)
    private static final float MAX_HEIGHT = 2f;        // hauteur max des têtes au-dessus du sol (m)
    private static final float HEALTH_BAR_HEIGHT = 0.25f; // hauteur de la barre au-dessus du centre de la tête (m)
    private static final float HEALTH_BAR_WIDTH = 0.3f;   // largeur de la barre dans le monde AR (m)
    private static final float HIT_RADIUS = 0.25f;        // rayon de la hitbox d'une tête (m)
    private static final float HIT_CENTER_Y = 0.1f;       // centre de la hitbox, un peu plus haut pour couvrir le flottement (m)
    private static final int DAMAGE = 10;                 // points de vie perdus par tir (vie max = 100, dans health_bar.xml)

    private final Random random = new Random();

    private ArFragment arFragment;
    private ModelRenderable casqueRenderable;
    private final List<RenderableInstance> instancesToAnimate = new ArrayList<>();
    private boolean isModelPlaced = false;

    // Barre de vie de chaque tête, retrouvée via l'AnchorNode de la tête (= casqueNode.getParent())
    private final Map<Node, ProgressBar> healthBars = new HashMap<>();
    private final List<Node> healthBarNodes = new ArrayList<>();

    // Toutes les têtes (casqueNode) présentes dans la scène, pour savoir si un tir en touche une
    private final Set<Node> casqueNodes = new HashSet<>();

    // Viseur : crosshairg par défaut, crosshair quand il vise une tête
    private ImageView crosshair;
    private boolean isAimingAtHead = false;

    //lecteur de musique
    private MediaPlayer mediaPlayer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.game_activity);
        //chargement du fichier
        mediaPlayer = MediaPlayer.create(this, R.raw.music_game);
        //loop la musique si elle existe
        if(mediaPlayer != null){
            mediaPlayer.setLooping(true);
        }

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
                        return;
                    }
                    if (casqueRenderable == null) return;

                    Frame frame = arSceneView.getArFrame();
                    Session session = arSceneView.getSession();

                    if (frame != null && session != null
                            && frame.getCamera().getTrackingState() == TrackingState.TRACKING) {

                        Vector3 user = arSceneView.getScene().getCamera().getWorldPosition();
                        float floorY = user.y - PHONE_HEIGHT;

                        for (int i = 0; i < MODEL_COUNT; i++) {
                            // Position aléatoire autour de l'utilisateur
                            double angle = random.nextDouble() * 2 * Math.PI;
                            float distance = MIN_RADIUS + random.nextFloat() * (MAX_RADIUS - MIN_RADIUS);
                            float x = user.x + distance * (float) Math.cos(angle);
                            float z = user.z + distance * (float) Math.sin(angle);
                            float y = floorY + MIN_HEIGHT + random.nextFloat() * (MAX_HEIGHT - MIN_HEIGHT);

                            // Une ancre par tête, sans rotation = tête droite
                            Anchor anchor = session.createAnchor(Pose.makeTranslation(x, y, z));
                            AnchorNode anchorNode = new AnchorNode(anchor);
                            anchorNode.setParent(arSceneView.getScene());

                            Node casqueNode = new Node();
                            casqueNode.setParent(anchorNode);
                            casqueNode.setLocalScale(new Vector3(MODEL_SCALE, MODEL_SCALE, MODEL_SCALE));

                            // Tourner la tête vers l'utilisateur (horizontalement)
                            Vector3 direction = new Vector3(x - user.x, 0f, z - user.z);
                            casqueNode.setLookDirection(direction, Vector3.up());

                            RenderableInstance instance = casqueNode.setRenderable(casqueRenderable);
                            if (instance != null) {
                                disableShadows(instance);
                                instancesToAnimate.add(instance);
                            }

                            // Hitbox sphérique. Les valeurs sont en coordonnées locales, donc multipliées
                            // par l'échelle du nœud : on divise par MODEL_SCALE pour obtenir des mètres réels.
                            casqueNode.setCollisionShape(new Sphere(HIT_RADIUS / MODEL_SCALE,
                                    new Vector3(0f, HIT_CENTER_Y / MODEL_SCALE, 0f)));
                            casqueNodes.add(casqueNode);

                            addHealthBar(anchorNode);
                        }

                        isModelPlaced = true;
                        tryStartAnimations();
                    }
            });
        });
    }

    /** Tir : enlève DAMAGE points de vie à la tête visée. */
    private void tirer() {
        Node casqueNode = getTargetedCasqueNode();
        if (casqueNode == null) return;

        ProgressBar healthBar = healthBars.get(casqueNode.getParentNode());
        if (healthBar != null) {
            healthBar.setProgress(healthBar.getProgress() - DAMAGE); // ne descend jamais sous 0
        }

        // Exemple pour détruire la cible quand elle n'a plus de vie :
        // if (healthBar != null && healthBar.getProgress() == 0) {
        //     casqueNodes.remove(casqueNode);
        //     casqueNode.getParentNode().setParent(null); // retire l'ancre : tête + barre de vie
        // }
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
    //lance la musique quand ecran est actif
    @Override
    public void onResume(){
        super.onResume();
        if(mediaPlayer != null){
            //lit le volume enregistre dans Parametres
            SharedPreferences preferences =getSharedPreferences("audio",MODE_PRIVATE);
            int volumeEnregistre = preferences.getInt("volume_musique",100);
            //convertit val du curseur vers volume du mediaPlayer
            float volume = volumeEnregistre/100f;
            mediaPlayer.setVolume(volume,volume);

            mediaPlayer.start();
        }
    }
    // met pause quand l'ecran du jeu n'est plus au premier plan
    @Override
    public void onPause(){
        super.onPause();
        if(mediaPlayer != null && mediaPlayer.isPlaying()){
            mediaPlayer.pause();
        }
    }
    //release les ressources du lecteur quand Android detruit l'ecran du jeu
    @Override
    protected void onDestroy(){
        if(mediaPlayer != null){
            mediaPlayer.release();
            mediaPlayer = null;
        }
        super.onDestroy();
    }
}
