package ru.artemzozula.mobileindicator;

import org.json.JSONObject;

final class XiaomiSetup {
    private XiaomiSetup() {}

    static String script(String origin, String password, String expected) {
        return script(origin, password, expected, "");
    }

    static String script(String origin, String password, String expected, String prefix) {
        return String.format("""
                (() => {
                  if (location.origin !== %s) return 'unknown';
                  const password = %s;
                  const expected = %s;
                  const prefix = %s;
                  const initial = expected === 'auto' || expected === 'setup-only';
                  const visible = e => e.getClientRects().length
                      && getComputedStyle(e).visibility === 'visible'
                      && !e.closest('[hidden],[aria-hidden="true"]') && !e.disabled;
                  const find = (selector, label) => [...document.querySelectorAll(selector)]
                      .find(e => visible(e) && (label === undefined || e.textContent.trim() === label));
                  const click = (step, target) => {
                    if (!target.dataset.routerClicked) { target.dataset.routerClicked = '1'; target.click(); }
                    return step;
                  };
                  const fill = (step, field) => {
                    if (password && field.value !== password) {
                      field.dataset.routerFilledAt = String(Date.now());
                        field.focus();
                      field.value = password;
                      field.dispatchEvent(new Event('input', {bubbles: true}));
                      field.dispatchEvent(new Event('change', {bubbles: true}));
                        field.blur();
                      return 'filled';
                    }
                    return step;
                  };

                  const ready = field => {
                    const filledAt = Number(field.dataset.routerFilledAt || 0);
                    return Date.now() - filledAt >= 2000
                        && field.value === password && field.validity.valid;
                  };

                  const start = find('a.button', '马上体验');
                  const agreement = find('input[name=protocal][type=checkbox]');
                  if (initial && start && agreement) {
                    if (!agreement.checked) agreement.click();
                    return click('welcome', start);
                  }
                  const offline = find('a', '不插网线，继续配置');
                  if (initial && offline && find('h4', '未检测到入户网线')) return click('offline', offline);
                  const dhcp = [...document.querySelectorAll('li,button,a,[role=button]')]
                      .find(e => visible(e) && /^(自动获取IP|DHCP)(\\s*[(（].*[)）])?$/i.test(
                          e.textContent.trim().replace(/\\s+/g, ' ')))
                      || [...document.querySelectorAll('li')].find(e => visible(e)
                          && e.textContent.replace(/\\s+/g, '').includes('自动获取IP'));
                  if (initial && dhcp
                      && (find('h3', '选择配置类型') || /PPPoE/i.test(document.body.textContent))) {
                    return click('dhcp', dhcp.closest('li') || dhcp);
                  }

                  const wifi = find('input[name=password][type=password]');
                  const ssid = find('input[name=name]');
                  const same = find('input[name=passwd][type=checkbox]');
                  const next = find('button[type=submit]', '下一步') || find('button', '下一步');
                  if ((initial || expected === 'apply') && wifi && ssid && same && next
                      && find('h4', 'Wi-Fi设置')) {
                    const suffix = ssid.value.match(/^Xiaomi_([A-F0-9]{4,8})$/i);
                    if (prefix && suffix) {
                      ssid.value = prefix + '_' + suffix[1];
                      ssid.dispatchEvent(new Event('input', {bubbles: true}));
                      ssid.dispatchEvent(new Event('change', {bubbles: true}));
                    }
                    if (fill('wifi', wifi) === 'filled') return 'wifi-validating';
                    if (!same.checked) {
                      same.click();
                      return 'wifi-validating';
                    }
                    if (!ready(wifi) || !ssid.value || !ssid.validity.valid) return 'wifi-validating';
                    if (expected === 'apply') {
                      return next.dataset.routerClicked ? 'wait' : click('applied', next);
                    }
                    return 'ssid:' + ssid.value;
                  }
                  if (expected === 'apply') return 'wait';

                  const login = find('input[name=passwd][type=password]');
                  if (expected !== 'save' && login && find('button[type=submit]', '登录') && find('span', '忘记密码')) {
                    if (fill('login', login) === 'filled') return 'login-validating';
                    if (!ready(login)) return 'login-validating';
                    return click('login', find('button[type=submit]', '登录'));
                  }

                  const desktop = find('.gotoPCVersion', '前往电脑版');
                  if (expected === 'no-wan' || expected === 'setup-only') {
                    return desktop || find('.more', '更多高级功能') || find('a', '常用设置')
                        || find('h3', 'WAN口选择') ? 'panel-confirmed' : 'unknown';
                  }
                  if (expected !== 'save' && desktop) return click('desktop', desktop);
                  const more = find('.more', '更多高级功能');
                  if (expected !== 'save' && more) return click('more', more);
                  const wan = find('h3', 'WAN口选择');
                  const mode = document.querySelector('select#wanCheck[name=wancheckSelect]');
                  if (wan && mode && !mode.disabled) {
                    const fixed = [...mode.options].find(o => o.label.trim() === '固定WAN口');
                    const autoLabel = find('.ipt-text.dummy', '智能选择WAN口（推荐）')
                        || find('.ipt-text.dummy', 'WAN/LAN口自适应（推荐）');
                    const fixedLabel = find('.ipt-text.dummy', '固定WAN口');
                    const index = find('.wanListDiv .portsIndex', '1') || find('.wanListDiv .portsIndex', 'LAN1');
                    const port = index?.closest('.wanListDiv');
                    const fixedPort = fixed && mode.value === fixed.value && port?.classList.contains('active');
                    const save = find('button#btnSubmitwanCheck');
                    if (expected === 'verify') {
                      if (document.documentElement.dataset.routerWanSaving
                          || find('p', '设置成功，正在重启，请等待…')) return 'wan-restarting';
                      return fixedPort && fixedLabel ? 'wan-confirmed' : 'wan-mismatch';
                    }
                    if (expected === 'save') {
                      if (document.documentElement.dataset.routerWanSaving) return 'wan-saved';
                      if (!fixedPort || !fixedLabel || !save) return 'wan-not-saved';
                      document.documentElement.dataset.routerWanSaving = '1';
                      return click('wan-saved', save);
                    }
                    if (fixed && mode.value !== fixed.value) {
                      const choice = find('a.nowrap', '固定WAN口');
                      if (choice) return click('wan-fixed-choice', choice);
                      if (autoLabel) return click('wan-mode-menu', autoLabel);
                    }
                    (fixedLabel || autoLabel || wan).scrollIntoView({block: 'center'});
                    if (fixedLabel && port) {
                      if (fixedPort) return save ? 'wan-ready' : 'wan-confirmed';
                      if (save) return click('wan-port-1', port.querySelector('.wanPortImg') || port);
                    }
                    return 'wan';
                  }
                  if (expected === 'save') return 'wan-not-saved';
                  const internet = find('a', '上网设置') || find('a span', '上网设置')?.closest('a');
                  if (internet && find('a', '常用设置')) return click('internet', internet);
                  const settings = find('a', '常用设置');
                  const web = /^[/]cgi-bin[/]luci[/];stok=[^/]+[/]web(?:[/].*)?$/.test(location.pathname);
                  if (settings && (find('#routermodel') || (web && !location.pathname.includes('/web/setting/')))) {
                    return click('settings', settings);
                  }
                  return 'unknown';
                })()
                """, JSONObject.quote(origin), JSONObject.quote(password), JSONObject.quote(expected), JSONObject.quote(prefix));
    }
}
