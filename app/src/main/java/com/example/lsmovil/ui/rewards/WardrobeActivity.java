package com.example.lsmovil.ui.rewards;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.databinding.ActivityWardrobeBinding;
import com.example.lsmovil.databinding.ItemWearBinding;
import com.example.lsmovil.domain.LearnerState;
import com.example.lsmovil.domain.Look;
import com.example.lsmovil.domain.Wardrobe;
import com.example.lsmovil.three.SignerStage;
import com.example.lsmovil.ui.Ui;
import com.example.lsmovil.ui.widget.Labels;
import com.google.android.material.chip.Chip;
import com.google.android.material.snackbar.Snackbar;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Set;

/** Dresses the signer. Everything can be tried on, and what is locked says how to get it. */
public class WardrobeActivity extends AppCompatActivity {
    private static final String EXTRA_SLOT = "slot";
    private static final String STATE_SHOWN = "shown";
    private static final int[] SLOT_NAMES = {R.string.slot_body, R.string.slot_skin, R.string.slot_hair, R.string.slot_hair_color,
            R.string.slot_eyes, R.string.slot_top, R.string.slot_top_color, R.string.slot_pattern,
            R.string.slot_extra, R.string.slot_place};

    private ActivityWardrobeBinding ui;
    private LsmApp app;
    private SignerStage signer;
    private Look.Slot slot;
    /** What the signer wears, what is on the stage now, and the clothes of the small pictures. */
    private Look worn, shown, base;
    private Set<String> fresh;
    private final Adapter adapter = new Adapter();

    public static Intent intent(Context c, Look.Slot slot) {
        return new Intent(c, WardrobeActivity.class).putExtra(EXTRA_SLOT, slot);
    }

    static String slotName(Context c, Look.Slot slot) {
        return c.getString(SLOT_NAMES[slot.ordinal()]);
    }

