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

                  const normalize = label => label.trim().replace(/\\s+/g, ' ').replace(/（/g, '(').replace(/）/g, ')');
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
                    '修改 Wi-Fi 设置': 'Изменить настройки Wi-Fi', '修改Wi-Fi设置': 'Изменить настройки Wi-Fi',
                    'Wi-Fi双频合一': 'Объединить диапазоны Wi-Fi', 'WiFi双频合一': 'Объединить диапазоны Wi-Fi',
                    '无线模式': 'Режим Wi-Fi', '开启': 'Включить', '关闭': 'Выключить',
                    '自动': 'Авто', '自动（推荐）': 'Авто (рекомендуется)',
                    '穿墙': 'Максимум', '标准': 'Стандарт', '节能': 'Энергосбережение',
                    '隐藏网络不被发现': 'Скрыть имя сети', '访客WiFi': 'Гостевой Wi-Fi',
                    '无加密(允许所有人连接)': 'Без шифрования (открытая сеть)',
                    '强加密(WPA2个人版)': 'WPA2-Personal', '混合加密(WPA/WPA2个人版)': 'WPA/WPA2-Personal',
                    '无线访问控制': 'Контроль доступа к Wi-Fi',
                    '连接类型': 'Тип подключения', '已连接': 'Подключено', '未连接': 'Нет подключения',
                    '互联网': 'Интернет', '外网状态': 'Подключение к интернету', '实时网络状态': 'Состояние сети',
                    '连接时长': 'Время подключения', '设备信息': 'Сведения об устройстве',
                    '设备名称': 'Имя устройства', '网线连网设备': 'Подключены по кабелю', '连网设备': 'Устройства в сети',
                    '外网带宽': 'Скорость интернета', '上传带宽': 'Скорость отдачи', '下载带宽': 'Скорость загрузки',
                    '开始测速': 'Проверить скорость', '重新测速': 'Повторить проверку',
                    '网络速度': 'Скорость сети', '外网带宽检测': 'Проверка скорости интернета',
                    '自动配置DNS': 'Получать DNS автоматически', '手动配置DNS': 'Указать DNS вручную',
                    '网关地址': 'Адрес шлюза', '网关': 'Шлюз', '内部IP地址': 'Внутренний IP-адрес',
                    'MAC地址': 'MAC-адрес', 'MAC地址克隆': 'Клонирование MAC-адреса',
                    '端口转发': 'Переадресация портов', '端口转发规则列表': 'Правила переадресации портов',
                    '外部端口': 'Внешний порт', '内部端口': 'Внутренний порт', 'UPnP状态': 'Состояние UPnP',
                    '已绑定的设备列表': 'Привязанные устройства', 'QoS智能限速': 'Ограничение скорости (QoS)',
                    '工作模式切换': 'Выбор режима работы', '无线中继': 'Беспроводной повторитель',
                    '密码': 'Пароль', '请输入管理密码': 'Введите пароль администратора',
                    '请输入密码': 'Введите пароль', '密码错误': 'Неверный пароль',
                    '修改管理密码': 'Сменить пароль администратора', '原密码': 'Текущий пароль',
                    '新密码': 'Новый пароль', '确认密码': 'Повторите пароль',
                    '管理后台访问控制': 'Доступ к панели управления',
                    '当前CPU状态': 'Загрузка процессора', '当前内存状态': 'Использование памяти',
                    '系统升级': 'Обновление системы', '系统ROM版本': 'Версия прошивки',
                    '系统版本': 'Версия прошивки', '当前版本': 'Текущая версия', '更新日志': 'Список изменений',
                    '升级检测': 'Проверить обновления', '手动升级': 'Ручное обновление', '开始升级': 'Начать обновление',
                    '上传日志': 'Отправить журнал', '备份与恢复': 'Резервное копирование и восстановление',
                    '备份路由器设置': 'Сохранить резервную копию настроек',
                    '从备份恢复路由器设置': 'Восстановить настройки из копии',
                    '请选择备份文件': 'Выберите файл резервной копии',
                    '恢复出厂设置': 'Сброс к заводским настройкам', '直接恢复出厂设置': 'Сбросить настройки',
                    '重启路由器': 'Перезагрузить роутер', '重启': 'Перезагрузить', '确认': 'Подтвердить',
                    '确定重启路由器，重启将断开和小米路由器的连接。': 'Перезагрузить роутер? Соединение с ним прервётся.',
                    '恢复出厂设置操作会抹掉当前路由器的所有设置，建议您先进行配置备份再恢复出厂设置。':
                        'При сбросе будут удалены все настройки роутера. Перед сбросом сохраните резервную копию.',
                    '该操作将重启 Wi-Fi 并导致 Wi-Fi 下的所有设备失去连接，是否确认修改？':
                        'Wi-Fi перезапустится. Все подключённые устройства временно потеряют связь. Применить изменения?'
                  }).map(([label, translation]) => [normalize(label), translation]));
                  const controls = 'a,button,label,h1,h2,h3,h4,h5,h6,p,th,dt,li,legend,summary,'
                      + 'option[value],[role=button],[role=tab],.more,.gotoPCVersion,.ipt-text,.title,.label';
                  const excluded = 'script,style,textarea,pre,code,[contenteditable],#routermodel,#routerversion';
                  const changes = new Map();
                  const placeholders = new Map();
                  const translatedLabel = label => {
                    const key = normalize(label);
                    const suffix = key.match(/\\s*[:：]$/)?.[0];
                    const original = suffix ? key.slice(0, -suffix.length) : key;
                    const translation = labels.get(original);
                    return translation && (suffix ? translation + ':' : translation);
                  };

                  const restore = (node, change) => {
                    if (node.data === change.translated) node.data = change.original;
                    changes.delete(node);
                  };
                  const translate = node => {
                    if (!node.isConnected) return;
                    const change = changes.get(node);
                    const parent = node.parentElement;
                    const option = parent?.closest('option');
                    const original = change?.translated === node.data ? change.original : node.data;
                    const forgotPassword = original.trim() === '忘记密码' && parent?.matches('span')
                        && document.querySelector('input[name=passwd][type=password]');
                    if ((!parent?.closest(controls) && !forgotPassword) || parent?.closest(excluded)
                        || (option && (!option.hasAttribute('value') || option.hasAttribute('label')))) {
                      if (change) restore(node, change);
                      return;
                    }
                    if (change?.translated === node.data) return;
                    changes.delete(node);
                    const label = original.trim();
                    const translation = translatedLabel(label);
                    if (!translation) return;
                    const start = original.indexOf(label);
                    const translated = original.slice(0, start) + translation
                        + original.slice(start + label.length);
                    changes.set(node, {original, translated});
                    node.data = translated;
                  };
                  const translatePlaceholder = input => {
                    const original = input.getAttribute('placeholder');
                    if (placeholders.get(input)?.translated === original) return;
                    placeholders.delete(input);
                    const translated = original && translatedLabel(original);
                    if (!translated) return;
                    placeholders.set(input, {original, translated});
                    input.setAttribute('placeholder', translated);
                  };
                  const restorePlaceholder = (input, change) => {
                    if (input.getAttribute('placeholder') === change.translated)
                      input.setAttribute('placeholder', change.original);
                    placeholders.delete(input);
                  };
                  const prompt = 'input[placeholder],textarea[placeholder]';
                  const scan = node => {
                    if (node.nodeType === Node.TEXT_NODE) {
                      translate(node);
                      return;
                    }
                    if (node.matches?.(prompt)) translatePlaceholder(node);
                    node.querySelectorAll?.(prompt).forEach(translatePlaceholder);
                    const walker = document.createTreeWalker(node, NodeFilter.SHOW_TEXT);
                    while (walker.nextNode()) translate(walker.currentNode);
                  };
                  const observer = new MutationObserver(records => {
                    for (const record of records) {
                      if (record.type === 'characterData') translate(record.target);
                      else if (record.type === 'attributes') {
                        if (record.target.matches('input,textarea')) translatePlaceholder(record.target);
                      } else {
                        for (const node of record.addedNodes) scan(node);
                      }
                    }
                    for (const [node, change] of changes) {
                      if (!node.isConnected) restore(node, change);
                    }
                    for (const [input, change] of placeholders) {
                      if (!input.isConnected) restorePlaceholder(input, change);
                    }
                  });
                  scan(document.documentElement);
                  observer.observe(document.documentElement, {subtree: true, childList: true, characterData: true,
                      attributeFilter: ['placeholder']});
                  window.__routerRestoreXiaomiLabels = () => {
                    observer.disconnect();
                    for (const [node, change] of changes) restore(node, change);
                    for (const [input, change] of placeholders) restorePlaceholder(input, change);
                    delete window.__routerRestoreXiaomiLabels;
                  };
                })()
                """, JSONObject.quote(pageUrl), enabled);
    }
}
