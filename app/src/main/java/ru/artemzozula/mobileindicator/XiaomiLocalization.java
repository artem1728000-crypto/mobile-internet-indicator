package ru.artemzozula.mobileindicator;

import org.json.JSONObject;

final class XiaomiLocalization {
    private XiaomiLocalization() {}

    static String script(String pageUrl, boolean enabled) {
        return String.format("""
                (() => {
                  if (location.href.split('#')[0] !== %s) return;
                  if (!%s) {
                    window.__routerRestoreXiaomiLabels?.();
                    return;
                  }
                  if (window.__routerRestoreXiaomiLabels) return;

                  const labels = new Map(Object.entries({
                    '路由状态': 'Состояние роутера', '系统状态': 'Состояние системы',
                    '常用设置': 'Основные настройки', '高级设置': 'Расширенные настройки',
                    '更多高级功能': 'Расширенные функции', '前往电脑版': 'Версия для компьютера',
                    '设备列表': 'Список устройств', '终端设备': 'Подключённые устройства',
                    'Wi-Fi设置': 'Настройки Wi-Fi', 'WiFi设置': 'Настройки Wi-Fi',
                    'Wi-Fi名称': 'Имя сети Wi-Fi', 'Wi-Fi密码': 'Пароль Wi-Fi',
                    'Wi-Fi开关': 'Включить Wi-Fi', '双频合一': 'Объединить диапазоны Wi-Fi',
                    '无线信道': 'Канал Wi-Fi', '信道': 'Канал', '信道带宽': 'Ширина канала',
                    '频段带宽': 'Ширина канала', '加密方式': 'Тип шифрования',
                    '信号强度': 'Уровень сигнала', '发射功率': 'Мощность передатчика',
                    '隐藏网络': 'Скрыть сеть', '访客Wi-Fi': 'Гостевой Wi-Fi',
                    '上网设置': 'Настройки интернета', '上网方式': 'Тип подключения',
                    '自动获取IP': 'Получать IP автоматически', '静态IP': 'Статический IP',
                    'IP地址': 'IP-адрес', '子网掩码': 'Маска подсети', '默认网关': 'Шлюз по умолчанию',
                    '首选DNS': 'Основной DNS', '备用DNS': 'Резервный DNS',
                    'WAN口选择': 'Выбор порта WAN', '固定WAN口': 'Фиксированный порт WAN',
                    '智能选择WAN口（推荐）': 'Автовыбор WAN (рекомендуется)',
                    'WAN/LAN口自适应（推荐）': 'Автовыбор WAN/LAN (рекомендуется)',
                    'WAN口速率': 'Скорость порта WAN', '局域网设置': 'Настройки локальной сети',
                    'DHCP服务': 'Сервер DHCP', 'DHCP静态IP分配': 'Резервирование IP по DHCP',
                    '安全中心': 'Безопасность', '管理密码': 'Пароль администратора',
                    '登录': 'Войти', '忘记密码': 'Забыли пароль?', '退出登录': 'Выйти',
                    '马上体验': 'Начать настройку', '选择配置类型': 'Тип подключения',
                    '不插网线，继续配置': 'Продолжить без кабеля',
                    '未检测到入户网线': 'Интернет-кабель не подключён', '下一步': 'Далее',
                    '保存': 'Сохранить', '取消': 'Отмена', '确定': 'ОК', '应用': 'Применить',
                    '重启路由器': 'Перезагрузить роутер', '系统升级': 'Обновление системы'
                  }));
                  const controls = 'a,button,label,h1,h2,h3,h4,h5,th,dt,li,legend,summary,'
                      + 'option[value],[role=button],[role=tab],.more,.gotoPCVersion,.ipt-text,.title,.label';
                  const excluded = 'script,style,textarea,pre,code,[contenteditable],#routermodel,#routerversion';
                  const changes = new Map();

                  const restore = (node, change) => {
                    if (node.data === change.translated) node.data = change.original;
                    changes.delete(node);
                  };
                  const translate = node => {
                    if (!node.isConnected) return;
                    const change = changes.get(node);
                    const parent = node.parentElement;
                    const option = parent?.closest('option');
                    if (!parent?.closest(controls) || parent.closest(excluded)
                        || (option && (!option.hasAttribute('value') || option.hasAttribute('label')))) {
                      if (change) restore(node, change);
                      return;
                    }
                    if (change?.translated === node.data) return;
                    changes.delete(node);
                    const original = node.data;
                    const label = original.trim();
                    const translatedLabel = labels.get(label.replace(/\\s+/g, ' '));
                    if (!translatedLabel) return;
                    const start = original.indexOf(label);
                    const translated = original.slice(0, start) + translatedLabel
                        + original.slice(start + label.length);
                    changes.set(node, {original, translated});
                    node.data = translated;
                  };
                  const scan = node => {
                    if (node.nodeType === Node.TEXT_NODE) {
                      translate(node);
                      return;
                    }
                    const walker = document.createTreeWalker(node, NodeFilter.SHOW_TEXT);
                    while (walker.nextNode()) translate(walker.currentNode);
                  };
                  const observer = new MutationObserver(records => {
                    for (const record of records) {
                      if (record.type === 'characterData') translate(record.target);
                      else for (const node of record.addedNodes) scan(node);
                    }
                    for (const [node, change] of changes) {
                      if (!node.isConnected) restore(node, change);
                    }
                  });
                  scan(document.documentElement);
                  observer.observe(document.documentElement, {subtree: true, childList: true, characterData: true});
                  window.__routerRestoreXiaomiLabels = () => {
                    observer.disconnect();
                    for (const [node, change] of changes) restore(node, change);
                    delete window.__routerRestoreXiaomiLabels;
                  };
                })()
                """, JSONObject.quote(pageUrl), enabled);
    }
}
