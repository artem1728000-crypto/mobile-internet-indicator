package ru.artemzozula.mobileindicator;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.nio.charset.StandardCharsets;
import java.util.EnumMap;

final class WifiQr {
    private WifiQr() {}

    static BitMatrix encode(String ssid, String password) throws WriterException {
        if (ssid == null || ssid.isEmpty() || ssid.getBytes(StandardCharsets.UTF_8).length > 32
                || password == null || !SetupProfiles.validPassword(password))
            throw new IllegalArgumentException("Invalid Wi-Fi credentials");
        String payload = "WIFI:T:WPA;S:" + escape(ssid) + ";P:" + escape(password) + ";;";
        EnumMap<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name());
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        hints.put(EncodeHintType.MARGIN, 4);
        return new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 0, 0, hints);
    }

    private static String escape(String value) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if ("\\;:,\"".indexOf(ch) >= 0) result.append('\\');
            result.append(ch);
        }
        return result.toString();
    }

    static void show(Activity activity, String ssid, String password) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        BitMatrix matrix;
        try {
            matrix = encode(ssid, password);
        } catch (WriterException | IllegalArgumentException error) {
            Toast.makeText(activity, "Не удалось создать QR-код для этой сети", Toast.LENGTH_LONG).show();
            return;
        }
        ScrollView scroll = new ScrollView(activity);
        LinearLayout body = Ui.column(activity);
        body.setBackgroundColor(Ui.SURFACE);
        Ui.pad(body, 18, 16);
        scroll.addView(body);
        TextView name = Ui.text(activity, ssid, 20, Ui.INK, true);
        name.setGravity(Gravity.CENTER);
        Ui.add(body, name, 0);
        Ui.add(body, new CodeView(activity, matrix), 12);
        Ui.add(body, Ui.text(activity, "Для подключения к Wi-Fi наведи камеру другого телефона на код.",
                15, Ui.INK, false), 12);
        Ui.add(body, Ui.text(activity, "Показывай код только владельцу. Пароль Wi-Fi в коде может совпадать "
                + "с паролем администратора роутера.", 14, Ui.AMBER, false), 8);
        AlertDialog dialog = new AlertDialog.Builder(activity).setView(scroll)
                .setPositiveButton("Закрыть", null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        // RouterActivity can finish automatically if the phone loses Wi-Fi.
        View host = activity.getWindow().getDecorView();
        View.OnAttachStateChangeListener owner = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {}
            @Override public void onViewDetachedFromWindow(View view) { dialog.dismiss(); }
        };
        host.addOnAttachStateChangeListener(owner);
        dialog.setOnDismissListener(ignored -> {
            host.removeOnAttachStateChangeListener(owner);
            matrix.clear();
        });
        dialog.show();
    }

    private static final class CodeView extends View {
        private final BitMatrix matrix;
        private final Paint ink = new Paint(0);

        CodeView(Activity activity, BitMatrix matrix) {
            super(activity);
            this.matrix = matrix;
            ink.setColor(Color.BLACK);
            setContentDescription("QR-код для подключения к Wi-Fi");
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = resolveSize(Ui.dp(getContext(), 340), widthSpec);
            int limit = Math.min(Ui.dp(getContext(), 340), getResources().getDisplayMetrics().heightPixels / 2);
            setMeasuredDimension(width, resolveSize(Math.min(width, limit), heightSpec));
        }

        @Override protected void onDraw(Canvas canvas) {
            // Each module occupies a whole number of pixels, including the white quiet zone.
            int count = matrix.getWidth();
            int scale = Math.min(getWidth(), getHeight()) / count;
            int side = count * scale;
            int left = (getWidth() - side) / 2, top = (getHeight() - side) / 2;
            ink.setColor(Color.WHITE);
            canvas.drawRect(left, top, left + side, top + side, ink);
            ink.setColor(Color.BLACK);
            for (int y = 0; y < count; y++) {
                for (int x = 0; x < count; x++) {
                    if (!matrix.get(x, y)) continue;
                    int px = left + x * scale, py = top + y * scale;
                    canvas.drawRect(px, py, px + scale, py + scale, ink);
                }
            }
        }
    }
}
