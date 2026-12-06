package com.example.head_war;

import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import com.google.ar.core.Anchor;
import com.google.ar.core.Frame;
import com.google.ar.core.Pose;
import com.google.ar.core.Session;
import com.google.ar.core.TrackingState;
import com.google.ar.sceneform.AnchorNode;
import com.google.ar.sceneform.Node;
import com.google.ar.sceneform.math.Vector3;
import com.google.ar.sceneform.rendering.ModelRenderable;
import com.google.ar.sceneform.rendering.RenderableInstance;
import com.google.ar.sceneform.ux.ArFragment;
//pour la musique
import android.media.MediaPlayer;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class GameActivity extends AppCompatActivity {

    private static final String TAG = "GameActivity";

    // Fichier présent dans app/src/main/assets/
    private static final String MODEL_ASSET = "tete.glb";
    private static final float MODEL_SCALE = 0.15f;
    private static final int MODEL_COUNT = 4;          // nombre de têtes
    private static final float MIN_RADIUS = 1f;        // distance min autour de l'utilisateur (m)
    private static final float MAX_RADIUS = 3f;        // distance max autour de l'utilisateur (m)
    private static final float PHONE_HEIGHT = 1.4f;    // hauteur estimée du téléphone au-dessus du sol (m)
    private static final float MIN_HEIGHT = 1f;        // hauteur min des têtes au-dessus du sol (m)
    private static final float MAX_HEIGHT = 2f;        // hauteur max des têtes au-dessus du sol (m)

    private final Random random = new Random();

    private ArFragment arFragment;
    private ModelRenderable casqueRenderable;
    private final List<RenderableInstance> instancesToAnimate = new ArrayList<>();
    private boolean isModelPlaced = false;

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

            arSceneView.getScene().addOnUpdateListener(frameTime -> {
                    if (isModelPlaced) {
                        tryStartAnimations(); // l'animation peut n'être prête qu'après quelques frames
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
                        }

                        isModelPlaced = true;
                        tryStartAnimations();
                    }
            });
        });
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
