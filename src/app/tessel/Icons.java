package app.tessel;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Tessel's thin line icons, as in the Metro-meets-Nothing reference: drawn on a 24-unit square, one stroke weight.
 * Paths use M, L, C, Z (absolute) plus O cx cy r (circle), R l t r b radius (rounded box), E cx cy rx ry (ellipse).
 */
final class Icons {
    private Icons() {}

    static final Map<String, String> SRC = new HashMap<>(); // the owner's build adds its own (personal/)
    static {
        SRC.put("phone", "M6.6 3.5 L9 3.5 L10.2 7.5 L8.4 9 C9.6 11.6 12.4 14.4 15 15.6 L16.5 13.8 L20.5 15 L20.5 17.4 "
                + "C20.5 19 19.2 20.5 17.5 20.4 C10 19.8 4.2 14 3.6 6.5 C3.5 4.8 5 3.5 6.6 3.5 Z");
        SRC.put("message", "R 3 4 21 16 3 M7.5 16 L7.5 20 L12 16");
        SRC.put("drive", "M7 18.5 C4.5 18.5 3 16.7 3 14.7 C3 12.6 4.7 11 6.7 11 C7.2 8 9.4 6 12.3 6 C15.4 6 17.8 8.4 18 11.3 "
                + "C19.8 11.6 21 13.1 21 14.9 C21 16.9 19.4 18.5 17.4 18.5 Z");
        SRC.put("files", "M3 7 C3 5.9 3.9 5 5 5 L9.5 5 L11.5 7.5 L19 7.5 C20.1 7.5 21 8.4 21 9.5 L21 17 C21 18.1 20.1 19 19 19 L5 19 C3.9 19 3 18.1 3 17 Z");
        // Call kinds: a smaller handset with a sign in the top right corner.
        SRC.put("phone-missed", "M 5.75 8.22 L 7.48 8.22 L 8.34 11.10 L 7.05 12.18 C 7.91 14.05 9.93 16.07 11.80 16.93 L 12.88 15.64 L 15.76 16.50 L 15.76 18.23 C 15.76 19.38 14.82 20.46 13.60 20.39 C 8.20 19.96 4.02 15.78 3.59 10.38 C 3.52 9.16 4.60 8.22 5.75 8.22 Z M15.5 3.5 L20.5 8.5 M20.5 3.5 L15.5 8.5");
        SRC.put("phone-in", "M 5.75 8.22 L 7.48 8.22 L 8.34 11.10 L 7.05 12.18 C 7.91 14.05 9.93 16.07 11.80 16.93 L 12.88 15.64 L 15.76 16.50 L 15.76 18.23 C 15.76 19.38 14.82 20.46 13.60 20.39 C 8.20 19.96 4.02 15.78 3.59 10.38 C 3.52 9.16 4.60 8.22 5.75 8.22 Z M21 3 L15 9 M15 4.5 L15 9 L19.5 9");
        SRC.put("phone-out", "M 5.75 8.22 L 7.48 8.22 L 8.34 11.10 L 7.05 12.18 C 7.91 14.05 9.93 16.07 11.80 16.93 L 12.88 15.64 L 15.76 16.50 L 15.76 18.23 C 15.76 19.38 14.82 20.46 13.60 20.39 C 8.20 19.96 4.02 15.78 3.59 10.38 C 3.52 9.16 4.60 8.22 5.75 8.22 Z M15 9 L21 3 M16.5 3 L21 3 L21 7.5");
        SRC.put("voicemail", "O 6.5 12 3.5 O 17.5 12 3.5 M6.5 15.5 L17.5 15.5");
        SRC.put("check-all", "M2.5 12.5 L6.5 16.5 L14.5 8.5 M11 16 L11.5 16.5 L21.5 6.5");
        SRC.put("camera-off", "R 3 7 21 19.5 2.5 O 12 13.2 3.6 M8.5 7 L10 4.5 L14 4.5 L15.5 7 M3 3 L21 21");
        SRC.put("mic-off", "R 9 3 15 14 3 M5.5 11 C5.5 14.6 8.4 17.5 12 17.5 C15.6 17.5 18.5 14.6 18.5 11 M12 17.5 L12 21 M3 3 L21 21");
        SRC.put("plane", "M12 3 C12.8 3 13.3 3.8 13.3 4.8 L13.3 9.5 L20.5 13.5 L20.5 15.5 L13.3 13.5 L13.3 18 L15.5 19.6 L15.5 21 L12 20 L8.5 21 L8.5 19.6 L10.7 18 L10.7 13.5 L3.5 15.5 L3.5 13.5 L10.7 9.5 L10.7 4.8 C10.7 3.8 11.2 3 12 3 Z");
        SRC.put("reboot", "M19.5 12 C19.5 16.1 16.1 19.5 12 19.5 C7.9 19.5 4.5 16.1 4.5 12 C4.5 7.9 7.9 4.5 12 4.5 C14.6 4.5 16.9 5.8 18.2 7.8 M18.5 3.5 L18.5 8 L14 8 M12 8.5 L12 12 L14.5 13.5");
        SRC.put("minus", "M6 12 L18 12");
        SRC.put("copy", "R 8.5 8.5 19.5 19.5 2.5 M15.5 8.5 L15.5 6.5 C15.5 5.4 14.6 4.5 13.5 4.5 L6.5 4.5 C5.4 4.5 4.5 5.4 4.5 6.5 L4.5 13.5 C4.5 14.6 5.4 15.5 6.5 15.5 L8.5 15.5");
        SRC.put("lock", "R 5.5 11 18.5 20.5 2.5 M8.5 11 L8.5 8 C8.5 5.5 10 4 12 4 C14 4 15.5 5.5 15.5 8 L15.5 11");
        SRC.put("power", "M12 3.5 L12 11.5 M7.5 6.5 C5.4 7.9 4.2 10.2 4.2 12.8 C4.2 17.1 7.7 20.5 12 20.5 C16.3 20.5 19.8 17.1 19.8 12.8 C19.8 10.2 18.6 7.9 16.5 6.5");
        SRC.put("screenshot", "M4 8.5 L4 4 L8.5 4 M15.5 4 L20 4 L20 8.5 M20 15.5 L20 20 L15.5 20 M8.5 20 L4 20 L4 15.5");
        SRC.put("checklist", "M3.5 7 L5.5 9 L9 5.5 M3.5 16 L5.5 18 L9 14.5 M12.5 7.5 L20.5 7.5 M12.5 16.5 L20.5 16.5");
        SRC.put("pass", "O 8 16 4.5 M11.2 12.8 L20 4 M17 7 L19.5 9.5 M14.5 9.5 L16.5 11.5");
        SRC.put("mail", "R 3 5.5 21 18.5 2 M3.8 6.6 L12 12.8 L20.2 6.6");
        SRC.put("people", "O 9 8.5 3.2 M3 19.5 C3 15.8 5.7 13.6 9 13.6 C12.3 13.6 15 15.8 15 19.5 O 16.6 9.2 2.5 M16.4 13.7 C19.2 13.8 21 15.8 21 18.8");
        SRC.put("camera", "R 3 7 21 19.5 2.5 O 12 13.2 3.6 M8.5 7 L10 4.5 L14 4.5 L15.5 7");
        SRC.put("settings", "O 12 12 3 O 12 12 7 M12 2.5 L12 5 M12 19 L12 21.5 M2.5 12 L5 12 M19 12 L21.5 12 "
                + "M5.3 5.3 L7 7 M17 17 L18.7 18.7 M5.3 18.7 L7 17 M17 7 L18.7 5.3");
        SRC.put("globe", "O 12 12 8.5 E 12 12 3.8 8.5 M3.5 12 L20.5 12");
        SRC.put("maps", "M3.5 6.2 L9 4 L15 6.2 L20.5 4 L20.5 17.8 L15 20 L9 17.8 L3.5 20 Z M9 4 L9 17.8 M15 6.2 L15 20");
        SRC.put("spark", "M12 3.5 C12.7 8.6 15.4 11.3 20.5 12 C15.4 12.7 12.7 15.4 12 20.5 C11.3 15.4 8.6 12.7 3.5 12 C8.6 11.3 11.3 8.6 12 3.5 Z");
        // AI, for a home button: a large four-point sparkle and a small one above it (the single spark stays the "?" sign's)
        SRC.put("ai", "M10 6.5 C10.5 10.6 12.9 13 17 13.5 C12.9 14 10.5 16.4 10 20.5 C9.5 16.4 7.1 14 3 13.5 C7.1 13 9.5 10.6 10 6.5 Z "
                + "M18 2.8 C18.2 4.7 19.1 5.6 21 5.8 C19.1 6 18.2 6.9 18 8.8 C17.8 6.9 16.9 6 15 5.8 C16.9 5.6 17.8 4.7 18 2.8 Z");
        SRC.put("star", "M12 3.6 L14.5 8.9 L20.3 9.6 L16 13.6 L17.2 19.4 L12 16.5 L6.8 19.4 L8 13.6 L3.7 9.6 L9.5 8.9 Z");
        SRC.put("pin", "M12 21 C12 21 5.5 14.6 5.5 9.8 C5.5 6.2 8.4 3.5 12 3.5 C15.6 3.5 18.5 6.2 18.5 9.8 C18.5 14.6 12 21 12 21 Z O 12 9.8 2.4");
        SRC.put("music", "M9 18 L9 5.2 L19 3.5 L19 16 O 6.8 18 2.3 O 16.8 16 2.3");
        SRC.put("photos", "R 3 4.5 21 19.5 2.5 O 8.5 9.5 1.6 M3.5 17 L9 12 L13 15.5 L16 13 L20.5 17");
        SRC.put("clock", "O 12 12 8.5 M12 7 L12 12 L15.5 14");
        SRC.put("calendar", "R 3.5 5 20.5 20 2.5 M3.5 10 L20.5 10 M8 3 L8 7 M16 3 L16 7");
        SRC.put("calc", "R 5 3 19 21 2.5 R 8 6 16 9.5 1 M8.5 13.5 L10 13.5 M14 13.5 L15.5 13.5 M8.5 17.5 L10 17.5 M14 17.5 L15.5 17.5");
        SRC.put("mic", "R 9 3 15 14 3 M5.5 11 C5.5 14.6 8.4 17.5 12 17.5 C15.6 17.5 18.5 14.6 18.5 11 M12 17.5 L12 21");
        SRC.put("folder", "M3 7 C3 5.9 3.9 5 5 5 L9.5 5 L11.5 7.5 L19 7.5 C20.1 7.5 21 8.4 21 9.5 L21 17 C21 18.1 20.1 19 19 19 L5 19 C3.9 19 3 18.1 3 17 Z");
        SRC.put("bag", "M5 8 L19 8 L18 20.5 L6 20.5 Z M9 8 C9 4 15 4 15 8");
        SRC.put("bluetooth", "M7 7.5 L17 16.5 L12 21 L12 3 L17 7.5 L7 16.5");
        SRC.put("video", "R 3 6 16 18 2.5 M16 10.5 L21 7.5 L21 16.5 L16 13.5");
        SRC.put("cloud", "M7 18.5 C4.5 18.5 3 16.7 3 14.7 C3 12.6 4.7 11 6.7 11 C7.2 8 9.4 6 12.3 6 C15.4 6 17.8 8.4 18 11.3 "
                + "C19.8 11.6 21 13.1 21 14.9 C21 16.9 19.4 18.5 17.4 18.5 Z");
        SRC.put("book", "M12 6.5 C10 5 7 4.5 3.5 5 L3.5 18.5 C7 18 10 18.5 12 20 C14 18.5 17 18 20.5 18.5 L20.5 5 C17 4.5 14 5 12 6.5 Z M12 6.5 L12 20");
        SRC.put("note", "R 5.5 3 18.5 21 2.5 M9 8 L15 8 M9 12 L15 12 M9 16 L12.5 16");
        SRC.put("list", "O 5.2 6.5 0.6 O 5.2 12 0.6 O 5.2 17.5 0.6 M9.5 6.5 L20 6.5 M9.5 12 L20 12 M9.5 17.5 L20 17.5");
        SRC.put("timer", "O 12 13.5 7.5 M9.5 2.8 L14.5 2.8 M12 2.8 L12 6 M12 13.5 L12 9.5");
        SRC.put("sun", "O 12 12 4 M12 2.5 L12 4.5 M12 19.5 L12 21.5 M2.5 12 L4.5 12 M19.5 12 L21.5 12 "
                + "M5.3 5.3 L6.7 6.7 M17.3 17.3 L18.7 18.7 M5.3 18.7 L6.7 17.3 M17.3 6.7 L18.7 5.3");
        SRC.put("rain", "M7 15 C4.5 15 3 13.2 3 11.2 C3 9.1 4.7 7.5 6.7 7.5 C7.2 4.5 9.4 2.5 12.3 2.5 C15.4 2.5 17.8 4.9 18 7.8 "
                + "C19.8 8.1 21 9.6 21 11.4 C21 13.4 19.4 15 17.4 15 Z M8 18 L7 21 M12.5 18 L11.5 21 M17 18 L16 21");
        SRC.put("torch", "M8 3 L16 3 L16 7 L14 10 L14 21 L10 21 L10 10 L8 7 Z M8 7 L16 7 M12 13.5 L12 15.5");
        SRC.put("moon", "M20 14.5 C18.9 15 17.7 15.2 16.5 15.2 C12 15.2 8.5 11.6 8.5 7.2 C8.5 5.9 8.8 4.6 9.4 3.5 "
                + "C5.7 4.6 3 8.1 3 12.1 C3 17 7 21 11.9 21 C15.6 21 18.8 18.7 20 14.5 Z");
        SRC.put("steps", "M8 3 C9.9 3 10.5 5 10.3 7.5 C10.1 10 9.5 11.5 7.8 11.5 C6.1 11.5 5.6 9.9 5.7 7.5 C5.8 5 6.2 3 8 3 Z O 7.9 14.3 1.6 "
                + "M16 7.5 C17.9 7.5 18.5 9.5 18.3 12 C18.1 14.5 17.5 16 15.8 16 C14.1 16 13.6 14.4 13.7 12 C13.8 9.5 14.2 7.5 16 7.5 Z O 15.9 18.8 1.6");
        SRC.put("search", "O 10.5 10.5 6.5 M15.3 15.3 L20.5 20.5");
        SRC.put("rotate", "M4 12 C4 7.6 7.6 4 12 4 C14.8 4 17.2 5.4 18.6 7.6 M19 3.5 L19 8 L14.5 8 "
                + "M20 12 C20 16.4 16.4 20 12 20 C9.2 20 6.8 18.6 5.4 16.4 M5 20.5 L5 16 L9.5 16");
        SRC.put("speaker", "M4 9.5 L8 9.5 L13 5 L13 19 L8 14.5 L4 14.5 Z M16.5 9 C17.5 10 17.5 14 16.5 15 M19 6.5 C21.3 8.8 21.3 15.2 19 17.5");
        SRC.put("vibrate", "R 8 4 16 20 2 M4.5 9 L4.5 15 M19.5 9 L19.5 15");
        SRC.put("bell", "M6 16.5 L6 11 C6 7.7 8.7 5 12 5 C15.3 5 18 7.7 18 11 L18 16.5 L19.5 18 L4.5 18 Z M10 20.5 L14 20.5");
        SRC.put("bellslash", "M6 16.5 L6 11 C6 7.7 8.7 5 12 5 C15.3 5 18 7.7 18 11 L18 16.5 L19.5 18 L4.5 18 Z M10 20.5 L14 20.5 M4 4 L20 20");
        SRC.put("enter", "M19 5 L19 12 C19 13.7 17.7 15 16 15 L5 15 M9 11 L5 15 L9 19");
        SRC.put("hub", "M3 13 L7.5 13 L9.5 16 L14.5 16 L16.5 13 L21 13 M3 13 L5.5 5.5 L18.5 5.5 L21 13 L21 19 L3 19 Z");
        SRC.put("down", "M5 9 L12 16 L19 9");
        SRC.put("download", "M12 4 L12 15 M7.5 10.5 L12 15 L16.5 10.5 M5 19.5 L19 19.5");
        SRC.put("up", "M5 15 L12 8 L19 15");
        SRC.put("upload", "M12 15 L12 4 M7.5 8.5 L12 4 L16.5 8.5 M5 19.5 L19 19.5");
        SRC.put("next", "M9 5 L16 12 L9 19");
        SRC.put("skip-next", "M6 5.5 L15 12 L6 18.5 Z M18.5 5.5 L18.5 18.5"); // a player's next: a triangle against a bar
        SRC.put("skip-prev", "M18 5.5 L9 12 L18 18.5 Z M5.5 5.5 L5.5 18.5");
        SRC.put("alarm", "O 12 13 7.5 M12 9 L12 13 L14.5 14.5 M3.5 6 L6.5 3.5 M20.5 6 L17.5 3.5 M7 19 L5.5 21 M17 19 L18.5 21");
        SRC.put("pencil", "M4 20 L4.6 16.4 L15.5 5.5 L18.5 8.5 L7.6 19.4 Z M13.5 7.5 L16.5 10.5");
        // Actions, one shape each on the 24 grid: the thing (task, note, clock…) and what is done with it (+, ↗, ↩).
        SRC.put("info", "O 12 12 8.5 M12 11 L12 16.2 M12 7.8 L12 7.9");
        SRC.put("eye-off", "M3.5 12 C5.8 8.2 8.7 6.3 12 6.3 C15.3 6.3 18.2 8.2 20.5 12 C18.2 15.8 15.3 17.7 12 17.7 C8.7 17.7 5.8 15.8 3.5 12 Z O 12 12 2.6 M4.5 4.5 L19.5 19.5");
        SRC.put("close", "M7 7 L17 17 M17 7 L7 17");
        SRC.put("check", "M6 12.5 L10 16.5 L18 8");
        SRC.put("task", "O 12 12 8.5 M8.3 12.2 L10.8 14.7 L15.8 9.5");
        SRC.put("task-add", "O 10 13 7 M7 13.2 L9.2 15.4 L13.2 11 M19 2.5 L19 8.5 M16 5.5 L22 5.5");
        SRC.put("tasks-open", "M4 6.5 L11 6.5 M4 12 L11 12 M4 17.5 L9 17.5 M14 19 L20.5 12.5 M15.5 12.5 L20.5 12.5 L20.5 17.5");
        SRC.put("notes-open", "R 3 3.5 13.5 20.5 2.5 M6.3 8.5 L10.2 8.5 M6.3 12.5 L10.2 12.5 M6.3 16.5 L8.7 16.5 M16 11.5 L21.5 6 M17 6 L21.5 6 L21.5 10.5");
        SRC.put("reply", "M10 6 L4.5 11.5 L10 17 M4.5 11.5 L13.5 11.5 C17.5 11.5 20 14 20 18");
        SRC.put("clock-open", "O 10 13.5 7 M10 10 L10 13.5 L12.5 15 M16 3.5 L21 3.5 L21 8.5 M21 3.5 L16.5 8");
        SRC.put("app-open", "R 3.5 7 17 20.5 2.5 M13 3.5 L20.5 3.5 L20.5 11 M20.5 3.5 L11.5 12.5");
        SRC.put("trash", "M4.5 6.5 L19.5 6.5 M9.5 6.5 L9.5 4 L14.5 4 L14.5 6.5 M6.5 6.5 L7.5 20 L16.5 20 L17.5 6.5 M10.5 10 L10.5 16.5 M13.5 10 L13.5 16.5");
        SRC.put("pause", "R 7 5 10.5 19 1.2 R 13.5 5 17 19 1.2");
        SRC.put("play", "M8 5 L19 12 L8 19 Z");
        SRC.put("stop", "R 6 6 18 18 2");
        SRC.put("external", "M7 17 L17 7 M9 7 L17 7 L17 15");
        SRC.put("back", "M15 5 L8 12 L15 19");
        SRC.put("plus", "M12 5 L12 19 M5 12 L19 12");
        SRC.put("home", "M4 11 L12 4 L20 11 M6 9.5 L6 20 L18 20 L18 9.5");
        SRC.put("wifi", "M3 9.5 C8 4.8 16 4.8 21 9.5 M6 12.8 C9.4 9.7 14.6 9.7 18 12.8 M9 16 C10.7 14.6 13.3 14.6 15 16 O 12 19 0.9");
        SRC.put("signal", "M5 19 L5 16 M9.5 19 L9.5 13 M14 19 L14 10 M18.5 19 L18.5 6");
        SRC.put("auto", "O 12 12 8.5 M8.6 16 L12 7.6 L15.4 16 M9.8 13.2 L14.2 13.2");
        SRC.put("contrast", "O 12 12 8.5 M12 3.5 L12 20.5 M12 7 L16.6 7 M12 10.3 L19.6 10.3 M12 13.7 L19.6 13.7 M12 17 L16.6 17");
        SRC.put("shield", "M12 3.5 L19 6 L19 11.5 C19 15.6 16.2 18.9 12 20.5 C7.8 18.9 5 15.6 5 11.5 L5 6 Z");
        SRC.put("gauge", "M5.2 18 C4.1 16.5 3.5 14.7 3.5 12.8 C3.5 8 7.3 4.2 12 4.2 C16.7 4.2 20.5 8 20.5 12.8 C20.5 14.7 19.9 16.5 18.8 18 M12 14 L15.8 9.6 O 12 14 1.4");
        SRC.put("bulb", "M9.5 18 L14.5 18 M10.5 21 L13.5 21 M9 15.5 C7.2 14.2 6 12.3 6 10 C6 6.7 8.7 4 12 4 C15.3 4 18 6.7 18 10 C18 12.3 16.8 14.2 15 15.5 Z");
        SRC.put("briefcase", "R 3 7 21 19.5 2.5 M9 7 L9 4.5 L15 4.5 L15 7 M3 12.5 L21 12.5");
        SRC.put("cart", "M3 4 L5.5 4 L8 15.5 L18.5 15.5 L20.5 8 L6.5 8 O 9.5 19.5 1.3 O 17 19.5 1.3");
        SRC.put("wallet", "R 3 6 21 19 2.5 M15 11 L21 11 L21 14.5 L15 14.5 Z M5 6 L16 3.5 L17 6");
    }

