package app.tessel;

import android.content.Context;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.SystemClock;

import java.io.File;

/**
 * Voice memos: one recording and one playback at a time, as AAC files in Tessel's own storage (files/memos), never
 * shared. A memo is a note whose entry names its file; deleting the note deletes the file.
 */
final class Memo {
    private Memo() {}

    private static MediaRecorder recorder;
    private static File recording;
    private static long startedAt;

    private static MediaPlayer player;
    private static String playing;

    static File file(Context c, String name) { return new File(new File(c.getFilesDir(), "memos"), name); }

    static boolean recording() { return recorder != null; }

    /** ms since the recording began. */
    static long elapsed() { return recorder == null ? 0 : SystemClock.elapsedRealtime() - startedAt; }

    /** Starts recording; false when the microphone can't be had (taken by a call, blocked by the sensor switch). */
    static boolean start(Context c) {
        if (recorder != null) return true;
        stopPlaying();
        File f = file(c, "memo-" + System.currentTimeMillis() + ".m4a");
        if (!f.getParentFile().isDirectory() && !f.getParentFile().mkdirs()) return false;
        MediaRecorder r = new MediaRecorder(c);
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC);
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            r.setAudioChannels(1);
            r.setAudioSamplingRate(44_100);
            r.setAudioEncodingBitRate(64_000);
            r.setOutputFile(f);
            r.prepare();
            r.start();
        } catch (java.io.IOException | RuntimeException e) {
            r.release();
            f.delete();
            return false;
        }
        recorder = r;
        recording = f;
        startedAt = SystemClock.elapsedRealtime();
        return true;
    }

    /** Ends the recording: {file name, length in ms}, or null when nothing usable was recorded (it is then deleted). */
    static String[] stop() {
        if (recorder == null) return null;
        long len = elapsed();
        File f = recording;
        boolean ok = true;
        try {
            recorder.stop();
        } catch (RuntimeException e) { // stopped before any sound was written
            ok = false;
        }
        recorder.release();
        recorder = null;
        recording = null;
        if (!ok || len < 500) { f.delete(); return null; }
        return new String[]{f.getName(), String.valueOf(len)};
    }

    /** Throws the recording away. */
    static void cancel() {
        File f = recording;
        stop();
        if (f != null) f.delete();
    }

    static boolean playing(String name) { return name != null && name.equals(playing); }

    /** Plays a memo from the start, stopping any other; done runs when it ends or is stopped. */
    static boolean play(Context c, String name, Runnable done) {
        stopPlaying();
        MediaPlayer p = new MediaPlayer();
        try {
            p.setDataSource(file(c, name).getPath());
            p.prepare();
        } catch (java.io.IOException | RuntimeException e) {
            p.release();
            return false;
        }
        p.setOnCompletionListener(m -> { stopPlaying(); done.run(); });
        p.start();
        player = p;
        playing = name;
        return true;
    }

    static void stopPlaying() {
        if (player == null) return;
        try { player.stop(); } catch (RuntimeException ignored) {}
        player.release();
        player = null;
        playing = null;
    }

    static void delete(Context c, String name) {
        if (name == null || name.isEmpty()) return;
        if (playing(name)) stopPlaying();
        file(c, name).delete();
    }

    /** "0:42", "12:05": whole seconds gone. */
    static String length(long ms) {
        long s = ms / 1000;
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }
}
