package com.example.lsmovil.ui.home;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.SimpleItemAnimator;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.databinding.FragmentListBinding;
import com.example.lsmovil.ui.MainActivity;
import com.example.lsmovil.ui.Ui;

/** The learning path. */
public class HomeFragment extends Fragment {
    private FragmentListBinding ui;
    private PathAdapter adapter;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        ui = FragmentListBinding.inflate(inflater, parent, false);
        return ui.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        Ui.insets(view, true, false);
        LsmApp app = LsmApp.from(requireContext());
        adapter = new PathAdapter((MainActivity) requireActivity(), app.catalog());
        ui.list.setLayoutManager(new LinearLayoutManager(requireContext()));
        ((SimpleItemAnimator) ui.list.getItemAnimator()).setSupportsChangeAnimations(false);
        ui.list.setAdapter(adapter);
        app.progress().observe().observe(getViewLifecycleOwner(), adapter::show);
    }

    @Override
    public void onResume() {
        super.onResume();
        // The day may have changed while the app was in the background.
        adapter.show(LsmApp.from(requireContext()).progress().get());
    }

    @Override
    public void onDestroyView() {
        ui.list.setAdapter(null);
        ui = null;
        super.onDestroyView();
    }
}
