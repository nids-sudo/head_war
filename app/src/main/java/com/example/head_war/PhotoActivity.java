package com.example.head_war;

import android.Manifest;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Size;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.os.BundleCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class PhotoActivity extends AppCompatActivity {

    // Taille du visage découpé = proportions de la visière noire de tete.glb (1.23 x 1.05 unités)
    private static final int FACE_W = 480; //AI
    private static final int FACE_H = 410; //AI

    // Clé de sauvegarde de la sélection (rotation de l'écran, activité tuée en arrière-plan)
    private static final String KEY_SELECTION = "photos_choisies";

    // Permission de lecture des photos (son nom a changé à partir d'Android 13)
    private static final String PERMISSION = Build.VERSION.SDK_INT >= 33
            ? Manifest.permission.READ_MEDIA_IMAGES
            : Manifest.permission.READ_EXTERNAL_STORAGE;

    private GridView galerie;
    private GalerieAdapter adapter;
    private final List<Uri> photos = new ArrayList<>();
    private final Set<Uri> photosChoisies = new HashSet<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.photo_activity);

        // Restaure les photos sélectionnées avant la recréation de l'activité
        if (savedInstanceState != null) {
            ArrayList<Uri> sauvegarde = BundleCompat.getParcelableArrayList(savedInstanceState, KEY_SELECTION, Uri.class);
            if (sauvegarde != null) photosChoisies.addAll(sauvegarde);
        }

        galerie = findViewById(R.id.galerie);
        adapter = new GalerieAdapter();
        galerie.setAdapter(adapter);

        // Appui sur une photo : la sélectionne, ou la désélectionne si elle l'était déjà
        galerie.setOnItemClickListener((parent, view, position, id) -> {
            Uri uri = photos.get(position);
            if (!photosChoisies.remove(uri)) photosChoisies.add(uri);
            adapter.notifyDataSetChanged();
        });

        requestPermissions(new String[]{PERMISSION}, 0);
    }

    // Sauvegarde la sélection avant que l'activité soit détruite (rotation, manque de mémoire...)
    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putParcelableArrayList(KEY_SELECTION, new ArrayList<>(photosChoisies));
    }

    // Réponse à la demande d'autorisation
    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        chargerPhotos();
    }

    // Recharge au retour sur l'écran (ex. après un selfie)
    @Override
    protected void onResume() {
        super.onResume();
        if (checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED) chargerPhotos();
    }

    /** Bouton "Valider" : découpe les photos choisies en PNG ronds et revient au menu. */
    public void valider(View view) {
        view.setEnabled(false); // Évite un double-clic pendant le découpage

        Set<String> uris = new HashSet<>();
        for (Uri uri : photosChoisies) uris.add(uri.toString());
        getSharedPreferences("photo", MODE_PRIVATE).edit()
                .putStringSet("photos_choisies", uris).apply();

        // Copie de la sélection pour le thread en arrière-plan
        List<Uri> selection = new ArrayList<>(photosChoisies);

        new Thread(() -> {
            File facesDir = new File(getFilesDir(), "faces");
            if (!facesDir.exists()) facesDir.mkdirs();

            // Supprime les anciens visages sauvegardés
            File[] anciensFichiers = facesDir.listFiles();
            if (anciensFichiers != null) {
                for (File f : anciensFichiers) f.delete();
            }

            // Découpe et sauvegarde chaque nouvelle photo sélectionnée
            int index = 0;
            for (Uri uri : selection) {
                Bitmap face = cropUriToVisor(uri);
                if (face != null) {
                    File outFile = new File(facesDir, "face_" + index + ".png");
                    try (FileOutputStream out = new FileOutputStream(outFile)) {
                        face.compress(Bitmap.CompressFormat.PNG, 100, out);
                        index++;
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            }

            runOnUiThread(this::finish);
        }).start();
    }

    /** Charge l'image, corrige son orientation EXIF et la découpe à la forme de la visière (FACE_W x FACE_H). */
    private Bitmap cropUriToVisor(Uri imageUri) { //AI
        try {
            // 1. Lire les dimensions sans charger toute l'image en mémoire
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream s = getContentResolver().openInputStream(imageUri)) {
                BitmapFactory.decodeStream(s, null, bounds);
            }

            // Réduire à la volée si la photo est très grande (évite OutOfMemoryError sur plusieurs photos)
            BitmapFactory.Options opts = new BitmapFactory.Options();
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            opts.inSampleSize = Math.max(1, maxDim / 800);

            Bitmap raw;
            try (InputStream s = getContentResolver().openInputStream(imageUri)) {
                raw = BitmapFactory.decodeStream(s, null, opts);
            }
            if (raw == null) return null;

            // 2. Corriger la rotation EXIF des photos prises au smartphone
            raw = fixExifRotation(imageUri, raw);

            // 3 et 4. Recadrage + découpe à la forme de la visière
            return decouperVisiere(raw);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    /**
     * Recadre une image au centre aux proportions de la visière, puis la découpe à sa forme
     * (fond transparent). Statique pour être aussi utilisée par GameActivity (image par défaut).
     */
    static Bitmap decouperVisiere(Bitmap raw) {
            // 3. Recadrer au centre avec les proportions de la visière (FACE_W / FACE_H)
            float ratio = (float) FACE_W / FACE_H;
            int cropW = raw.getWidth();
            int cropH = Math.round(cropW / ratio);
            if (cropH > raw.getHeight()) {
                cropH = raw.getHeight();
                cropW = Math.round(cropH * ratio);
            }
            int startX = (raw.getWidth() - cropW) / 2;
            int startY = (raw.getHeight() - cropH) / 2;
            Bitmap cropped = Bitmap.createBitmap(raw, startX, startY, cropW, cropH);
            Bitmap scaled = Bitmap.createScaledBitmap(cropped, FACE_W, FACE_H, true);

            // 4. Découpe transparente à la forme de la visière
            Bitmap output = Bitmap.createBitmap(FACE_W, FACE_H, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(output);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            canvas.drawPath(visorPath(FACE_W, FACE_H), paint);
            paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
            canvas.drawBitmap(scaled, 0f, 0f, paint);

            return output;
    }

    /**
     * Forme de la visière noire du casque (mesurée sur tete.glb) :
     * haut légèrement bombé avec coins arrondis, côtés droits, bas en U.
     */
    private static Path visorPath(float w, float h) { //AI
        Path path = new Path();
        path.moveTo(0f, 0.16f * h);
        path.quadTo(0f, 0.04f * h, 0.08f * w, 0.04f * h);           // coin haut gauche
        path.quadTo(0.5f * w, -0.04f * h, 0.92f * w, 0.04f * h);    // bord haut bombé
        path.quadTo(w, 0.04f * h, w, 0.16f * h);                    // coin haut droit
        path.lineTo(w, 0.30f * h);                                  // côté droit
        path.arcTo(new RectF(0f, -0.40f * h, w, h), 0f, 180f);      // bas en U (demi-ellipse)
        path.close();                                               // côté gauche
        return path;
    }

    private Bitmap fixExifRotation(Uri uri, Bitmap bitmap) {
        try (InputStream exifStream = getContentResolver().openInputStream(uri)) {
            if (exifStream == null) return bitmap;
            ExifInterface exif = new ExifInterface(exifStream);
            int orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);

            int degrees = 0;
            if (orientation == ExifInterface.ORIENTATION_ROTATE_90) degrees = 90;
            else if (orientation == ExifInterface.ORIENTATION_ROTATE_180) degrees = 180;
            else if (orientation == ExifInterface.ORIENTATION_ROTATE_270) degrees = 270;

            if (degrees == 0) return bitmap;

            Matrix matrix = new Matrix();
            matrix.postRotate(degrees);
            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        } catch (Exception e) {
            return bitmap;
        }
    }

    /** Bouton "Prendre une photo" : ouvre l'écran selfie. */
    public void goToSelfieActivity(View view) {
        startActivity(new Intent(this, SelfieActivity.class));
    }

    /** Récupère les photos du téléphone, de la plus récente à la plus ancienne. */
    private void chargerPhotos() {
        photos.clear();
        Cursor cursor = getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Images.Media._ID},
                null, null,
                MediaStore.Images.Media.DATE_ADDED + " DESC");

        while (cursor.moveToNext()) {
            photos.add(ContentUris.withAppendedId(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cursor.getLong(0)));
        }
        cursor.close();
        adapter.notifyDataSetChanged();
    }

    /** Affiche chaque photo dans une case carrée de la grille. */
    private class GalerieAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return photos.size();
        }

        @Override
        public Object getItem(int position) {
            return photos.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ImageView image = new ImageView(PhotoActivity.this);
            int taille = galerie.getColumnWidth();
            image.setLayoutParams(new AbsListView.LayoutParams(taille, taille));
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);

            Uri uri = photos.get(position);
            try {
                image.setImageBitmap(getContentResolver().loadThumbnail(uri, new Size(300, 300), null));
            } catch (Exception ignored) {
            }

            // Photo sélectionnée = cadre rose
            if (photosChoisies.contains(uri)) {
                image.setPadding(12, 12, 12, 12);
                image.setBackgroundColor(Color.parseColor("#FF00C3"));
            }
            return image;
        }
    }
}
