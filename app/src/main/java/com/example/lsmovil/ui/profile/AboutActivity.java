package com.example.lsmovil.ui.profile;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.example.lsmovil.BuildConfig;
import com.example.lsmovil.R;
import com.example.lsmovil.databinding.ActivityAboutBinding;
import com.example.lsmovil.ui.Ui;
import com.google.android.material.snackbar.Snackbar;

/** Limits of the app, privacy, team and credits. */
public class AboutActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle state) {
        EdgeToEdge.enable(this);
        super.onCreate(state);
        ActivityAboutBinding ui = ActivityAboutBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Ui.insets(ui.getRoot(), true, false);
        Ui.insets(ui.scroll, false, true);
        ui.toolbar.setNavigationOnClickListener(v -> finish());
        ui.version.setText(getString(R.string.about_version, BuildConfig.VERSION_NAME));
        ui.code.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.about_code_url))));
            } catch (ActivityNotFoundException e) {
                Snackbar.make(ui.getRoot(), R.string.no_browser, Snackbar.LENGTH_LONG).show();
            }
        });
    }
}
