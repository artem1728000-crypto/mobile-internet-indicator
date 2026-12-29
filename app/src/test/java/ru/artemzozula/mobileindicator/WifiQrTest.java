package ru.artemzozula.mobileindicator;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.client.result.ResultParser;
import com.google.zxing.client.result.WifiParsedResult;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import org.junit.Test;

import static org.junit.Assert.*;

public class WifiQrTest {
    @Test public void ordinaryNetworkIsRecognizedAsWpa() throws Exception {
        Result code = scan("Xiaomi_215A", "Apple123");
        assertEquals("WIFI:T:WPA;S:Xiaomi_215A;P:Apple123;;", code.getText());
    }

    @Test public void unicodeAndReservedCharactersRoundTripWithoutExtraFields() throws Exception {
        Result code = scan("Дом;P:гость,\"\\", "a\\b;c:d,\"e;H:true");
        assertEquals("WIFI:T:WPA;S:Дом\\;P\\:гость\\,\\\"\\\\;P:a\\\\b\\;c\\:d\\,\\\"e\\;H\\:true;;", code.getText());
    }

    @Test public void accommodatesMaximumByteLengthAndLeadingSpaces() throws Exception {
        scan("Я".repeat(16), "\\".repeat(63));
        scan(" My WiFi ", " 123456 ");
    }

    @Test public void rejectsMissingCredentialsAndOverlongUtf8Name() {
        assertThrows(IllegalArgumentException.class, () -> WifiQr.encode("", "Apple123"));
        assertThrows(IllegalArgumentException.class, () -> WifiQr.encode("My WiFi", null));
        assertThrows(IllegalArgumentException.class, () -> WifiQr.encode("My WiFi", "123"));
        assertThrows(IllegalArgumentException.class, () -> WifiQr.encode("Я".repeat(17), "Apple123"));
    }

    private static Result scan(String ssid, String password) throws Exception {
        BitMatrix matrix = WifiQr.encode(ssid, password);
        int count = matrix.getWidth();
        assertEquals(count, matrix.getHeight());
        assertArrayEquals(new int[]{4, 4, count - 8, count - 8}, matrix.getEnclosingRectangle());
        int scale = 5, side = count * scale;
        int[] pixels = new int[side * side];
        for (int y = 0; y < side; y++) {
            for (int x = 0; x < side; x++)
                pixels[y * side + x] = matrix.get(x / scale, y / scale) ? 0xff000000 : 0xffffffff;
        }
        Result result = new QRCodeReader().decode(new BinaryBitmap(
                new HybridBinarizer(new RGBLuminanceSource(side, side, pixels))));
        WifiParsedResult wifi = (WifiParsedResult) ResultParser.parseResult(result);
        assertEquals("WPA", wifi.getNetworkEncryption());
        assertEquals(ssid, wifi.getSsid());
        assertEquals(password, wifi.getPassword());
        assertFalse(wifi.isHidden());
        return result;
    }
}
