package com.example.head_war;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.SeekBar;

import androidx.appcompat.app.AppCompatActivity;

public class ParametreActivity extends AppCompatActivity {


    private SeekBar cursorVolume;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.parametre_activity);
        //On reference la barre de progression
        cursorVolume = findViewById(R.id.volumeMusique);

        //restaurre le dernier volume choisi par defaut volume = 100
        SharedPreferences preferences = getSharedPreferences("audio",MODE_PRIVATE);
        int volumeEnregistre = preferences.getInt("volume_musique",100);
        cursorVolume.setProgress(volumeEnregistre);

    }
    @Override
    protected void onPause(){
        super.onPause();
        //Memorise la pos du curseur quand l'ecran passe en arriere plan
        int volumeChoisi = cursorVolume.getProgress();
        SharedPreferences preferences = getSharedPreferences("audio",MODE_PRIVATE);
        preferences.edit().putInt("volume_musique",volumeChoisi).apply();
    }
}
