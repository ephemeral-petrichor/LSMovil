package com.example.lsmovil.ui.explore;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.catalog.Catalog;
import com.example.lsmovil.catalog.Sign;
import com.example.lsmovil.catalog.SignKind;
import com.example.lsmovil.catalog.SignUnit;
import com.example.lsmovil.databinding.FragmentExploreBinding;
import com.example.lsmovil.databinding.ItemSignBinding;
import com.example.lsmovil.ui.Ui;
import com.example.lsmovil.ui.widget.SectionHeader;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Dictionary: every sign, with search and filters. */
public class ExploreFragment extends Fragment {
    private FragmentExploreBinding ui;
    private final Adapter adapter = new Adapter(this::fold);
    /** Words per row. */
    private int columns = 3;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        ui = FragmentExploreBinding.inflate(inflater, parent, false);
        return ui.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        Ui.insets(view, true, false);
        float cell = getResources().getDimension(R.dimen.grid_cell);
        GridLayoutManager grid = new GridLayoutManager(requireContext(), columns * (columns + 1));
        grid.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                // Letters and numbers are single hands and fit one more column than words.
                Object row = adapter.rows.get(position);
                return !(row instanceof Sign) ? grid.getSpanCount()
                        : ((Sign) row).kind == SignKind.WORD ? columns + 1 : columns;
            }
        });
        ui.list.setLayoutManager(grid);
        ui.list.setAdapter(adapter);
        ui.list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int fit = Math.max(2, (int) ((r - l - v.getPaddingLeft() - v.getPaddingRight()) / cell));
            if (fit != columns) {
                columns = fit;
                v.post(() -> grid.setSpanCount(fit * (fit + 1)));
            }
        });
        ui.search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                filter();
            }
        });
        ui.filters.setOnCheckedStateChangeListener((g, ids) -> filter());
        filter();
    }

    @Override
    public void onViewStateRestored(@Nullable Bundle state) {
        super.onViewStateRestored(state);
        filter();
    }

    private void filter() {
        if (ui == null) {
            return;
        }
        Catalog catalog = LsmApp.from(requireContext()).catalog();
        String query = Search.fold(String.valueOf(ui.search.getText()).trim());
        int chip = ui.filters.getCheckedChipId();
        SignKind kind = chip == R.id.filter_letters ? SignKind.LETTER : chip == R.id.filter_numbers
                ? SignKind.NUMBER : chip == R.id.filter_words ? SignKind.WORD : null;
        List<Object> rows = new ArrayList<>();
        if (kind == null || kind == SignKind.LETTER) {
            addGroup(rows, getString(R.string.filter_letters), catalog.ofKind(SignKind.LETTER), query);
        }
        if (kind == null || kind == SignKind.NUMBER) {
            addGroup(rows, getString(R.string.filter_numbers), catalog.ofKind(SignKind.NUMBER), query);
        }
        if (kind == null || kind == SignKind.WORD) {
            for (SignUnit unit : catalog.units()) {
                List<Sign> words = new ArrayList<>();
                for (String id : unit.signs) {
                    if (catalog.sign(id).kind == SignKind.WORD) {
                        words.add(catalog.sign(id));
                    }
                }
                addGroup(rows, unit.title, words, query);
            }
        }
        adapter.show(rows);
        ui.list.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
        ui.empty.getRoot().setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        ui.empty.title.setText(getString(R.string.search_empty, String.valueOf(ui.search.getText()).trim()));
        ui.empty.detail.setText(R.string.search_empty_detail);
    }

    /** Closes a group, or opens it again. It stays that way the next time. */
    private void fold(Group g) {
        LsmApp.from(requireContext()).settings().setFolded(g.key(), g.open);
        filter();
    }

    private void addGroup(List<Object> rows, String title, List<Sign> signs, String query) {
        List<Sign> found = new ArrayList<>();
        for (Sign s : signs) {
            if (Search.matches(s, title, query)) {
                found.add(s);
            }
        }
        if (!found.isEmpty()) {
            Set<String> folded = LsmApp.from(requireContext()).settings().folded();
            // Somebody who searches wants to see what was found.
            boolean search = !query.isEmpty();
            Group g = new Group(title, found.size(), search || !folded.contains(Group.key(title)), !search);
            rows.add(g);
            if (g.open) {
                rows.addAll(found);
            }
        }
    }

    @Override
    public void onDestroyView() {
        ui.list.setAdapter(null);
        ui = null;
        super.onDestroyView();
    }

    /** Title of a group of signs. */
    private static final class Group {
        final String title;
        final int count;
        final boolean open, folds;

        Group(String title, int count, boolean open, boolean folds) {
            this.title = title;
            this.count = count;
            this.open = open;
            this.folds = folds;
        }

        static String key(String title) {
            return "explore:" + title;
        }

        String key() {
            return key(title);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Group && ((Group) o).title.equals(title) && ((Group) o).count == count
                    && ((Group) o).open == open && ((Group) o).folds == folds;
        }

        @Override
        public int hashCode() {
            return title.hashCode();
        }
    }

    private interface OnFold {
        void onFold(Group g);
    }

    private static final class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private List<Object> rows = new ArrayList<>();
        private final OnFold onFold;

        Adapter(OnFold onFold) {
            this.onFold = onFold;
        }

        void show(List<Object> next) {
            if (next.equals(rows)) {
                return;
            }
            List<Object> old = rows;
            rows = next;
            DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override
                public int getOldListSize() {
                    return old.size();
                }

                @Override
                public int getNewListSize() {
                    return next.size();
                }

                @Override
                public boolean areItemsTheSame(int a, int b) {
                    Object x = old.get(a), y = next.get(b);
                    return x instanceof Group && y instanceof Group ? ((Group) x).title.equals(((Group) y).title) : x.equals(y);
                }

                @Override
                public boolean areContentsTheSame(int a, int b) {
                    return old.get(a).equals(next.get(b));
                }

                @Override
                public Object getChangePayload(int a, int b) {
                    // The same title stays and only its arrow turns.
                    return Boolean.TRUE;
                }
            }, false).dispatchUpdatesTo(this);
        }

        @Override
        public int getItemViewType(int position) {
            return rows.get(position) instanceof Sign ? 1 : 0;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            LayoutInflater in = LayoutInflater.from(parent.getContext());
            if (type == 0) {
                return new RecyclerView.ViewHolder(in.inflate(R.layout.item_section, parent, false)) {
                };
            }
            return new SignHolder(ItemSignBinding.inflate(in, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position, @NonNull List<Object> changes) {
            bind(h, position, !changes.isEmpty());
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
            bind(h, position, false);
        }

        private void bind(RecyclerView.ViewHolder h, int position, boolean animate) {
            Object row = rows.get(position);
            if (row instanceof Sign) {
                SignCard.bind(((SignHolder) h).card, (Sign) row, v -> v.getContext()
                        .startActivity(SignActivity.intent(v.getContext(), ((Sign) row).id)));
            } else {
                Group g = (Group) row;
                SectionHeader title = (SectionHeader) h.itemView;
                title.setText(title.getContext().getString(R.string.section_count, g.title, g.count));
                title.setOpen(g.open, animate);
                title.setOnClickListener(g.folds ? v -> onFold.onFold(g) : null);
                title.setClickable(g.folds);
            }
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }

    private static final class SignHolder extends RecyclerView.ViewHolder {
        final ItemSignBinding card;

        SignHolder(ItemSignBinding card) {
            super(card.getRoot());
            this.card = card;
        }
    }
}
