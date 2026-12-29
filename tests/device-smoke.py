import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "ru.artemzozula.mobileindicator"
OUTPUT = Path("device-results")


def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=25)


def hierarchy():
    adb("shell", "uiautomator", "dump", "/sdcard/router-smoke.xml")
    return ET.fromstring(adb("shell", "cat", "/sdcard/router-smoke.xml"))


def wait_for(text, *, field=None, scroll=False, timeout=32):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            nodes = list(hierarchy().iter("node"))
            # A slow emulator boot can leave a background launcher ANR above the app.
            if any("Pixel Launcher isn't responding" in node.get("text", "") for node in nodes):
                close = next((node for node in nodes if node.get("text") == "Close app"), None)
                if close is not None:
                    tap_node(close, "Close Pixel Launcher")
                    continue
            for node in nodes:
                label = node.get("text", "").casefold()
                if text.casefold() in label and (field is None or node.get("class") == field):
                    return node
        except (ET.ParseError, subprocess.CalledProcessError, subprocess.TimeoutExpired):
            pass
        if scroll:
            swipe = ("360", "1000", "360", "460", "300") if scroll is True else scroll
            adb("shell", "input", "swipe", *swipe)
        time.sleep(0.25)
    raise AssertionError(f"Control was not found: {text}")


def tap(text, **kwargs):
    tap_node(wait_for(text, **kwargs), text)


def tap_node(node, text):
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    assert left < right and top < bottom, text
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))


