package com.zebra.tc22rartest;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.display.DisplayManager;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.os.Bundle;
import android.view.Display;
import android.view.Surface;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.google.ar.core.ArCoreApk;
import com.google.ar.core.Camera;
import com.google.ar.core.Coordinates2d;
import com.google.ar.core.Frame;
import com.google.ar.core.Session;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Minimal ARCore camera-orientation test: renders the ARCore camera feed full screen
 * and overlays diagnostics (display rotation, sensor orientation, camera pose).
 */
public class MainActivity extends android.app.Activity implements GLSurfaceView.Renderer, DisplayManager.DisplayListener {
    private GLSurfaceView surfaceView;
    private TextView infoView;
    private Session session;
    private boolean installRequested;
    private volatile boolean viewportChanged;
    private int viewportWidth, viewportHeight;
    private volatile String status = "";
    private String sensorInfo = "";
    private volatile String arCoreRotationInfo = "";

    // Background renderer state
    private int textureId, program, posAttr, texAttr, samplerUniform;
    private final float[] quadCoords = {-1f, -1f, -1f, +1f, +1f, -1f, +1f, +1f};
    private FloatBuffer quadBuf, texBuf;

    private static final String VS =
            "attribute vec4 a_Position; attribute vec2 a_TexCoord; varying vec2 v_TexCoord;\n"
          + "void main(){ gl_Position = a_Position; v_TexCoord = a_TexCoord; }";
    private static final String FS =
            "#extension GL_OES_EGL_image_external : require\nprecision mediump float;\n"
          + "varying vec2 v_TexCoord; uniform samplerExternalOES sTexture;\n"
          + "void main(){ gl_FragColor = texture2D(sTexture, v_TexCoord); }";

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        surfaceView = findViewById(R.id.surfaceview);
        infoView = findViewById(R.id.info);
        TabBar.setup(this, false);
        surfaceView.setPreserveEGLContextOnPause(true);
        surfaceView.setEGLContextClientVersion(2);
        surfaceView.setEGLConfigChooser(8, 8, 8, 8, 16, 0);
        surfaceView.setRenderer(this);
        surfaceView.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        surfaceView.setWillNotDraw(false);
        ((DisplayManager) getSystemService(Context.DISPLAY_SERVICE)).registerDisplayListener(this, null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (session == null) {
            try {
                switch (ArCoreApk.getInstance().requestInstall(this, !installRequested)) {
                    case INSTALL_REQUESTED:
                        installRequested = true;
                        return;
                    case INSTALLED:
                        break;
                }
                if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.CAMERA}, 0);
                    return;
                }
                session = new Session(this);
                CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
                String camId = session.getCameraConfig().getCameraId();
                CameraCharacteristics cc = cm.getCameraCharacteristics(camId);
                Integer so = cc.get(CameraCharacteristics.SENSOR_ORIENTATION);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                sensorInfo = "cameraId=" + camId + " sensorOrientation=" + so
                        + " facing=" + (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK ? "BACK" : "FRONT/EXT")
                        + "\ncameraImage=" + session.getCameraConfig().getImageSize();
            } catch (Exception e) {
                status = "Session error: " + e;
                infoView.setText(status);
                return;
            }
        }
        try {
            session.resume();
        } catch (Exception e) {
            status = "Resume error: " + e;
            infoView.setText(status);
            session = null;
            return;
        }
        surfaceView.onResume();
        viewportChanged = true;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (grantResults.length == 0 || grantResults[0] != PackageManager.PERMISSION_GRANTED) {
            infoView.setText("Camera permission denied");
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (session != null) {
            surfaceView.onPause();
            session.pause();
        }
    }

    @Override
    protected void onDestroy() {
        ((DisplayManager) getSystemService(Context.DISPLAY_SERVICE)).unregisterDisplayListener(this);
        if (session != null) { session.close(); session = null; }
        super.onDestroy();
    }

    @Override public void onDisplayAdded(int id) {}
    @Override public void onDisplayRemoved(int id) {}
    @Override public void onDisplayChanged(int id) { viewportChanged = true; }

    // ---- GL ----
    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES20.glClearColor(0.1f, 0.1f, 0.1f, 1f);
        int[] tex = new int[1];
        GLES20.glGenTextures(1, tex, 0);
        textureId = tex[0];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);

        program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, compile(GLES20.GL_VERTEX_SHADER, VS));
        GLES20.glAttachShader(program, compile(GLES20.GL_FRAGMENT_SHADER, FS));
        GLES20.glLinkProgram(program);
        posAttr = GLES20.glGetAttribLocation(program, "a_Position");
        texAttr = GLES20.glGetAttribLocation(program, "a_TexCoord");
        samplerUniform = GLES20.glGetUniformLocation(program, "sTexture");

        quadBuf = ByteBuffer.allocateDirect(quadCoords.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quadBuf.put(quadCoords).position(0);
        texBuf = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        if (session != null) session.setCameraTextureName(textureId);
    }

    private static int compile(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        return s;
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        viewportWidth = width;
        viewportHeight = height;
        viewportChanged = true;
        GLES20.glViewport(0, 0, width, height);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        if (session == null) return;
        session.setCameraTextureName(textureId);
        if (viewportChanged) {
            Display d = getDisplay();
            int rotation = d != null ? d.getRotation() : Surface.ROTATION_0;
            session.setDisplayGeometry(rotation, viewportWidth, viewportHeight);
            viewportChanged = false;
        }
        try {
            Frame frame = session.update();
            Camera camera = frame.getCamera();
            // Always recompute: cheap, and avoids relying on hasDisplayGeometryChanged()
            frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, quadBuf,
                    Coordinates2d.TEXTURE_NORMALIZED, texBuf);
            computeArCoreRotation();

            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            GLES20.glDepthMask(false);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
            GLES20.glUseProgram(program);
            GLES20.glUniform1i(samplerUniform, 0);
            quadBuf.position(0); texBuf.position(0);
            GLES20.glVertexAttribPointer(posAttr, 2, GLES20.GL_FLOAT, false, 0, quadBuf);
            GLES20.glVertexAttribPointer(texAttr, 2, GLES20.GL_FLOAT, false, 0, texBuf);
            GLES20.glEnableVertexAttribArray(posAttr);
            GLES20.glEnableVertexAttribArray(texAttr);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(posAttr);
            GLES20.glDisableVertexAttribArray(texAttr);
            GLES20.glDepthMask(true);

            updateInfo(camera, frame);
        } catch (Exception e) {
            status = "update error: " + e;
            runOnUiThread(() -> infoView.setText(status));
        }
    }

    /**
     * Infers the rotation ARCore applies to the camera image from the texture coordinates it returns for
     * the screen corners (quad order: (-1,-1), (-1,+1), (+1,-1), (+1,+1)). The angle is that of the
     * screen-right direction in texture space; the absolute value depends on ARCore's texture convention, so
     * compare it between devices: if ARCore honoured SENSOR_ORIENTATION, a 90 vs 270 device differ by 180.
     */
    private void computeArCoreRotation() {
        float rightU = texBuf.get(4) - texBuf.get(0), rightV = texBuf.get(5) - texBuf.get(1);
        float upU = texBuf.get(2) - texBuf.get(0), upV = texBuf.get(3) - texBuf.get(1);
        int angle = (int) (Math.round(Math.toDegrees(Math.atan2(rightV, rightU)) / 90.0) * 90);
        angle = ((angle % 360) + 360) % 360;
        arCoreRotationInfo = String.format(java.util.Locale.US,
                "ARCore texAngle=%d deg\nscreen-right->tex(%.2f,%.2f) screen-up->tex(%.2f,%.2f)",
                angle, rightU, rightV, upU, upV);
    }

    private void updateInfo(Camera camera, Frame frame) {
        Display d = getDisplay();
        int rot = d != null ? d.getRotation() * 90 : -1;
        float[] t = camera.getPose().getTranslation();
        float[] q = camera.getPose().getRotationQuaternion();
        String text = Build.MANUFACTURER + " " + Build.MODEL + " (Android " + Build.VERSION.RELEASE + ")\n"
                + "displayRotation=" + rot + "  surface=" + viewportWidth + "x" + viewportHeight
                + "  cfgOrientation=" + getResources().getConfiguration().orientation + "\n"
                + sensorInfo + "\n"
                + arCoreRotationInfo + "\n"
                + "tracking=" + camera.getTrackingState() + " " + camera.getTrackingFailureReason() + "\n"
                + String.format("pos=(%.2f, %.2f, %.2f)\nquat=(%.2f, %.2f, %.2f, %.2f)", t[0], t[1], t[2], q[0], q[1], q[2], q[3]);
        runOnUiThread(() -> infoView.setText(text));
    }
}
