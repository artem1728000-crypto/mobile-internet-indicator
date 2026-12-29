package ru.artemzozula.mobileindicator;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Network;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static ru.artemzozula.mobileindicator.Survey.*;

public final class SurveyActivity extends Activity {
    private Survey survey;
    private SurveyRun.Target target;
    private SurveyRun run;
    private boolean demo, archived, resumed;
    private Room measuring;
    private TextView live;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::updateSignal;

    static Intent live(Context context, Survey survey, SurveyRun.Target target) {
        Intent intent = archive(context, survey.id());
        if (target.current(context) != null) intent.putExtra("network", target.handle());
        try { intent.putExtra("report", survey.json().toString()); }
        catch (JSONException ignored) { /* The saved copy is also accessible by id. */ }
        return intent;
    }

    static Intent demo(Context context) {
        return new Intent(context, SurveyActivity.class).putExtra("demo", true);
    }

    static Intent archive(Context context, long id) {
        return new Intent(context, SurveyActivity.class).putExtra("id", id);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        long id = getIntent().getLongExtra("id", 0);
        demo = getIntent().getBooleanExtra("demo", false);
        archived = id != 0 && !getIntent().hasExtra("network");
        String json = state == null ? getIntent().getStringExtra("report") : state.getString("report");
        if (json != null) {
            try { survey = Survey.parse(json); }
            catch (JSONException | IllegalArgumentException ignored) { /* Try the archive. */ }
        }
        if (survey == null && id != 0) survey = SurveyStore.read(this, id);
        if (survey == null && id != 0) {
            Toast.makeText(this, "Отчёт больше недоступен", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        if (survey == null) survey = demo ? example() : Survey.manual(System.currentTimeMillis());
        if (archived || demo) {
            render("");
            return;
        }
        if (getLastNonConfigurationInstance() instanceof SurveyRun.Target previous) target = previous;
        else if (state == null) {
            Network current = RouterLink.activeWifi(this);
            if (current != null && (id == 0 || current.getNetworkHandle() == getIntent().getLongExtra("network", 0)))
                target = SurveyRun.Target.read(this, current);
        }
        if (target == null && !survey.points().isEmpty()) {
            archived = true;
            render("Сеанс Wi-Fi завершён. Сохранённые замеры доступны для просмотра.");
        } else if (survey.points().isEmpty() && target == null) offline();
        else if (state != null && state.containsKey("measuring")) measure(Room.valueOf(state.getString("measuring")));
        else if (survey.points().isEmpty()) measure(Room.START);
        else render("");
    }

    @Override public Object onRetainNonConfigurationInstance() { return target; }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        try { state.putString("report", survey.json().toString()); }
        catch (JSONException ignored) {}
        if (measuring != null) state.putString("measuring", measuring.name());
    }

    private LinearLayout page(String label) {
        main.removeCallbacks(refresh);
        live = null;
        LinearLayout page = Ui.screen(this);
        Ui.add(page, Ui.text(this, label, 12, demo ? Ui.AMBER : Ui.BLUE, true), 0);
        Ui.add(page, Ui.text(this, "Приёмка Wi-Fi", 27, Ui.INK, true), 4);
        return page;
    }

    private LinearLayout card(LinearLayout page, int color) {
        LinearLayout card = Ui.column(this);
        Ui.pad(card, 16, 15);
        card.setBackground(Ui.shape(this, Ui.SURFACE, color, 18));
        Ui.add(page, card, 14);
        return card;
    }

    private void offline() {
        LinearLayout page = page("ПРОВЕРКА СЕТИ");
        Ui.add(page, Ui.text(this, "Подключись к Wi-Fi", 21, Ui.INK, true), 24);
        Ui.add(page, Ui.text(this, "После подключения проверим сигнал и доступ к двум сайтам именно через Wi-Fi. "
                + "Настройки роутера останутся без изменений.", 15, Ui.MUTED, false), 8);
        Ui.add(page, Ui.button(this, "Выбрать Wi-Fi", true, () -> {
            if (!WifiPicker.open(this, 1))
                Toast.makeText(this, "Открой настройки Wi-Fi в Android", Toast.LENGTH_LONG).show();
        }), 16);
        Ui.add(page, Ui.button(this, "Пример приёмки", false, () -> startActivity(demo(this))), 8);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (isFinishing() || archived || demo || survey == null) return;
        if (target == null && survey.points().isEmpty()) {
            Network current = RouterLink.activeWifi(this);
            if (current != null) {
                target = SurveyRun.Target.read(this, current);
                measure(Room.START);
            }
        }
        updateSignal();
    }

    @Override protected void onPause() {
        resumed = false;
        main.removeCallbacks(refresh);
        super.onPause();
    }

    @Override protected void onStop() {
        if (run != null) {
            run.cancel();
            run = null;
            measuring = null;
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (!isChangingConfigurations() && !isFinishing())
                render("Замер прерван. Повтори его в нужной точке.");
        }
        super.onStop();
    }

    private void updateSignal() {
        main.removeCallbacks(refresh);
        if (!resumed || live == null || target == null) return;
        Network wifi = target.current(this);
        WifiLink link = WifiLink.read(this, wifi);
        if (link == null) {
            live.setText("Wi-Fi сменился. Начни новую приёмку.");
            live.setTextColor(Ui.AMBER);
        } else {
            boolean valid = Signal.valid(link.rssi());
            live.setText("Сейчас   " + (valid ? link.rssi() + " дБм" : "—") + "  ·  " + Signal.band(link.frequency()));
            live.setTextColor(!valid ? Ui.MUTED : signalColor(link.rssi()));
            main.postDelayed(refresh, 1200);
        }
    }

    private void measure(Room room) {
        if (archived || run != null) return;
        if (demo) {
            survey = survey.with(room, synthetic(-56, 5180, 36, 113, 68));
            render("");
            return;
        }
        if (target == null || target.current(this) == null) {
            disconnected();
            return;
        }
        measuring = room;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout page = page("ЗАМЕР СИГНАЛА");
        LinearLayout panel = card(page, Ui.LINE);
        Ui.add(panel, Ui.text(this, room.label, 18, Ui.INK, true), 0);
        TextView value = Ui.text(this, "—", 36, Ui.GREEN, true);
        Ui.add(panel, value, 12);
        TextView count = Ui.text(this, "", 14, Ui.MUTED, false);
        Ui.add(panel, count, 6);
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(SurveyRun.COUNT);
        Ui.add(panel, bar, 8);
        Ui.add(panel, Ui.text(this, "Проверяем Сойку и Яндекс по HTTPS через Wi-Fi.", 14, Ui.MUTED, false), 8);
        Ui.add(page, Ui.button(this, "Отменить замер", false, () -> {
            run.cancel();
            run = null;
            measuring = null;
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (survey.points().isEmpty()) finish();
            else render("");
        }), 12);
        run = new SurveyRun(this, target, new SurveyRun.Listener() {
            @Override public void reading(int number, WifiLink link) {
                boolean known = Signal.valid(link.rssi());
                value.setText(known ? link.rssi() + " дБм" : "—");
                value.setTextColor(known ? signalColor(link.rssi()) : Ui.MUTED);
                bar.setProgress(number);
                count.setText(number + " из " + SurveyRun.COUNT + "  ·  " + Signal.band(link.frequency()));
            }

            @Override public void finished(Sample sample) {
                run = null;
                measuring = null;
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                if (sample == null) {
                    disconnected();
                    return;
                }
                survey = survey.with(room, sample);
                String notice = "";
                try (SurveyStore store = new SurveyStore(SurveyActivity.this)) {
                    store.save(survey);
                } catch (android.database.sqlite.SQLiteException | JSONException error) {
                    notice = "Не удалось записать замер в архив. Можно сохранить PDF.";
                }
                render(notice);
            }
        });
        run.start();
    }

    private void disconnected() {
        if (survey.points().isEmpty()) {
            target = null;
            offline();
        } else {
            archived = true;
            render("Подключение изменилось. Замеры другой сети не добавлены.");
        }
    }

    private void render(String notice) {
        LinearLayout page = page(demo ? "ДЕМО  /  ПРИМЕР ДАННЫХ" : archived ? "СОХРАНЁННЫЙ ОТЧЁТ" : "ЗАМЕРЫ ПО КОМНАТАМ");
        if (!notice.isEmpty()) Ui.add(page, Ui.text(this, notice, 14, Ui.AMBER, false), 8);
        if (survey.points().isEmpty()) {
            Ui.add(page, Ui.button(this, "Повторить замер", true, () -> measure(Room.START)), 14);
            return;
        }
        Point worst = survey.weakest();
        boolean warning = survey.hasErrors() || worst != null && worst.current().signal().marginal();
        int accent = warning ? Ui.AMBER : worst == null ? Ui.BLUE : Ui.GREEN;
        LinearLayout summary = card(page, warning ? 0xFF755737 : 0xFF296353);
        Ui.add(summary, Ui.text(this, survey.verdict(), 21, accent, true), 0);
        String stats = "Оба сайта ответили  ·  " + survey.reached() + " из " + survey.points().size();
        if (worst != null && survey.points().size() > 1)
            stats += "\nМинимум  ·  " + worst.room().label + "  " + worst.current().signal().value();
        Ui.add(summary, Ui.text(this, stats, 14, Ui.INK, true), 6);
        Point latest = null;
        for (Point p : survey.points()) {
            if (!p.difference().isEmpty() && (latest == null || p.current().time() > latest.current().time()))
                latest = p;
        }
        if (latest != null) {
            Signal before = latest.first().signal(), after = latest.current().signal();
            String change = latest.room().label + "  ·  " + latest.difference() + "\n"
                    + before.value() + " → " + after.value();
            if (!before.band().equals(after.band())) change += "\n" + before.band() + " → " + after.band();
            Ui.add(summary, Ui.text(this, change, 14, Ui.BLUE, true), 8);
        }
        Ui.add(summary, Ui.text(this, survey.advice(), 14, Ui.MUTED, false), 8);
        if (!archived && !demo) {
            live = Ui.text(this, "", 15, Ui.BLUE, true);
            Ui.add(page, live, 16);
            updateSignal();
        }
        if (!archived) {
            if (survey.points().size() < Room.values().length && !demo)
                Ui.add(page, Ui.button(this, "Добавить комнату", true, this::chooseRoom), 10);
            if (demo && survey.find(Room.BEDROOM).first() == null)
                Ui.add(page, Ui.button(this, "Повторить замер в спальне", true, () -> measure(Room.BEDROOM)), 12);
        }
        Ui.add(page, Ui.button(this, "Посмотреть PDF", archived, () -> ReportActivity.open(this, survey, demo)), 8);
        if (demo) Ui.add(page, Ui.button(this, "Пример QR-кода", false,
                () -> WifiQr.show(this, "Demo_WiFi", "DemoPass42")), 8);
        Ui.add(page, Ui.text(this, "Покрытие", 20, Ui.INK, true), 22);
        Ui.add(page, Ui.text(this, archived ? "Последний замер в каждой точке"
                : "Нажми на точку, чтобы увидеть детали и повторить замер.", 14, Ui.MUTED, false), 4);
        for (Point point : survey.points()) addPoint(page, point);
        if (survey.installed()) {
            Ui.add(page, Ui.text(this, "Результат настройки", 18, Ui.INK, true), 18);
            Ui.add(page, Ui.text(this, survey.installation(), 14, Ui.MUTED, false), 6);
        }
        Ui.add(page, Ui.text(this, "Сигнал — медиана показаний телефона. Чем ближе к нулю, тем лучше. "
                + "Хороший от −67 дБм, слабый ниже −75 дБм. Время HTTPS измерено до ответа сервера.",
                13, Ui.MUTED, false), 16);
        if (archived) Ui.add(page, Ui.button(this, "Новая приёмка", false,
                () -> startActivity(new Intent(this, SurveyActivity.class))), 16);
        Ui.add(page, Ui.button(this, getCallingActivity() == null ? "На главный экран" : "К результату настройки",
                false, () -> MainActivity.returnFrom(this)), 10);
    }

    private void chooseRoom() {
        List<Room> rooms = new ArrayList<>();
        for (Room room : Room.values()) if (survey.find(room) == null) rooms.add(room);
        String[] names = new String[rooms.size()];
        for (int i = 0; i < names.length; i++) names[i] = rooms.get(i).label;
        new AlertDialog.Builder(this).setTitle("Где ты сейчас?").setItems(names, (d, i) -> measure(rooms.get(i)))
                .setNegativeButton("Отмена", null).show();
    }

    private void addPoint(LinearLayout page, Point p) {
        LinearLayout row = card(page, Ui.LINE);
        Sample current = p.current();
        Signal signal = current.signal();
        int color = signal.known() ? signalColor(signal.dbm()) : Ui.MUTED;
        TextView title = Ui.text(this, p.room().label + "  ›", 17, Ui.INK, true);
        Ui.add(row, title, 0);
        Ui.add(row, Ui.text(this, signal.value() + "  ·  " + signal.band(), 15, color, true), 4);
        if (signal.known()) {
            View scale = new LevelBar(this, signal.dbm(), color);
            Ui.add(row, scale, 7);
            scale.getLayoutParams().height = Ui.dp(this, 7);
        }
        if (p.first() != null) {
            String diff = p.difference();
            Ui.add(row, Ui.text(this, "Было " + p.first().signal().value() + (diff.isEmpty() ? "" : "  ·  " + diff),
                    14, Ui.BLUE, true), 6);
        }
        Ui.add(row, Ui.text(this, "Сойка   " + Sample.reply(current.sojka()) + "\nЯндекс   " + Sample.reply(current.yandex()),
                14, current.reach() == Reach.BOTH ? Ui.MUTED : Ui.AMBER, false), 8);
        row.setOnClickListener(v -> details(p));
        row.setFocusable(true);
    }

    private void details(Point point) {
        String message = describe(point.current());
        if (point.first() != null) message += "\n\nПервый замер\n" + describe(point.first());
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(point.room().label)
                .setMessage(message).setNegativeButton("Закрыть", null);
        if (!archived) dialog.setPositiveButton("Повторить замер", (d, i) -> measure(point.room()));
        dialog.show();
    }

    private static String describe(Sample sample) {
        Signal s = sample.signal();
        String info = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(new Date(sample.time()))
                + "\n" + s.level() + "  ·  " + s.value();
        if (s.known()) info += "\nОт " + s.low() + " до " + s.high() + " дБм  ·  " + s.count() + " из 5";
        info += "\n" + s.radio();
        if (s.speed() > 0) info += "\nДо точки доступа  ·  " + s.speed() + " Мбит/с";
        return info + "\nСойка  ·  " + Sample.reply(sample.sojka()) + "\nЯндекс  ·  " + Sample.reply(sample.yandex());
    }

    private static int signalColor(int dbm) { return dbm < -75 ? Ui.RED : dbm < -67 ? Ui.AMBER : Ui.GREEN; }

    private static final class LevelBar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int dbm, color;
        LevelBar(Context context, int dbm, int color) {
            super(context);
            this.dbm = dbm;
            this.color = color;
        }
        @Override protected void onDraw(Canvas canvas) {
            float radius = getHeight() / 2f;
            paint.setColor(Ui.LINE);
            canvas.drawRoundRect(0, 0, getWidth(), getHeight(), radius, radius, paint);
            paint.setColor(color);
            float level = Math.max(.04f, Math.min(1f, (dbm + 100) / 70f));
            canvas.drawRoundRect(0, 0, getWidth() * level, getHeight(), radius, radius, paint);
        }
    }

    private static Sample synthetic(int dbm, int mhz, int channel, int sojka, int yandex) {
        return new Sample(System.currentTimeMillis(), new Signal(dbm, dbm - 2, dbm + 3, 5, mhz, channel, 144, false),
                new MonitorService.HttpsResult(200, sojka), new MonitorService.HttpsResult(200, yandex));
    }

    private static Survey example() {
        return new Survey(System.currentTimeMillis(), "Xiaomi AX3000t (Qualcomm)", "Порт 1 закреплён за WAN.",
                true, true, java.util.Collections.emptyList())
                .with(Room.START, synthetic(-42, 5180, 36, 82, 48))
                .with(Room.LIVING, synthetic(-54, 5180, 36, 90, 53))
                .with(Room.KITCHEN, synthetic(-64, 2412, 1, 112, 75))
                .with(Room.BEDROOM, synthetic(-81, 2412, 1, 380, 225));
    }
}
