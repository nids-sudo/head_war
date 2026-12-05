package com.example.head_war;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;

import com.google.ar.core.Anchor;
import com.google.ar.core.Frame;
import com.google.ar.core.Pose;
import com.google.ar.core.Session;
import com.google.ar.core.TrackingState;
import com.google.ar.sceneform.AnchorNode;
import com.google.ar.sceneform.math.Vector3;
import com.google.ar.sceneform.rendering.Color;
import com.google.ar.sceneform.rendering.MaterialFactory;
import com.google.ar.sceneform.rendering.ModelRenderable;
import com.google.ar.sceneform.rendering.ShapeFactory;
import com.google.ar.sceneform.ux.ArFragment;
//pour la musique
import android.media.MediaPlayer;
import android.content.SharedPreferences;

public class GameActivity extends AppCompatActivity {

    private ArFragment arFragment;
    private ModelRenderable sphereRenderable;
    private boolean isSpherePlaced = false;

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

        // 1. Générer la sphère 3D (rouge, 15 cm de rayon)
        MaterialFactory.makeOpaqueWithColor(this, new Color(android.graphics.Color.RED))
                .thenAccept(material ->
                        sphereRenderable = ShapeFactory.makeSphere(0.15f, Vector3.zero(), material));

        // 2. Dès que la vue AR est créée et qu'ARCore repère l'espace, créer une ancre devant la caméra
        arFragment.setOnViewCreatedListener(arSceneView ->
                arSceneView.getScene().addOnUpdateListener(frameTime -> {
                    if (isSpherePlaced || sphereRenderable == null) return;

                    Frame frame = arSceneView.getArFrame();
                    Session session = arSceneView.getSession();

                    if (frame != null && session != null
                            && frame.getCamera().getTrackingState() == TrackingState.TRACKING) {

                        // Position située à 0,5 mètre droit devant le téléphone (axe -Z)
                        Pose spherePose = frame.getCamera().getPose()
                                .compose(Pose.makeTranslation(0f, 0f, -0.5f));

                        // Création de l'ancre ARCore dans le monde réel
                        Anchor anchor = session.createAnchor(spherePose);

                        // Attachement de la sphère Sceneform sur l'ancre ARCore
                        AnchorNode anchorNode = new AnchorNode(anchor);
                        anchorNode.setParent(arSceneView.getScene());
                        anchorNode.setRenderable(sphereRenderable);

                        isSpherePlaced = true;
                    }
                })
        );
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
