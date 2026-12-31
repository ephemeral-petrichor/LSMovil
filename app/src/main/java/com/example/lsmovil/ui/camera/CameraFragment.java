package com.example.lsmovil.ui.camera;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.util.Size;
import android.view.Display;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.core.resolutionselector.AspectRatioStrategy;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.example.lsmovil.LsmApp;
import com.example.lsmovil.R;
import com.example.lsmovil.databinding.FragmentCameraBinding;
import com.example.lsmovil.vision.Finger;
import com.example.lsmovil.vision.HandTracker;
import com.example.lsmovil.vision.Scene;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.concurrent.ExecutionException;

/** Camera preview with hand tracking, including permission, loading and error states. */
public class CameraFragment extends Fragment implements HandTracker.Listener {

    /** Implemented by the parent fragment. */
    public interface Host {
        /** Called on a background thread for every analyzed image. */
        void onCameraScene(@NonNull Scene scene);
    }

    private static final String ARG_BODY = "body";

    /** @param body whether the sign needs both hands and the face, or only one hand */
    public static CameraFragment of(boolean body) {
        CameraFragment f = new CameraFragment();
        Bundle b = new Bundle();
        b.putBoolean(ARG_BODY, body);
        f.setArguments(b);
        return f;
    }

    private FragmentCameraBinding ui;
    private HandTracker tracker;
    private ProcessCameraProvider provider;
    private Preview preview;
    private ImageAnalysis analysis;
    private boolean backCamera;
    private boolean ready;
    private volatile Host host;
    private ActivityResultLauncher<String> permission;