    private static final Map<String, Path> PATHS = new HashMap<>();

    /** The line icon for an app, or null to fall back on its own monochrome icon. */
    static String forPackage(String pkg, String dialer, String sms) {
        String p = pkg.toLowerCase(Locale.ROOT);
        if (p.equals(dialer) || p.contains("dialer")) return "phone";
        if (p.equals(sms) || p.contains("messaging") || p.contains("mms")) return "message";
        String[][] rules = {
                {"mail", "mail"}, {"gm", "mail"}, {"contacts", "people"}, {"camera", "camera"}, {"settings", "settings"},
                {"browser", "globe"}, {"chrome", "globe"}, {"firefox", "globe"}, {"fennec", "globe"}, {"vanadium", "globe"},
                {"maps", "pin"}, {"osmand", "pin"}, {"music", "music"}, {"spotify", "music"}, {"deezer", "music"},
                {"photo", "photos"}, {"gallery", "photos"}, {"deskclock", "clock"}, {"clock", "clock"},
                {"calendar", "calendar"}, {"calculator", "calc"}, {"recorder", "mic"}, {"documentsui", "folder"},
                {"files", "folder"}, {"store", "bag"}, {"aurora", "bag"}, {"fdroid", "bag"}, {"youtube", "video"},
                {"newpipe", "video"}, {"drive", "cloud"}, {"nextcloud", "cloud"}, {"reader", "book"}, {"wallet", "wallet"},
        };
        for (String[] r : rules) if (p.contains(r[0])) return r[1];
        return null;
    }

