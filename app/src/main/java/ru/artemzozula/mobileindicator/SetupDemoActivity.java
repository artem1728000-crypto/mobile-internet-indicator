package ru.artemzozula.mobileindicator;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public final class SetupDemoActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private JSONArray frames;
    private int frame;
    private SetupProgress progress;
    private TextView model;
    private Button next, home;
    private final Runnable advance = this::showFrame;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = Ui.screen(this);
        Ui.add(page, Ui.text(this, "Демонстрация настройки", 27, Ui.INK, true), 0);
        Ui.add(page, Ui.text(this, "Запись типовых шагов. Демонстрация работает без подключения к роутеру.",
                14, Ui.MUTED, false), 8);
        try (InputStream input = getAssets().open("setup-replay.json");
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[2048];
            for (int size; (size = input.read(buffer)) != -1;) output.write(buffer, 0, size);
            JSONArray scenarios = new JSONObject(output.toString(StandardCharsets.UTF_8.name()))
                    .getJSONArray("scenarios");
            for (int i = 0; i < scenarios.length(); i++) {
                JSONObject scenario = scenarios.getJSONObject(i);
                String name = scenario.getString("manufacturer") + " " + scenario.getString("model");
                Ui.add(page, Ui.button(this, name, false, () -> startReplay(name, scenario.optJSONArray("frames"))), 8);
            }
        } catch (java.io.IOException | org.json.JSONException error) {
            Ui.add(page, Ui.text(this, "Запись демонстрации недоступна.", 15, Ui.RED, false), 12);
            return;
        }
        Ui.add(page, Ui.button(this, "Пример приёмки Wi-Fi", false,
                () -> startActivity(SurveyActivity.demo(this))), 8);
        model = Ui.text(this, "", 18, Ui.INK, true);
        model.setVisibility(android.view.View.GONE);
        Ui.add(page, model, 16);
        progress = new SetupProgress(this);
        Ui.add(page, progress.view, 8);
        home = Ui.button(this, "На главный экран", true, () -> MainActivity.returnFrom(this));
        home.setVisibility(android.view.View.GONE);
        Ui.add(page, home, 8);
        next = Ui.button(this, "Следующий шаг", false, this::showFrame);
        next.setVisibility(android.view.View.GONE);
        Ui.add(page, next, 8);
    }

    private void startReplay(String name, JSONArray replay) {
        main.removeCallbacks(advance);
        if (replay == null || replay.length() == 0) return;
        model.setText(name);
        model.setVisibility(android.view.View.VISIBLE);
        next.setVisibility(android.view.View.VISIBLE);
        frames = replay;
        frame = 0;
        showFrame();
    }

    private void showFrame() {
        main.removeCallbacks(advance);
        if (frame >= frames.length()) { frame = 0; }
        JSONArray item = frames.optJSONArray(frame++);
        if (item == null) return;
        progress.show(SetupProgress.Stage.valueOf(item.optString(0)), item.optString(1));
        next.setText(frame < frames.length() ? "Следующий шаг" : "Повторить демонстрацию");
        home.setVisibility(frame < frames.length() ? android.view.View.GONE : android.view.View.VISIBLE);
        if (frame < frames.length()) main.postDelayed(advance, 3600);
    }

    @Override protected void onPause() {
        main.removeCallbacks(advance);
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (frames != null && frame < frames.length()) main.postDelayed(advance, 3600);
    }
}
