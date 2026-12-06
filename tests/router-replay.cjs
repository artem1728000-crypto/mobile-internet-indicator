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

test('Xiaomi WAN write does not follow unrelated controls when the page changed', () => {
    const p = page('<div class="gotoPCVersion">前往电脑版</div>', '/main.html#/home');
    let clicked = false;
    p.find('.gotoPCVersion').onclick = () => { clicked = true; };
    assert.equal(p.xiaomi('save'), 'wan-not-saved');
    assert.equal(clicked, false);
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
