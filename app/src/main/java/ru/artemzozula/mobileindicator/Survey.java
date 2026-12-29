package ru.artemzozula.mobileindicator;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static ru.artemzozula.mobileindicator.MonitorService.HttpsResult;

/** Only the fields here can enter an installation report. No network identity or credentials. */
record Survey(long id, String router, String wan, boolean saved, boolean joined, List<Point> points) {
    enum Room {
        START("Стартовая точка"), HALL("Прихожая"), LIVING("Гостиная"), KITCHEN("Кухня"),
        BEDROOM("Спальня"), CHILD("Детская"), OFFICE("Кабинет"), BALCONY("Балкон"),
        FLOOR("Второй этаж"), YARD("Во дворе");
        final String label;
        Room(String label) { this.label = label; }
    }

    enum Reach {
        BOTH("Оба сайта отвечают"), SOJKA("Ответила только Сойка"),
        YANDEX("Ответил только Яндекс"), NONE("Нет ответов HTTPS"),
        ERROR("Сервер вернул ошибку");
        final String title;
        Reach(String title) { this.title = title; }
    }

    record Signal(int dbm, int low, int high, int count, int mhz, int channel, int speed, boolean switched) {
        boolean known() { return count >= 3 && valid(dbm); }
        boolean weak() { return known() && dbm < -75; }
        boolean marginal() { return known() && dbm < -67; }
        String value() { return known() ? dbm + " дБм" : "Нет данных"; }
        String band() { return band(mhz); }
        static String band(int mhz) {
            if (mhz >= 2400 && mhz <= 2500) return "2,4 ГГц";
            if (mhz >= 4900 && mhz < 5925) return "5 ГГц";
            if (mhz >= 5925 && mhz <= 7125) return "6 ГГц";
            return mhz > 0 ? mhz + " МГц" : "—";
        }
        String radio() {
            String text = band() + (channel > 0 ? "  ·  канал " + channel : "");
            return switched ? "Канал менялся  ·  " + text : text;
        }
        String level() {
            if (!known()) return "Сигнал неизвестен";
            if (weak()) return "Слабый сигнал";
            return marginal() ? "Средний сигнал" : "Хороший сигнал";
        }

        static boolean valid(int value) { return value > -127 && value < 0; }

        static Signal collect(List<WifiLink> samples) {
            int[] levels = new int[samples.size()];
            int count = 0, frequency = 0, channel = 0, speed = 0;
            boolean switched = false;
            for (WifiLink link : samples) {
                if (valid(link.rssi())) levels[count++] = link.rssi();
                if (link.frequency() > 0) {
                    if (frequency != 0 && frequency != link.frequency()) switched = true;
                    frequency = link.frequency();
                    channel = link.channel();
                }
                speed = link.speed();
            }
            Arrays.sort(levels, 0, count);
            int median = count == 0 ? 0 : Math.round((levels[(count - 1) / 2] + levels[count / 2]) / 2f);
            return new Signal(median, count == 0 ? 0 : levels[0], count == 0 ? 0 : levels[count - 1],
                    count, frequency, channel, speed, switched);
        }
    }

    record Sample(long time, Signal signal, HttpsResult sojka, HttpsResult yandex) {
        Reach reach() {
            if (!sojka.responded()) return yandex.responded() ? Reach.YANDEX : Reach.NONE;
            if (!yandex.responded()) return Reach.SOJKA;
            return sojka.code() >= 400 || yandex.code() >= 400 ? Reach.ERROR : Reach.BOTH;
        }

        boolean serverError() { return sojka.code() >= 500 || yandex.code() >= 500; }

        String summary() {
            return reach().title + "  ·  " + signal.value();
        }

        static String reply(HttpsResult result) {
            return result.responded() ? result.code() + " · " + result.millis() + " мс" : "нет ответа";
        }
    }

    record Point(Room room, Sample first, Sample current) {
        String difference() {
            if (first == null || !first.signal.known() || !current.signal.known()) return "";
            int change = current.signal.dbm - first.signal.dbm;
            return (change > 0 ? "+" : "") + change + " дБ";
        }
    }

    Survey {
        points = Collections.unmodifiableList(new ArrayList<>(points));
    }

    static Survey manual(long now) { return new Survey(-now, "", "", false, false, Collections.emptyList()); }

    boolean installed() { return id > 0; }

    long updated() {
        long latest = Math.abs(id);
        for (Point p : points) latest = Math.max(latest, p.current.time);
        return latest;
    }

    String installation() {
        if (!installed()) return "Самостоятельная проверка Wi-Fi";
        return router + "  ·  " + (saved ? "Сеть сохранена в Android" : "Сохранение не подтверждено")
                + (joined ? "\nИмя сети совпало" : "\nИмя сети не подтверждено") + "\n" + wan;
    }

    Point find(Room room) {
        for (Point point : points) if (point.room == room) return point;
        return null;
    }

    Survey with(Room room, Sample sample) {
        List<Point> next = new ArrayList<>(points);
        Point old = find(room);
        if (old == null) next.add(new Point(room, null, sample));
        else next.set(next.indexOf(old), new Point(room, old.first == null ? old.current : old.first, sample));
        return new Survey(id, router, wan, saved, joined, next);
    }

