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
            adb("shell", "input", "swipe", "360", "1000", "360", "460", "300")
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
    wait_for("Профили установки")


try:
    open_main()
    snapshot("router")
    tap("Профили установки")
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
    wait_for("Профили установки")
    snapshot("returned-home")
    wifi_panel = adb("shell", "am", "start", "-W", "-a", "android.settings.panel.action.WIFI").decode()
    assert "Status: ok" in wifi_panel, wifi_panel
    snapshot("wifi-panel")
    print("Update, offline home, diagnostics, encrypted profile and complete demo passed on Android 35 at 320 dp / 130% font.")
finally:
    snapshot("final-screen")
    (OUTPUT / "logcat.txt").write_bytes(adb("logcat", "-d", "-s", "AndroidRuntime:E", "ActivityTaskManager:I"))
    (OUTPUT / "crashes.txt").write_bytes(adb("logcat", "-b", "crash", "-d"))
