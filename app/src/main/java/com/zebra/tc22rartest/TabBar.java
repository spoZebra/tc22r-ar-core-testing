package com.zebra.tc22rartest;

import android.app.Activity;
import android.content.Intent;
import android.widget.Button;

/** Bottom tab bar shared by the ARCore and CameraX screens. */
final class TabBar {
    private TabBar() {}

    static void setup(Activity a, boolean cameraXSelected) {
        Button ar = a.findViewById(R.id.tabAr);
        Button cx = a.findViewById(R.id.tabCameraX);
        (cameraXSelected ? cx : ar).setEnabled(false); // current tab
        ar.setOnClickListener(v -> open(a, MainActivity.class));
        cx.setOnClickListener(v -> open(a, CameraXActivity.class));
    }

    private static void open(Activity a, Class<? extends Activity> target) {
        Intent i = new Intent(a, target).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        a.startActivity(i);
        a.overridePendingTransition(0, 0);
    }
}
