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

                  const normalize = label => label.trim().replace(/\\s+/g, ' ').replace(/（/g, '(').replace(/）/g, ')')
                      .replace(/\\s*，\\s*/g, '，').replace(/ +《/g, '《').replace(/(?:\\.{2,}|…+)$/, '…');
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
                  // These fixed MiWiFi captions also appear in unclassed spans and divs.
                  const setupLabels = new Map(Object.entries({
                    '欢迎使用小米路由器': 'Добро пожаловать в MiWiFi',
                    '请输入路由器管理密码': 'Введите пароль администратора',
                    '扫描二维码，下载米家APP': 'Отсканируйте QR-код, чтобы скачать Xiaomi Home',
                    '已阅读并同意小米路由器': 'Я принимаю ',
                    '《用户许可使用协议》': 'лицензионное соглашение Xiaomi',
                    '已阅读并同意小米路由器《用户许可使用协议》': 'Я принимаю лицензионное соглашение Xiaomi',
                    '已加入': 'Я участвую в ', '《用户体验改善计划》': 'программе улучшения продукта',
                    '已加入《用户体验改善计划》': 'Я участвую в программе улучшения продукта',
                    '版权所有 小米移动软件有限公司': '© Xiaomi Mobile Software Co., Ltd.',
                    '网络出现问题': 'Проблема с подключением', '路由器稳定运行中': 'Роутер работает',
                    '外网不通的原因可能是': 'Возможные причины отсутствия интернета',
                    'WAN口网络连接异常/宽带账号密码错误': 'Нет связи через WAN или неверны данные входа у провайдера',
                    'IP未获取/DNS解析异常': 'Не получен IP-адрес или не отвечает DNS',
                    '建议您进行网络诊断定位具体问题': 'Запустите диагностику, чтобы выяснить причину',
                    '立即进行网络诊断': 'Проверить подключение',
                    '上网模式设置': 'Режим интернета', '宽带账号信息': 'Данные провайдера',
                    '任意网口': 'Любой порт', '光猫或入户网口': 'Оптический модем или розетка Ethernet',
                    '请确保接入到运营商宽带的网线已插在路由器的任意网口上':
                        'Подключите кабель провайдера к одному из портов роутера',
                    '请确认网线是否插紧或损坏，光猫是否连接电源':
                        'Проверьте кабель, его разъёмы и питание оптического модема',
                    '若仍然无法上网，请联系您的': 'Если интернета всё ещё нет, свяжитесь с ',
                    '宽带运营商': 'провайдером',
                    '若仍然无法上网，请联系您的宽带运营商': 'Если интернета всё ещё нет, свяжитесь с провайдером',
                    '重新检测': 'Проверить снова', '您也可以': 'Можно также ',
                    '工作模式': 'Режим работы', '路由模式': 'Режим роутера',
                    '请选择上网连接类型': 'Выберите тип подключения к интернету',
                    '宽带账号上网': 'Через учётную запись', '宽带账号上网 PPPoE': 'Через учётную запись (PPPoE)',
                    '宽带账号上网PPPoE': 'Через учётную запись (PPPoE)',
                    '上网向导': 'Настройка интернета',
                    '不同Wi-Fi频段合并，使用相同的Wi-Fi名称。系统将自动为你选择最佳的Wi-Fi频段接入':
                        'У диапазонов будет одно имя сети. Роутер автоматически выберет подходящий диапазон.',
                    'Wi-Fi密码至少8位': 'Не менее 8 символов',
                    '将Wi-Fi密码作为路由器管理密码': 'Использовать пароль Wi-Fi для входа в панель роутера',
                    '路由空闲时为您自动升级固件版本，以便提供更好体验': 'Автоматически обновлять прошивку, когда роутер не занят',
                    '启用160MHz频宽': 'Включить ширину канала 160 МГц', '启用IPv6功能': 'Включить IPv6',
                    '当前为DHCP模式，您也可以选择其他模式': 'Выбран DHCP. Можно выбрать другой режим. ',
                    '手动配置': 'Настроить вручную',
                    '当前为DHCP模式，您也可以选择其他模式 手动配置': 'Выбран DHCP. Другой режим можно указать вручную',
                    '当前为DHCP模式，您也可以选择其他模式手动配置': 'Выбран DHCP. Другой режим можно указать вручную',
                    '正在配置中，请稍候…': 'Применяем настройки. Подождите…',
                    '配置完成，Wi-Fi重启中': 'Настройка завершена. Wi-Fi перезапускается',
                    '再次连接Wi-Fi即可访问互联网': 'Подключитесь к Wi-Fi заново',
                    '您的Wi-Fi密码如下，建议截图保存': 'Пароль Wi-Fi указан ниже',
                    '您已启用双频合一': 'Диапазоны Wi-Fi объединены', '管理后台': 'Панель роутера'
                  }).map(([label, translation]) => [normalize(label), translation]));
                  const controls = 'a,button,label,h1,h2,h3,h4,h5,h6,p,th,dt,li,legend,summary,'
                      + 'option[value],[role=button],[role=tab],.more,.gotoPCVersion,.ipt-text,.title,.label';
                  const excluded = 'script,style,textarea,pre,code,[contenteditable],#routermodel,#routerversion';
                  const changes = new Map();
                  const placeholders = new Map();
                  const translatedLabel = (label, dictionary) => {
                    const count = label.match(/^\\d+[.)]\\s*/)?.[0] || '';
                    const key = normalize(label.slice(count.length));
                    const suffix = key.match(/\\s*[:：]$/)?.[0];
                    const original = suffix ? key.slice(0, -suffix.length) : key;
                    const translation = dictionary.get(original);
                    return translation && count + (suffix ? translation.trimEnd() + ':' : translation);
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
                    const label = original.trim();
                    const forgotPassword = original.trim() === '忘记密码' && parent?.matches('span')
                        && document.querySelector('input[name=passwd][type=password]');
                    const result = label.match(/^(管理后台|管理密码)\\s*[:：](.*)$/s);
                    const translation = translatedLabel(label, setupLabels)
                        || (result && (setupLabels.get(result[1]) || labels.get(result[1])) + ':' + result[2])
                        || (label === '小米路由器' && parent?.closest('svg text') && 'Роутер Xiaomi')
                        || ((forgotPassword || parent?.closest(controls)) && translatedLabel(label, labels));
                    if (!translation || parent?.closest(excluded)
                        || (option && (!option.hasAttribute('value') || option.hasAttribute('label')))) {
                      if (change) restore(node, change);
                      return;
                    }
                    if (change?.translated === node.data) return;
                    changes.delete(node);
                    const start = original.indexOf(label);
                    const tail = original.slice(start + label.length);
                    const translated = original.slice(0, start) + (tail ? translation.trimEnd() : translation) + tail;
                    changes.set(node, {original, translated});
                    node.data = translated;
                  };
                  const translatePlaceholder = input => {
                    const original = input.getAttribute('placeholder');
                    if (placeholders.get(input)?.translated === original) return;
                    placeholders.delete(input);
                    const translated = original && (translatedLabel(original, setupLabels) || translatedLabel(original, labels));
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
