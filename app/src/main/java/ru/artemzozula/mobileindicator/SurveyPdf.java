package ru.artemzozula.mobileindicator;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** A4 in print points. The report can only draw fields from the survey. */
final class SurveyPdf {
    private static final int LEFT = 34, RIGHT = 561, WIDTH = RIGHT - LEFT;
    private static final int INK = 0xFF142D46, SECONDARY = 0xFF465F74, TEAL = 0xFF007565;
    private static final int AMBER = 0xFF965506, RED = 0xFFAA3435, RULE = 0xFFDCE5EB;
    private final Canvas canvas;
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final SimpleDateFormat clock = new SimpleDateFormat("dd.MM  ·  HH:mm", Locale.ROOT);

    private SurveyPdf(Canvas canvas) { this.canvas = canvas; }

    static void write(Survey survey, boolean demo, OutputStream out) throws IOException {
        if (survey.points().isEmpty() || survey.points().size() > Survey.Room.values().length)
            throw new IOException("Invalid survey size");
        PdfDocument document = new PdfDocument();
        try {
            PdfDocument.Page page = document.startPage(new PdfDocument.PageInfo.Builder(595, 842, 1).create());
            try {
                new SurveyPdf(page.getCanvas()).draw(survey, demo);
            } finally {
                document.finishPage(page);
            }
            document.writeTo(out);
        } finally {
            document.close();
        }
    }

    private void draw(Survey survey, boolean demo) {
        canvas.drawColor(0xFFFFFFFF);
        for (int i = 0; i < 3; i++) box(LEFT + i * 6, 36 - i * 5, 4, 5 + i * 5, 1, TEAL);
        text("МАСТЕР РОУТЕРОВ", 59, 40, 128, 10, TEAL, true);
        if (demo) text("ДЕМО  /  УСЛОВНЫЕ ДАННЫЕ", 207, 40, 176, 10, AMBER, true);
        String date = new SimpleDateFormat("dd.MM.yyyy  ·  HH:mm", Locale.ROOT).format(new Date(survey.updated()));
        text(date, 459, 40, 102, 10, SECONDARY, false);
        text("Приёмка Wi-Fi", LEFT, 78, WIDTH, 28, INK, true);

        Survey.Point worst = survey.weakest();
        box(LEFT, 95, WIDTH, 65, 8, 0xFFEEF6F6);
        text("Итог проверки", 49, 115, 203, 10, SECONDARY, false);
        text(survey.verdict(), 49, 141, 203, 17, INK, true);
        box(264, 109, 1, 37, 0, 0xFFCDDFDF);
        text("Точек с ответами", 280, 115, 113, 10, SECONDARY, false);
        int count = survey.points().size();
        text(survey.reached() + " из " + count, 280, 135, 113, 15, INK, true);
        text("Оба сайта без 5xx", 280, 150, 113, 10, SECONDARY, false);
        box(402, 109, 1, 37, 0, 0xFFCDDFDF);
        text("Минимум сигнала", 418, 115, 130, 10, SECONDARY, false);
        text(worst == null ? "Нет данных" : worst.current().signal().value(),
                418, 135, 130, 15, worst == null ? INK : signalColor(worst.current().signal()), true);
        if (worst != null) text(worst.room().label, 418, 150, 130, 10, SECONDARY, false);

        int y = 176;
        if (survey.installed()) {
            paragraph(survey.router(), LEFT, y, WIDTH, 28, 12, INK, true);
            String wifi = (survey.saved() ? "Сеть сохранена в Android" : "Сохранение сети в Android не подтверждено")
                    + (survey.joined() ? "  ·  Имя сети совпало" : "  ·  Имя сети не подтверждено");
            text(wifi, LEFT, y + 36, WIDTH, 10, SECONDARY, false);
            paragraph(survey.wan(), LEFT, y + 42, WIDTH, 26, 10, SECONDARY, false);
            y += 68;
        } else {
            text("Самостоятельная проверка Wi-Fi", LEFT, y + 10, WIDTH, 11, SECONDARY, false);
            y += 23;
        }

        text("Покрытие и доступ к сайтам", LEFT, y + 18, WIDTH, 15, INK, true);
        y += 30;
        box(LEFT, y, WIDTH, 23, 4, 0xFFEDF2F6);
        text("Точка", 43, y + 15, 93, 10, SECONDARY, true);
        text("Сигнал", 147, y + 15, 110, 10, SECONDARY, true);
        text("Диапазон", 272, y + 15, 75, 10, SECONDARY, true);
        text("Сойка", 356, y + 15, 93, 10, SECONDARY, true);
        text("Яндекс", 459, y + 15, 93, 10, SECONDARY, true);
        y += 23;
        int height = Math.min(76, (637 - y) / count);
        boolean repeated = false;
        for (Survey.Point p : survey.points()) {
            row(p, y, height);
            if (!p.difference().isEmpty()) repeated = true;
            y += height;
        }
        y += 17;
        text("Чем ближе сигнал к нулю, тем он сильнее. Ниже −75 дБм сигнал считается слабым.",
                LEFT, y, WIDTH, 9.5f, SECONDARY, false);
        if (repeated) {
            y += 14;
            text("Вертикальная метка показывает первый замер. Рядом с текущим сигналом указано изменение в дБ.",
                    LEFT, y, WIDTH, 9.5f, SECONDARY, false);
        }
        y += 14;
        text("Для каждого сайта указаны код HTTP и время до ответа по HTTPS. Скорость интернета не измерялась.",
                LEFT, y, WIDTH, 9.5f, SECONDARY, false);
        y += 19;
        box(LEFT, y, WIDTH, 76, 7, 0xFFF1F5F9);
        box(LEFT, y, 3, 76, 1, TEAL);
        text("Вывод", LEFT + 15, y + 20, WIDTH - 30, 11, TEAL, true);
        paragraph(survey.advice(), LEFT + 15, y + 28, WIDTH - 30, 41, 11, INK, false);
        box(LEFT, 787, WIDTH, 1, 0, RULE);
        text(demo ? "Пример отчёта с демонстрационными данными" : "Результаты относятся к месту и времени замера.",
                LEFT, 805, 425, 10, demo ? AMBER : SECONDARY, false);
        text("1 / 1", 540, 805, 21, 10, SECONDARY, true);
    }

