package com.example.lsmovil.ui.together;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.domain.Challenge;
import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;
import com.example.lsmovil.databinding.SheetVideoBinding;
import com.example.lsmovil.domain.SecretMessage;
import com.example.lsmovil.ui.widget.Labels;
import com.example.lsmovil.ui.widget.SignMovie;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Makes a video of a sign or of a message, on the phone, and hands it to another app. */
public class VideoSheet extends BottomSheetDialogFragment {
    private static final String ARG_SIGN = "sign";
    private static final String ARG_MESSAGE = "message";
    private static final String FOLDER = "videos";

    private SheetVideoBinding ui;
    private AtomicBoolean stopped;
    private File ready;

    public static VideoSheet sign(String id) {
        return with(ARG_SIGN, id);
    }

    static VideoSheet message(String text) {
        return with(ARG_MESSAGE, text);
    }

    private static VideoSheet with(String key, String value) {
        VideoSheet s = new VideoSheet();
        Bundle b = new Bundle();
        b.putString(key, value);
        s.setArguments(b);
        return s;
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        ui = SheetVideoBinding.inflate(inflater, parent, false);
        return ui.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        ui.cancel.setOnClickListener(v -> dismiss());
        ui.share.setOnClickListener(v -> {
            if (ready == null) {
                make();
            } else {
                share();
            }
        });
        make();
    }

    private String sign() {
        return requireArguments().getString(ARG_SIGN);
    }

    private String title() {
        String id = sign();
        return id == null ? getString(R.string.video_message)
                : Labels.full(requireContext(), LsmApp.from(requireContext()).catalog().sign(id));
    }

    private void make() {
        ui.title.setText(getString(R.string.video_making, title()));
        ui.detail.setText(R.string.video_detail);
        ui.bar.setVisibility(View.VISIBLE);
        ui.bar.setProgress(0);
        ui.share.setVisibility(View.GONE);
        Context app = requireContext().getApplicationContext();
        String id = sign(), message = requireArguments().getString(ARG_MESSAGE), title = title();
        AtomicBoolean stop = new AtomicBoolean();
        stopped = stop;
        Handler main = new Handler(Looper.getMainLooper());
        SignMovie movie = movie(app, id, message, title);
        new Thread(() -> {
            File out = null;
            try {
                File file = emptyFile(app, id == null ? "mensaje" : id.substring(2));
                boolean done = VideoWriter.write(movie, file, (i, n) -> {
                    main.post(() -> {
                        if (ui != null && !stop.get()) {
                            ui.bar.setProgressCompat(100 * (i + 1) / n, true);
                        }
                    });
                    return !stop.get();
                });
                out = done ? file : null;
            } catch (IOException e) {
                Log.w("VideoSheet", "Could not make the video", e);
            }
            File result = out;
            main.post(() -> {
                if (ui != null && !stop.get()) {
                    finished(result);
                }
            });
        }, "video").start();
    }

    private static SignMovie movie(Context c, @Nullable String id, @Nullable String message, String title) {
        LsmApp app = LsmApp.from(c);
        boolean mirror = app.settings().leftHanded();
        if (id != null) {
            Sign s = app.catalog().sign(id);
            int credit = s.kind == SignKind.LETTER
                    ? s.motion ? R.string.credit_moving_letters : R.string.credit_letters : R.string.credit_words;
            return SignMovie.sign(c, app.poses().clip(id), title, c.getString(credit), mirror);
        }
        List<PoseClip> letters = new ArrayList<>();
        for (char ch : SecretMessage.clean(message).toCharArray()) {
            letters.add(ch == ' ' ? null : app.poses().clip(Catalog.letterId(ch)));
        }
        return SignMovie.message(c, letters, c.getString(R.string.video_question),
                c.getString(R.string.credit_all_letters), mirror);
    }

    /** Old videos are deleted here, because the app that received one may still have been reading it. */
    private static File emptyFile(Context c, String name) throws IOException {
        File folder = new File(c.getCacheDir(), FOLDER);
        File[] old = folder.listFiles();
        for (File f : old == null ? new File[0] : old) {
            if (!f.delete()) {
                Log.w("VideoSheet", "Could not delete an old video");
            }
        }
        if (!folder.isDirectory() && !folder.mkdirs()) {
            throw new IOException("No room for videos");
        }
        return new File(folder, "lsm-" + name + ".mp4");
    }

    private void finished(@Nullable File file) {
        ready = file;
        ui.bar.setVisibility(View.GONE);
        ui.share.setVisibility(View.VISIBLE);
        ui.share.setText(file == null ? R.string.retry : R.string.video_send);
        ui.title.setText(file == null ? getString(R.string.video_error) : getString(R.string.video_ready, title()));
        ui.detail.setText(file == null ? R.string.video_error_detail : R.string.video_detail);
    }

    private void share() {
        Uri uri = FileProvider.getUriForFile(requireContext(), requireContext().getPackageName() + ".files", ready);
        Intent send = new Intent(Intent.ACTION_SEND).setType("video/mp4")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_TEXT, getString(sign() == null ? R.string.video_text_message
                        : R.string.video_text_sign, title()))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(android.content.ClipData.newRawUri(null, uri));
        startActivity(Intent.createChooser(send, null));
        if (sign() == null) {
            LsmApp.from(requireContext()).progress().happened(Challenge.Event.WRITTEN);
        }
        dismiss();
    }

    @Override
    public void onDestroyView() {
        stopped.set(true);
        ui = null;
        super.onDestroyView();
    }
}