    static boolean has(String name) { return SRC.containsKey(name); }

    /** Draws icon name in a square of side s centred on (cx, cy), with the paint's colour and stroke. */
    static void draw(Canvas c, String name, float cx, float cy, float s, Paint p) {
        Path path = PATHS.get(name);
        if (path == null) {
            path = parse(SRC.get(name));
            PATHS.put(name, path);
        }
        c.save();
        c.translate(cx - s / 2, cy - s / 2);
        c.scale(s / 24f, s / 24f);
        float w = p.getStrokeWidth();
        p.setStrokeWidth(w * 24f / s);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        c.drawPath(path, p);
        p.setStrokeWidth(w);
        c.restore();
    }

    static Path parse(String src) {
        Path path = new Path();
        String[] t = src.trim().split("\\s+");
        for (int i = 0; i < t.length; ) {
            String op = t[i];
            char k = op.charAt(0);
            String first = op.length() > 1 ? op.substring(1) : null; // "M6.6" carries its first number
            float[] n = new float[6];
            int need = k == 'M' || k == 'L' ? 2 : k == 'C' ? 6 : k == 'O' ? 3 : k == 'R' ? 5 : k == 'E' ? 4 : 0;
            int j = 0;
            i++;
            if (first != null && need > 0) n[j++] = Float.parseFloat(first);
            while (j < need) n[j++] = Float.parseFloat(t[i++]);
            switch (k) {
                case 'M': path.moveTo(n[0], n[1]); break;
                case 'L': path.lineTo(n[0], n[1]); break;
                case 'C': path.cubicTo(n[0], n[1], n[2], n[3], n[4], n[5]); break;
                case 'Z': path.close(); break;
                case 'O': path.addCircle(n[0], n[1], n[2], Path.Direction.CW); break;
                case 'R': path.addRoundRect(new RectF(n[0], n[1], n[2], n[3]), n[4], n[4], Path.Direction.CW); break;
                case 'E': path.addOval(new RectF(n[0] - n[2], n[1] - n[3], n[0] + n[2], n[1] + n[3]), Path.Direction.CW); break;
                default: throw new IllegalArgumentException(op);
            }
        }
        return path;
    }
}
