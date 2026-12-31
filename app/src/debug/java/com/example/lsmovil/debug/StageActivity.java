package com.example.lsmovil.debug;

import android.content.Intent;
import android.os.Bundle;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignUnit;
import com.example.lsmovil.data.Days;
import com.example.lsmovil.domain.LearnerState;
import com.example.lsmovil.domain.Look;
import com.example.lsmovil.domain.Skill;
import com.example.lsmovil.domain.SkillState;
import com.example.lsmovil.domain.Piece;
import com.example.lsmovil.three.PieceStage;
import com.example.lsmovil.three.Portraits;
import com.example.lsmovil.three.InspectStage;
import com.example.lsmovil.ui.explore.SignActivity;
import com.example.lsmovil.ui.widget.PoseView;

/** Development tool: any sign, look and camera without walking through the app. */
public class StageActivity extends AppCompatActivity {
    private InspectStage stage;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        stage = new InspectStage(this);
        stage.setTurnable(true);
        show(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        show(intent);
    }

    /** Invents progress, to look at the app as somebody who has used it for a while. */
    private void seed(int signs) {
        LsmApp app = LsmApp.from(this);
        LearnerState s = new LearnerState();
        long today = Days.today();
        int n = 0;
        for (SignUnit u : app.catalog().units()) {
            for (String id : u.signs) {
                if (n++ < signs) {
                    int box = 1 + (signs - n) * 5 / signs;
                    s.put(id, Skill.RECOGNIZE, new SkillState(box, today + box, today, 3, 0));
                }
            }
        }
        for (int d = 0; d < signs / 4; d++) {
            s.setActivity(today - 1 - d, 9);
            s.setChallenges(today - 1 - d, d % 3 == 0 ? 3 : 1);
        }
        app.progress().merge(s);
        finish();
    }

    /** Every expression side by side: "photo" for the 3D portraits, anything else for the drawing. */
    private void faces(boolean photo) {
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(4);
        int w = getResources().getDisplayMetrics().widthPixels / 4;
        for (Sign s : LsmApp.from(this).catalog().all()) {
            if (!s.face.isVisible()) {
                continue;
            }
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            TextView name = new TextView(this);
            name.setText(s.label);
            cell.addView(name);
            if (photo) {
                ImageView v = new ImageView(this);
                cell.addView(v, w, w * 11 / 10);
                Portraits.of(this).request(v, new Portraits.Shot(null, 0).face(s.face, s.id), w, w * 11 / 10, false,
                        v::setImageBitmap);
            } else {
                PoseView v = new PoseView(this);
                // A drawing that turns is never replaced by a photograph.
                v.setTurnable(true);
                v.setSign(s.id, false);
                v.setCloseUp(false);
                cell.addView(v, w, w * 13 / 10);
            }
            grid.addView(cell, w, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        grid.setBackgroundColor(0xFF1B3A57);
        setContentView(grid);
    }

    private void show(Intent i) {
        if (i.hasExtra("open")) {
            startActivity(SignActivity.intent(this, i.getStringExtra("open")));
            return;
        }
        if (i.hasExtra("faces")) {
            faces("photo".equals(i.getStringExtra("faces")));
            return;
        }
        if (i.hasExtra("seed")) {
            seed(i.getIntExtra("seed", 0));
            return;
        }
        String look = i.getStringExtra("look"), sign = i.getStringExtra("sign"), shot = i.getStringExtra("shot");
        String piece = i.getStringExtra("piece");
        if (piece != null) {
            PieceStage p = new PieceStage(this, null);
            setContentView(p);
            p.show(LsmApp.from(this).poses().clip(sign), Piece.valueOf(piece));
            return;
        }
        setContentView(stage);
        if (look != null) {
            stage.setLook(Look.decode(look));
        }
        if (sign == null) {
            stage.idle(true);
        } else if (sign.equals("cheer")) {
            stage.cheer();
        } else {
            stage.setSign(sign, true);
            int frame = i.getIntExtra("frame", -1);
            if (frame >= 0) {
                stage.setPlaying(false);
                stage.seek(frame);
            }
        }
        if (shot != null) {
            stage.setCloseUp(shot.equals("close"));
            stage.setOwnView(shot.equals("own"));
        }
        // For example: --es at 0,0.7,0,0.4,0.5,0,0
        if (i.hasExtra("at")) {
            String[] n = i.getStringExtra("at").split(",");
            float[] at = new float[n.length];
            for (int k = 0; k < n.length; k++) {
                at[k] = Float.parseFloat(n[k]);
            }
            stage.inspect(at);
        }
    }
}
