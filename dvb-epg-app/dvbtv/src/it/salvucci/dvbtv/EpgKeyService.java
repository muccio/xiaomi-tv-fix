package it.salvucci.dvbtv;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

public class EpgKeyService extends AccessibilityService {
    private static final String TAG = "DvbTvEpgKey";
    private static final int SCAN_KEY_GUIDE = 362;
    private static final int SCAN_KEY_EPG = 365;

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (event == null) return false;
        int kc = event.getKeyCode();
        int sc = event.getScanCode();

        boolean isEpgKey = (kc == KeyEvent.KEYCODE_GUIDE)
                || (sc == SCAN_KEY_GUIDE)
                || (sc == SCAN_KEY_EPG);

        if (!isEpgKey) {
            return false;
        }

        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            Log.i(TAG, "Intercepted EPG key: keyCode=" + kc + " scanCode=" + sc + " -> launching DVB TV");
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            i.putExtra("open_guide", true);
            startActivity(i);
        }
        return true;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Not used; key events only.
    }

    @Override
    public void onInterrupt() {
        // Nothing to release.
    }
}