    Point weakest() {
        Point worst = null;
        for (Point p : points) {
            if (p.current.signal.known() && (worst == null
                    || p.current.signal.dbm < worst.current.signal.dbm)) worst = p;
        }
        return worst;
    }

    int reached() {
        int count = 0;
        for (Point p : points) if (p.current.sojka.responded() && p.current.yandex.responded()) count++;
        return count;
    }

    boolean hasErrors() {
        for (Point p : points) if (p.current.reach() != Reach.BOTH) return true;
        return false;
    }

    String verdict() {
        if (points.isEmpty()) return "Нет замеров";
        if (points.size() == 1 && hasErrors()) return points.get(0).current.reach().title;
        if (reached() < points.size()) return "Проверь доступ к сайтам";
        if (hasErrors()) return "Есть ответы с ошибкой";
        Point worst = weakest();
        if (worst != null && worst.current.signal.weak()) return "Есть слабая зона";
        for (Point p : points) if (!p.current.signal.known()) return "Есть ответы HTTPS";
        if (worst != null && worst.current.signal.marginal()) return "Средний сигнал";
        return "Связь в норме";
    }

    String advice() {
        if (points.isEmpty()) return "";
        Point worst = weakest();
        if (!hasErrors() && worst != null && worst.current.signal.weak()) {
            return worst.room.label + " — слабый сигнал. Перенеси роутер ближе к этой зоне или выше, затем повтори замер в той же точке.";
        }
        for (Point p : points) {
            Sample s = p.current;
            if (s.reach() == Reach.NONE)
                return p.room.label + " — оба сайта недоступны. Проверь WAN-кабель и получение адреса от провайдера, затем повтори замер рядом с роутером.";
            if (s.serverError()) return p.room.label
                    + " — получен код 5xx. Сервер доступен, но вернул ошибку. Повтори проверку позже.";
            if (s.reach() == Reach.YANDEX)
                return p.room.label + " — Яндекс отвечает, Сойка нет. Возможен сбой сервиса или ограничение доступа. Проверь Сойку через другую сеть.";
            if (s.reach() == Reach.SOJKA)
                return p.room.label + " — Сойка отвечает, Яндекс нет. Повтори проверку, чтобы исключить временный сбой.";
            if (s.sojka.code() >= 400 || s.yandex.code() >= 400)
                return p.room.label + " — связь с серверами есть, но один из ответов содержит код 4xx. Проверь открытие сайта в браузере.";
        }
        for (Point p : points) if (!p.current.signal.known())
            return "Телефон не передал достаточно показаний сигнала. Доступ к сайтам проверен отдельно.";
        if (worst != null && worst.current.signal.marginal())
            return worst.room.label + " — сигнал средний. Попробуй переместить роутер подальше от стен и повтори замер.";
        return points.size() == 1 ? "Оба сайта отвечают. Для проверки покрытия добавь замер в дальней комнате."
                : "Оба сайта ответили во всех проверенных точках. Слабых зон среди замеров нет.";
    }

    JSONObject json() throws JSONException {
        JSONArray list = new JSONArray();
        for (Point point : points) {
            JSONObject item = new JSONObject().put("room", point.room.name()).put("current", encode(point.current));
            if (point.first != null) item.put("first", encode(point.first));
            list.put(item);
        }
        return new JSONObject().put("id", id).put("router", router).put("wan", wan)
                .put("saved", saved).put("joined", joined).put("points", list);
    }

    private static JSONObject encode(Sample s) throws JSONException {
        Signal r = s.signal;
        return new JSONObject().put("time", s.time).put("dbm", r.dbm).put("low", r.low).put("high", r.high)
                .put("count", r.count).put("mhz", r.mhz).put("channel", r.channel).put("speed", r.speed)
                .put("switched", r.switched).put("sojka", s.sojka.code()).put("sojkaMs", s.sojka.millis())
                .put("yandex", s.yandex.code()).put("yandexMs", s.yandex.millis());
    }

    private static Sample decode(JSONObject j) throws JSONException {
        return new Sample(j.getLong("time"), new Signal(j.getInt("dbm"), j.getInt("low"), j.getInt("high"),
                j.getInt("count"), j.getInt("mhz"), j.getInt("channel"), j.getInt("speed"), j.getBoolean("switched")),
                new HttpsResult(j.getInt("sojka"), j.getLong("sojkaMs")),
                new HttpsResult(j.getInt("yandex"), j.getLong("yandexMs")));
    }

    static Survey parse(String data) throws JSONException {
        JSONObject j = new JSONObject(data);
        List<Point> points = new ArrayList<>();
        JSONArray rows = j.getJSONArray("points");
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            points.add(new Point(Room.valueOf(row.getString("room")),
                    row.has("first") ? decode(row.getJSONObject("first")) : null, decode(row.getJSONObject("current"))));
        }
        return new Survey(j.getLong("id"), j.getString("router"), j.getString("wan"),
                j.getBoolean("saved"), j.getBoolean("joined"), points);
    }
}
