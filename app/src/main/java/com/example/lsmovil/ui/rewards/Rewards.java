package com.example.lsmovil.ui.rewards;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.InsetDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.databinding.ItemRewardBinding;
import com.example.lsmovil.domain.Challenge;
import com.example.lsmovil.domain.Look;
import com.example.lsmovil.domain.Wardrobe;
import com.example.lsmovil.three.Paint3;
import com.example.lsmovil.three.Portraits;
import com.example.lsmovil.three.Scenery;
import com.example.lsmovil.ui.Sounds;
import com.example.lsmovil.ui.widget.Labels;
import com.google.android.material.snackbar.Snackbar;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Tells what the learner just got. Everything is announced once and stays forever. */
public final class Rewards {
    private static final int SHOWN = 4;
    /** Items told in this run of the app. The wardrobe marks them as seen for good. */
    private static final Set<String> TOLD = new HashSet<>();

    /** What a lesson or a game left. */
    public static final class Loot implements Serializable {
        private static final long serialVersionUID = 1L;
        final ArrayList<String> achievements = new ArrayList<>();
        final ArrayList<Challenge> goals = new ArrayList<>();
        final ArrayList<String> items = new ArrayList<>();
        int pieces;

        public boolean isEmpty() {
            return achievements.isEmpty() && goals.isEmpty() && items.isEmpty() && pieces == 0;
        }
    }

    private Rewards() {
    }

    /** Whether this phone shows the signer in 3D, and with it the wardrobe. */
    public static boolean wardrobe(Context c) {
        return LsmApp.from(c).settings().threeD() && com.example.lsmovil.three.Studio.supported(c);
    }

    /** Items that are open and that the learner has not looked at. */
    public static Set<String> fresh(Context c) {
        LsmApp app = LsmApp.from(c);
        Set<String> out = new HashSet<>();
        if (wardrobe(c)) {
            out.addAll(Wardrobe.openKeys(app.catalog(), app.progress().get()));
            out.removeAll(app.settings().seenItems());
        }
        return out;
    }

    /** @param pieces signs met for the first time */
    public static Loot collect(Context c, List<String> achievements, int pieces) {
        Loot l = new Loot();
        l.achievements.addAll(achievements);
        l.goals.addAll(LsmApp.from(c).progress().takeFinished());
        l.pieces = pieces;
        for (String key : fresh(c)) {
            if (TOLD.add(key)) {
                l.items.add(key);
            }
        }
        Collections.sort(l.items, (a, b) -> Integer.compare(weight(a), weight(b)));
        return l;
    }

    /** The larger the change on the screen, the sooner it is told. */
    private static int weight(String key) {
        Wardrobe.Item i = Wardrobe.byKey(key);
        Look.Slot[] order = {Look.Slot.PLACE, Look.Slot.TOP, Look.Slot.EXTRA, Look.Slot.HAIR, Look.Slot.PATTERN,
                Look.Slot.HAIR_COLOR, Look.Slot.TOP_COLOR, Look.Slot.EYES, Look.Slot.SKIN, Look.Slot.BODY};
        return i == null ? order.length : Arrays.asList(order).indexOf(i.slot);
    }

    /** Lists the rewards. The first ones are the ones that can be used. */
    public static void fill(ViewGroup box, Loot l) {
        Context c = box.getContext();
        box.removeAllViews();
        int n = 0;
        for (String key : l.items) {
            Wardrobe.Item item = Wardrobe.byKey(key);
            if (item == null) {
                continue;
            }
            if (n++ == SHOWN) {
                row(box, R.drawable.ic_wardrobe, c.getResources().getQuantityString(R.plurals.reward_more,
                        l.items.size() - SHOWN, l.items.size() - SHOWN), null,
                        new Intent(c, WardrobeActivity.class));
                break;
            }
            picture(row(box, 0, Labels.item(c, item), c.getString(R.string.reward_item_of, WardrobeActivity.slotName(c, item.slot)),
                    WardrobeActivity.intent(c, item.slot)).image, item, LsmApp.from(c).settings().look());
        }
        if (l.pieces > 0) {
            row(box, R.drawable.ic_piece, c.getResources().getQuantityString(R.plurals.reward_pieces, l.pieces, l.pieces),
                    c.getString(R.string.reward_pieces_detail), new Intent(c, CollectionActivity.class));
        }
        for (Challenge g : l.goals) {
            row(box, R.drawable.ic_flag, Labels.challenge(c, g), c.getString(R.string.goal_finished), null);
        }
        for (String id : l.achievements) {
            row(box, R.drawable.ic_trophy, Labels.achievement(c, id), c.getString(R.string.reward_achievement), null);
        }
    }

