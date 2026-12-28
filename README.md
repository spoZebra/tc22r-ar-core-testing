# TC22R: ARCore camera image appears upside down

Test app and findings for the ARCore camera orientation issue on the Zebra TC22R.

## Symptoms

- On the **TC22R**, the ARCore camera image is rotated **180° (upside down)** in portrait.
- The same app on the **TC22** (and other Zebra devices) is upright.
- The standard CameraX preview on the same TC22R is **upright**.

## Findings

### Camera metadata (adb)

```bash
adb shell dumpsys media.camera | grep -E "Facing|Orientation"
```

| Device | Back camera `Orientation` | Front camera `Orientation` |
|--------|---------------------------|----------------------------|
| TC22   | 90                        | 270                        |
| TC22R  | **270**                   | 270                        |

ARCore version on the device:

```bash
adb shell dumpsys package com.google.ar.core | grep versionName
```

### App check

The test app has two tabs, **ARCore** and **CameraX**, with an info overlay.

| | TC22 | TC22R |
|---|---|---|
| ARCore image | Upright | **Upside down** |
| CameraX image | Upright | Upright (`rotationDegrees` = 270) |
| Rotation ARCore applies (`texAngle`) | 270 | 270 |
| `Build.MODEL` | `TC22` | `TC22` |

## Conclusion

- The TC22R camera and Android camera stack work: CameraX uses the reported 270 and renders correctly.
- ARCore applies the **same** image rotation on both devices, although their sensors differ by 180° (90 vs 270). It is correct on the TC22 and 180° off on the TC22R.
- The app code is not the cause: the same standard ARCore rendering code is correct on the TC22.
- **Root cause is not confirmed.** Hypothesis: ARCore chooses a per-device profile from the model name, and both devices report `TC22`. This cannot be verified from outside ARCore.

Next step: report to Google (ARCore) with the evidence above.

## Temporary workaround (proposed, not yet validated on a TC22R)

Rotate ARCore's output by 180° on the affected device only. Apply it when **all** of these are true:

- `Build.MANUFACTURER` is Zebra
- back camera `SENSOR_ORIENTATION == 270`
- installed ARCore version is at or below the last known affected version (prevents a double flip once Google fixes it)

```java
private void detectFlip(Session session) throws Exception {
    // ---- 1. Decide whether the 180° workaround is needed (check camera orientation + device manufacturer) ----
    CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
    CameraCharacteristics cc = cm.getCameraCharacteristics(session.getCameraConfig().getCameraId());
    Integer sensor = cc.get(CameraCharacteristics.SENSOR_ORIENTATION);
    Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
    boolean backCam270 = facing != null && facing == CameraCharacteristics.LENS_FACING_BACK
            && sensor != null && sensor == 270;

    boolean zebra = "Zebra Technologies".equalsIgnoreCase(Build.MANUFACTURER);

    boolean flip180 = zebra && backCam270;

    // ---- 2. Camera background: rotate texture coordinates by 180° ----
    private static final float[] QUAD         = {-1,-1, -1,+1, +1,-1, +1,+1};
    private static final float[] QUAD_FLIPPED = {+1,+1, +1,-1, -1,+1, -1,-1};

    frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,
            flip180 ? quadFlippedBuf : quadBuf,
            Coordinates2d.TEXTURE_NORMALIZED, texBuf);

    // ---- 3. Only if the app draws 3D content: rotate the projection ----
    private static final float[] ROT180 = {-1,0,0,0,  0,-1,0,0,  0,0,1,0,  0,0,0,1};
    camera.getProjectionMatrix(proj, 0, 0.05f, 100f);
    if (flip180) { float[] t = proj.clone(); Matrix.multiplyMM(proj, 0, ROT180, 0, t, 0); }

    // ---- 4. Only if the app uses touch / hit-tests: mirror the point ----
    float hx = flip180 ? viewWidth  - x : x;
    float hy = flip180 ? viewHeight - y : y;
    frame.hitTest(hx, hy);
}
```

Test in all four orientations before release. For 3D content, check that a placed object stays fixed in the room.

## Build and run the test app

Requires the Android SDK and a JDK supported by the Gradle version (Android Studio's bundled JDK works).

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Run it on a TC22 and a TC22R, in portrait, and compare the overlays.

Sample image: TC22R (left) TC22 (right)
<img width="767" height="770" alt="image" src="https://github.com/user-attachments/assets/ebcfbcc3-2ee2-45e3-8993-8b8fb20f425e" />