    @Override
    public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        host = (Host) requireParentFragment();
        permission = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            LsmApp.from(requireContext()).settings().setCameraAsked();
            if (ui != null) {
                refresh();
            }
        });
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        ui = FragmentCameraBinding.inflate(inflater, parent, false);
        return ui.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        backCamera = LsmApp.from(requireContext()).settings().backCamera();
        ui.switchCamera.setOnClickListener(v -> {
            backCamera = !backCamera;
            LsmApp.from(requireContext()).settings().setBackCamera(backCamera);
            showHands(null, null, false);
            bind();
        });
    }

    /**
     * Turning the phone from one landscape side to the other does not recreate the screen, so the
     * camera would keep analyzing the image upside down.
     */
    private final DisplayManager.DisplayListener rotation = new DisplayManager.DisplayListener() {
        @Override
        public void onDisplayAdded(int id) {
        }

        @Override
        public void onDisplayRemoved(int id) {
        }

        @Override
        public void onDisplayChanged(int id) {
            Display display = ui == null ? null : ui.getRoot().getDisplay();
            if (display != null && display.getDisplayId() == id && analysis != null) {
                analysis.setTargetRotation(display.getRotation());
                preview.setTargetRotation(display.getRotation());
            }
        }
    };

    @Override
    public void onStart() {
        super.onStart();
        requireContext().getSystemService(DisplayManager.class).registerDisplayListener(rotation, null);
        // The permission can change in the phone settings while the app is in the background.
        refresh();
    }

    @Override
    public void onStop() {
        requireContext().getSystemService(DisplayManager.class).unregisterDisplayListener(rotation);
        super.onStop();
    }

    private boolean allowed() {
        return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void refresh() {
        PackageManager pm = requireContext().getPackageManager();
        if (!pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            message(R.drawable.mascota_piensa, R.string.camera_none, R.string.camera_none_detail, 0, null);
        } else if (allowed()) {
            if (tracker == null) {
                start();
            }
        } else {
            boolean blocked = LsmApp.from(requireContext()).settings().cameraAsked()
                    && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
            if (blocked) {
                message(R.drawable.mascota_camara, R.string.camera_needed, R.string.camera_blocked_detail,
                        R.string.camera_settings, () -> startActivity(new Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", requireContext().getPackageName(), null))));
            } else {
                message(R.drawable.mascota_camara, R.string.camera_needed, R.string.camera_needed_detail,
                        R.string.camera_allow, () -> permission.launch(Manifest.permission.CAMERA));
            }
        }
    }

    private void start() {
        message(0, R.string.camera_loading, 0, 0, null);
        ready = false;
        tracker = new HandTracker(requireContext(), requireArguments().getBoolean(ARG_BODY), this);
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(requireContext());
        future.addListener(() -> {
            if (ui == null) {
                return;
            }
            try {
                provider = future.get();
                bind();
            } catch (ExecutionException | InterruptedException e) {
                cameraFailed(e);
            }
        }, ContextCompat.getMainExecutor(requireContext()));
    }

    private void bind() {
        if (provider == null || tracker == null || ui == null) {
            return;
        }
        try {
            boolean front = provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA);
            boolean back = provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA);
            if (backCamera ? !back : !front) {
                backCamera = !backCamera;
            }
            ui.switchCamera.setVisibility(front && back ? View.VISIBLE : View.GONE);

            // Preview and analysis share the 4:3 shape so the drawing matches the image.
            preview = new Preview.Builder().setResolutionSelector(new ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .build()).build();
            preview.setSurfaceProvider(ui.preview.getSurfaceProvider());
            analysis = new ImageAnalysis.Builder()
                    .setResolutionSelector(new ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                            .setResolutionStrategy(new ResolutionStrategy(new Size(640, 480),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                            .build())
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setOutputImageRotationEnabled(true)
                    .build();
            analysis.setAnalyzer(tracker.executor(), tracker);
            provider.unbindAll();
            provider.bindToLifecycle(getViewLifecycleOwner(), backCamera
                    ? CameraSelector.DEFAULT_BACK_CAMERA : CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis);
        } catch (Exception e) {
            cameraFailed(e);
        }
    }

    private void cameraFailed(Exception e) {
        Log.e("Camera", "Camera could not start", e);
        stop();
        message(R.drawable.mascota_piensa, R.string.camera_error, R.string.camera_error_detail,
                R.string.retry, this::refresh);
    }

    private void stop() {
        if (provider != null) {
            provider.unbindAll();
        }
        if (tracker != null) {
            tracker.close();
            tracker = null;
        }
    }

    @Override
    public void onScene(Scene scene) {
        Host h = host;
        if (h != null) {
            h.onCameraScene(scene);
        }
        if (!ready) {
            ready = true;
            post(() -> ui.message.setVisibility(View.GONE));
        }
    }

    @Override
    public void onTrackerError() {
        post(() -> {
            stop();
            message(R.drawable.mascota_piensa, R.string.tracker_error, R.string.tracker_error_detail,
                    R.string.retry, this::refresh);
        });
    }

    private void post(Runnable r) {
        FragmentCameraBinding b = ui;
        if (b != null) {
            b.getRoot().post(() -> {
                if (ui != null) {
                    r.run();
                }
            });
        }
    }

    /** Draws the hands over the image. Main thread. */
    public void showHands(@Nullable Scene scene, @Nullable Finger highlight, boolean success) {
        if (ui != null) {
            ui.overlay.show(scene, !backCamera, highlight, success);
        }
    }

    private void message(int image, int title, int detail, int action, Runnable onAction) {
        ui.message.setVisibility(View.VISIBLE);
        ui.messageImage.setVisibility(image == 0 ? View.GONE : View.VISIBLE);
        if (image != 0) {
            ui.messageImage.setImageResource(image);
        }
        ui.messageTitle.setText(title);
        ui.messageDetail.setVisibility(detail == 0 ? View.GONE : View.VISIBLE);
        if (detail != 0) {
            ui.messageDetail.setText(detail);
        }
        ui.messageAction.setVisibility(action == 0 ? View.GONE : View.VISIBLE);
        if (action != 0) {
            ui.messageAction.setText(action);
            ui.messageAction.setOnClickListener(v -> onAction.run());
        }
    }

    @Override
    public void onDestroyView() {
        stop();
        provider = null;
        ui = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        host = null;
        super.onDestroy();
    }
}