    private void row(Survey.Point point, int top, int height) {
        Survey.Sample current = point.current();
        Survey.Signal signal = current.signal();
        boolean expanded = height >= 59;
        int y = top + height / 2 - (expanded ? 11 : 3);
        text(point.room().label, 43, y, 97, 10.5f, INK, true);
        text(clock.format(new Date(current.time())), 43, y + 13, 97, 9, SECONDARY, false);
        text(signal.value(), 147, y, 62, 10.5f, signalColor(signal), true);
        if (signal.known()) {
            box(147, y + 8, 108, 5, 2, RULE);
            box(147, y + 8, level(signal), 5, 2, signalColor(signal));
            if (!point.difference().isEmpty()) {
                text(point.difference(), 211, y, 45, 9.5f, SECONDARY, true);
                box(146 + level(point.first().signal()), y + 5, 2, 11, 0, INK);
            }
        }
        text(signal.band(), 272, y, 75, 10.5f, INK, false);
        String channel = signal.switched() ? "Канал менялся"
                : signal.channel() > 0 ? "Канал " + signal.channel() : "";
        text(channel, 272, y + 13, 75, 9, SECONDARY, false);
        reply(current.sojka(), 356, y + 6);
        reply(current.yandex(), 459, y + 6);
        if (expanded) {
            String detail = "Показаний сигнала " + signal.count();
            if (signal.known()) detail += "  ·  От " + signal.low() + " до " + signal.high() + " дБм";
            if (point.first() != null) detail += "  ·  Первый замер  " + point.first().signal().value()
                    + "  /  " + point.first().signal().band();
            text(detail, 43, y + 30, WIDTH - 18, 9, SECONDARY, false);
        }
        box(LEFT, top + height - 1, WIDTH, 1, 0, RULE);
    }

    private void reply(MonitorService.HttpsResult reply, int x, int y) {
        int color = !reply.responded() || reply.code() >= 500 ? RED : reply.code() >= 400 ? AMBER : INK;
        text(Survey.Sample.reply(reply), x, y, 93, 10, color, false);
    }

    private static int signalColor(Survey.Signal s) {
        return !s.known() ? SECONDARY : s.weak() ? RED : s.marginal() ? AMBER : TEAL;
    }

    private static float level(Survey.Signal signal) {
        // Identical scale in every row, saturated outside the useful -100 to -30 dBm range.
        return Math.max(3, Math.min(108, (signal.dbm() + 100) * 108f / 70));
    }

    private void box(float x, float y, float width, float height, float radius, int color) {
        paint.setColor(color);
        canvas.drawRoundRect(x, y, x + width, y + height, radius, radius, paint);
    }

    private void font(float size, int color, boolean bold) {
        paint.setColor(color);
        paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        paint.setTextSize(size);
    }

    private void text(String label, int x, int baseline, int width, float size, int color, boolean bold) {
        font(size, color, bold);
        float measured = paint.measureText(label);
        if (measured > width) paint.setTextSize(size * width / measured);
        canvas.drawText(label, x, baseline, paint);
    }

    private void paragraph(String value, int x, int y, int width, int height, float size, int color, boolean bold) {
        StaticLayout block;
        do {
            font(size, color, bold);
            block = StaticLayout.Builder.obtain(value, 0, value.length(), paint, width)
                    .setIncludePad(false).build();
            size -= 0.5f;
        } while (block.getHeight() > height && size >= 8);
        canvas.save();
        canvas.translate(x, y);
        if (block.getHeight() > height) {
            float fit = (float) height / block.getHeight();
            canvas.scale(fit, fit);
        }
        block.draw(canvas);
        canvas.restore();
    }
}
