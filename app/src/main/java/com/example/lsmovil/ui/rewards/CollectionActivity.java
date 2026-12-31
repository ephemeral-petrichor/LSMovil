package com.example.lsmovil.ui.rewards;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.PoseClip;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignUnit;
import com.example.lsmovil.databinding.ActivityCollectionBinding;
import com.example.lsmovil.databinding.ItemPieceBinding;
import com.example.lsmovil.domain.LearnerState;
import com.example.lsmovil.domain.Piece;
import com.example.lsmovil.three.PieceStage;
import com.example.lsmovil.three.Portraits;
import com.example.lsmovil.ui.Ui;
import com.example.lsmovil.ui.explore.SignActivity;
import com.example.lsmovil.ui.widget.Labels;
import com.example.lsmovil.ui.widget.PoseView;
import com.google.android.material.chip.Chip;

import java.util.ArrayList;
import java.util.List;

/** Every sign is a hand on a pedestal. Its material says how well it is remembered. */
public class CollectionActivity extends AppCompatActivity {
    private static final String STATE_SIGN = "sign";
    private static final String STATE_FILTER = "filter";

    private ActivityCollectionBinding ui;
    private LsmApp app;
    private PieceStage stage;
    private PoseView drawing;
    private String selected;
    /** Position of the material, or -1 for all of them. */
    private int filter = -1;
    private final Adapter adapter = new Adapter();

