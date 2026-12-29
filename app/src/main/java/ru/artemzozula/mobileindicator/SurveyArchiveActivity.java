package ru.artemzozula.mobileindicator;

import android.app.Activity;
import android.app.AlertDialog;
import android.database.sqlite.SQLiteException;
import android.text.InputFilter;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;

public final class SurveyArchiveActivity extends Activity {
    @Override protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        LinearLayout page = Ui.screen(this);
        Ui.add(page, Ui.text(this, "Отчёты Wi-Fi", 26, Ui.INK, true), 0);
        List<SurveyStore.Entry> reports;
        try (SurveyStore store = new SurveyStore(this)) {
            reports = store.list();
        } catch (SQLiteException error) {
            Ui.add(page, Ui.text(this, "Не удалось открыть отчёты.", 15, Ui.RED, true), 16);
            return;
        }
        Ui.add(page, Ui.text(this, reports.isEmpty()
                ? "После первого замера здесь появится отчёт о приёмке."
                : "На телефоне хранятся последние 30 отчётов. Название объекта видно только здесь.",
                14, Ui.MUTED, false), 8);
        DateFormat dates = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        for (SurveyStore.Entry entry : reports) {
            Survey survey = entry.survey();
            String title = entry.label().isEmpty() ? (survey.installed() ? survey.router() : "Проверка Wi-Fi")
                    : entry.label();
            LinearLayout card = Ui.column(this);
            card.setBackground(Ui.shape(this, Ui.SURFACE, Ui.LINE, 18));
            Ui.pad(card, 12, 12);
            Ui.add(page, card, 12);
            Ui.add(card, Ui.text(this, dates.format(new Date(survey.updated())) + "  ·  Точек " + survey.points().size(),
                    13, Ui.MUTED, false), 0);
            Button open = Ui.button(this, title + "  ›\n" + survey.verdict(), false,
                    () -> startActivity(SurveyActivity.archive(this, survey.id())));
            open.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            Ui.add(card, open, 8);
            Ui.add(card, Ui.button(this, "Название и удаление", false, () -> edit(entry)), 6);
        }
    }

    private void edit(SurveyStore.Entry entry) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint("Название объекта");
        field.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(48)});
        field.setText(entry.label());
        field.setSelection(field.length());
        new AlertDialog.Builder(this).setTitle("Только на этом телефоне")
                .setMessage("Название не попадёт в PDF или журнал настройки.").setView(field)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Сохранить", (dialog, which) ->
                        update(entry.survey().id(), field.getText().toString().trim()))
                .setNeutralButton("Удалить", (dialog, which) ->
                        new AlertDialog.Builder(this).setTitle("Удалить отчёт о приёмке?")
                                .setMessage("Замеры по комнатам будут удалены. История настройки останется.")
                                .setNegativeButton("Отмена", null)
                                .setPositiveButton("Удалить", (d, i) -> update(entry.survey().id(), null)).show())
                .show();
    }

    private void update(long id, String name) {
        try (SurveyStore store = new SurveyStore(this)) {
            if (name == null) store.delete(id);
            else store.rename(id, name);
        } catch (SQLiteException error) {
            Toast.makeText(this, "Не удалось обновить отчёт", Toast.LENGTH_LONG).show();
        }
        render();
    }
}