    private static ItemRewardBinding row(ViewGroup box, int icon, String title, @Nullable String detail,
                                         @Nullable Intent open) {
        ItemRewardBinding r = ItemRewardBinding.inflate(LayoutInflater.from(box.getContext()), box, true);
        r.title.setText(title);
        r.detail.setText(detail);
        r.detail.setVisibility(detail == null ? View.GONE : View.VISIBLE);
        if (icon != 0) {
            int pad = Math.round(14 * box.getResources().getDisplayMetrics().density);
            // The padding of this view would also cut its background.
            r.image.setImageDrawable(new InsetDrawable(AppCompatResources.getDrawable(box.getContext(), icon), pad));
            r.image.setColorFilter(ContextCompat.getColor(box.getContext(), R.color.finger_thumb));
        }
        if (open != null) {
            r.getRoot().setOnClickListener(v -> v.getContext().startActivity(open));
        } else {
            r.getRoot().setForeground(null);
        }
        return r;
    }

    /** Shows an item as it would look on this signer. */
    static void picture(ImageView view, Wardrobe.Item item, Look base) {
        picture(view, item, base, 100);
    }

    /** @param dp side of the picture */
    public static void picture(ImageView view, Wardrobe.Item item, Look base, int dp) {
        view.setTag(null);
        view.setImageDrawable(null);
        view.setBackgroundResource(R.color.stage);
        if (item.slot == Look.Slot.PLACE) {
            Scenery.show(view, item.id);
            return;
        }
        if (item.slot == Look.Slot.EYES) {
            // Eyes are too small for a photograph of the whole face.
            view.setBackgroundColor(Paint3.swatch(item.id, 0));
            return;
        }
        Portraits p = Portraits.of(view.getContext());
        if (p == null) {
            return;
        }
        Look look = new Look(base);
        look.wear(item.slot, item.id);
        boolean body = item.slot == Look.Slot.TOP || item.slot == Look.Slot.TOP_COLOR || item.slot == Look.Slot.PATTERN;
        Portraits.Shot shot = new Portraits.Shot(null, 0).wearing(look)
                .frame(0, body ? 0.05f : 0.78f, body ? 0.62f : 0.46f, body ? 0.62f : 0.50f);
        if (item.slot == Look.Slot.BODY) {
            shot.frame(0, 0.42f, 0.70f, 0.78f);
        }
        int side = Math.round(dp * view.getResources().getDisplayMetrics().density);
        String key = item.key();
        view.setTag(key);
        p.request(view, shot, side, side, false, b -> {
            if (key.equals(view.getTag())) {
                view.setImageBitmap(b);
            }
        });
    }

    /** A short notice outside lessons. Only the most valuable news, the rest waits in its place. */
    public static void announce(Activity a, View root, @Nullable View anchor, List<String> achievements) {
        Loot l = collect(a, achievements, 0);
        if (l.isEmpty()) {
            return;
        }
        String text;
        Intent open = null;
        if (!l.items.isEmpty() && Wardrobe.byKey(l.items.get(0)) != null) {
            Wardrobe.Item item = Wardrobe.byKey(l.items.get(0));
            text = a.getString(R.string.reward_item) + ": " + Labels.item(a, item);
            open = WardrobeActivity.intent(a, item.slot);
        } else if (!l.achievements.isEmpty()) {
            text = a.getString(R.string.achievement_new, Labels.achievement(a, l.achievements.get(0)));
        } else {
            text = a.getString(R.string.goal_finished) + ": " + Labels.challenge(a, l.goals.get(0));
        }
        Sounds.play(a, Sounds.Effect.PRIZE);
        Snackbar s = Snackbar.make(root, text, Snackbar.LENGTH_LONG).setAnchorView(anchor);
        if (open != null) {
            Intent go = open;
            s.setAction(R.string.reward_see, v -> a.startActivity(go));
        }
        s.show();
    }
}
