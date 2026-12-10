package com.example.head_war;

import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.MediaPlayer;
import android.os.IBinder;

/**
 * Service en arrière-plan qui joue la musique du jeu.
 * GameActivity lui envoie ACTION_PLAY (écran visible) ou ACTION_PAUSE (écran caché),
 * puis l'arrête avec stopService() quand la partie est fermée.
 */
public class MusicService extends Service {

    public static final String ACTION_PLAY = "com.example.head_war.action.PLAY";
    public static final String ACTION_PAUSE = "com.example.head_war.action.PAUSE";

    private MediaPlayer mediaPlayer;

    @Override
    public void onCreate() {
        super.onCreate();
        // Chargement du fichier res/raw/music_game, joué en boucle
        mediaPlayer = MediaPlayer.create(this, R.raw.music_game);
        if (mediaPlayer != null) {
            mediaPlayer.setLooping(true);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (mediaPlayer == null || intent == null) return START_NOT_STICKY;

        if (ACTION_PAUSE.equals(intent.getAction())) {
            if (mediaPlayer.isPlaying()) mediaPlayer.pause();
        } else {
            // Lit le volume enregistré dans Paramètres (curseur 0..100 -> volume 0..1)
            SharedPreferences preferences = getSharedPreferences("audio", MODE_PRIVATE);
            float volume = preferences.getInt("volume_musique", 100) / 100f;
            mediaPlayer.setVolume(volume, volume);
            mediaPlayer.start(); // reprend là où la musique s'était arrêtée
        }
        // Si Android tue le service, inutile de le relancer : GameActivity le redémarrera
        return START_NOT_STICKY;
    }

    // Libère le lecteur quand le service est arrêté
    @Override
    public void onDestroy() {
        if (mediaPlayer != null) {
            mediaPlayer.release();
            mediaPlayer = null;
        }
        super.onDestroy();
    }

    // Service "démarré" uniquement, pas de liaison (bind)
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
