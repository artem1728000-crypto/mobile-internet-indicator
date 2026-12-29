package ru.artemzozula.mobileindicator;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.UUID;

public final class SetupReportFile extends ContentProvider {
    private static final String NAME = "router-report-[0-9a-f-]{36}\\.(json|pdf)";

    static File newReport(Context context) throws IOException {
        return newReport(context, false);
    }

    static File newReport(Context context, boolean pdf) throws IOException {
        File dir = reports(context);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Report directory is unavailable");
        File[] previous = dir.listFiles();
        if (previous != null) {
            long expire = System.currentTimeMillis() - 86_400_000;
            for (File file : previous)
                if (file.getName().matches(NAME) && file.lastModified() < expire) file.delete();
        }
        return new File(dir, "router-report-" + UUID.randomUUID() + (pdf ? ".pdf" : ".json"));
    }

    static Uri uri(Context context, File file) {
        return new Uri.Builder().scheme("content").authority(context.getPackageName() + ".setup-reports")
                .appendPath(file.getName()).build();
    }

    private static File reports(Context context) { return new File(context.getCacheDir(), "setup-reports"); }

    private File resolve(Uri uri) {
        if (uri.getPathSegments().size() != 1 || !uri.getLastPathSegment().matches(NAME)) return null;
        File file = new File(reports(getContext()), uri.getLastPathSegment());
        return file.isFile() ? file : null;
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) {
        return uri.getLastPathSegment() != null && uri.getLastPathSegment().endsWith(".pdf")
                ? "application/pdf" : "application/json";
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File file = resolve(uri);
        if (!"r".equals(mode) || file == null) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] columns, String selection, String[] args, String sort) {
        File file = resolve(uri);
        if (file == null) return null;
        String[] projection = columns == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : columns;
        MatrixCursor cursor = new MatrixCursor(projection);
        MatrixCursor.RowBuilder row = cursor.newRow();
        for (String column : projection) row.add(switch (column) {
            case OpenableColumns.DISPLAY_NAME -> file.getName();
            case OpenableColumns.SIZE -> file.length();
            default -> null;
        });
        return cursor;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
}
