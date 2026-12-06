package ru.artemzozula.mobileindicator;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.util.UUID;

public final class ProfileActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        render();
    }

    private void render() {
        LinearLayout page = Ui.screen(this);
        Ui.add(page, Ui.text(this, "Профили установки", 27, Ui.INK, true), 0);
        Ui.add(page, Ui.button(this, "Новый профиль", true, () -> edit(SetupProfiles.DEFAULT)), 14);
        for (SetupProfiles.Profile profile : SetupProfiles.read(this)) {
            String wifi = profile.prefix().isEmpty() ? "Заводское имя" : profile.prefix() + "_…";
            Ui.add(page, Ui.button(this, profile.title() + " · " + wifi, false, () -> edit(profile)), 8);
        }
    }

    private EditText field(LinearLayout layout, String label, String value) {
        Ui.add(layout, Ui.text(this, label, 13, Ui.MUTED, false), 8);
        EditText field = new EditText(this);
        field.setHint(label);
        field.setSingleLine(true);
        field.setText(value);
        Ui.add(layout, field, 0);
        return field;
    }

    private void edit(SetupProfiles.Profile original) {
        LinearLayout form = Ui.column(this);
        Ui.pad(form, 20, 8);
        EditText name = field(form, "Название профиля", original.title().equals(SetupProfiles.DEFAULT.title())
                && original.id().isEmpty() ? "" : original.title());
        EditText prefix = field(form, "Префикс Wi-Fi (по желанию)", original.prefix());
        Ui.add(form, Ui.text(this, "К префиксу добавится заводской суффикс. WAN настраивается через DHCP.",
                13, Ui.MUTED, false), 2);
        CheckBox wan = new CheckBox(this);
        wan.setText("Фиксировать WAN на поддерживаемых моделях");
        wan.setChecked(original.fixedWan());
        Ui.add(form, wan, 8);
        CheckBox remember = new CheckBox(this);
        remember.setText("Хранить пароль в Android Keystore");
        remember.setChecked(original.hasPassword());
        Ui.add(form, remember, 2);
        EditText secret = field(form, original.hasPassword() ? "Новый пароль (по желанию)" : "Пароль Wi-Fi", "");
        secret.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        secret.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        secret.setSaveEnabled(false);
        secret.setEnabled(remember.isChecked());
        remember.setOnCheckedChangeListener((button, checked) -> secret.setEnabled(checked));

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(form);
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle("Профиль установки")
                .setView(scroll).setNegativeButton("Отмена", null).setPositiveButton("Сохранить", null);
        if (!original.id().isEmpty()) builder.setNeutralButton("Удалить", (dialog, which) -> confirmRemove(original));
        AlertDialog dialog = builder.create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String title = name.getText().toString().trim();
            String networkPrefix = prefix.getText().toString().trim();
            String password = secret.getText().toString();
            if (title.isEmpty() || title.length() > 40) {
                name.setError("Укажи название до 40 символов");
                return;
            }
            if (!networkPrefix.matches("[A-Za-z0-9 _-]{0,20}")) {
                prefix.setError("До 20 латинских букв, цифр, пробелов, дефисов или подчёркиваний");
                return;
            }
            if (remember.isChecked() && (!original.hasPassword() || !password.isEmpty())
                    && !SetupProfiles.validPassword(password)) {
                secret.setError("Введи 8–63 печатных символа ASCII");
                return;
            }
            try {
                String id = original.id().isEmpty() ? UUID.randomUUID().toString() : original.id();
                SetupProfiles.Profile profile = new SetupProfiles.Profile(id, title, networkPrefix, wan.isChecked(),
                        remember.isChecked() ? original.iv() : "", remember.isChecked() ? original.secret() : "");
                if (remember.isChecked() && !password.isEmpty()) profile = SetupProfiles.withPassword(this, profile, password);
                SetupProfiles.save(this, profile);
                dialog.dismiss();
                render();
            } catch (java.io.IOException | java.security.GeneralSecurityException | org.json.JSONException error) {
                Toast.makeText(this, "Не удалось сохранить профиль", Toast.LENGTH_LONG).show();
            }
        });
    }

    private void confirmRemove(SetupProfiles.Profile profile) {
        new AlertDialog.Builder(this).setMessage("Удалить профиль «" + profile.title() + "»?")
                .setNegativeButton("Отмена", null).setPositiveButton("Удалить", (dialog, which) -> {
                    try {
                        SetupProfiles.remove(this, profile.id());
                        render();
                    } catch (java.io.IOException | org.json.JSONException error) {
                        Toast.makeText(this, "Не удалось удалить профиль", Toast.LENGTH_LONG).show();
                    }
                }).show();
    }
}
