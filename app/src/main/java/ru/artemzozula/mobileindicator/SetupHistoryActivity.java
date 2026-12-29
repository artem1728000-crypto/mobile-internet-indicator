package ru.artemzozula.mobileindicator;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;

public final class SetupHistoryActivity extends Activity {
    private static final int SAVE = 1;
    private long selection;
    private boolean exporting;
    private final DateFormat dates = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) selection = state.getLong("selection");
    }

    @Override protected void onResume() {
        super.onResume();
        LinearLayout page = Ui.screen(this);
        Ui.add(page, Ui.text(this, "История настроек", 26, Ui.INK, true), 0);
        List<SetupHistory.Attempt> attempts;
        try (SetupHistory history = new SetupHistory(this)) { attempts = history.attempts(); }
        catch (android.database.sqlite.SQLiteException error) {
            Ui.add(page, Ui.text(this, "История недоступна.", 15, Ui.MUTED, false), 12);
            return;
        }
        if (attempts.isEmpty())
            Ui.add(page, Ui.text(this, "Новые настройки автоматически появятся здесь.", 15, Ui.MUTED, false), 12);
        else Ui.add(page, Ui.button(this, "Экспорт всей истории", false, () -> options(0, "Вся история")), 10);
        java.util.Map<Long, Survey> surveys = new java.util.HashMap<>();
        try (SurveyStore store = new SurveyStore(this)) {
            for (SurveyStore.Entry item : store.list()) surveys.put(item.survey().id(), item.survey());
        } catch (android.database.sqlite.SQLiteException ignored) { /* History remains usable. */ }
        for (SetupHistory.Attempt entry : attempts) {
            String label = entry.label() + (entry.firmware().isEmpty() ? "" : " · " + entry.firmware())
                    + "\n" + dates.format(new Date(entry.id())) + " · " + duration(entry) + "\n" + status(entry);
            android.widget.Button button = Ui.button(this, label, false, () -> attempt(entry));
            button.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
            Ui.add(page, button, 8);
            Survey report = surveys.get(entry.id());
            if (report != null)
                Ui.add(page, Ui.button(this, "Приёмка  ·  " + report.verdict() + "  ›", false,
                        () -> startActivity(SurveyActivity.archive(this, report.id()))), 3);
        }
        if (new File(getFilesDir(), "router-journal.json").isFile())
            Ui.add(page, Ui.button(this, "Последний отдельный журнал", false,
                    () -> options(-1, "Последний отдельный журнал")), 12);
    }

    private static String duration(SetupHistory.Attempt entry) {
        long seconds = Math.max(0, (entry.updated() - entry.id()) / 1000);
        return seconds / 60 + " мин " + seconds % 60 + " с";
    }

    private static String status(SetupHistory.Attempt entry) {
        return switch (entry.status()) {
            case "success" -> "Настройка завершена";
            case "error" -> "Ошибка настройки";
            case "paused" -> "Приостановлено";
            case "waiting" -> "Ожидание Wi-Fi";
            default -> "Не завершено";
        };
    }

    private void attempt(SetupHistory.Attempt entry) {
        String phase;
        try { phase = SetupProgress.Stage.valueOf(entry.phase()).label; }
        catch (IllegalArgumentException error) { phase = ""; }
        String reason = switch (entry.reason()) {
            case "step-timeout" -> "\nМастер не дождался следующего шага.";
            case "reconnect-timeout" -> "\nРоутер не появился в текущей сети Wi-Fi.";
            case "window-closed" -> "\nОкно шлюза было закрыто.";
            default -> "";
        };
        new AlertDialog.Builder(this).setTitle(entry.label())
                .setMessage(status(entry) + " · " + phase + "\n" + dates.format(new Date(entry.id()))
                        + " · " + duration(entry) + (entry.firmware().isEmpty() ? "" : "\nПрошивка " + entry.firmware())
                        + reason)
                .setNegativeButton("Закрыть", null)
                .setNeutralButton("Сохранить JSON", (dialog, which) -> save(entry.id()))
                .setPositiveButton("Поделиться", (dialog, which) -> export(entry.id(), null)).show();
    }

    private void options(long id, String name) {
        new AlertDialog.Builder(this).setTitle(name)
                .setItems(new String[]{"Поделиться", "Сохранить JSON"}, (dialog, which) -> {
                    if (which == 0) export(id, null);
                    else save(id);
                }).show();
    }

    private void save(long id) {
        if (exporting) return;
        selection = id;
        String name = id < 0 ? "router-legacy.json" : id == 0 ? "router-history.json" : "router-setup-" + id + ".json";
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, name), SAVE);
    }

    private void export(long id, Uri destination) {
        if (exporting) return;
        exporting = true;
        new Thread(() -> {
            try {
                File shared = destination == null ? SetupReportFile.newReport(this) : null;
                try (OutputStream output = shared == null ? getContentResolver().openOutputStream(destination)
                        : new FileOutputStream(shared)) {
                    if (output == null) throw new IOException("No report output");
                    writeReport(id, output);
                }
                Uri shareUri = shared == null ? null : SetupReportFile.uri(this, shared);
                runOnUiThread(() -> finishExport(shareUri, true));
            } catch (IOException | org.json.JSONException | SecurityException | android.database.sqlite.SQLiteException error) {
                runOnUiThread(() -> finishExport(null, false));
            }
        }, "router-history-export").start();
    }

    private void writeReport(long id, OutputStream output) throws IOException, org.json.JSONException {
        try (SetupHistory history = new SetupHistory(this)) {
            OutputStreamWriter writer = new OutputStreamWriter(output, StandardCharsets.UTF_8);
            if (id < 0) writer.write(RouterJournal.legacyReport(this).toString());
            else if (id > 0) {
                JSONObject report = history.report(id);
                if (report == null) throw new IOException("Attempt is unavailable");
                writer.write(report.toString());
            } else {
                writer.write("{\"format\":1,\"attempts\":[");
                boolean first = true;
                for (SetupHistory.Attempt entry : history.attempts()) {
                    JSONObject report = history.report(entry.id());
                    if (report == null) continue;
                    if (!first) writer.write(',');
                    writer.write(report.toString());
                    first = false;
                }
                writer.write("]}");
            }
            writer.flush();
        }
    }

    private void finishExport(Uri uri, boolean success) {
        exporting = false;
        if (isFinishing() || isDestroyed()) return;
        if (uri != null) {
            Intent share = new Intent(Intent.ACTION_SEND).setType("application/json")
                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            share.setClipData(ClipData.newUri(getContentResolver(), "Отчёт настройки", uri));
            startActivity(Intent.createChooser(share, "Отправить отчёт настройки"));
        } else Toast.makeText(this, success ? "Отчёт сохранён" : "Не удалось выгрузить отчёт", Toast.LENGTH_LONG).show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == SAVE && result == RESULT_OK && data != null && data.getData() != null)
            export(selection, data.getData());
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putLong("selection", selection);
    }
}