    @Override
    protected void onCreate(Bundle state) {
        EdgeToEdge.enable(this);
        super.onCreate(state);
        app = LsmApp.from(this);
        ui = ActivityCollectionBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Ui.insets(ui.getRoot(), true, false);
        Ui.insets(ui.list, false, true);
        ui.toolbar.setNavigationOnClickListener(v -> finish());
        ui.window.setClipToOutline(true);
        FrameLayout.LayoutParams all = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        int bottom = Math.round(64 * getResources().getDisplayMetrics().density);
        View picture;
        if (Rewards.wardrobe(this)) {
            picture = stage = new PieceStage(this, null);
        } else {
            picture = drawing = new PoseView(this);
        }
        picture.setPadding(0, 0, 0, bottom);
        picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ui.window.addView(picture, 0, all);
        ui.open.setOnClickListener(v -> startActivity(SignActivity.intent(this, selected)));
        if (state != null) {
            selected = state.getString(STATE_SIGN);
            filter = state.getInt(STATE_FILTER);
        }
        GridLayoutManager grid = new GridLayoutManager(this, 3);
        grid.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return adapter.rows.get(position) instanceof Sign ? 1 : grid.getSpanCount();
            }
        });
        ui.list.setLayoutManager(grid);
        ui.list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int fit = Math.max(3, (int) ((r - l) / getResources().getDimension(R.dimen.grid_cell)));
            if (grid.getSpanCount() != fit) {
                v.post(() -> grid.setSpanCount(fit));
            }
        });
        ui.list.setAdapter(adapter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        LearnerState s = app.progress().get();
        int[] count = new int[Piece.values().length];
        for (Sign sign : app.catalog().all()) {
            int p = Piece.of(s, sign.id).ordinal();
            count[p]++;
            // The best piece receives the visitor.
            if (getIntent().getBooleanExtra("best", true) && (selected == null
                    || p > Piece.of(s, selected).ordinal())) {
                selected = sign.id;
            }
        }
        getIntent().putExtra("best", false);
        int total = app.catalog().all().size();
        ui.toolbar.setSubtitle(getString(R.string.count_of, total - count[0], total));
        ui.filters.removeAllViews();
        chip(getString(R.string.collection_all), -1);
        String[] names = getResources().getStringArray(R.array.piece_filters);
        for (int i = names.length - 1; i >= 0; i--) {
            chip(getString(R.string.collection_chip, names[i], count[i]), i);
        }
        list();
        select(selected);
    }

    private void chip(String text, int value) {
        Chip c = (Chip) getLayoutInflater().inflate(R.layout.item_chip, ui.filters, false);
        c.setId(View.generateViewId());
        c.setText(text);
        ui.filters.addView(c);
        c.setChecked(value == filter);
        c.setOnClickListener(v -> {
            filter = value;
            list();
            ui.list.scrollToPosition(0);
        });
    }

    private void list() {
        LearnerState s = app.progress().get();
        List<Object> rows = new ArrayList<>();
        for (SignUnit unit : app.catalog().units()) {
            int at = rows.size();
            for (String id : unit.signs) {
                if (filter < 0 || Piece.of(s, id).ordinal() == filter) {
                    rows.add(app.catalog().sign(id));
                }
            }
            if (rows.size() > at) {
                rows.add(at, unit.title);
            }
        }
        adapter.rows = rows;
        adapter.notifyDataSetChanged();
        ui.empty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        ui.empty.setText(R.string.collection_empty);
    }

    private void select(String id) {
        selected = id;
        Sign sign = app.catalog().sign(id);
        Piece piece = Piece.of(app.progress().get(), id);
        ui.name.setText(Labels.full(this, sign));
        ui.state.setText(getResources().getStringArray(R.array.piece_next)[piece.ordinal()]);
        if (stage != null) {
            stage.show(app.poses().clip(id), piece);
        } else {
            drawing.setSign(id, true);
        }
        adapter.notifyItemRangeChanged(0, adapter.getItemCount(), Boolean.TRUE);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_SIGN, selected);
        out.putInt(STATE_FILTER, filter);
    }

    private final class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private List<Object> rows = new ArrayList<>();

        @Override
        public int getItemViewType(int position) {
            return rows.get(position) instanceof Sign ? 1 : 0;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            LayoutInflater in = LayoutInflater.from(parent.getContext());
            return type == 0 ? new RecyclerView.ViewHolder(in.inflate(R.layout.item_section, parent, false)) {
            } : new Holder(ItemPieceBinding.inflate(in, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
            Object row = rows.get(position);
            if (!(row instanceof Sign)) {
                ((TextView) h.itemView).setText((String) row);
                return;
            }
            Sign sign = (Sign) row;
            Holder holder = (Holder) h;
            Piece piece = Piece.of(app.progress().get(), sign.id);
            photograph(holder, sign, piece);
            holder.ui.label.setText(sign.label);
            holder.ui.getRoot().setContentDescription(getString(R.string.collection_piece,
                    Labels.full(CollectionActivity.this, sign),
                    getResources().getStringArray(R.array.pieces)[piece.ordinal()]));
            holder.ui.getRoot().setOnClickListener(v -> select(sign.id));
            mark(holder, sign);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position, @NonNull List<Object> payloads) {
            if (payloads.isEmpty()) {
                onBindViewHolder(h, position);
            } else if (h instanceof Holder) {
                mark((Holder) h, (Sign) rows.get(position));
            }
        }

        private void mark(Holder h, Sign sign) {
            h.ui.getRoot().setStrokeColor(ContextCompat.getColor(CollectionActivity.this,
                    sign.id.equals(selected) ? R.color.finger_thumb : android.R.color.transparent));
        }

        private void photograph(Holder h, Sign sign, Piece piece) {
            Portraits p = Portraits.of(CollectionActivity.this);
            h.ui.image.setVisibility(p == null ? View.GONE : View.VISIBLE);
            h.ui.pose.setVisibility(p == null ? View.VISIBLE : View.GONE);
            if (p == null) {
                h.ui.pose.setSign(sign.id, false);
                h.ui.pose.setAlpha(piece == Piece.MISSING ? 0.25f : 1f);
                return;
            }
            p.cancel(h);
            h.ui.image.setImageDrawable(null);
            h.sign = sign.id;
            PoseClip clip = app.poses().clip(sign.id);
            float d = getResources().getDisplayMetrics().density;
            p.request(h, new Portraits.Shot(clip, clip.posterIndex() / clip.fps).piece(piece),
                    Math.round(108 * d), Math.round(116 * d), true, b -> {
                        if (sign.id.equals(h.sign)) {
                            h.ui.image.setImageBitmap(b);
                        }
                    });
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final ItemPieceBinding ui;
        String sign;

        Holder(ItemPieceBinding ui) {
            super(ui.getRoot());
            this.ui = ui;
        }
    }
}
