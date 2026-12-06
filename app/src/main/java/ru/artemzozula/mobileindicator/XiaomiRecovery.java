package ru.artemzozula.mobileindicator;

final class XiaomiRecovery {
    enum Wifi { TARGET, OTHER, UNIDENTIFIED }

    static Wifi classify(String gateway, String expectedSsid, String currentGateway, String currentSsid,
                         boolean sameNetwork) {
        if (currentGateway.isEmpty()) return Wifi.UNIDENTIFIED;
        if (!gateway.equals(currentGateway)) return Wifi.OTHER;
        if (expectedSsid.isEmpty() || currentSsid.isEmpty()) return sameNetwork ? Wifi.TARGET : Wifi.UNIDENTIFIED;
        return expectedSsid.equals(currentSsid) ? Wifi.TARGET : Wifi.OTHER;
    }

    static boolean navigation(String result) {
        return switch (result) {
            case "login", "more", "desktop", "settings", "internet", "unknown", "wan" -> true;
            default -> false;
        };
    }

    private XiaomiRecovery() {}
}