    @Override
    protected void onCreate(Bundle state) {
        EdgeToEdge.enable(this);
        super.onCreate(state);
        app = LsmApp.from(this);
        ui = ActivityWardrobeBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Ui.insets(ui.getRoot(), true, false);
        Ui.insets(ui.list, false, true);
        ui.toolbar.setNavigationOnClickListener(v -> finish());
        signer = ui.window.signer();
        if (signer == null) {
            finish();
            return;
        }
        worn = app.settings().look();
        shown = state == null ? new Look(worn) : Look.decode(state.getString(STATE_SHOWN));
        fresh = Rewards.fresh(this);
        slot = state != null ? (Look.Slot) state.getSerializable(EXTRA_SLOT)
                : (Look.Slot) getIntent().getSerializableExtra(EXTRA_SLOT);
        if (slot == null) {
            slot = Look.Slot.TOP;
        }
        signer.setTurnable(true);
        signer.setLook(shown);
        signer.idle(true);
        signer.setOnClickListener(v -> greet());
        ui.photo.setOnClickListener(v -> sharePhoto());
        ui.list.setLayoutManager(new GridLayoutManager(this, 3));
        ui.list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int fit = Math.max(3, (int) ((r - l) / getResources().getDimension(R.dimen.grid_cell)));
            GridLayoutManager grid = (GridLayoutManager) ui.list.getLayoutManager();
            if (grid != null && grid.getSpanCount() != fit) {
                v.post(() -> grid.setSpanCount(fit));
            }
        });
        ui.list.setAdapter(adapter);
        for (Look.Slot s : Look.Slot.values()) {
            Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_chip, ui.slots, false);
            chip.setId(View.generateViewId());
            chip.setText(SLOT_NAMES[s.ordinal()]);
            chip.setTag(s);
            for (Wardrobe.Item i : Wardrobe.of(s)) {
                chip.setChipIconVisible(chip.isChipIconVisible() || fresh.contains(i.key()));
            }
            ui.slots.addView(chip);
            chip.setChecked(s == slot);
            chip.setOnClickListener(v -> open(s));
            if (s == slot) {
                chip.post(() -> chip.getParent().requestChildFocus(chip, chip));
            }
        }
        open(slot);
    }

    private void open(Look.Slot next) {
        slot = next;
        base = new Look(shown);
        boolean face = next != Look.Slot.BODY && next.ordinal() <= Look.Slot.EYES.ordinal() || next == Look.Slot.EXTRA;
        signer.setPortrait(face);
        adapter.items = Wardrobe.of(next);
        adapter.notifyDataSetChanged();
        ui.list.scrollToPosition(0);
        // Seen once is enough. The dots of this visit stay until it ends.
        Set<String> seen = app.settings().seenItems();
        for (Wardrobe.Item i : adapter.items) {
            if (fresh.contains(i.key())) {
                seen.add(i.key());
            }
        }
        app.settings().setSeenItems(seen);
        showLock();
    }

    private void pick(Wardrobe.Item item) {
        // Only one locked thing at a time, so that the notice is about what was just touched.
        shown = new Look(worn);
        shown.wear(item.slot, item.id);
        if (Wardrobe.open(item, app.catalog(), app.progress().get())) {
            worn = new Look(shown);
            app.settings().setLook(worn);
            Ui.tick(ui.getRoot());
        }
        signer.setLook(shown);
        adapter.notifyItemRangeChanged(0, adapter.getItemCount(), Boolean.TRUE);
        showLock();
    }

    private void showLock() {
        Wardrobe.Item locked = null;
        for (Look.Slot s : Look.Slot.values()) {
            for (Wardrobe.Item i : Wardrobe.of(s)) {
                if (i.id.equals(shown.get(s)) && !Wardrobe.open(i, app.catalog(), app.progress().get())) {
                    locked = i;
                }
            }
        }
        ui.locked.setVisibility(locked == null ? View.GONE : View.VISIBLE);
        if (locked != null) {
            int[] p = Wardrobe.progress(locked, app.catalog(), app.progress().get());
            ui.lockedText.setText(getString(R.string.need_line, Labels.need(this, locked, app.catalog()),
                    getString(R.string.count_of, p[0], p[1])));
            ui.lockedBar.setMax(p[1]);
            ui.lockedBar.setProgressCompat(p[0], false);
        }
    }

    private void greet() {
        signer.cheer();
        ui.window.postDelayed(() -> {
            if (ui.window.isAttachedToWindow()) {
                signer.idle(true);
            }
        }, 2600);
    }

    private void sharePhoto() {
        Bitmap b = signer.getBitmap();
        File folder = new File(getCacheDir(), "fotos"), file = new File(folder, "mi-personaje.jpg");
        if (b == null || !folder.isDirectory() && !folder.mkdirs()) {
            Snackbar.make(ui.getRoot(), R.string.wardrobe_photo_error, Snackbar.LENGTH_SHORT).show();
            return;
        }
        try (OutputStream out = new FileOutputStream(file)) {
            b.compress(Bitmap.CompressFormat.JPEG, 92, out);
        } catch (IOException e) {
            Log.w("Wardrobe", "Photo not saved", e);
            Snackbar.make(ui.getRoot(), R.string.wardrobe_photo_error, Snackbar.LENGTH_SHORT).show();
            return;
        }
        Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".files", file);
        Intent send = new Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_TEXT, getString(R.string.wardrobe_photo_text))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(null, uri));
        startActivity(Intent.createChooser(send, null));
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        if (shown != null) {
            out.putString(STATE_SHOWN, shown.encode());
            out.putSerializable(EXTRA_SLOT, slot);
        }
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        private List<Wardrobe.Item> items = java.util.Collections.emptyList();

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Holder(ItemWearBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            Rewards.picture(h.ui.image, items.get(position), base);
            state(h, items.get(position));
        }

        /** With a payload only the marks change, and the pictures stay. */
        @Override
        public void onBindViewHolder(@NonNull Holder h, int position, @NonNull List<Object> payloads) {
            if (payloads.isEmpty()) {
                onBindViewHolder(h, position);
            } else {
                state(h, items.get(position));
            }
        }

        private void state(Holder h, Wardrobe.Item item) {
            Context c = h.itemView.getContext();
            LearnerState learner = app.progress().get();
            boolean open = Wardrobe.open(item, app.catalog(), learner);
            boolean on = item.id.equals(shown.get(item.slot));
            String name = Labels.item(c, item);
            h.ui.name.setText(name);
            h.ui.lock.setVisibility(open ? View.GONE : View.VISIBLE);
            h.ui.image.setAlpha(open ? 1f : 0.45f);
            h.ui.fresh.setVisibility(fresh.contains(item.key()) ? View.VISIBLE : View.GONE);
            h.ui.card.setStrokeColor(ContextCompat.getColor(c, on ? R.color.finger_thumb : android.R.color.transparent));
            int[] p = Wardrobe.progress(item, app.catalog(), learner);
            h.ui.card.setContentDescription(!open ? c.getString(R.string.wear_locked, name,
                    Labels.need(c, item, app.catalog()), c.getString(R.string.count_of, p[0], p[1]))
                    : on ? c.getString(R.string.wear_worn, name) : name);
            h.ui.card.setOnClickListener(v -> pick(item));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final ItemWearBinding ui;

        Holder(ItemWearBinding ui) {
            super(ui.getRoot());
            this.ui = ui;
        }
    }
}
