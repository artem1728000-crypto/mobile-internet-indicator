package ru.artemzozula.mobileindicator;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.Iterator;
import java.util.Set;

final class RouterSupport {
    private static final String HIDDEN = "[скрыто]";
    private static final Set<String> STRUCTURE = keys("headings", "uiElements", "controls", "target",
            "parent", "options", "events", "page", "link", "snapshot");
    private static final Set<String> TEXT = keys("tag", "id", "name", "type", "text", "label", "action",
            "source", "route", "path", "receivedAt", "startedAt", "capturedAt", "classes", "target");
    private static final Set<String> NUMERIC = keys("format", "disabled", "checked", "truncated", "selectedIndex");
    private static final Set<String> LABELS = keys(
            "下一步", "登录", "忘记密码", "马上体验", "未检测到入户网线", "不插网线，继续配置",
            "选择配置类型", "自动获取IP", "Wi-Fi设置", "更多高级功能", "前往电脑版", "常用设置",
            "上网设置", "WAN口选择", "固定WAN口", "智能选择WAN口（推荐）", "WAN/LAN口自适应（推荐）",
            "LAN1", "LAN2", "LAN3", "LAN4", "保存", "设置成功，正在重启，请等待…",
            "Старт", "Начать", "Продолжить", "Далее", "Пропустить", "Вход", "Сохранить", "Завершить",
            "Настройки Wi-Fi", "Динамический IP-адрес", "Автосогласование WAN/LAN", "Приветствуем пользователя маршрутизатора Tenda",
            "DHCP", "PPPoE", "Статический IP");
    private static final Set<String> CONTROLS = keys("start", "continue", "pwd", "login", "complete", "ssid-val",
            "pwd-val", "wifiSSID-val", "double-val-check", "wifiset-page-next", "wanset-page-next", "protocal",
            "name", "passwd", "password", "wanCheck", "wancheckSelect", "btnSubmitwanCheck", "routermodel",
            "routerversion", "go-wifi", "skip-btn1", "extend-page-skip", "wantype-val-input", "forgot-btn0", "lang-close",
            "input", "button", "label", "a", "select", "option", "div", "span", "form", "li", "h1", "h2",
            "h3", "h4", "p", "text", "checkbox", "radio", "submit", "hidden", "textarea");

    private RouterSupport() {}

    private static Set<String> keys(String... values) {
        return new java.util.HashSet<>(java.util.Arrays.asList(values));
    }

    static JSONObject sanitize(JSONObject source) {
        return (JSONObject) clean(source, "", 0);
    }

    private static Object clean(Object value, String key, int depth) {
        if (depth > 8) return JSONObject.NULL;
        try {
            if (value instanceof JSONObject object) {
                JSONObject result = new JSONObject();
                Iterator<String> keys = object.keys();
                while (keys.hasNext()) {
                    String child = keys.next();
                    Object field = object.opt(child);
                    if (STRUCTURE.contains(child) && (field instanceof JSONObject || field instanceof JSONArray)
                            || TEXT.contains(child) && field instanceof String
                            || NUMERIC.contains(child) && (field instanceof Boolean || field instanceof Number))
                        result.put(child, clean(field, child, depth + 1));
                }
                return result;
            }
            if (value instanceof JSONArray list) {
                JSONArray result = new JSONArray();
                int limit = key.equals("events") ? 4000 : 450;
                for (int i = 0; i < Math.min(limit, list.length()); i++)
                    result.put(clean(list.opt(i), key, depth + 1));
                return result;
            }
        } catch (JSONException ignored) {
            return JSONObject.NULL;
        }
        if (value instanceof String text) return safeText(key, text);
        return value instanceof Boolean || value instanceof Number ? value : JSONObject.NULL;
    }

    private static String safeText(String key, String text) {
        if (text.isEmpty()) return "";
        return switch (key) {
            case "tag", "id", "type", "name", "target" -> CONTROLS.contains(text) ? text : HIDDEN;
            case "classes" -> text.matches("(?:active|wanListDiv|wanPortImg|portsIndex|"
                    + "ipt-text|dummy|nowrap|gotoPCVersion|more|button|page-title|v-form-item|"
                    + "v-switch__item|v-switch__icon|v-switch__icon--active)(?: (?:active|green|dummy|selected))*")
                    ? text : HIDDEN;
            case "source" -> text.matches("assistant|app|user|page|script|network|android|xiaomi|tenda") ? text : HIDDEN;
            case "route", "path" -> route(text);
            case "startedAt", "receivedAt", "capturedAt" -> text.matches(
                    "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,9})?(Z|[+-][0-9]{2}:[0-9]{2})")
                    ? text : HIDDEN;
            case "action" -> action(text);
            default -> LABELS.contains(text) ? text : HIDDEN;
        };
    }

    private static String action(String text) {
        String value = text.replace("\"", "");
        String prefix = "";
        if (value.matches("step-[0-9]{1,3}:.*")) {
            int colon = value.indexOf(':');
            prefix = value.substring(0, colon + 1) + " ";
            value = value.substring(colon + 1).trim();
        }
        return value.matches("recording-(start|stop)|click|change|submit|navigation|loaded|"
                + "(xiaomi|tenda)-button|wifi-save-result--?[0-9]+|disconnected|reconnected|"
                + "setup-(paused|verified|started|resumed)|step-timeout|reconnect-timeout|timeout-or-network-lost|"
                + "step-snapshot|wifi-(other-network|unidentified|target-rebound|picker-(auto|manual|closed|unavailable))|navigation-retry|"
                + "welcome|offline|dhcp|wifi-form-ready|wifi-validating|login|login-validating|more|"
                + "desktop|settings|internet|wait|unknown|null|advance|ready-to-save|panel-confirmed|"
                + "ax-review|manual-save|open-wan|wan-off|applied|wan(-ready|-saved|-port-1|-restarting|"
                + "-mode-menu|-mismatch|-fixed-choice|-confirmed|-not-saved|-direct)?") ? prefix + value : prefix + HIDDEN;
    }

    private static String route(String value) {
        String route = value.replaceFirst("^/cgi-bin/luci/;stok=[^/]+", "/cgi-bin/luci/;stok=[скрыто]");
        return route.matches("/|/main\\.html|/index\\.html|/login|/home|/advance/network/auto-detect"
                + "|/cgi-bin/luci/;stok=\\[скрыто\\]/web(?:/setting/(wifi|wan))?") ? route : HIDDEN;
    }
}
