package com.zebra.tc22rartest;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Display;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;

/** Standard CameraX preview, for comparing orientation against the ARCore tab. */
public class CameraXActivity extends ComponentActivity {
    private PreviewView previewView;
    private TextView infoView;

    private final androidx.activity.result.ActivityResultLauncher<String> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) startCamera(); else infoView.setText("Camera permission denied");
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_camerax);
        previewView = findViewById(R.id.previewView);
        infoView = findViewById(R.id.info);
        TabBar.setup(this, true);
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera();
        else permissionLauncher.launch(Manifest.permission.CAMERA);
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                provider.unbindAll();
                Camera camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview);
                // Resolution info becomes available once the surface request has been served.
                previewView.postDelayed(() -> showInfo(camera, preview), 1000);
            } catch (Exception e) {
                infoView.setText("CameraX error: " + e);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void showInfo(Camera camera, Preview preview) {
        Display d = getDisplay();
        int rot = d != null ? d.getRotation() * 90 : -1;
        androidx.camera.core.ResolutionInfo ri = preview.getResolutionInfo();
        infoView.setText(Build.MANUFACTURER + " " + Build.MODEL + " (Android " + Build.VERSION.RELEASE + ")\n"
                + "CameraX standard preview (PreviewView)\n"
                + "displayRotation=" + rot + "\n"
                + "sensorRotationDegrees=" + camera.getCameraInfo().getSensorRotationDegrees() + "\n"
                + (ri != null ? "preview res=" + ri.getResolution() + " rotationDegrees=" + ri.getRotationDegrees()
                        : "preview res=n/a"));
    }
}
