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

public class GameActivity extends AppCompatActivity {

    private ArFragment arFragment;
    private ModelRenderable sphereRenderable;
    private boolean isSpherePlaced = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.game_activity);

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
}
