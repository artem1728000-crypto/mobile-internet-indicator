package ru.artemzozula.mobileindicator;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

final class SetupProgress {
    enum Stage {
        PANEL("Панель роутера"), WIFI("Настройка Wi-Fi"), ANDROID("Сохранение сети в Android"),
        RECONNECT("Переподключение"), WAN("Настройка WAN"), VERIFY("Проверка результата"), DONE("Итог настройки");
        final String label;

        Stage(String label) { this.label = label; }
    }

    final LinearLayout view;
    private final TextView title, detail;
    private final ProgressBar bar;
    private String rendered = "";
    private Stage current = Stage.PANEL;
    private java.util.function.Consumer<Stage> listener;

    SetupProgress(Context context) {
        view = Ui.column(context);
        Ui.pad(view, 12, 8);
        view.setBackground(Ui.shape(context, Ui.SURFACE, Ui.LINE, 14));
        title = Ui.text(context, "", 15, Ui.INK, true);
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        detail = Ui.text(context, "", 13, Ui.MUTED, false);
        detail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        bar = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(Stage.DONE.ordinal());
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Ui.add(view, title, 0);
        Ui.add(view, bar, 2);
        Ui.add(view, detail, 2);
        view.setVisibility(View.GONE);
    }

    void show(Stage stage, String message) {
        if (stage != current && listener != null) listener.accept(stage);
        current = stage;
        String caption = stage == Stage.DONE ? stage.label
                : (stage.ordinal() + 1) + " из " + Stage.DONE.ordinal() + " · " + stage.label;
        if (rendered.equals(caption + "\n" + message)) return;
        rendered = caption + "\n" + message;
        title.setText(caption);
        detail.setText(message);
        detail.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
        bar.setProgress(Math.min(stage.ordinal() + 1, Stage.DONE.ordinal()));
        view.setVisibility(View.VISIBLE);
    }

    Stage current() { return current; }

    void onStage(java.util.function.Consumer<Stage> listener) { this.listener = listener; }
}
