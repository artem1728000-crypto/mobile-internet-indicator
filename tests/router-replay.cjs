const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const { JSDOM } = require('jsdom');

const app = path.join(__dirname, '../app/src/main');
const captures = JSON.parse(fs.readFileSync(path.join(app, 'assets/setup-replay.json'), 'utf8'));
const origin = 'http://192.168.0.1';
const password = 'example-password';
const tokenPath = '/cgi-bin/luci/;stok=example/web';

function template(cls) {
    return fs.readFileSync(path.join(app, 'java/ru/artemzozula/mobileindicator', cls + '.java'), 'utf8')
        .split('"""')[1].replace(/\\\\/g, '\\');
}

const xiaomi = template('XiaomiSetup');
const localizeXiaomi = template('XiaomiLocalization');
const tenda = template('TendaSetup');
const identify = template('RouterIdentity');
const quote = JSON.stringify;

function page(html, route = '/') {
    const { window } = new JSDOM(html, { url: origin + route, runScripts: 'outside-only' });
    window.HTMLElement.prototype.getClientRects = function () { return this.closest('[hidden]') ? [] : [1]; };
    window.HTMLElement.prototype.scrollIntoView = () => {};
    return {
        window,
        find: selector => window.document.querySelector(selector),
        brand: () => JSON.parse(window.eval(identify.replace('%s', quote(new URL(origin).hostname)))),
        localizeXiaomi: (enabled, url = origin + route) => {
            const args = [quote(url), String(enabled)];
            window.eval(localizeXiaomi.replace(/%s/g, () => args.shift()));
        },
        xiaomi: (phase = 'auto', prefix = '') => {
            const args = [origin, password, phase, prefix].map(quote);
            return window.eval(xiaomi.replace(/%s/g, () => args.shift()));
        },
        tenda: (step, prefix = '') => {
            const args = [quote(origin), step, quote(prefix), ...Array(5).fill(quote(password))];
            return window.eval(tenda.replace(/%[sd]/g, () => args.shift()));
        }
    };
}

test('Xiaomi localizes late menu labels and restores the controls before automation', async () => {
    const route = '/main.html';
    const p = page('<a href="#wifi"><i></i> 常用设置 </a><div class="gotoPCVersion">前往电脑版</div>' +
        '<main></main><input name="ssid" value="保存"><select><option value="fixed">固定WAN口</option>' +
        '<option>自动获取IP</option></select>', route);
    p.localizeXiaomi(true, origin + '/other');
    assert.equal(p.find('a').textContent, ' 常用设置 ');
    assert.equal(p.brand().manufacturer, 'Xiaomi');
    p.localizeXiaomi(true);
    assert.equal(p.find('a').textContent, ' Основные настройки ');
    assert.ok(p.find('a i'));
    assert.equal(p.find('a').getAttribute('href'), '#wifi');
    assert.equal(p.find('input').value, '保存');
    assert.equal(p.find('select').value, 'fixed');
    assert.equal(p.find('option[value]').label, 'Фиксированный порт WAN');
    assert.equal(p.find('option:not([value])').value, '自动获取IP');

    p.window.location.hash = '#wifi';
    p.find('main').innerHTML = '<h3>Wi-Fi设置</h3><button>保存</button><div contenteditable><label>保存</label></div>';
    await Promise.resolve();
    assert.equal(p.find('h3').textContent, 'Настройки Wi-Fi');
    assert.equal(p.find('button').textContent, 'Сохранить');
    assert.equal(p.find('[contenteditable]').textContent, '保存');

    p.find('button').firstChild.data = '取消';
    await Promise.resolve();
    assert.equal(p.find('button').textContent, 'Отмена');
    p.localizeXiaomi(false);
    assert.equal(p.find('button').textContent, '取消');
    assert.equal(p.find('option[value]').label, '固定WAN口');
    assert.equal(p.xiaomi('no-wan'), 'panel-confirmed');
    p.localizeXiaomi(true);
    assert.equal(p.find('button').textContent, 'Отмена');
    p.window.close();
});

test('Xiaomi Wi-Fi preserves Android confirmation and the selected naming profile', () => {
    const p = page('<title>MiWiFi</title><h4>Wi-Fi设置</h4><input name="name" value="Xiaomi_BEEF">' +
        '<input name="password" type="password" required><input type="checkbox" name="passwd">' +
        '<button hidden>下一步</button><button type="submit">下一步</button>');
    assert.equal(p.brand().manufacturer, 'Xiaomi');
    let applied = 0;
    p.find('button[type=submit]').addEventListener('click', () => applied++);
    assert.equal(p.xiaomi('setup-only', 'Office'), 'wifi-validating');
    assert.equal(p.xiaomi('setup-only', 'Office'), 'wifi-validating');
    p.window.Date.now = () => Date.now() + 3000;
    assert.equal(p.xiaomi('setup-only', 'Office'), 'ssid:Office_BEEF');
    assert.equal(applied, 0);
    assert.equal(p.xiaomi('apply', 'Office'), 'applied');
    assert.equal(p.xiaomi('apply', 'Office'), 'wait');
    assert.equal(applied, 1);
    assert.equal(p.xiaomi('post', 'Office'), 'unknown');
    assert.equal(p.find('input[name=name]').value, 'Office_BEEF');
});

