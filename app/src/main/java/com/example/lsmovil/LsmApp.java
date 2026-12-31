package com.example.lsmovil;

import android.app.Application;
import android.content.Context;
import android.util.Log;

import com.example.lsmovil.account.AccountGateway;
import com.example.lsmovil.account.AccountGateways;
import com.example.lsmovil.account.Backup;
import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.PoseLibrary;
import com.example.lsmovil.data.ProgressRepository;
import com.example.lsmovil.data.Settings;
import com.example.lsmovil.three.Studio;
import com.example.lsmovil.ui.Sounds;
import com.example.lsmovil.vision.LetterReader;
import com.example.lsmovil.vision.Mlp;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Holds the few objects shared by all screens. */
public class LsmApp extends Application {
    private Catalog catalog;
    private PoseLibrary poses;
    private PoseLibrary recordings;
    private ProgressRepository progress;
    private Settings settings;
    private AccountGateway account;
    private Backup backup;
    private LetterReader letterReader;
    private boolean letterReaderLoaded;

    public static LsmApp from(Context context) {
        return (LsmApp) context.getApplicationContext();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            catalog = Catalog.parse(new String(asset("senas/catalogo.json"), StandardCharsets.UTF_8));
            poses = PoseLibrary.parse(asset("senas/poses.bin"), catalog);
            recordings = PoseLibrary.parse(asset("senas/camara.bin"), catalog);
        } catch (IOException | JSONException e) {
            // These files ship inside the APK, so this can only be a broken build.
            throw new IllegalStateException("App content is damaged", e);
        }
        progress = new ProgressRepository(getSharedPreferences("progress", MODE_PRIVATE), catalog);
        settings = new Settings(getSharedPreferences("settings", MODE_PRIVATE));
        account = AccountGateways.create(this);
        backup = new Backup(account, progress);
        if (settings.threeD()) {
            Studio.warmUp(this);
        }
        Sounds.prepare(this);
    }

    private byte[] asset(String name) throws IOException {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(1024, in.available()));
            byte[] buffer = new byte[16384];
            for (int n = in.read(buffer); n > 0; n = in.read(buffer)) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    public Catalog catalog() {
        return catalog;
    }

    public PoseLibrary poses() {
        return poses;
    }

    /**
     * Letters and numbers just as the hand tracker saw them. The hands of {@link #poses()} are
     * corrected with anatomy, so the camera must be compared with these.
     */
    public PoseLibrary recordings() {
        return recordings;
    }

    public ProgressRepository progress() {
        return progress;
    }

    public Settings settings() {
        return settings;
    }

    public AccountGateway account() {
        return account;
    }

    public Backup backup() {
        return backup;
    }

    /** Letter models, or null when this build does not include them. */
    public synchronized LetterReader letterReader() {
        if (!letterReaderLoaded) {
            letterReaderLoaded = true;
            try {
                letterReader = new LetterReader(Mlp.parse(asset("modelo/letras_estaticas.bin")),
                        Mlp.parse(asset("modelo/letras_movimiento.bin")));
            } catch (IOException | IllegalArgumentException e) {
                Log.w("LsmApp", "Letter models are not available", e);
            }
        }
        return letterReader;
    }
}
