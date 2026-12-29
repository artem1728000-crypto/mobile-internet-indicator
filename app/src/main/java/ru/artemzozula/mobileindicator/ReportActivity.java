package ru.artemzozula.mobileindicator;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;

/** Render the actual PDF bytes. Saving and sharing both use the previewed file. */
public final class ReportActivity extends Activity {
    private static final int SAVE = 1;
    private File pdf;
    private boolean keep, copying;
    private Uri pending;
    private LinearLayout page;
    private TextView status;

    static void open(Activity activity, Survey report, boolean demo) {
        try {
            activity.startActivity(new Intent(activity, ReportActivity.class)
                    .putExtra("survey", report.json().toString()).putExtra("demo", demo));
        } catch (JSONException error) {
            Toast.makeText(activity, "Не удалось подготовить отчёт", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        page = Ui.screen(this);
        Ui.add(page, Ui.text(this, "Отчёт для клиента", 24, Ui.INK, true), 0);
        status = Ui.text(this, "Готовим PDF…", 14, Ui.MUTED, false);
        Ui.add(page, status, 6);
        String data = getIntent().getStringExtra("survey");
        boolean demo = getIntent().getBooleanExtra("demo", false);
        int width = Math.min(1600, getResources().getDisplayMetrics().widthPixels * 2);
        new Thread(() -> {
            try {
                File file = SetupReportFile.newReport(this, true);
                try (OutputStream out = new FileOutputStream(file)) {
                    SurveyPdf.write(Survey.parse(data), demo, out);
                }
                Bitmap preview = render(file, width);
                runOnUiThread(() -> show(file, preview));
            } catch (JSONException | IOException | RuntimeException error) {
                runOnUiThread(() -> status.setText("Не удалось подготовить PDF. Вернись к замерам и попробуй снова."));
            }
        }, "create-pdf").start();
    }

    private static Bitmap render(File file, int width) throws IOException {
        try (PdfRenderer renderer = new PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY));
             PdfRenderer.Page first = renderer.openPage(0)) {
            float scale = (float) width / first.getWidth();
            Bitmap image = Bitmap.createBitmap(width, Math.round(scale * first.getHeight()), Bitmap.Config.ARGB_8888);
            image.eraseColor(Color.WHITE);
            Matrix matrix = new Matrix();
            matrix.setScale(scale, scale);
            first.render(image, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            return image;
        }
    }

    private void show(File file, Bitmap image) {
        if (isDestroyed() || isFinishing()) {
            file.delete();
            return;
        }
        pdf = file;
        status.setText("PDF  ·  1 страница  ·  Без имени сети, пароля и IP-адресов");
        ImageView preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        preview.setImageBitmap(image);
        preview.setContentDescription("Предпросмотр отчёта о приёмке Wi-Fi");
        Ui.add(page, preview, 14);
        Ui.add(page, Ui.button(this, "Поделиться PDF", true, this::share), 14);
        Ui.add(page, Ui.button(this, "Сохранить PDF", false, this::save), 8);
        if (pending != null) copy(pending);
    }

    private void share() {
        Uri uri = SetupReportFile.uri(this, pdf);
        Intent share = new Intent(Intent.ACTION_SEND).setType("application/pdf")
                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        share.setClipData(ClipData.newUri(getContentResolver(), "Приёмка Wi-Fi", uri));
        keep = true;
        startActivity(Intent.createChooser(share, "Отправить PDF"));
    }

    private void save() {
        if (copying) return;
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/pdf").putExtra(Intent.EXTRA_TITLE, "Wi-Fi-" + System.currentTimeMillis() + ".pdf"), SAVE);
        } catch (android.content.ActivityNotFoundException error) {
            Toast.makeText(this, "Открой меню «Поделиться PDF» для сохранения", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == SAVE && result == RESULT_OK && data != null && data.getData() != null) {
            if (pdf == null) pending = data.getData();
            else copy(data.getData());
        }
    }

    private void copy(Uri destination) {
        copying = true;
        new Thread(() -> {
            boolean success = false;
            try (OutputStream stream = getContentResolver().openOutputStream(destination, "wt")) {
                if (stream == null) throw new IOException();
                Files.copy(pdf.toPath(), stream);
                success = true;
            } catch (IOException | RuntimeException error) {
                success = false;
            }
            String result = success ? "PDF сохранён" : "Не удалось сохранить PDF";
            runOnUiThread(() -> {
                copying = false;
                Toast.makeText(getApplicationContext(), result, Toast.LENGTH_LONG).show();
                if (isDestroyed() && !keep) pdf.delete();
            });
        }, "save-pdf").start();
    }

    @Override protected void onDestroy() {
        if (pdf != null && !keep && !copying) pdf.delete();
        super.onDestroy();
    }
}