test('Xiaomi translates the login prompt, setting labels and confirmation text without changing values', async () => {
    const p = page('<form><input name="passwd" type="password" placeholder="请输入管理密码">' +
        '<button type="submit">登录</button><span>忘记密码</span></form>' +
        '<label>自动配置DNS：</label><select><option value="1">强加密（WPA2个人版）</option></select>' +
        '<div class="ipt-text dummy">智能选择WAN口（推荐）</div>' +
        '<p>确定重启路由器，重启将断开和小米路由器的连接。</p><div id="device-name">密码</div>', '/main.html');
    const input = p.find('input');
    input.value = '请输入密码';
    p.localizeXiaomi(true);
    assert.equal(p.find('span').textContent, 'Забыли пароль?');
    assert.equal(input.placeholder, 'Введите пароль администратора');
    assert.equal(input.value, '请输入密码');
    assert.equal(p.find('label').textContent, 'Получать DNS автоматически:');
    assert.equal(p.find('option').label, 'WPA2-Personal');
    assert.equal(p.find('select').value, '1');
    assert.equal(p.find('.dummy').textContent, 'Автовыбор WAN (рекомендуется)');
    assert.equal(p.find('p').textContent, 'Перезагрузить роутер? Соединение с ним прервётся.');
    assert.equal(p.find('#device-name').textContent, '密码');

    input.placeholder = '请输入密码';
    await Promise.resolve();
    assert.equal(input.placeholder, 'Введите пароль');
    p.localizeXiaomi(false);
    assert.equal(input.placeholder, '请输入密码');
    assert.equal(p.find('span').textContent, '忘记密码');
    assert.equal(p.find('option').label, '强加密（WPA2个人版）');
    assert.equal(p.xiaomi(), 'login-validating');
    p.window.close();
});

test('Xiaomi WAN write does not follow unrelated controls when the page changed', () => {
    const p = page('<div class="gotoPCVersion">前往电脑版</div>', '/main.html#/home');
    let clicked = false;
    p.find('.gotoPCVersion').onclick = () => { clicked = true; };
    assert.equal(p.xiaomi('save'), 'wan-not-saved');
    assert.equal(clicked, false);
});

test('Xiaomi setup translates plain captions and split links and restores original firmware text', async () => {
    const p = page('<div id="welcome">欢迎使用小米路由器</div>' +
        '<label id="agreement"><input type="checkbox" name="protocal" checked>已阅读并同意小米路由器 ' +
        '<a href="#license">《用户许可使用协议》</a></label><a class="button">马上体验</a>' +
        '<input name="passwd" type="password" placeholder="请输入路由器管理密码">' +
        '<div id="problem">外网不通的原因可能是：</div><div id="cable">1. 请确保接入到运营商宽带的网线已插在路由器的任意网口上</div>' +
        '<div id="mode">宽带账号上网 <span>PPPoE</span></div><span id="wifi">启用160MHz频宽</span>' +
        '<input name="password" type="password" placeholder="Wi-Fi密码至少8位">' +
        '<div id="progress">正在配置中， 请稍候......</div><div id="result">管理密码： fixture-secret</div>' +
        '<span id="ssid">小米路由器</span>', '/main.html');
    assert.equal(p.brand().manufacturer, 'Xiaomi');
    p.localizeXiaomi(true);
    assert.equal(p.find('#welcome').textContent, 'Добро пожаловать в MiWiFi');
    assert.equal(p.find('#agreement').textContent, 'Я принимаю лицензионное соглашение Xiaomi');
    assert.equal(p.find('#agreement a').getAttribute('href'), '#license');
    assert.equal(p.find('#agreement input').checked, true);
    assert.equal(p.find('input[name=passwd]').placeholder, 'Введите пароль администратора');
    assert.equal(p.find('#problem').textContent, 'Возможные причины отсутствия интернета:');
    assert.equal(p.find('#cable').textContent, '1. Подключите кабель провайдера к одному из портов роутера');
    assert.equal(p.find('#mode').textContent, 'Через учётную запись PPPoE');
    assert.equal(p.find('#wifi').textContent, 'Включить ширину канала 160 МГц');
    assert.equal(p.find('input[name=password]').placeholder, 'Не менее 8 символов');
    assert.equal(p.find('#progress').textContent, 'Применяем настройки. Подождите…');
    assert.equal(p.find('#result').textContent, 'Пароль администратора: fixture-secret');
    assert.equal(p.find('#ssid').textContent, '小米路由器');

    p.find('#progress').textContent = '配置完成， Wi-Fi重启中';
    await Promise.resolve();
    assert.equal(p.find('#progress').textContent, 'Настройка завершена. Wi-Fi перезапускается');
    p.localizeXiaomi(false);
    assert.equal(p.find('#progress').textContent, '配置完成， Wi-Fi重启中');
    assert.equal(p.find('#result').textContent, '管理密码： fixture-secret');
    assert.equal(p.xiaomi(), 'welcome');
    p.window.close();
});

