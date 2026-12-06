package ru.artemzozula.mobileindicator;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

record RouterIdentity(String manufacturer, String model, String firmware) {
    static String script(String gateway) {
        return String.format("""
                (() => {
                  if (location.hostname !== %s || !/^https?:$/.test(location.protocol)) return null;
                  const text = e => (e?.textContent || '').trim().replace(/\\s+/g, ' ');
                  const title = document.title.trim();
                  const model = text(document.querySelector('#routermodel'));
                  const rom = text(document.querySelector('#routerversion'));
                  const xiaomiModel = model.match(/^(?:Xiaomi\\s*|小米\\s*)(?:路由器\\s*|Router\\s+)?([A-Z0-9][A-Z0-9 -]{1,27})$/i);
                  const miwifi = /\\bMi\\s*WiFi\\b|小米路由器|Xiaomi\\s+(?:Wi-?Fi|Router)/i;
                  const footer = text(document.querySelector('.footer .desc'));
                  const agreement = [...document.querySelectorAll('input[name=protocal]')]
                      .some(input => input.type === 'checkbox');
                  const xiaomiWelcome = agreement && [...document.querySelectorAll('a.button')]
                      .some(a => text(a) === '马上体验');
                  const xiaomiMobile = location.pathname === '/main.html' && (
                      text(document.querySelector('.more')) === '更多高级功能'
                      || text(document.querySelector('.gotoPCVersion')) === '前往电脑版'
                      || (document.querySelector('input[name=passwd][type=password]')
                          && [...document.querySelectorAll('button[type=submit]')].some(b => text(b) === '登录')));
                  const xiaomi = xiaomiModel || miwifi.test(title) || miwifi.test(rom)
                      || /小米移动软件有限公司/.test(footer) || xiaomiWelcome || xiaomiMobile;
                  const tendaGreeting = [...document.querySelectorAll('h1,h2,h3,.subtitle,.main-header__logo__tips')]
                      .some(e => /^(?:приветствуем пользователя маршрутизатора Tenda|welcome to (?:the )?Tenda router)[!.]?$/i.test(text(e)));
                  const tendaLogin = document.querySelector('input#pwd[type=password][name=pwd]')
                      && document.querySelector('button#login, input#login')
                      && document.querySelector('#forgot-btn0') && document.querySelector('#lang-close');
                  const tenda = /\\bTenda\\b/i.test(title) || tendaGreeting || tendaLogin
                      || (document.querySelector('#goPc-close') && document.querySelector('#goPc-btn0'));
                  if (Boolean(xiaomi) === Boolean(tenda)) return null;
                  if (tenda) return JSON.stringify({manufacturer: 'Tenda'});
                  const firmware = rom.match(/\\bMi\\s*WiFi\\b.*?\\b(\\d+(?:\\.\\d+){1,3})\\b/i);
                  return JSON.stringify({manufacturer: 'Xiaomi', model: xiaomiModel?.[1] || '',
                      firmware: firmware?.[1] || ''});
                })()
                """, JSONObject.quote(gateway));
    }

    static RouterIdentity fromResult(String result) {
        if (result == null || result.equals("null")) return null;
        try {
            if (!(new JSONTokener(result).nextValue() instanceof String details)) return null;
            JSONObject identity = new JSONObject(details);
            String manufacturer = identity.optString("manufacturer");
            if (!manufacturer.equals("Xiaomi") && !manufacturer.equals("Tenda")) return null;
            String model = identity.optString("model");
            String firmware = identity.optString("firmware");
            return new RouterIdentity(manufacturer,
                    model.matches("[A-Za-z0-9][A-Za-z0-9 -]{1,27}") ? model : "",
                    firmware.matches("[0-9]+(?:\\.[0-9]+){1,3}") ? firmware : "");
        } catch (JSONException ignored) {
            return null;
        }
    }

    String name() {
        return model.isEmpty() ? manufacturer : manufacturer + " " + model;
    }

    String xiaomiPlatform() {
        if (!manufacturer.equals("Xiaomi") || !model.equalsIgnoreCase("AX3000T")) return "";
        return switch (firmware) {
            case "1.0.90" -> "Mediatek";
            case "2.0.28" -> "Qualcomm";
            default -> "";
        };
    }
}
