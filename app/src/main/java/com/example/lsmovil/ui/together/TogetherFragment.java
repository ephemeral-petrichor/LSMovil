package com.example.lsmovil.ui.together;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.lsmovil.R;
import com.example.lsmovil.databinding.FragmentTogetherBinding;
import com.example.lsmovil.databinding.ItemActionBinding;
import com.example.lsmovil.ui.MainActivity;
import com.example.lsmovil.ui.Ui;

/** Everything that needs another person. Nothing here needs an account or the internet. */
public class TogetherFragment extends Fragment {
    private static final String HEADER_SIGN = "W_nosotros";
    private FragmentTogetherBinding ui;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        ui = FragmentTogetherBinding.inflate(inflater, parent, false);
        return ui.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        Ui.insets(view, true, false);
        ui.window.setSign(HEADER_SIGN);
        ui.pair.setOnClickListener(v -> open(PairActivity.class));
        action(ui.write, R.drawable.ic_message, R.string.write_title, R.string.write_detail,
                v -> open(WriteMessageActivity.class));
        action(ui.read, R.drawable.ic_paste, R.string.read_title, R.string.read_detail,
                v -> open(ReadMessageActivity.class));
        action(ui.video, R.drawable.ic_movie, R.string.video_title, R.string.video_help,
                v -> ((MainActivity) requireActivity()).showExplore());
    }

    private static void action(ItemActionBinding row, int icon, int title, int detail, View.OnClickListener l) {
        row.icon.setImageResource(icon);
        row.title.setText(title);
        row.detail.setText(detail);
        row.getRoot().setOnClickListener(l);
    }

    private void open(Class<?> screen) {
        startActivity(new Intent(requireContext(), screen));
    }

    @Override
    public void onDestroyView() {
        ui = null;
        super.onDestroyView();
    }
}