for (const row of captures.scenarios) {
    test(row.manufacturer + ' ' + row.model + ' has a complete replay and persistent WAN verification', () => {
        assert.deepEqual(row.frames.map(([stage]) => stage),
            ['PANEL', 'WIFI', 'ANDROID', 'RECONNECT', 'WAN', 'VERIFY', 'DONE']);
        if (row.manufacturer === 'Tenda') {
            const markup = active => '<h3 class="page-title">' + row.wanMode +
                '</h3><div class="v-form-item"><span class="v-form-item__label">' + row.wanMode +
                '</span><div class="v-switch"><div class="v-switch__item"><span class="v-switch__icon ' +
                (active ? 'v-switch__icon--active' : '') + '"></span></div></div></div>';
            const route = '/index.html#/advance/network/auto-detect';
            const p = page(markup(true), route);
            assert.equal(p.tenda(35), 'wan-still-on');
            let clicks = 0;
            p.find('.v-switch__item').addEventListener('click', () => clicks++);
            assert.equal(p.tenda(34), 'advance');
            assert.equal(clicks, 1);
            assert.equal(page(markup(false), route).tenda(35), 'wan-off');
            return;
        }
        function wan(persisted) {
            const p = page('<h3>WAN口选择</h3><select hidden id="wanCheck" name="wancheckSelect">' +
                '<option value="fixed">固定WAN口</option><option value="auto">' + row.wanMode + '</option></select>' +
                '<div class="ipt-text dummy">' + (persisted ? '固定WAN口' : row.wanMode) + '</div>' +
                '<a class="nowrap" hidden>固定WAN口</a><div class="wanListDiv' + (persisted ? ' active' : '') +
                '"><div class="wanPortImg"></div><div class="portsIndex">' + row.wanPort + '</div></div>' +
                '<button id="btnSubmitwanCheck" hidden>保存</button>', tokenPath + '/setting/wan');
            p.find('#wanCheck').value = persisted ? 'fixed' : 'auto';
            p.find('.dummy').onclick = () => { p.find('.nowrap').hidden = false; };
            p.find('.nowrap').onclick = () => {
                p.find('#wanCheck').value = 'fixed';
                p.find('.dummy').textContent = '固定WAN口';
                p.find('.nowrap').hidden = true;
                p.find('button').hidden = false;
            };
            p.find('.wanPortImg').onclick = () => p.find('.wanListDiv').classList.add('active');
            return p;
        }
        const p = wan(false);
        assert.equal(p.xiaomi('verify'), 'wan-mismatch');
        assert.equal(p.xiaomi('no-wan'), 'panel-confirmed');
        assert.ok(p.find('.nowrap').hidden);
        for (const expected of ['wan-mode-menu', 'wan-fixed-choice', 'wan-port-1', 'wan-ready'])
            assert.equal(p.xiaomi('post'), expected);
        let saves = 0;
        p.find('button').onclick = () => saves++;
        assert.equal(p.xiaomi('save'), 'wan-saved');
        assert.equal(p.xiaomi('save'), 'wan-saved');
        assert.equal(saves, 1);
        assert.equal(p.xiaomi('verify'), 'wan-restarting');
        assert.equal(wan(true).xiaomi('verify'), 'wan-confirmed');
    });
}

test('Tenda uses the visible screen to resume without repeating an already filled step', () => {
    const p = page('<h2>Приветствуем пользователя маршрутизатора Tenda</h2>' +
        '<input id="ssid-val" value="@Tenda_42FECA"><input id="pwd-val" type="password"><button id="wifiset-page-next">Далее</button>');
    assert.equal(p.brand().manufacturer, 'Tenda');
    assert.equal(p.tenda(-2), 'step:5');
    assert.equal(p.tenda(5, 'Site A'), 'advance');
    assert.equal(p.tenda(5, 'Site A'), 'advance');
    assert.equal(p.tenda(6, 'Site A'), 'ssid:Site A_42FECA');
    assert.equal(page('<button id="complete">Завершить</button>').tenda(-2), 'complete');
    assert.equal(page('<title>Generic router</title><p>Tenda_42FECA</p>').brand(), null);
});
