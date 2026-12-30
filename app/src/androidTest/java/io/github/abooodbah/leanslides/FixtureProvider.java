package io.github.abooodbah.leanslides;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Serves the committed test files (fixtures/ in the test APK's assets)
 * through pipes, as many real providers do, so the app cannot rely on
 * seeking or on a file path. The path is the fixture path, for example
 * desktop/tests/hosts/fixtures/smoke.pptx. Names ending in "-nosize" report
 * no size; "huge.pptx" streams 65 MiB of zeros, as a broken download would.
 * Names ending in "-renamed" are the same bytes under another name;
 * "-edited" is the file with one part more, as an edited one has other parts.
 * Names ending in "-slow" wait SLOW_MS before the first byte, as a file that
 * is still in the cloud does. Names ending in "-cut" serve the first half of the file, as a download cut
 * short does.
 *
 * <p>Written in Java on purpose: Android runs this provider in the test
 * package's own process, where the Kotlin standard library is missing because
 * the build leaves it out of the test APK (the app already has it).
 */
public final class FixtureProvider extends ContentProvider {
    public static final String AUTHORITY = "io.github.abooodbah.leanslides.fixtures";

    /** One MiB past the app's 64 MiB limit. */
    public static final long HUGE_BYTES = 65L * 1024 * 1024;

    /** How long a "-slow" file keeps its reader waiting. */
    public static final long SLOW_MS = 4000;

    private static final ConcurrentHashMap<String, Long> WRITTEN = new ConcurrentHashMap<>();

    public static Uri uri(String path) {
        return Uri.parse("content://" + AUTHORITY + "/" + path);
    }

    private interface Sink {
        void write(byte[] chunk, int length) throws IOException;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        String path = uri.getPath() == null ? "" : uri.getPath();
        String extension = path.substring(path.lastIndexOf('.') + 1);
        int dash = extension.indexOf('-');
        if (dash >= 0) extension = extension.substring(0, dash);
        switch (extension) {
            case "pptx": return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            case "ppsx": return "application/vnd.openxmlformats-officedocument.presentationml.slideshow";
            case "potx": return "application/vnd.openxmlformats-officedocument.presentationml.template";
            case "pptm": return "application/vnd.ms-powerpoint.presentation.macroEnabled.12";
            case "ppsm": return "application/vnd.ms-powerpoint.slideshow.macroEnabled.12";
            case "potm": return "application/vnd.ms-powerpoint.template.macroEnabled.12";
            case "ppt": return "application/vnd.ms-powerpoint";
            case "odp": return "application/vnd.oasis.opendocument.presentation";
            default: return "application/octet-stream";
        }
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        String path = pathOf(uri);
        boolean renamed = path.endsWith("-renamed");
        String[] columns = projection != null
            ? projection
            : new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        Object[] row = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(columns[i])) {
                row[i] = path.substring(path.lastIndexOf('/') + 1).replace("-nosize", "").replace("-cut", "").replace("-slow", "").replace("-edited", "");
                if (renamed) row[i] = "another name.pptx";
            } else if (OpenableColumns.SIZE.equals(columns[i])) {
                try {
                    row[i] = path.contains("-nosize") ? null : sizeOf(path);
                } catch (IOException e) {
                    throw new IllegalArgumentException(path, e);
                }
            }
        }
        MatrixCursor cursor = new MatrixCursor(columns);
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new SecurityException("read only");
        String path = pathOf(uri);
        ParcelFileDescriptor[] pipe;
        try {
            sizeOf(path); // Throws for unknown names before a pipe is made.
            pipe = ParcelFileDescriptor.createReliablePipe();
        } catch (IOException e) {
            throw new FileNotFoundException(e.toString());
        }
        WRITTEN.remove(path);
        ParcelFileDescriptor write = pipe[1];
        new Thread(() -> {
            long[] total = {0};
            try (OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(write)) {
                if (path.endsWith("-slow")) SystemClock.sleep(SLOW_MS);
                write(path, (chunk, length) -> {
                    out.write(chunk, 0, length);
                    total[0] += length;
                });
            } catch (IOException closed) {
                // The reader stopped early, which is what the size limit should do.
            }
            WRITTEN.put(path, total[0]);
        }).start();
        return pipe[0];
    }

    /** "written": how many bytes the last stream of arg delivered, or -1 while it runs. */
    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (!"written".equals(method) || arg == null) return null;
        Bundle result = new Bundle();
        Long bytes = WRITTEN.get(arg);
        result.putLong("bytes", bytes == null ? -1 : bytes);
        return result;
    }

    private static String pathOf(Uri uri) {
        String path = uri.getPath();
        if (path == null) throw new IllegalArgumentException(String.valueOf(uri));
        return path.startsWith("/") ? path.substring(1) : path;
    }

    private long sizeOf(String path) throws IOException {
        String clean = path.replace("-nosize", "").replace("-slow", "").replace("-renamed", "");
        if (isHuge(clean)) return HUGE_BYTES;
        // Assets may be compressed in the APK, so count instead of asking.
        long[] total = {0};
        write(clean, (chunk, length) -> total[0] += length);
        return total[0];
    }

    private void write(String path, Sink out) throws IOException {
        String clean = path.replace("-nosize", "").replace("-slow", "").replace("-renamed", "");
        if (clean.endsWith("-cut")) {
            ByteArrayOutputStream whole = new ByteArrayOutputStream();
            write(clean.substring(0, clean.length() - "-cut".length()), (chunk, length) -> whole.write(chunk, 0, length));
            byte[] bytes = whole.toByteArray();
            out.write(bytes, bytes.length / 2);
            return;
        }
        if (clean.endsWith("-edited")) {
            byte[] bytes = edited(clean.substring(0, clean.length() - "-edited".length()));
            out.write(bytes, bytes.length);
            return;
        }
        byte[] buffer = new byte[64 * 1024];
        if (isHuge(clean)) {
            for (long sent = 0; sent < HUGE_BYTES; sent += buffer.length) out.write(buffer, buffer.length);
            return;
        }
        try (InputStream input = getContext().getAssets().open("fixtures/" + clean)) {
            int read;
            while ((read = input.read(buffer)) >= 0) out.write(buffer, read);
        }
    }

    private byte[] edited(String path) throws IOException {
        ByteArrayOutputStream whole = new ByteArrayOutputStream();
        write(path, (chunk, length) -> whole.write(chunk, 0, length));
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] buffer = new byte[64 * 1024];
        try (ZipInputStream from = new ZipInputStream(new ByteArrayInputStream(whole.toByteArray()));
             ZipOutputStream to = new ZipOutputStream(result)) {
            for (ZipEntry entry = from.getNextEntry(); entry != null; entry = from.getNextEntry()) {
                to.putNextEntry(new ZipEntry(entry.getName()));
                int read;
                while ((read = from.read(buffer)) >= 0) to.write(buffer, 0, read);
            }
            to.putNextEntry(new ZipEntry("ppt/edited.txt"));
            to.write('x');
        }
        return result.toByteArray();
    }

    private static boolean isHuge(String path) {
        return path.equals("huge.pptx");
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
