package app.tessel;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;

/**
 * Pixel Camera's thumbnail asks to "view an image/jpeg" without saying which one: only Google Photos takes that.
 * Tessel takes it instead and opens the gallery (Lumen, else Nothing Gallery, else Android's): on the latest photo or video when
 * Tessel may read photos, else on the gallery's own list. (Ported from Opale's.)
 */
public final class GalleryRelay extends Activity {
    static final String[] GALLERIES = {"com.subhashh.lumen", "com.nothing.gallery", "com.android.gallery3d"};

    private static final String[] READ = {android.Manifest.permission.READ_MEDIA_IMAGES, android.Manifest.permission.READ_MEDIA_VIDEO};

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Without photo access only the gallery's list can open: ask once, with Android's own dialog.
        if (getIntent().getData() == null && checkSelfPermission(READ[0]) != android.content.pm.PackageManager.PERMISSION_GRANTED
                && !getSharedPreferences("relay", MODE_PRIVATE).getBoolean("asked", false)) {
            getSharedPreferences("relay", MODE_PRIVATE).edit().putBoolean("asked", true).apply();
            requestPermissions(READ, 1);
            return;
        }
        open();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        open(); // granted or not: the gallery opens, on the photo when it can
    }

    private void open() {
        String type = getIntent().getType() != null ? getIntent().getType() : "image/*";
        Uri given = getIntent().getData();
        // Only the phone's media library is passed on with read access: never a file another app points at.
        Uri uri = given != null && "content".equals(given.getScheme()) && MediaStore.AUTHORITY.equals(given.getAuthority())
                ? given : latest(type.startsWith("video"));
        for (String pkg : GALLERIES) {
            Intent i = uri != null
                    ? new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).setPackage(pkg).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    : getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) continue;
            try {
                startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                break;
            } catch (ActivityNotFoundException | SecurityException e) {
                // not installed, or it refuses this item: the next gallery
            }
        }
        finish();
    }

    /** The newest photo (or video), or null when Tessel may not read them. Only its id is read. */
    private Uri latest(boolean video) {
        Uri base = video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        try (Cursor c = getContentResolver().query(base, new String[] {MediaStore.MediaColumns._ID}, null, null,
                MediaStore.MediaColumns.DATE_ADDED + " DESC")) {
            return c != null && c.moveToFirst() ? android.content.ContentUris.withAppendedId(base, c.getLong(0)) : null;
        } catch (SecurityException e) {
            return null;
        }
    }
}