def snapshot(name):
    (OUTPUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p"))


def back():
    adb("shell", "input", "keyevent", "4")


def open_main():
    adb("shell", "am", "force-stop", PACKAGE)
    print(adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity").decode(), flush=True)
    wait_for("Приёмка Wi-Fi")


def check_offline_survey():
    open_main()
    tap("Приёмка Wi-Fi")
    wait_for("Выбрать Wi-Fi", scroll=True)
    tap("Пример приёмки", scroll=True)
    wait_for("Есть слабая зона")
    snapshot("survey-weak")
    tap("Повторить замер в спальне", scroll=True)
    wait_for("Связь в норме")
    snapshot("survey-improved")
    tap("Посмотреть PDF", scroll=True)
    wait_for("1 страница")
    time.sleep(0.5)
    snapshot("pdf-preview")
    tap("Сохранить PDF", scroll=True)
    tap("Save", field="android.widget.Button")
    wait_for("Сохранить PDF", scroll=True)
    files = adb("shell", "ls", "/sdcard/Download/").decode().splitlines()
    name = next(name for name in files if re.fullmatch(r"Wi-Fi-\d+\.pdf", name))
    pdf = adb("exec-out", "cat", "/sdcard/Download/" + name)
    assert pdf.startswith(b"%PDF-") and len(pdf) > 4000, len(pdf)
    (OUTPUT / "survey-demo.pdf").write_bytes(pdf)
    back()
    tap("Пример QR-кода", scroll=True)
    wait_for("Demo_WiFi")
    back()
    wait_for("+25 дБ", scroll=True)
    snapshot("survey-difference")
    open_main()
    tap("Отчёты Wi-Fi", scroll=True)
    wait_for("После первого замера")
    print("Offline demo, retest, PDF export, QR dialog and empty real archive passed.", flush=True)


def check_live_survey():
    open_main()
    wait_for("Шлюз ", timeout=55)
    tap("Приёмка Wi-Fi", scroll=True)
    tap("Добавить комнату", scroll=True, timeout=40)
    tap("Кухня")
    wait_for("из 2", timeout=35)
    snapshot("survey-live")
    tap("Кухня  ›", scroll=True)
    tap("Повторить замер", field="android.widget.Button")
    wait_for("Добавить комнату", scroll=True, timeout=35)
    wait_for("Было ", scroll=True)
    open_main()
    tap("Отчёты Wi-Fi", scroll=True)
    wait_for("Точек 2")
    tap("Название и удаление", scroll=True)
    tap("Название объекта", field="android.widget.EditText")
    adb("shell", "input", "text", "Site42")
    wait_for("Site42", field="android.widget.EditText")
    back()
    snapshot("survey-label-input")
    tap("Сохранить", field="android.widget.Button")
    # Wait for the transaction and archive re-read before force-stopping the process.
    wait_for("Site42", field="android.widget.Button")
    snapshot("survey-label-saved")
    open_main()
    tap("Отчёты Wi-Fi", scroll=True)
    tap("Site42")
    wait_for("Сохранённый отчёт")
    wait_for("Кухня  ›", scroll=True)
    print("Wi-Fi survey, two rooms, repeated measurement and local archive survived app restart.", flush=True)


def check_router_header():
    adb("shell", "svc", "wifi", "enable")
    open_main()
    wait_for("Шлюз ", timeout=55)
    tap("Настроить роутер")
    wait_for("Свернуть", field="android.widget.Button")
    expanded = wait_for("", field="android.webkit.WebView")
    expanded_top = int(re.findall(r"\d+", expanded.get("bounds"))[1])
    snapshot("router-header-expanded")

    tap("Свернуть", field="android.widget.Button")
    wait_for("Развернуть", field="android.widget.Button")
    collapsed = wait_for("", field="android.webkit.WebView")
    collapsed_top = int(re.findall(r"\d+", collapsed.get("bounds"))[1])
    assert expanded_top - collapsed_top >= 96, (expanded_top, collapsed_top)
    assert not any(node.get("text") == "Диагностика" for node in hierarchy().iter("node"))
    snapshot("router-header-collapsed")

    tap("Развернуть", field="android.widget.Button")
    wait_for("Диагностика", field="android.widget.Button")
    restored = wait_for("", field="android.webkit.WebView")
    assert int(re.findall(r"\d+", restored.get("bounds"))[1]) - collapsed_top >= 96
    print(f"Collapsing the router header freed {expanded_top - collapsed_top} px for the web panel.", flush=True)


def open_router_password():
    open_main()
    wait_for("Шлюз ", timeout=55)
    tap("Настроить роутер")
    wait_for("Панель отвечает")
    tap("Mediatek", field="android.widget.Button", scroll=("360", "600", "360", "260", "300"))
    return wait_for("Пароль Wi-Fi и администратора", field="android.widget.EditText")


def check_last_router_password():
    test_password = "SyntheticRouter42"
    edit = open_router_password()
    assert edit.get("password") == "false", "Setup input still masks the password"
    tap_node(edit, "router password")
    adb("shell", "input", "text", test_password)
    wait_for(test_password, field="android.widget.EditText")
    back()
    tap("Начать", field="android.widget.Button")
    wait_for("Приостановить настройку", field="android.widget.Button")

    open_router_password()
    tap("Использовать прошлый пароль", field="android.widget.Button")
    wait_for(test_password, field="android.widget.EditText")
    tap("Отмена", field="android.widget.Button")
    print("Router password was visible and could be reused after restarting the app.", flush=True)


def check_automatic_survey():
    # The loopback panel now represents an already configured Xiaomi. No changes
    # to Wi-Fi, Android network prompts or password submission are needed here.
    panel = Path(os.environ["RUNNER_TEMP"]) / "router-panel" / "index.html"
    panel.write_text("""<!doctype html><meta charset="utf-8"><title>MiWiFi</title>
        <h3>WAN口选择</h3>
        <select id="wanCheck" name="wancheckSelect"><option value="fixed">固定WAN口</option></select>
        <div class="ipt-text dummy">固定WAN口</div>
        <div class="wanListDiv active"><span class="portsIndex">1</span></div>
        """, encoding="utf-8")
    open_router_password()
    tap("Использовать прошлый пароль", field="android.widget.Button")
    tap("Начать", field="android.widget.Button")
    wait_for("Итог настройки", timeout=45)
    wait_for("закреплён порт 1")
    action = wait_for("Замеры по комнатам", field="android.widget.Button")
    _, top, _, bottom = map(int, re.findall(r"\d+", action.get("bounds")))
    assert bottom - top >= 96, "The result must show a usable survey button without scrolling"
    snapshot("automatic-result")
    tap_node(action, "Замеры по комнатам")
    wait_for("Добавить комнату", scroll=True)
    wait_for("Результат настройки", scroll=True)
    wait_for("закреплён порт 1", scroll=True)
    snapshot("automatic-installation")
    open_main()
    tap("История настроек", scroll=True)
    tap("Приёмка  ·", field="android.widget.Button", scroll=True)
    wait_for("Сохранённый отчёт")
    print("Simulated Xiaomi WAN confirmation led to automatic acceptance and linked history.", flush=True)


try:
    open_main()
    time.sleep(1)
    snapshot("router")
    tap("Профили установки", scroll=True)
    tap("Новый профиль")
    tap("Название профиля", field="android.widget.EditText")
    adb("shell", "input", "text", "OfficeDemo")
    back()
    tap("Хранить пароль", scroll=True)
    tap("Пароль Wi-Fi", field="android.widget.EditText", scroll=True)
    adb("shell", "input", "text", "SyntheticDemo42")
    back()
    tap("Сохранить")
    tap("OfficeDemo")
    wait_for("Новый пароль (по желанию)", scroll=True)
    snapshot("saved-profile")
    open_main()
    tap("Диагностика")
    wait_for("Проверяемая сеть", scroll=True)
    snapshot("diagnostics")
    open_main()
    tap("История настроек", scroll=True)
    wait_for("Новые настройки автоматически появятся здесь")
    snapshot("setup-history")
    open_main()
    tap("Демонстрация без роутера", scroll=True)
    tap("Xiaomi AX3000t (Qualcomm)")
    wait_for("Итог настройки", scroll=True, timeout=50)
    wait_for("Первым портом")
    snapshot("demo-result")
    tap("На главный экран", scroll=True)
    wait_for("Приёмка Wi-Fi")
    snapshot("returned-home")
    check_offline_survey()
    wifi_panel = adb("shell", "am", "start", "-W", "-a", "android.settings.panel.action.WIFI").decode()
    assert "Status: ok" in wifi_panel, wifi_panel
    snapshot("wifi-panel")
    check_router_header()
    check_live_survey()
    check_last_router_password()
    check_automatic_survey()
    print("Update, offline home, diagnostics, encrypted profile and complete demo passed on Android 35 at 320 dp / 130% font.")
finally:
    snapshot("final-screen")
    (OUTPUT / "logcat.txt").write_bytes(adb("logcat", "-d", "-s", "AndroidRuntime:E", "ActivityTaskManager:I"))
    (OUTPUT / "crashes.txt").write_bytes(adb("logcat", "-b", "crash", "-d"))
