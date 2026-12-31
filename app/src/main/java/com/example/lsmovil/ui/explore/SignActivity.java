package com.example.lsmovil.ui.explore;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.Face;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;
import com.example.lsmovil.databinding.ActivitySignBinding;
import com.example.lsmovil.databinding.ItemSignBinding;
import com.example.lsmovil.domain.LearnerState;
import com.example.lsmovil.domain.Skill;
import com.example.lsmovil.three.Portraits;
import com.example.lsmovil.ui.Ui;
import com.example.lsmovil.ui.practice.PracticeActivity;
import com.example.lsmovil.ui.together.VideoSheet;
import com.example.lsmovil.ui.widget.Labels;
import com.example.lsmovil.vision.SignMatcher;

import java.util.List;

/** Everything about one sign: how it looks, how to make it and what it is confused with. */
public class SignActivity extends AppCompatActivity {
    private static final String EXTRA_SIGN = "sign";
    private ActivitySignBinding ui;
    private LsmApp app;
    private Sign sign;

    public static Intent intent(Context c, String sign) {
        return new Intent(c, SignActivity.class).putExtra(EXTRA_SIGN, sign);
    }

    @Override
    protected void onCreate(Bundle state) {
        EdgeToEdge.enable(this);
        super.onCreate(state);
        app = LsmApp.from(this);
        ui = ActivitySignBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Ui.insets(ui.getRoot(), true, false);
        Ui.insets(ui.scroll, false, true);
        ui.toolbar.setNavigationOnClickListener(v -> finish());
        ui.toolbar.setOnMenuItemClickListener(item -> {
            VideoSheet.sign(sign.id).show(getSupportFragmentManager(), "video");
            return true;
        });
        String id = state != null ? state.getString(EXTRA_SIGN) : getIntent().getStringExtra(EXTRA_SIGN);
        if (id == null || !app.catalog().has(id)) {
            finish();
            return;
        }
        show(app.catalog().sign(id));
        app.progress().observe().observe(this, this::showProgress);
    }

    private void show(Sign s) {
        sign = s;
        String name = Labels.full(this, s);
        ui.toolbar.setTitle(name);
        ui.player.setSign(s.id);
        ui.player.setDescription(name);
        ui.moments.bind(s.id, ui.player);
        ui.how.setText(Labels.colorFingers(this, s.howTo, false));
        ui.tip.setText(Labels.colorFingers(this, s.tip, false));
        ui.tip.setVisibility(s.tip.isEmpty() ? View.GONE : View.VISIBLE);
        showFace(s);
        ui.practice.setVisibility(new SignMatcher(app.letterReader()).supports(s) ? View.VISIBLE : View.GONE);
        ui.practice.setOnClickListener(v -> startActivity(PracticeActivity.intent(this, s.id)));

        ui.similar.removeAllViews();
        ui.similarSection.setVisibility(s.confusables.isEmpty() ? View.GONE : View.VISIBLE);
        for (String other : s.confusables) {
            ItemSignBinding card = ItemSignBinding.inflate(getLayoutInflater(), ui.similar, false);
            SignCard.bind(card, app.catalog().sign(other), v -> open(app.catalog().sign(other)));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            p.setMarginEnd(getResources().getDimensionPixelSize(R.dimen.option_gap));
            ui.similar.addView(card.getRoot(), p);
        }
        List<Sign> list = app.catalog().ofKind(s.kind);
        int i = list.indexOf(s);
        ui.previous.setVisibility(i > 0 ? View.VISIBLE : View.INVISIBLE);
        ui.next.setVisibility(i < list.size() - 1 ? View.VISIBLE : View.INVISIBLE);
        if (i > 0) {
            ui.previous.setOnClickListener(v -> open(list.get(i - 1)));
        }
        if (i < list.size() - 1) {
            ui.next.setOnClickListener(v -> open(list.get(i + 1)));
        }
        showProgress(app.progress().get());
    }

    /** What the face does, or that nobody has written it down. */
    private void showFace(Sign s) {
        ui.face.setVisibility(s.kind == SignKind.WORD ? View.VISIBLE : View.GONE);
        ui.faceHow.setText(s.face.known == Face.Known.EXPRESSION ? s.face.how
                : getString(s.face.known == Face.Known.CALM ? R.string.detail_face_calm : R.string.detail_face_unknown));
        ui.faceSource.setVisibility(s.face.source.isEmpty() ? View.GONE : View.VISIBLE);
        ui.faceSource.setText(getString(R.string.detail_source, s.face.source));
        ui.facePhoto.setImageDrawable(null);
        Portraits portraits = s.face.isVisible() ? Portraits.of(this) : null;
        ui.facePhoto.setVisibility(portraits == null ? View.GONE : View.VISIBLE);
        if (portraits != null) {
            ViewGroup.LayoutParams p = ui.facePhoto.getLayoutParams();
            portraits.request(ui.facePhoto, new Portraits.Shot(null, 0).face(s.face, s.id), p.width, p.height, true, b -> {
                if (sign == s && !isDestroyed()) {
                    ui.facePhoto.setImageBitmap(b);
                }
            });
        }
    }

    private void open(Sign s) {
        show(s);
        ui.scroll.scrollTo(0, 0);
        Ui.enter(ui.player);
    }

    private void showProgress(LearnerState state) {
        ui.readState.setText(getString(R.string.pair, getString(R.string.detail_read),
                Labels.mastery(this, state.get(sign.id, Skill.RECOGNIZE).box)));
        ui.makeState.setText(getString(R.string.pair, getString(R.string.detail_make),
                Labels.mastery(this, state.get(sign.id, Skill.PRODUCE).box)));
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        if (sign != null) {
            out.putString(EXTRA_SIGN, sign.id);
        }
    }
}
