package ru.artemzozula.mobileindicator;

import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class SetupRecoveryTest {
    @Test public void opensWifiPickerOnlyOnceWhenTheSavedNetworkHasNotConnected() {
        assertTrue(WifiPicker.shouldOpen(true, "Xiaomi_Test", 4000, false, false));
        assertFalse(WifiPicker.shouldOpen(true, "Xiaomi_Test", 3999, false, false));
        assertFalse(WifiPicker.shouldOpen(true, "Xiaomi_Test", 4000, true, false));
        assertFalse(WifiPicker.shouldOpen(true, "Xiaomi_Test", 12000, false, true));
        assertFalse(WifiPicker.shouldOpen(false, "Xiaomi_Test", 12000, false, false));
        assertFalse(WifiPicker.shouldOpen(true, "", 12000, false, false));
    }

    @Test public void returningToQualcommDoesNotTrustHomeWifiEvenWhenItsGatewayMatches() {
        assertEquals(XiaomiRecovery.Wifi.OTHER, XiaomiRecovery.classify(
                "192.168.31.1", "Xiaomi_Test", "192.168.31.1", "Home", false));
        assertEquals(XiaomiRecovery.Wifi.UNIDENTIFIED, XiaomiRecovery.classify(
                "192.168.31.1", "Xiaomi_Test", "192.168.31.1", "", false));
        assertEquals(XiaomiRecovery.Wifi.TARGET, XiaomiRecovery.classify(
                "192.168.31.1", "Xiaomi_Test", "192.168.31.1", "Xiaomi_Test", false));
        assertFalse(XiaomiRecovery.navigation("wan-saved"));
        assertTrue(XiaomiRecovery.navigation("settings"));
    }

    @Test public void resumesOnlyAtMatchingGatewayAndWifi() {
        SetupCheckpoint saved = new SetupCheckpoint("Xiaomi/Qualcomm", "", "192.168.31.1", 7,
                "Factory", "Office", 4, true, true, 10);
        assertTrue(saved.matches("192.168.31.1", 7, ""));
        assertTrue(saved.matches("192.168.31.1", 9, "Office"));
        assertTrue(saved.matches("192.168.31.1", 9, "Factory"));
        assertFalse(saved.matches("192.168.31.1", 7, "Different Wi-Fi"));
        assertFalse(saved.matches("192.168.31.1", 9, ""));
        assertFalse(saved.matches("192.168.0.1", 9, "Office"));
    }

    @Test public void diagnosticExportsKeepKnownControlsWithoutDeviceSecrets() throws Exception {
        String sensitive = "Office_private_SSID";
        JSONObject snapshot = new JSONObject("""
                {"events":[{"source":"page","action":"loaded",
                  "page":{"path":"/cgi-bin/luci/;stok=longSessionSecret/web/setting/wan","origin":"http://10.0.0.200"},
                  "controls":[{"id":"wanCheck","name":"wancheckSelect","text":"Office_private_SSID",
                    "value":"AdminPassword123","classes":"wanListDiv active"},
                    {"tag":"button","text":"保存","privateToken":"sessionBearer"},
                    {"id":"serial12345","classes":"token-ABCDEF"}]}]}
                """);
        String export = RouterSupport.sanitize(snapshot).toString();
        for (String secret : new String[]{sensitive, "longSessionSecret", "10.0.0.200", "AdminPassword123",
                "sessionBearer", "serial12345", "ABCDEF"}) assertFalse(export.contains(secret));
        for (String control : new String[]{"wanCheck", "wancheckSelect", "保存", "wanListDiv active", "/web/setting/wan"})
            assertTrue(export.contains(control));
    }

    @Test public void firmwareRecommendationRequiresAnObservedModelAndVersion() {
        assertEquals("Qualcomm", new RouterIdentity("Xiaomi", "AX3000T", "2.0.28").xiaomiPlatform());
        assertEquals("Mediatek", new RouterIdentity("Xiaomi", "AX3000T", "1.0.90").xiaomiPlatform());
        assertEquals("", new RouterIdentity("Xiaomi", "BE3600", "2.0.28").xiaomiPlatform());
        assertEquals("", new RouterIdentity("Xiaomi", "AX3000T", "2.0.29").xiaomiPlatform());
    }
}
