package app.tessel;

import android.content.Intent;
import android.os.Bundle;

/**
 * Tessel's settings in a window of their own, so they show among the open apps (the home is left out of them by
 * Android) and come back where they were. The same pages as on the home: this is a Home, opened on them.
 */
public final class SettingsWindow extends Home {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTaskDescription(new android.app.ActivityManager.TaskDescription.Builder().setLabel(L.t("Réglages de Tessel")).build());
        if (setup == null) openSetup(false); // a recreate (settingsChanged) has already reopened it
    }

    /** Opened again on another page (a hub card, the bar's tessel: links): that page, in place of the one shown. */
    @Override protected void onNewIntent(Intent intent) {
        setIntent(intent);
        Ui.Rising.cancelAll(); // a sheet of the page replaced goes with it
        if (setup != null) { root.removeView(setup); setup = null; }
        openSetup(false);
    }

    /** What the settings change shows on the home: rebuilt when it comes back. */
    @Override protected void onPause() {
        super.onPause();
        stale = true;
    }

    /**
     * Left for 5 minutes, the window closes: it is a whole second home (its views, its receivers) kept for nothing.
     * A quick trip to another app still comes back to the page it was on.
     */
    private final Runnable forget = this::finishAndRemoveTask;

    @Override protected void onStop() {
        super.onStop();
        if (!isChangingConfigurations()) root.postDelayed(forget, 5 * 60_000);
    }

    @Override protected void onStart() {
        super.onStart();
        root.removeCallbacks(forget);
    }

    /** Closing the settings closes the window, and takes it out of the open apps. */
    @Override void closeSetup() {
        setup = null;
        finishAndRemoveTask();
    }

    /** The welcome plays on the home, not here. */
    @Override void replayWelcome() {
        welcomeNext = true;
        closeSetup();
    }
}
