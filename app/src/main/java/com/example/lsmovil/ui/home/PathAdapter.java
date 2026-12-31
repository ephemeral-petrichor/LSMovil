package com.example.lsmovil.ui.home;

import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignUnit;
import com.example.lsmovil.data.Days;
import com.example.lsmovil.databinding.ItemGoalBinding;
import com.example.lsmovil.databinding.ItemHomeHeaderBinding;
import com.example.lsmovil.databinding.ItemLessonButtonBinding;
import com.example.lsmovil.databinding.ItemUnitBinding;
import com.example.lsmovil.domain.Challenge;
import com.example.lsmovil.domain.LearnerState;
import com.example.lsmovil.domain.LessonPlanner;
import com.example.lsmovil.domain.Look;
import com.example.lsmovil.domain.Skill;
import com.example.lsmovil.domain.Streak;
import com.example.lsmovil.domain.Wardrobe;
import com.example.lsmovil.three.Scenery;
import com.example.lsmovil.ui.MainActivity;
import com.example.lsmovil.ui.explore.SignActivity;
import com.example.lsmovil.ui.lesson.LessonActivity;
import com.example.lsmovil.ui.practice.FlashActivity;
import com.example.lsmovil.ui.rewards.CollectionActivity;
import com.example.lsmovil.ui.rewards.Rewards;
import com.example.lsmovil.ui.rewards.WardrobeActivity;
import com.example.lsmovil.ui.together.PairActivity;
import com.example.lsmovil.ui.together.WriteMessageActivity;
import com.example.lsmovil.ui.widget.Labels;
import com.example.lsmovil.ui.widget.MasteryTile;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Today's summary at the top, then one stop per unit. */
final class PathAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private final MainActivity host;
    private final Catalog catalog;
    private final LessonPlanner planner;
    private LearnerState state = new LearnerState();
    /** Unit and lesson to do next, or null when the path is complete. */
    private int[] next;

    PathAdapter(MainActivity host, Catalog catalog) {
        this.host = host;
        this.catalog = catalog;
        planner = new LessonPlanner(catalog, new Random());
        next = planner.next(state);
    }

    void show(LearnerState s) {
        state = s;
        next = planner.next(s);
        notifyItemRangeChanged(0, getItemCount());
    }

    @Override
    public int getItemCount() {
        return catalog.units().size() + 1;
    }

    @Override
    public int getItemViewType(int position) {
        return position == 0 ? 0 : 1;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater in = LayoutInflater.from(parent.getContext());
        return type == 0 ? new Header(ItemHomeHeaderBinding.inflate(in, parent, false))
                : new Stop(ItemUnitBinding.inflate(in, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
        if (position == 0) {
            ((Header) h).bind();
        } else {
            ((Stop) h).bind(position - 1);
        }
    }

    private final class Header extends RecyclerView.ViewHolder {
        private final ItemHomeHeaderBinding ui;
        private String shownSign;

        Header(ItemHomeHeaderBinding ui) {
            super(ui.getRoot());
            this.ui = ui;
        }

        void bind() {
            Context c = itemView.getContext();
            long today = Days.today();
            Streak streak = Streak.of(state.activity(), today);
            ui.streak.setText(Labels.rhythm(c, state, streak));
            ui.week.bind(state, streak);
            int done = state.activityOn(today);
            ui.goalText.setText(done >= state.dailyGoal ? c.getString(R.string.goal_done, done)
                    : c.getString(R.string.goal_progress, done, state.dailyGoal));
            ui.goalBar.setMax(state.dailyGoal);
            ui.goalBar.setProgressCompat(Math.min(done, state.dailyGoal), false);

            int due = distinctDue(today);
            String sign;
            if (next != null) {
                SignUnit unit = catalog.units().get(next[0]);
                List<List<String>> lessons = unit.lessons();
                List<String> lesson = lessons.get(next[1]);
                sign = lesson.get(0);
                ui.nextTitle.setText(c.getString(state.knownCount() == 0 ? R.string.next_lesson_first
                        : R.string.next_lesson, unit.title));
                ui.nextDetail.setText(c.getString(R.string.next_lesson_detail, next[1] + 1, lessons.size(),
                        names(lesson)));
                ui.start.setText(R.string.start_lesson);
                ui.start.setOnClickListener(v -> c.startActivity(LessonActivity.lesson(c, unit.id, next[1])));
            } else {
                sign = catalog.all().get((int) Math.floorMod(today, (long) catalog.all().size())).id;
                ui.nextTitle.setText(R.string.path_done);
                ui.nextDetail.setText(R.string.path_done_detail);
                ui.start.setText(R.string.start_review);
                ui.start.setOnClickListener(v -> c.startActivity(LessonActivity.review(c)));
            }
            if (!sign.equals(shownSign)) {
                shownSign = sign;
                ui.window.setSign(sign);
            }
            ui.review.setVisibility(next != null && due > 0 ? View.VISIBLE : View.GONE);
            ui.review.setText(c.getResources().getQuantityString(R.plurals.review_due, due, due));
            ui.review.setOnClickListener(v -> c.startActivity(LessonActivity.review(c)));
            boolean wardrobe = Rewards.wardrobe(c);
            ui.wardrobe.setVisibility(wardrobe ? View.VISIBLE : View.GONE);
            ui.wardrobe.setOnClickListener(v -> c.startActivity(new Intent(c, WardrobeActivity.class)));
            goals(c, today, wardrobe);
            int best = LsmApp.from(c).settings().flashBest();
            ui.flashDetail.setText(best == 0 ? c.getString(R.string.flash_new) : c.getString(R.string.flash_best, best));
            ui.flash.setOnClickListener(v -> c.startActivity(FlashActivity.intent(c, false)));
            ui.collectionDetail.setText(c.getString(R.string.count_of, state.knownCount(), catalog.all().size()));
            ui.collection.setOnClickListener(v -> c.startActivity(new Intent(c, CollectionActivity.class)));
        }

        private void goals(Context c, long today, boolean wardrobe) {
            List<Challenge> goals = Challenge.of(today);
            ItemGoalBinding[] rows = {ui.goal1, ui.goal2, ui.goal3};
            int done = 0;
            for (int i = 0; i < rows.length; i++) {
                Challenge g = goals.get(i);
                ItemGoalBinding row = rows[i];
                boolean ok = g.finished(state, today);
                done += ok ? 1 : 0;
                int n = g.progress(state, today);
                row.name.setText(Labels.challenge(c, g));
                row.icon.setImageResource(ok ? R.drawable.ic_check : icon(g));
                row.icon.setBackgroundResource(ok ? R.drawable.bg_node_done : R.drawable.bg_node);
                row.icon.setColorFilter(MaterialColors.getColor(row.icon, ok
                        ? com.google.android.material.R.attr.colorOnTertiary
                        : com.google.android.material.R.attr.colorOnSurfaceVariant));
                row.bar.setVisibility(ok || g.total == 1 ? View.GONE : View.VISIBLE);
                row.bar.setMax(g.total);
                row.bar.setProgressCompat(n, false);
                row.count.setVisibility(ok || g.total == 1 ? View.GONE : View.VISIBLE);
                row.count.setText(c.getString(R.string.count_of, n, g.total));
                row.getRoot().setContentDescription(ok ? c.getString(R.string.goal_finished) + ": "
                        + Labels.challenge(c, g) : null);
                row.getRoot().setOnClickListener(ok ? null : v -> start(c, g));
                row.getRoot().setClickable(!ok);
            }
            ui.goalsCount.setText(done == rows.length ? c.getString(R.string.goals_done)
                    : c.getString(R.string.count_of, done, rows.length));
            Wardrobe.Item prize = null;
            for (Wardrobe.Item i : Wardrobe.of(Look.Slot.PLACE)) {
                if (prize == null && i.need == Wardrobe.Need.CHALLENGES && !Wardrobe.open(i, catalog, state)) {
                    prize = i;
                }
            }
            ui.prize.setVisibility(prize == null || !wardrobe ? View.GONE : View.VISIBLE);
            if (prize != null && wardrobe) {
                int[] p = Wardrobe.progress(prize, catalog, state);
                Scenery.show(ui.prizeImage, prize.id);
                ui.prizeTitle.setText(c.getString(R.string.prize_next, Labels.item(c, prize)));
                ui.prizeDetail.setText(c.getString(R.string.prize_progress, p[0], p[1]));
                ui.prizeBar.setMax(p[1]);
                ui.prizeBar.setProgressCompat(p[0], false);
                ui.prize.setOnClickListener(v -> c.startActivity(WardrobeActivity.intent(c, Look.Slot.PLACE)));
            }
        }

        private int icon(Challenge g) {
            switch (g) {
                case MAKE:
                case SPELL:
                    return R.drawable.ic_spell;
                case FLASH:
                    return R.drawable.ic_flash;
                case PAIRS:
                    return R.drawable.ic_together;
                case WRITE:
                    return R.drawable.ic_message;
                default:
                    return R.drawable.ic_flag;
            }
        }

        /** Goes to the place where the goal can be done. */
        private void start(Context c, Challenge g) {
            switch (g) {
                case MAKE:
                case SPELL:
                    host.showSpell();
                    break;
                case FLASH:
                case READ:
                    c.startActivity(FlashActivity.intent(c, g == Challenge.READ));
                    break;
                case PAIRS:
                    c.startActivity(new Intent(c, PairActivity.class));
                    break;
                case WRITE:
                    c.startActivity(new Intent(c, WriteMessageActivity.class));
                    break;
                default:
                    ui.start.performClick();
            }
        }

        private int distinctDue(long today) {
            Set<String> ids = new HashSet<>();
            for (String[] d : planner.due(state, today)) {
                ids.add(d[0]);
            }
            return ids.size();
        }

        private String names(List<String> ids) {
            StringBuilder out = new StringBuilder();
            for (String id : ids) {
                out.append(out.length() == 0 ? "" : ", ").append(catalog.sign(id).label);
            }
            return out.toString();
        }
    }

    private final class Stop extends RecyclerView.ViewHolder {
        private final ItemUnitBinding ui;

        Stop(ItemUnitBinding ui) {
            super(ui.getRoot());
            this.ui = ui;
        }

        void bind(int index) {
            Context c = itemView.getContext();
            SignUnit unit = catalog.units().get(index);
            int known = 0;
            for (String id : unit.signs) {
                known += state.knows(id) ? 1 : 0;
            }
            boolean done = known == unit.signs.size();
            boolean now = next != null && next[0] == index;
            ui.lineTop.setVisibility(index == 0 ? View.INVISIBLE : View.VISIBLE);
            ui.lineBottom.setVisibility(index == catalog.units().size() - 1 ? View.INVISIBLE : View.VISIBLE);
            ui.node.setText(done ? "" : String.valueOf(index + 1));
            ui.node.setBackgroundResource(done ? R.drawable.bg_node_done
                    : now ? R.drawable.bg_node_now : R.drawable.bg_node);
            ui.node.setForeground(done ? tintedCheck(c) : null);
            ui.node.setTextColor(MaterialColors.getColor(ui.node, now
                    ? com.google.android.material.R.attr.colorOnPrimary
                    : com.google.android.material.R.attr.colorOnSurfaceVariant));
            ui.title.setText(unit.title);
            ui.title.setContentDescription(c.getString(R.string.unit_description, unit.title, known,
                    unit.signs.size()));
            ui.subtitle.setText(unit.subtitle);

            while (ui.tiles.getChildCount() > unit.signs.size()) {
                ui.tiles.removeViewAt(ui.tiles.getChildCount() - 1);
            }
            while (ui.tiles.getChildCount() < unit.signs.size()) {
                ui.tiles.addView(new MasteryTile(c), new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            for (int i = 0; i < unit.signs.size(); i++) {
                Sign s = catalog.sign(unit.signs.get(i));
                MasteryTile tile = (MasteryTile) ui.tiles.getChildAt(i);
                tile.bind(s, state.get(s.id, Skill.RECOGNIZE).box);
                tile.setOnClickListener(v -> c.startActivity(SignActivity.intent(c, s.id)));
            }

            int lessons = unit.lessons().size();
            ui.lessons.removeAllViews();
            for (int l = 0; l < lessons; l++) {
                int lesson = l;
                MaterialButton b = ItemLessonButtonBinding.inflate(LayoutInflater.from(c), ui.lessons, false)
                        .getRoot();
                b.setText(lessons == 1 ? c.getString(R.string.lesson_only) : c.getString(R.string.lesson_n, l + 1));
                b.setContentDescription(c.getString(R.string.lesson_description, unit.title, l + 1));
                if (allKnown(unit.lessons().get(l))) {
                    b.setIconResource(R.drawable.ic_check);
                }
                b.setOnClickListener(v -> c.startActivity(LessonActivity.lesson(c, unit.id, lesson)));
                ui.lessons.addView(b);
            }
        }

        private boolean allKnown(List<String> ids) {
            for (String id : ids) {
                if (!state.knows(id)) {
                    return false;
                }
            }
            return true;
        }

        private android.graphics.drawable.Drawable tintedCheck(Context c) {
            android.graphics.drawable.Drawable d = androidx.core.content.ContextCompat
                    .getDrawable(c, R.drawable.ic_check).mutate();
            d.setTint(MaterialColors.getColor(ui.node, com.google.android.material.R.attr.colorOnTertiary));
            return d;
        }
    }
}
