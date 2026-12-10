package com.example.head_war;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;

/**
 * Écran de pause, ouvert par GameActivity quand le téléphone est posé à plat.
 * Pendant qu'il est affiché, GameActivity est en arrière-plan (onPause) :
 * la musique et la scène AR sont donc en pause.
 */
public class PauseActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.pause_activity);
    }

    /** Bouton "Reprendre" : ferme la pause, on revient sur GameActivity (onResume). */
    public void reprendre(View view) {
        finish();
    }

    /** Bouton "Paramètres" : ouvre les réglages (le volume est relu au retour dans le jeu). */
    public void goToParametreActivity(View view) {
        startActivity(new Intent(this, ParametreActivity.class));
    }
}
