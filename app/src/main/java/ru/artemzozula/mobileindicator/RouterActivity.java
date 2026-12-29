package ru.artemzozula.mobileindicator;

import android.app.Activity;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowInsets;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;
import org.json.JSONTokener;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public final class RouterActivity extends Activity {
    private static boolean webViewConfigured;
    private static final int SAVE = 1;
    private static final int SAVE_WIFI = 2;
    private static final int SAVE_JOURNAL = 3;
    private static final int READ_RESUME_WIFI = 4;
    private static final int PICK_WIFI = 5;
    private static final int SURVEY = 6;
    private RouterJournal journal;
    private String journalExport;
    private static final String CAPTURE = """
            (() => {
              const clean = s => (s || '').trim().replace(/\\s+/g, ' ').slice(0, 160);
              return JSON.stringify({
                headings: Array.from(document.querySelectorAll('h1,h2,h3')).slice(0, 40)
                  .map(e => clean(e.textContent)),
                uiElements: Array.from(document.querySelectorAll('body *')).filter(e => {
                  if (e.closest('.config-mess,.config-row,.config-value')) return false;
                  if (!e.getClientRects().length || getComputedStyle(e).visibility !== 'visible'
                      || e.closest('[hidden],[aria-hidden="true"]')) return false;
                  return e.matches('button,input,select,a,label,[role],[tabindex],[onclick]')
                    || getComputedStyle(e).cursor === 'pointer'
                    || Array.from(e.childNodes).some(n => n.nodeType === 3 && n.textContent.trim());
                }).slice(0, 450).map(e => ({
                  tag: e.localName, id: e.id, classes: e.getAttribute('class') || '',
                  role: e.getAttribute('role') || '', target: e.getAttribute('for') || '',
                  label: clean(e.getAttribute('aria-label') || e.getAttribute('title')
                    || Array.from(e.childNodes).filter(n => n.nodeType === 3).map(n => n.textContent).join(' ')),
                  checked: typeof e.checked === 'boolean' ? e.checked : e.getAttribute('aria-checked'),
                  parent: {tag: e.parentElement.localName, id: e.parentElement.id,
                    classes: e.parentElement.getAttribute('class') || ''},
                  disabled: !!e.disabled || e.getAttribute('aria-disabled') === 'true'
                })),
                controls: Array.from(document.querySelectorAll(
                  'input,select,textarea,button,[role=button]')).slice(0, 250).map(e => ({
                    tag: e.tagName.toLowerCase(), type: e.getAttribute('type') || '',
                    id: e.id, name: e.getAttribute('name') || '',
                    label: clean(e.getAttribute('aria-label') || (e.labels?.[0]?.textContent)
                      || (e.tagName === 'BUTTON' ? e.textContent : '')),
                    options: e.tagName === 'SELECT' ? Array.from(e.options).slice(0, 50)
                      .map(o => clean(o.label)) : [],
                    disabled: !!e.disabled
                  }))
              });
            })()
            """;
    private ConnectivityManager connectivity;
    private Network network;
    private WebView browser;
    private String gateway;
    private RouterIdentity identity;
    private TextView routerTitle, routerStatus, compactStage;
    private android.widget.Button headerToggle;
    private android.widget.ScrollView headerScroll;
    private boolean headerCollapsed;
    private int routerPage;
    private String xiaomiPanelUrl;
    private boolean xiaomiLocalized;
    private boolean pageFailed;
    private SetupProgress progress;
    private SetupProfiles.Profile profile = SetupProfiles.DEFAULT;
    private SetupCheckpoint pending;
    private android.widget.Button resumeButton, mediatekButton, qualcommButton, verifyButton;
    private android.widget.Button wifiPickerButton;
    private android.widget.Button homeButton, surveyButton, qrButton;
    private String setupMode = "", originalSsid = "";
    private long setupStarted;
    private boolean wifiSaved, tendaPostCheck, tendaWanVerify;
    private boolean wifiPickerOpen, wifiPickerShown, resumed, xiaomiPrimaryWifiPending;
    private long reconnectStarted;
    private boolean xiaomiRetriedWan, tendaRetriedWan;
    private int xiaomiStep;
    private int tendaReconnectAttempts;
    private Survey survey;
    private SurveyRun.Target surveyTarget;
    private SurveyRun surveyRun;
    private String appliedSsid, qrPassword;
    private String lastResult;
    private String capture;
    private String tendaPassword;
    private int tendaAttempt;
    private int tendaSession;
    private int tendaStep;
    private String tendaSsid;
    private boolean directApply;
    private boolean axNextClicked;
    private boolean applyingTenda;
    private boolean savingWifi;
    private boolean routerLost;
    private android.widget.Button tendaButton;
    private LinearLayout xiaomiActions;
    private ConnectivityManager.NetworkCallback callback;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.darkSystemBars(this);
        journal = new RouterJournal(this);
        gateway = getIntent().getStringExtra("gateway");
        if (state != null) {
            capture = state.getString("capture");
            wifiPickerShown = state.getBoolean("wifiPickerShown");
            wifiPickerOpen = state.getBoolean("wifiPickerOpen");
            headerCollapsed = state.getBoolean("headerCollapsed");
        }
        connectivity = getSystemService(ConnectivityManager.class);
        network = findWifi();
        if (network == null || !connectivity.bindProcessToNetwork(network)) {
            Toast.makeText(this, "Подключись к Wi-Fi этого роутера", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        pending = SetupCheckpoint.read(this);
        SetupProfiles.migrateLegacy(this, "Xiaomi", getPreferences(MODE_PRIVATE), "xiaomi_password");
        SetupProfiles.migrateLegacy(this, "Tenda", getSharedPreferences("tenda_setup", MODE_PRIVATE), "last_password");
        if (Build.VERSION.SDK_INT >= 28 && !webViewConfigured) {
            WebView.setDataDirectorySuffix("router");
            webViewConfigured = true;
        }
        callback = new ConnectivityManager.NetworkCallback() {
            @Override public void onLost(Network lost) {
                runOnUiThread(() -> {
                    if (!lost.equals(network) || isFinishing() || isDestroyed() || browser == null) return;
                    routerLost = true;
                    journal.event("network", "disconnected");
                    if (xiaomiRunning && !savingWifi && !xiaomiWaiting) {
                        waitForXiaomiWifi();
                        return;
                    }
                    if (tendaPassword != null && (applyingTenda || tendaPostCheck || tendaWanVerify)) {
                        if (!tendaPostCheck) startTendaPostCheck(tendaSession);
                        return;
                    }
                    if (applyingTenda || savingWifi || xiaomiWaiting) return;
                    if (setupActive()) pauseSetup("Подключись к Wi-Fi роутера, чтобы продолжить.");
                    browser.stopLoading();
                    Toast.makeText(RouterActivity.this, "Связь с роутером потеряна", Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        };
        connectivity.registerNetworkCallback(new android.net.NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), callback);

        LinearLayout page = Ui.column(this);
        page.setBackgroundColor(Ui.BACK);
        if (Build.VERSION.SDK_INT >= 30) page.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        LinearLayout headerBar = new LinearLayout(this);
        headerBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        Ui.pad(headerBar, 12, 4);
        routerTitle = Ui.text(this, "Роутер · " + gateway, 18, Ui.INK, true);
        compactStage = Ui.text(this, SetupProgress.Stage.PANEL.label, 14, Ui.INK, true);
        for (TextView title : new TextView[]{routerTitle, compactStage}) {
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            headerBar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        }
        headerToggle = Ui.button(this, "", false, () -> setHeaderCollapsed(!headerCollapsed));
        LinearLayout.LayoutParams toggleParams = new LinearLayout.LayoutParams(-2, -2);
        toggleParams.setMarginStart(Ui.dp(this, 8));
        headerBar.addView(headerToggle, toggleParams);
        Ui.add(page, headerBar, 0);

        LinearLayout header = Ui.column(this);
        header.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 8));
        routerStatus = Ui.text(this, "", 12, Ui.MUTED, false);
        routerStatus.setVisibility(android.view.View.GONE);
        Ui.add(header, routerStatus, 0);
        progress = new SetupProgress(this);
        progress.onStage(stage -> {
            setCompactStage(stage);
            journal.state(stage == SetupProgress.Stage.RECONNECT ? "waiting" : "running", stage.name(), "", false);
        });
        Ui.add(header, progress.view, 2);
        surveyButton = Ui.button(this, "Замеры по комнатам и PDF", true, this::openSurvey);
        surveyButton.setVisibility(android.view.View.GONE);
        Ui.add(header, surveyButton, 6);
        qrButton = Ui.button(this, "Показать QR-код Wi-Fi", false,
                () -> WifiQr.show(this, appliedSsid, qrPassword));
        qrButton.setVisibility(android.view.View.GONE);
        Ui.add(header, qrButton, 6);
        homeButton = Ui.button(this, "На главный экран", false, () -> MainActivity.returnFrom(this));
        homeButton.setVisibility(android.view.View.GONE);
        Ui.add(header, homeButton, 6);
        wifiPickerButton = Ui.button(this, "Открыть список Wi-Fi", true, () -> openWifiPicker(false));
        wifiPickerButton.setVisibility(android.view.View.GONE);
        Ui.add(header, wifiPickerButton, 6);
        resumeButton = Ui.button(this, "Продолжить настройку", true, () -> {
            if (setupActive() && !savingWifi) pauseSetup("Настройка приостановлена. Можно продолжить с этого шага.");
            else if (!setupActive()) resumeSetup();
        });
        resumeButton.setVisibility(android.view.View.GONE);
        Ui.add(header, resumeButton, 6);
        verifyButton = Ui.button(this, "Повторить приёмку", false, this::checkResultInternet);
        verifyButton.setVisibility(android.view.View.GONE);
        Ui.add(header, verifyButton, 6);
        LinearLayout actions = new LinearLayout(this);
        addAction(actions, "Назад", this::onBackPressed);
        addAction(actions, "Обновить", () -> browser.reload());
        addAction(actions, "Диагностика", this::showSupport);
        Ui.add(header, actions, 6);
        tendaButton = Ui.button(this, "Tenda — настроить", true, this::promptTenda);
        Ui.add(header, tendaButton, 6);
        xiaomiActions = new LinearLayout(this);
        mediatekButton = addAction(xiaomiActions, "Xiaomi AX3000t\n(Mediatek)", () -> promptXiaomi("Mediatek"));
        qualcommButton = addAction(xiaomiActions, "Xiaomi AX3000t\n(Qualcomm)", () -> promptXiaomi("Qualcomm"));
        Ui.add(header, xiaomiActions, 6);

        headerScroll = new android.widget.ScrollView(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                // After setup the next actions matter more than the idle web panel.
                // The compact header still gives immediate access to the full panel.
                int screen = getResources().getDisplayMetrics().heightPixels;
                int maxHeight = Math.max(0, (lastResult == null ? screen / 2 : screen) - headerBar.getMeasuredHeight());
                int limit = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
                        ? maxHeight : Math.min(maxHeight, MeasureSpec.getSize(heightSpec));
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
            }
        };
        headerScroll.addView(header);
        Ui.add(page, headerScroll, 0);
        setHeaderCollapsed(headerCollapsed);

        browser = new WebView(this);
        browser.setSaveEnabled(false);
        browser.addJavascriptInterface(journal, "RouterJournal");
        browser.getSettings().setJavaScriptEnabled(true);
        browser.getSettings().setDomStorageEnabled(true);
        browser.getSettings().setAllowFileAccess(false);
        browser.getSettings().setAllowContentAccess(false);
        browser.setImportantForAutofill(WebView.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        browser.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !allowed(request.getUrl());
            }

            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                if (allowed(url) || "data".equals(url.getScheme())) return null;
                return new WebResourceResponse("text/plain", "UTF-8",
                        new java.io.ByteArrayInputStream(new byte[0]));
            }

            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                routerPage++;
                xiaomiPanelUrl = null;
                xiaomiLocalized = false;
                pageFailed = false;
                renderRouterHeader();
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request,
                    android.webkit.WebResourceError error) {
                if (!request.isForMainFrame()) return;
                reportPageFailure();
            }

            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request,
                    WebResourceResponse response) {
                if (request.isForMainFrame() && (response.getStatusCode() == 404 || response.getStatusCode() >= 500))
                    reportPageFailure();
            }

            private void reportPageFailure() {
                pageFailed = true;
                renderRouterHeader();
                if (!setupActive() && lastResult == null)
                    progress.show(SetupProgress.Stage.PANEL, "Обнови страницу по Wi-Fi нужного роутера.");
            }

            @Override public void onPageFinished(WebView view, String url) {
                if (!allowed(Uri.parse(url)) || pageFailed) return;
                if (journal.isCapturing()) browser.evaluateJavascript(journal.script(), null);
                detectRouter(url, routerPage, 0);
            }
        });
        page.addView(browser, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(page);
        progress.show(SetupProgress.Stage.PANEL, "Открываем панель по текущему Wi-Fi.");
        browser.loadUrl("http://" + gateway + "/");
    }

    private void setHeaderCollapsed(boolean collapsed) {
        headerCollapsed = collapsed;
        routerTitle.setVisibility(collapsed ? android.view.View.GONE : android.view.View.VISIBLE);
        compactStage.setVisibility(collapsed ? android.view.View.VISIBLE : android.view.View.GONE);
        headerScroll.setVisibility(collapsed ? android.view.View.GONE : android.view.View.VISIBLE);
        headerToggle.setText(collapsed ? "Развернуть" : "Свернуть");
        headerToggle.setContentDescription(collapsed ? "Развернуть шапку настроек" : "Свернуть шапку настроек");
    }

    private void setCompactStage(SetupProgress.Stage stage) {
        compactStage.setText(pageFailed && stage == SetupProgress.Stage.PANEL ? "Панель недоступна" : stage.label);
    }

    private void renderRouterHeader() {
        String manufacturer = identity == null ? "" : identity.manufacturer();
        boolean active = setupActive();
        boolean translate = "Xiaomi".equals(manufacturer) && !active && !pageFailed && !routerLost;
        if (xiaomiPanelUrl != null && translate != xiaomiLocalized) {
            xiaomiLocalized = translate;
            browser.evaluateJavascript(XiaomiLocalization.script(xiaomiPanelUrl, translate), null);
        }
        routerTitle.setText((identity == null ? "Роутер" : identity.name()) + " · " + gateway);
        Ui.setRouterLogo(routerTitle, manufacturer);
        setCompactStage(progress.current());
        tendaButton.setVisibility(active || "Xiaomi".equals(manufacturer) ? android.view.View.GONE : android.view.View.VISIBLE);
        xiaomiActions.setVisibility(active || "Tenda".equals(manufacturer) ? android.view.View.GONE : android.view.View.VISIBLE);
        String recommendation = identity == null ? "" : identity.xiaomiPlatform();
        recommend(mediatekButton, "Mediatek", recommendation);
        recommend(qualcommButton, "Qualcomm", recommendation);
        boolean sameRouterPanel = pending != null && !active && identity != null
                && pending.mode().startsWith(manufacturer + "/") && pending.gateway().equals(gateway);
        String currentSsid = sameRouterPanel ? RouterLink.ssid(this, network) : "";
        boolean canResume = sameRouterPanel && pending.matches(gateway, network.getNetworkHandle(), currentSsid);
        boolean needsWifi = sameRouterPanel && !canResume && currentSsid.isEmpty();
        resumeButton.setText(active ? "Приостановить настройку"
                : needsWifi ? "Подтвердить Wi-Fi для продолжения" : "Продолжить настройку");
        resumeButton.setEnabled(!savingWifi);
        resumeButton.setVisibility(active || canResume || needsWifi ? android.view.View.VISIBLE : android.view.View.GONE);
        updateWifiPicker();
        String status = pageFailed ? "Не удалось загрузить панель роутера"
                : identity == null || identity.firmware().isEmpty() ? "" : "MiWiFi " + identity.firmware();
        routerStatus.setText(status);
        routerStatus.setVisibility(status.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
    }

    private void recommend(android.widget.Button button, String platform, String recommendation) {
        boolean recommended = platform.equals(recommendation);
        button.setText("Xiaomi AX3000t\n(" + platform + ")" + (recommended ? "\nРекомендуется" : ""));
        button.setTextColor(recommended ? Ui.GREEN : Ui.INK);
    }

    private boolean currentRouterPage(String url, int page) {
        if (isFinishing() || isDestroyed() || pageFailed || routerLost || page != routerPage) return false;
        String currentUrl = browser.getUrl();
        // A hash change can happen while the wizard is still rendering in the same document.
        return currentUrl != null && Uri.parse(url).buildUpon().fragment(null).build()
                .equals(Uri.parse(currentUrl).buildUpon().fragment(null).build());
    }

    private void detectRouter(String url, int page, int attempt) {
        if (!currentRouterPage(url, page)) return;
        browser.evaluateJavascript(RouterIdentity.script(gateway), result -> {
            if (!currentRouterPage(url, page)) return;
            RouterIdentity found = RouterIdentity.fromResult(result);
            if (found != null) {
                if (identity != null && identity.manufacturer().equals(found.manufacturer())) {
                    found = new RouterIdentity(found.manufacturer(),
                            found.model().isEmpty() ? identity.model() : found.model(),
                            found.firmware().isEmpty() ? identity.firmware() : found.firmware());
                }
                identity = found;
                if (found.manufacturer().equals("Xiaomi"))
                    xiaomiPanelUrl = Uri.parse(url).buildUpon().fragment(null).build().toString();
                journal.identity(found);
                renderRouterHeader();
                if (!setupActive() && setupMode.isEmpty())
                    progress.show(SetupProgress.Stage.PANEL, "Панель отвечает. Выбери настройку роутера.");
                setResult(RESULT_OK, new Intent().putExtra("routerName", found.name())
                        .putExtra("routerManufacturer", found.manufacturer())
                        .putExtra("gateway", gateway).putExtra("network", network.getNetworkHandle()));
                if (found.manufacturer().equals("Tenda")
                        || (!found.model().isEmpty() && !found.firmware().isEmpty())) return;
            }
            // Some firmware fills the panel after the main document finishes loading.
            if (attempt < 2) browser.postDelayed(() -> detectRouter(url, page, attempt + 1), 650);
            else if (identity == null && !setupActive() && setupMode.isEmpty())
                progress.show(SetupProgress.Stage.PANEL, "Панель открыта. Выбери мастер для своего роутера.");
        });
    }

    @SuppressWarnings("deprecation")
    private Network findWifi() {
        if (gateway == null || gateway.isEmpty()) return null;
        for (Network candidate : connectivity.getAllNetworks()) {
            NetworkCapabilities caps = connectivity.getNetworkCapabilities(candidate);
            if (candidate.getNetworkHandle() == getIntent().getLongExtra("network", 0)
                    && caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    && gateway.equals(RouterLink.from(connectivity.getLinkProperties(candidate)).gateway())) {
                return candidate;
            }
        }
        return null;
    }

    private boolean allowed(Uri url) {
        return ("http".equals(url.getScheme()) || "https".equals(url.getScheme()))
                && gateway.equals(url.getHost()) && url.getUserInfo() == null;
    }

    private android.widget.Button addAction(LinearLayout row, String label, Runnable action) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        if (row.getChildCount() != 0) params.setMarginStart(Ui.dp(this, 5));
        android.widget.Button button = Ui.button(this, label, false, action);
        row.addView(button, params);
        return button;
    }

    private boolean xiaomiRunning;
    private boolean xiaomiPrepared;
    private boolean xiaomiWaiting;
    private boolean xiaomiVerifyWan;
    private String xiaomiSsid;
    private int xiaomiReconnectAttempts;
    private int xiaomiAttempts;
    private int xiaomiSession;
    private String lastXiaomiView = "", lastXiaomiAction = "";
    private int sameXiaomiView, xiaomiNavigationRetries;
    private XiaomiRecovery.Wifi lastReconnectWifi;
    private String xiaomiOrigin;
    private String xiaomiPassword;

    private interface SetupStart {
        void run(String password, SetupProfiles.Profile chosen);
    }

    private boolean setupActive() { return xiaomiRunning || tendaPassword != null || savingWifi; }

    private String browserOrigin() {
        String url = browser.getUrl();
        if (url == null) return "";
        Uri uri = Uri.parse(url);
        return allowed(uri) ? uri.getScheme() + "://" + uri.getEncodedAuthority() : "";
    }

    private void credentials(String title, String manufacturer, SetupProfiles.Profile resumeProfile,
                             SetupStart start) {
        android.widget.EditText password = new android.widget.EditText(this);
        password.setSingleLine(true);
        password.setHint("Пароль Wi-Fi и администратора");
        password.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        password.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        password.setSaveEnabled(false);
        LinearLayout content = Ui.column(this);
        Ui.pad(content, 20, 8);
        java.util.List<SetupProfiles.Profile> options = new java.util.ArrayList<>();
        options.add(SetupProfiles.DEFAULT);
        for (SetupProfiles.Profile option : SetupProfiles.read(this)) {
            if (!option.id().startsWith("legacy-") || option.id().equals("legacy-" + manufacturer))
                options.add(option);
        }
        android.widget.Spinner profiles = new android.widget.Spinner(this);
        java.util.List<String> names = new java.util.ArrayList<>();
        for (SetupProfiles.Profile option : options) names.add(option.title());
        android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, names);
        profiles.setAdapter(adapter);
        profiles.setContentDescription("Профиль установки");
        if (resumeProfile == null && options.size() > 1) Ui.add(content, profiles, 0);
        if (resumeProfile != null) Ui.add(content, Ui.text(this, resumeProfile.title(), 14, Ui.MUTED, false), 0);
        Ui.add(content, password, 8);
        String saved = SetupProfiles.lastPassword(this, manufacturer);
        String previous = !saved.isEmpty() ? saved : manufacturer.equals("Xiaomi")
                ? getPreferences(MODE_PRIVATE).getString("xiaomi_password", "")
                : getSharedPreferences("tenda_setup", MODE_PRIVATE).getString("last_password", "");
        if (SetupProfiles.validPassword(previous)) Ui.add(content, Ui.button(this, "Использовать прошлый пароль", false, () -> {
            password.setText(previous);
            password.setSelection(password.length());
        }), 8);
        if (resumeProfile == null && options.size() > 1 || resumeProfile != null && resumeProfile.hasPassword())
            Ui.add(content, Ui.button(this, "Вставить пароль профиля", false, () -> {
                String secret = SetupProfiles.password(resumeProfile == null
                        ? options.get(profiles.getSelectedItemPosition()) : resumeProfile);
                if (secret.isEmpty()) password.setError("В профиле нет доступного пароля");
                else password.setText(secret);
            }), 8);
        if (resumeProfile == null) Ui.add(content, Ui.button(this, "Сгенерировать пароль", false, () -> {
            java.security.SecureRandom random = new java.security.SecureRandom();
            String alphabet = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
            StringBuilder generated = new StringBuilder(14);
            for (int i = 0; i < 14; i++) generated.append(alphabet.charAt(random.nextInt(alphabet.length())));
            password.setText(generated);
        }), 8);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(content);
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                .setTitle(title)
                .setView(scroll).setNegativeButton("Отмена", null)
                .setPositiveButton(resumeProfile == null ? "Начать" : "Продолжить", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(-1).setOnClickListener(view -> {
            String value = password.getText().toString();
            if (!SetupProfiles.validPassword(value)) {
                password.setError("Введи 8–63 печатных символа ASCII");
                return;
            }
            password.getText().clear();
            dialog.dismiss();
            start.run(value, resumeProfile == null ? options.get(profiles.getSelectedItemPosition()) : resumeProfile);
        }));
        dialog.show();
    }

    private void rememberPassword(String manufacturer, String value) {
        try {
            SetupProfiles.rememberLastPassword(this, manufacturer, value);
        } catch (java.security.GeneralSecurityException | java.io.IOException | org.json.JSONException error) {
            Toast.makeText(this, "Не удалось запомнить прошлый пароль", Toast.LENGTH_SHORT).show();
        }
    }

    private void beginSetup(String mode, SetupProfiles.Profile chosen) {
        beginSetup(mode, chosen, 0);
    }

    private void beginSetup(String mode, SetupProfiles.Profile chosen, long existingAttempt) {
        profile = chosen;
        originalSsid = RouterLink.ssid(this, network);
        setupStarted = existingAttempt == 0 ? System.currentTimeMillis() : existingAttempt;
        setupMode = mode;
        lastResult = null;
        if (surveyRun != null) surveyRun.cancel();
        survey = null;
        surveyTarget = null;
        appliedSsid = qrPassword = null;
        qrButton.setVisibility(android.view.View.GONE);
        surveyButton.setVisibility(android.view.View.GONE);
        homeButton.setVisibility(android.view.View.GONE);
        verifyButton.setVisibility(android.view.View.GONE);
        wifiSaved = false;
        xiaomiPrimaryWifiPending = false;
        if (existingAttempt == 0) wifiPickerShown = false;
        xiaomiRetriedWan = false;
        tendaRetriedWan = false;
        journal.track(setupStarted, mode, identity, existingAttempt != 0, SetupProgress.Stage.PANEL.name());
        renderRouterHeader();
    }

    private void checkpoint() {
        String ssid = xiaomiRunning ? xiaomiSsid : tendaSsid;
        int step = xiaomiRunning ? xiaomiStep : tendaStep;
        SetupCheckpoint next = new SetupCheckpoint(setupMode, profile.id(), gateway, network.getNetworkHandle(),
                originalSsid, ssid == null ? "" : ssid, step, wifiSaved,
                xiaomiRunning ? xiaomiVerifyWan : tendaWanVerify, setupStarted);
        if (!next.equals(pending) && next.write(this)) pending = next;
    }

    private void pauseSetup(String action) {
        pauseSetup(action, "");
    }

    private void pauseSetup(String action, String error) {
        if (setupActive() && !setupMode.isEmpty()) checkpoint();
        xiaomiRunning = false;
        xiaomiPrepared = false;
        xiaomiWaiting = false;
        xiaomiPassword = null;
        xiaomiSession++;
        tendaPassword = null;
        tendaPostCheck = false;
        applyingTenda = false;
        ++tendaSession;
        tendaButton.setText("Tenda — настроить");
        if (headerCollapsed) setHeaderCollapsed(false);
        progress.show(progress.current(), action);
        journal.event("assistant", "setup-paused");
        journal.state(error.isEmpty() ? "paused" : "error", progress.current().name(), error, true);
        renderRouterHeader();
    }

    private void resumeSetup() {
        SetupCheckpoint saved = pending;
        String manufacturer = identity == null ? "" : identity.manufacturer();
        if (saved == null || setupActive() || !saved.mode().startsWith(manufacturer + "/")
                || !saved.gateway().equals(gateway)) return;
        String currentSsid = RouterLink.ssid(this, network);
        if (!saved.matches(gateway, network.getNetworkHandle(), currentSsid)) {
            if (currentSsid.isEmpty()) requestResumeWifi();
            return;
        }
        SetupProfiles.Profile chosen = SetupProfiles.find(this, saved.profileId());
        if (!saved.profileId().isEmpty() && chosen.id().isEmpty()) {
            progress.show(SetupProgress.Stage.PANEL, "Профиль удалён. Запусти настройку с актуальным профилем.");
            return;
        }
        credentials("Продолжение настройки " + manufacturer, manufacturer, chosen, (value, selected) -> {
            if (routerLost || !saved.matches(gateway, network.getNetworkHandle(), RouterLink.ssid(this, network))) return;
            rememberPassword(manufacturer, value);
            beginSetup(saved.mode(), selected, saved.startedAt());
            originalSsid = saved.originalSsid();
            wifiSaved = saved.wifiSaved();
            if (manufacturer.equals("Xiaomi")) {
                xiaomiStep = saved.step();
                xiaomiSsid = saved.targetSsid();
                startXiaomi(value, saved.verifyWan());
            } else {
                tendaSsid = saved.targetSsid();
                tendaPassword = value;
                tendaStep = saved.step();
                directApply = saved.mode().equals("Tenda/rx");
                tendaWanVerify = saved.verifyWan();
                tendaAttempt = 0;
                tendaButton.setText("Остановить помощник");
                int session = ++tendaSession;
                if (tendaWanVerify || tendaStep == 10 && !saved.mode().equals("Tenda/merge")
                        || tendaStep == 14 || tendaStep == 27) startTendaPostCheck(session);
                else recoverTendaStep(session, 0);
            }
        });
    }

    private void requestResumeWifi() {
        String location = android.Manifest.permission.ACCESS_FINE_LOCATION;
        if (checkSelfPermission(location) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            new android.app.AlertDialog.Builder(this).setTitle("Подтвердить сеть роутера")
                    .setMessage("Android требует точную геолокацию, чтобы мастер прочитал имя текущего Wi-Fi.")
                    .setNegativeButton("Отмена", null).setPositiveButton("Разрешить", (dialog, choice) ->
                            requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION, location},
                                    READ_RESUME_WIFI)).show();
        } else {
            android.location.LocationManager locations = getSystemService(android.location.LocationManager.class);
            if (Build.VERSION.SDK_INT >= 28 && !locations.isLocationEnabled())
                startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS));
            else progress.show(SetupProgress.Stage.RECONNECT, "Android пока не показывает имя сети. Переподключись к роутеру.");
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == READ_RESUME_WIFI) renderRouterHeader();
    }

    private void promptXiaomi(String platform) {
        journal.event("app", "xiaomi-button");
        if (xiaomiRunning) { pauseSetup("Настройка приостановлена. Нажми «Продолжить настройку»."); return; }
        if (setupActive() || routerLost || browserOrigin().isEmpty() || pageFailed) {
            if (pageFailed) progress.show(SetupProgress.Stage.PANEL, "Обнови страницу роутера.");
            return;
        }
        credentials("Xiaomi AX3000t (" + platform + ")", "Xiaomi", null, (value, chosen) -> {
            if (setupActive() || routerLost || browserOrigin().isEmpty()) return;
            rememberPassword("Xiaomi", value);
            beginSetup("Xiaomi/" + platform, chosen);
            xiaomiStep = 0;
            xiaomiSsid = originalSsid;
            startXiaomi(value, false);
        });
    }

    private void startXiaomi(String password, boolean verifyWan) {
        xiaomiOrigin = browserOrigin();
        if (xiaomiOrigin.isEmpty()) return;
        xiaomiPassword = password;
        xiaomiSession++;
        xiaomiRunning = true;
        xiaomiPrepared = false;
        xiaomiWaiting = false;
        xiaomiVerifyWan = verifyWan;
        xiaomiAttempts = 0;
        xiaomiNavigationRetries = 0;
        sameXiaomiView = 0;
        lastXiaomiView = lastXiaomiAction = "";
        checkpoint();
        // Restore the original labels before the wizard searches for its controls.
        renderRouterHeader();
        runXiaomi();
    }

    private void runXiaomi() {
        if (!xiaomiRunning || isFinishing() || isDestroyed() || routerLost
                || (xiaomiWaiting && xiaomiVerifyWan)) return;
        if (++xiaomiAttempts > 90) {
            journal.event("xiaomi", "step-timeout");
            String prompt = xiaomiStep >= 3 ? "Открой настройки WAN Xiaomi и нажми «Продолжить настройку»."
                    : "Открой приветствие Xiaomi или страницу входа.";
            captureXiaomiStall(() -> pauseSetup(prompt, "step-timeout"));
            return;
        }
        applyingTenda = xiaomiPrepared;
        int session = xiaomiSession;
        String action = xiaomiPrepared ? "apply" : xiaomiVerifyWan ? "verify"
                : xiaomiStep < 3 ? (profile.fixedWan() ? "auto" : "setup-only") : profile.fixedWan() ? "post" : "no-wan";
        String view = browser.getUrl();
        evaluateRouterScript(XiaomiSetup.script(xiaomiOrigin, xiaomiPassword, action, profile.prefix()), result -> {
            if (!xiaomiRunning || session != xiaomiSession || isFinishing() || isDestroyed()) return;
            journal.event("xiaomi", result != null && result.startsWith("\"ssid:") ? "wifi-form-ready" : String.valueOf(result));
            if (result != null && result.startsWith("\"ssid:")) {
                try {
                    String ssid = ((String) new JSONTokener(result).nextValue()).substring(5);
                    boolean alreadySaved = wifiSaved && ssid.equals(xiaomiSsid);
                    xiaomiSsid = ssid;
                    xiaomiPrepared = true;
                    if (!alreadySaved && offerWifiSave(ssid, xiaomiPassword)) return;
                } catch (org.json.JSONException error) {
                    pauseSetup("Открой страницу настроек Wi-Fi Xiaomi.");
                    return;
                }
            }
            if ("\"offline\"".equals(result) || "\"dhcp\"".equals(result) || "\"wifi-validating\"".equals(result))
                progress.show(SetupProgress.Stage.WIFI, "Заполняем настройки Wi-Fi с режимом DHCP.");
            if ("\"applied\"".equals(result)) {
                if (xiaomiPrepared) appliedSsid = xiaomiSsid;
                xiaomiStep = 3;
                xiaomiPrimaryWifiPending = true;
                checkpoint();
                waitForXiaomiWifi();
                progress.show(SetupProgress.Stage.RECONNECT, reconnectMessage());
                updateWifiPicker();
                return;
            }
            if ("\"wan-ready\"".equals(result)) {
                xiaomiVerifyWan = true;
                xiaomiStep = 4;
                checkpoint();
                progress.show(SetupProgress.Stage.WAN, "Закрепляем порт 1. Роутер может перезапуститься.");
                Network savingNetwork = network;
                evaluateRouterScript(XiaomiSetup.script(xiaomiOrigin, xiaomiPassword, "save"), saved -> {
                    if (!xiaomiRunning || session != xiaomiSession || isFinishing() || isDestroyed()) return;
                    journal.event("xiaomi", String.valueOf(saved));
                    if ("\"wan-not-saved\"".equals(saved)) {
                        xiaomiVerifyWan = false;
                        xiaomiStep = 3;
                        checkpoint();
                        scheduleXiaomi(this::runXiaomi, 1500);
                        return;
                    }
                    xiaomiAttempts = 0;
                    scheduleXiaomi(() -> {
                        if (savingNetwork.equals(network)) runXiaomi();
                    }, 12000);
                });
                return;
            }
            if ("\"wan-confirmed\"".equals(result)) {
                completeSetup("WAN: закреплён порт 1.");
                return;
            }
            if ("\"panel-confirmed\"".equals(result)) { completeSetup("WAN: профиль оставляет текущие настройки."); return; }
            if (xiaomiVerifyWan && !xiaomiRetriedWan && xiaomiAttempts >= 10 && "\"wan-mismatch\"".equals(result)) {
                xiaomiRetriedWan = true;
                xiaomiVerifyWan = false;
                xiaomiStep = 3;
                checkpoint();
            }
            if ("\"wan-mode-menu\"".equals(result) || "\"wan-direct\"".equals(result) || "\"internet\"".equals(result))
                progress.show(SetupProgress.Stage.WAN, "Открываем настройки WAN.");
            String signal = result == null ? "unknown" : result.replace("\"", "");
            if (xiaomiStep >= 3 && XiaomiRecovery.navigation(signal) && view != null && view.equals(browser.getUrl())) {
                if (view.equals(lastXiaomiView) && signal.equals(lastXiaomiAction)) sameXiaomiView++;
                else sameXiaomiView = 1;
                lastXiaomiView = view;
                lastXiaomiAction = signal;
                if (sameXiaomiView == 5) {
                    captureXiaomiStall(() -> {
                        if (xiaomiNavigationRetries++ < 2) {
                            journal.event("xiaomi", "navigation-retry");
                            browser.reload();
                        }
                        scheduleXiaomi(this::runXiaomi, 1500);
                    });
                    return;
                }
            } else sameXiaomiView = 0;
            if (xiaomiVerifyWan && xiaomiAttempts % 5 == 0
                    && (result == null || "\"unknown\"".equals(result)
                    || "\"wan-restarting\"".equals(result) || "\"wan-mismatch\"".equals(result))) {
                browser.reload();
            }
            scheduleXiaomi(this::runXiaomi, 1500);
        });
    }

    private void captureXiaomiStall(Runnable continuation) {
        int session = xiaomiSession;
        if (routerLost || browserOrigin().isEmpty() || pageFailed) { continuation.run(); return; }
        boolean[] captured = {false};
        Runnable fallback = () -> {
            if (captured[0]) return;
            captured[0] = true;
            if (xiaomiRunning && session == xiaomiSession && !isFinishing() && !isDestroyed()) continuation.run();
        };
        browser.postDelayed(fallback, 2000);
        browser.evaluateJavascript(CAPTURE, result -> {
            if (captured[0] || !xiaomiRunning || session != xiaomiSession || isFinishing() || isDestroyed()) return;
            journal.snapshot(result);
            fallback.run();
        });
    }

    private void scheduleXiaomi(Runnable step, long delay) {
        int session = xiaomiSession;
        browser.postDelayed(() -> { if (session == xiaomiSession && xiaomiRunning) step.run(); }, delay);
    }

    private void waitForXiaomiWifi() {
        if (xiaomiWaiting) return;
        xiaomiWaiting = true;
        xiaomiReconnectAttempts = 0;
        reconnectStarted = android.os.SystemClock.elapsedRealtime();
        lastReconnectWifi = null;
        progress.show(SetupProgress.Stage.RECONNECT, reconnectMessage());
        updateWifiPicker();
        scheduleXiaomi(this::resumeXiaomiAfterReconnect, 2000);
    }

    private void resumeXiaomiAfterReconnect() {
        if (!xiaomiWaiting || !xiaomiRunning || isFinishing() || isDestroyed()) return;
        if (++xiaomiReconnectAttempts > 180) {
            journal.event("xiaomi", "reconnect-timeout");
            pauseSetup("Подключись к настроенному Wi-Fi и открой шлюз, чтобы продолжить.", "reconnect-timeout");
            return;
        }
        Network candidate = RouterLink.activeWifi(this);
        if (candidate != null) {
            String ssid = RouterLink.ssid(this, candidate);
            String currentGateway = RouterLink.from(connectivity.getLinkProperties(candidate)).gateway();
            boolean same = candidate.equals(network);
            XiaomiRecovery.Wifi wifi = XiaomiRecovery.classify(gateway, xiaomiSsid, currentGateway, ssid, same);
            if (wifi != lastReconnectWifi && wifi != XiaomiRecovery.Wifi.TARGET) {
                journal.event("network", wifi == XiaomiRecovery.Wifi.OTHER ? "wifi-other-network" : "wifi-unidentified");
                progress.show(SetupProgress.Stage.RECONNECT, reconnectMessage());
            }
            lastReconnectWifi = wifi;
            if (wifi == XiaomiRecovery.Wifi.TARGET && (!same || routerLost || xiaomiReconnectAttempts >= 5)
                    && connectivity.bindProcessToNetwork(candidate)) {
                journal.event("network", "wifi-target-rebound");
                network = candidate;
                routerLost = false;
                applyingTenda = false;
                xiaomiWaiting = false;
                xiaomiPrimaryWifiPending = false;
                updateWifiPicker();
                xiaomiPrepared = false;
                xiaomiAttempts = 0;
                progress.show(xiaomiStep >= 3 ? SetupProgress.Stage.WAN : SetupProgress.Stage.PANEL,
                        "Wi-Fi Xiaomi подключён. Открываем панель роутера.");
                browser.stopLoading();
                browser.loadUrl(xiaomiOrigin + "/");
                checkpoint();
                scheduleXiaomi(this::runXiaomi, 1500);
                return;
            }
            if (wifi != XiaomiRecovery.Wifi.TARGET) maybeOpenWifiPicker();
        } else maybeOpenWifiPicker();
        scheduleXiaomi(this::resumeXiaomiAfterReconnect, 2000);
    }

    private void promptTenda() {
        journal.event("app", "tenda-button");
        if (xiaomiRunning) return;
        if (tendaPassword != null) {
            finishTenda("Помощник остановлен.");
            return;
        }
        String url = browser.getUrl();
        if (url == null || !allowed(Uri.parse(url))) return;
        Uri uri = Uri.parse(url);
        String origin = uri.getScheme() + "://" + uri.getEncodedAuthority();
        evaluateRouterScript(TendaSetup.script("", origin, -1), result -> {
            if (isFinishing() || isDestroyed() || !url.equals(browser.getUrl()) || tendaPassword != null) return;
            if ("\"login\"".equals(result) || "\"settings\"".equals(result)) {
                boolean signedIn = "\"settings\"".equals(result);
                new android.app.AlertDialog.Builder(this).setTitle("Модель настроенного Tenda")
                        .setItems(new String[]{"RX2 Pro / TX2L Pro — объединить диапазоны",
                                "AX12 Pro — выключить автосогласование WAN/LAN"}, (dialog, choice) -> {
                            if (choice == 0) promptTenda(true, false, signedIn, false);
                            else promptTenda(false, false, signedIn, true, true);
                        }).show();
            } else if ("\"ax-wizard\"".equals(result)) {
                promptTenda(false, false, false, true);
            } else if ("\"rx\"".equals(result) || "\"tx\"".equals(result)) {
                promptTenda(false, "\"rx\"".equals(result), false, false);
            } else if ("\"welcome\"".equals(result)) {
                new android.app.AlertDialog.Builder(this).setTitle("Заводской мастер Tenda")
                        .setItems(new String[]{"RX2 Pro", "TX2L Pro"}, (dialog, choice) ->
                                promptTenda(false, choice == 0, false, false)).show();
            } else {
                Toast.makeText(this, "Открой приветствие или страницу входа Tenda", Toast.LENGTH_LONG).show();
            }
        });
    }

    private void promptTenda(boolean merge, boolean rx, boolean signedIn, boolean ax) {
        promptTenda(merge, rx, signedIn, ax, false);
    }

    private void promptTenda(boolean merge, boolean rx, boolean signedIn, boolean ax, boolean wan) {
        if (tendaPassword != null) {
            finishTenda("Помощник остановлен.");
            return;
        }
        String title = ax ? "Настройка Tenda AX12 Pro" : merge ? "Объединение диапазонов Tenda"
                : rx ? "Настройка Tenda RX2 Pro" : "Настройка Tenda TX2L Pro";
        credentials(title, "Tenda", null, (value, chosen) -> {
            if (setupActive() || routerLost || browserOrigin().isEmpty()) return;
            rememberPassword("Tenda", value);
            beginSetup("Tenda/" + (wan ? "wan" : ax ? "ax" : merge ? "merge" : rx ? "rx" : "tx"), chosen);
            tendaPassword = value;
            tendaAttempt = 0;
            tendaStep = wan ? (signedIn ? 31 : 30) : ax ? 20 : merge ? (signedIn ? 11 : 10) : 0;
            directApply = rx;
            axNextClicked = false;
            tendaSsid = null;
            tendaPostCheck = false;
            tendaWanVerify = false;
            tendaButton.setText("Остановить помощник");
            checkpoint();
            renderRouterHeader();
            runTenda(++tendaSession);
        });
    }

    private void runTenda(int session) {
        if (session != tendaSession || isFinishing() || isDestroyed() || tendaPassword == null) return;
        if (tendaStep == 32 && tendaAttempt >= 8 && boundWifi()) {
            openWan(session);
            return;
        }
        if (tendaAttempt++ >= 30 || !boundWifi()) {
            journal.event("tenda", "timeout-or-network-lost");
            pauseSetup(tendaStep >= 30 ? "Открой настройки «Автосогласование WAN/LAN»."
                    : "Проверь текущий экран мастера Tenda и нажми «Продолжить настройку».", "step-timeout");
            return;
        }
        String url = browser.getUrl();
        if (url == null || !allowed(Uri.parse(url))) {
            browser.postDelayed(() -> runTenda(session), 500);
            return;
        }
        Uri uri = Uri.parse(url);
        String origin = uri.getScheme() + "://" + uri.getEncodedAuthority();
        applyingTenda = tendaStep == 25 || tendaStep == 26 || tendaStep == 9 || (directApply && tendaStep == 7);
        if (tendaStep >= 30) progress.show(SetupProgress.Stage.WAN, "Проверяем автосогласование WAN/LAN.");
        else progress.show(SetupProgress.Stage.WIFI, "Выполняем настройки Tenda.");
        int step = axNextClicked && tendaStep == 31 ? 33 : tendaStep;
        evaluateRouterScript(TendaSetup.script(tendaPassword, origin, step, profile.prefix()), result -> {
            if (session != tendaSession || isFinishing() || isDestroyed()) return;
            applyingTenda = false;
            journal.event("tenda", "step-" + tendaStep + ": " + (result != null && result.startsWith("\"ssid:") ? "wifi-form-ready" : String.valueOf(result)));
            if ("\"next-clicked\"".equals(result)) {
                axNextClicked = true;
                tendaAttempt = 0;
            }
            if ("\"open-wan\"".equals(result)) {
                openWan(session);
                return;
            }
            if ("\"wan-off\"".equals(result)) {
                completeSetup("WAN/LAN: автосогласование выключено.");
                return;
            }
            if ("\"wan-still-on\"".equals(result) && tendaStep == 35 && !tendaRetriedWan && tendaAttempt >= 8) {
                tendaRetriedWan = true;
                tendaWanVerify = false;
                tendaStep = 34;
                tendaAttempt = 0;
                checkpoint();
            }
            if ("\"ready-to-save\"".equals(result) && tendaStep == 8) {
                tendaStep = 9;
                tendaAttempt = 0;
                checkpoint();
            }
            if ("\"ax-review\"".equals(result)) {
                finishTenda("Пароль заполнен. Включи использование пароля Wi-Fi для учётной записи и нажми «Далее».");
                return;
            }
            if ("\"manual-save\"".equals(result)) {
                finishTenda("Диапазоны объединены в форме. Нажми «Сохранить» на странице роутера.");
                return;
            }
            if ((tendaStep == 6 || tendaStep == 23) && result != null && result.startsWith("\"ssid:")) {
                try {
                    String ssid = ((String) new JSONTokener(result).nextValue()).substring(5);
                    tendaStep++;
                    tendaAttempt = 0;
                    tendaSsid = ssid;
                    appliedSsid = ssid;
                    checkpoint();
                } catch (org.json.JSONException ignored) {
                    finishTenda("Не удалось прочитать имя Wi-Fi.");
                    return;
                }
            }
            if ("\"wan\"".equals(result) || "\"password\"".equals(result)) {
                finishTenda("\"wan\"".equals(result) ? "Мастер выбрал PPPoE или статический IP. Проверь тип WAN вручную."
                        : "Поле пароля уже заполнено или значение изменилось. Проверь Wi-Fi вручную.");
                return;
            }
            if ("\"advance\"".equals(result)) {
                tendaAttempt = 0;
                if (directApply && tendaStep == 7) tendaStep = 9;
                ++tendaStep;
                if (tendaStep == 35) {
                    tendaWanVerify = true;
                    checkpoint();
                    startTendaPostCheck(session);
                    return;
                }
                checkpoint();
                if (tendaStep == 26 && !routerLost) {
                    evaluateRouterScript(TendaSetup.script(tendaPassword, origin, 26), ignored ->
                            completeAx(session));
                    browser.postDelayed(() -> completeAx(session), 1500);
                    return;
                }
                if ((tendaStep == 10 || tendaStep == 26) && tendaSsid != null
                        && !wifiSaved && offerWifiSave(tendaSsid, tendaPassword)) return;
                if (tendaStep == 10 || tendaStep == 14 || tendaStep == 26) {
                    startTendaPostCheck(session);
                    return;
                }
            }
            if (routerLost) startTendaPostCheck(session);
            else browser.postDelayed(() -> runTenda(session), 500);
        });
    }

    private void openWan(int session) {
        tendaStep = tendaWanVerify ? 35 : 34;
        tendaAttempt = 0;
        checkpoint();
        browser.loadUrl(browserOrigin() + "/index.html#/advance/network/auto-detect");
        browser.postDelayed(() -> runTenda(session), 700);
    }

    private void completeAx(int session) {
        if (session != tendaSession || tendaStep != 26 || isFinishing() || isDestroyed()) return;
        tendaStep = 27;
        checkpoint();
        if (tendaSsid != null && !wifiSaved && offerWifiSave(tendaSsid, tendaPassword)) return;
        startTendaPostCheck(session);
    }

    private boolean boundWifi() {
        return !routerLost && RouterLink.isWifi(connectivity.getNetworkCapabilities(network))
                && gateway.equals(RouterLink.from(connectivity.getLinkProperties(network)).gateway());
    }

    private void recoverTendaStep(int session, int attempt) {
        if (session != tendaSession || isFinishing() || isDestroyed()) return;
        if (attempt >= 8) { finishTenda("Открой мастер настройки или страницу входа Tenda."); return; }
        evaluateRouterScript(TendaSetup.script("", browserOrigin(), -2), result -> {
            if (session != tendaSession || isFinishing() || isDestroyed()) return;
            boolean ax = setupMode.equals("Tenda/ax");
            boolean merge = setupMode.equals("Tenda/merge");
            boolean wan = setupMode.equals("Tenda/wan") || tendaStep >= 30;
            if ("\"login\"".equals(result) || "\"settings\"".equals(result)) {
                if (!merge && !wan) { startTendaPostCheck(session); return; }
                tendaStep = "\"login\"".equals(result) ? (wan ? 30 : 10) : (wan ? 31 : 11);
            } else if ("\"continue\"".equals(result)) tendaStep = ax ? 21 : 1;
            else if ("\"complete\"".equals(result)) tendaStep = ax ? 26 : 9;
            else if (result != null && result.matches("\"step:[0-9]+\"")) {
                int found = Integer.parseInt(result.substring(6, result.length() - 1));
                if (merge || wan || ax != (found >= 20)) {
                    finishTenda("На странице открыт другой режим. Выбери подходящий мастер."); return;
                }
                tendaStep = found;
            } else if (merge && "\"band-merged\"".equals(result)) {
                startTendaPostCheck(session);
                return;
            } else if (merge && "\"band-separate\"".equals(result)) tendaStep = 12;
            else { browser.postDelayed(() -> recoverTendaStep(session, attempt + 1), 750); return; }
            checkpoint();
            runTenda(session);
        });
    }

    private void startTendaPostCheck(int session) {
        if (session != tendaSession || tendaPostCheck) return;
        tendaPostCheck = true;
        tendaReconnectAttempts = 0;
        reconnectStarted = android.os.SystemClock.elapsedRealtime();
        progress.show(SetupProgress.Stage.RECONNECT, tendaWanVerify ? "Ждём ответа панели после настройки WAN."
                : reconnectMessage());
        updateWifiPicker();
        browser.postDelayed(() -> verifyTenda(session, true), 3500);
    }

    private void verifyTenda(int session, boolean reload) {
        if (session != tendaSession || isFinishing() || isDestroyed()) return;
        if (++tendaReconnectAttempts > 70) {
            pauseSetup("Подключись к настроенному Wi-Fi и продолжи проверку.", "reconnect-timeout");
            return;
        }
        if (!boundWifi() || !ssidMatches(network)) {
            Network candidate = RouterLink.activeWifi(this);
            if (candidate == null || !gateway.equals(RouterLink.from(connectivity.getLinkProperties(candidate)).gateway())
                    || !ssidMatches(candidate) || !connectivity.bindProcessToNetwork(candidate)) {
                browser.postDelayed(() -> verifyTenda(session, true), 2000);
                maybeOpenWifiPicker();
                return;
            }
            network = candidate;
            routerLost = false;
            checkpoint();
            reload = true;
        }
        maybeOpenWifiPicker();
        if (reload || browserOrigin().isEmpty()) {
            browser.loadUrl("http://" + gateway + "/");
            browser.postDelayed(() -> verifyTenda(session, false), 2000);
            return;
        }
        boolean checkBands = setupMode.equals("Tenda/merge");
        boolean checkWan = tendaWanVerify || (setupMode.equals("Tenda/ax") && profile.fixedWan());
        evaluateRouterScript(TendaSetup.script("", browserOrigin(), -2), result -> {
            if (session != tendaSession || isDestroyed() || isFinishing()) return;
            if (checkWan && ("\"login\"".equals(result) || "\"settings\"".equals(result))) {
                tendaPostCheck = false;
                updateWifiPicker();
                tendaStep = "\"login\"".equals(result) ? 30 : 31;
                tendaAttempt = 0;
                checkpoint();
                runTenda(session);
            } else if (checkBands && ("\"login\"".equals(result) || "\"settings\"".equals(result))) {
                int step = "\"login\"".equals(result) ? 10 : 11;
                evaluateRouterScript(TendaSetup.script(tendaPassword, browserOrigin(), step), ignored ->
                        browser.postDelayed(() -> verifyTenda(session, false), 900));
            } else if (checkBands && "\"band-merged\"".equals(result)) {
                completeSetup("Wi-Fi: объединение диапазонов подтверждено.\nWAN: вне выбранного сценария.");
            } else if (!checkWan && !checkBands && ("\"login\"".equals(result) || "\"settings\"".equals(result))) {
                completeSetup("WAN: вне выбранного сценария.");
            } else browser.postDelayed(() -> verifyTenda(session, tendaReconnectAttempts % 5 == 0), 1500);
        });
    }

    private boolean ssidMatches(Network candidate) {
        String expected = tendaSsid != null && !tendaSsid.isEmpty() ? tendaSsid : originalSsid;
        String current = RouterLink.ssid(this, candidate);
        return current.isEmpty() || expected.isEmpty() || expected.equals(current);
    }

    private String reconnectSsid() {
        if (xiaomiRunning && xiaomiWaiting && xiaomiPrimaryWifiPending && !xiaomiVerifyWan)
            return xiaomiSsid;
        if (tendaPassword != null && tendaPostCheck && !tendaWanVerify && tendaSsid != null
                && (tendaStep == 10 && !setupMode.equals("Tenda/merge")
                    || setupMode.equals("Tenda/ax") && (tendaStep == 26 || tendaStep == 27)))
            return tendaSsid;
        return "";
    }

    private String reconnectMessage() {
        String ssid = reconnectSsid();
        if (ssid.isEmpty()) return "Ждём ответа роутера по Wi-Fi.";
        return wifiSaved ? "Ждём сеть «" + ssid + "». При необходимости выбери её в списке Wi-Fi."
                : "Подключись к сети «" + ssid + "».";
    }

    private void updateWifiPicker() {
        if (wifiPickerButton == null) return;
        boolean available = !reconnectSsid().isEmpty();
        if (available && headerCollapsed && wifiPickerButton.getVisibility() != android.view.View.VISIBLE)
            setHeaderCollapsed(false);
        wifiPickerButton.setVisibility(available ? android.view.View.VISIBLE : android.view.View.GONE);
        wifiPickerButton.setEnabled(!wifiPickerOpen);
    }

    private void maybeOpenWifiPicker() {
        if (!resumed || !hasWindowFocus() || wifiPickerOpen || savingWifi) return;
        String ssid = reconnectSsid();
        if (ssid.isEmpty()) return;
        Network candidate = RouterLink.activeWifi(this);
        boolean connected = candidate != null && XiaomiRecovery.classify(gateway, ssid,
                RouterLink.from(connectivity.getLinkProperties(candidate)).gateway(), RouterLink.ssid(this, candidate),
                !routerLost && candidate.equals(network)) == XiaomiRecovery.Wifi.TARGET;
        if (WifiPicker.shouldOpen(wifiSaved, ssid, android.os.SystemClock.elapsedRealtime() - reconnectStarted,
                connected, wifiPickerShown)) openWifiPicker(true);
    }

    private void openWifiPicker(boolean automatic) {
        if (wifiPickerOpen || savingWifi || reconnectSsid().isEmpty() || isFinishing() || isDestroyed()) return;
        wifiPickerShown = true;
        wifiPickerOpen = WifiPicker.open(this, PICK_WIFI);
        updateWifiPicker();
        journal.event("android", wifiPickerOpen ? (automatic ? "wifi-picker-auto" : "wifi-picker-manual")
                : "wifi-picker-unavailable");
        if (!wifiPickerOpen) progress.show(SetupProgress.Stage.RECONNECT,
                "Открой настройки Wi-Fi в Android и выбери сеть «" + reconnectSsid() + "».");
    }

    private boolean offerWifiSave(String ssid, String password) {
        if (Build.VERSION.SDK_INT < 30 || ssid.isEmpty()) return false;
        try {
            android.net.wifi.WifiNetworkSuggestion suggestion =
                    new android.net.wifi.WifiNetworkSuggestion.Builder().setSsid(ssid)
                            .setWpa2Passphrase(password).build();
            java.util.ArrayList<android.net.wifi.WifiNetworkSuggestion> networks = new java.util.ArrayList<>();
            networks.add(suggestion);
            savingWifi = true;
            if (xiaomiRunning) xiaomiStep = 1;
            renderRouterHeader();
            checkpoint();
            progress.show(SetupProgress.Stage.ANDROID, "Подтверди сохранение Wi-Fi в окне Android.");
            startActivityForResult(new Intent(android.provider.Settings.ACTION_WIFI_ADD_NETWORKS)
                    .putParcelableArrayListExtra(android.provider.Settings.EXTRA_WIFI_NETWORK_LIST, networks), SAVE_WIFI);
            return true;
        } catch (android.content.ActivityNotFoundException | IllegalArgumentException ignored) {
            savingWifi = false;
            renderRouterHeader();
            return false;
        }
    }

    private void finishTenda(String message) {
        pauseSetup(message);
    }

    private void completeSetup(String wan) {
        String expected = xiaomiRunning ? xiaomiSsid : tendaSsid;
        String actual = RouterLink.ssid(this, network);
        boolean named = expected != null && !expected.isEmpty();
        if (!boundWifi() || (named && !actual.isEmpty() && !expected.equals(actual))) {
            pauseSetup("Подключись к настроенной сети Wi-Fi и продолжи проверку.");
            return;
        }
        boolean joined = named && expected.equals(actual);
        if (named && expected.equals(appliedSsid)
                && !setupMode.equals("Tenda/merge") && !setupMode.equals("Tenda/wan")) {
            qrPassword = xiaomiRunning ? xiaomiPassword : tendaPassword;
            qrButton.setVisibility(android.view.View.VISIBLE);
        }
        surveyTarget = SurveyRun.Target.read(this, network);
        survey = new Survey(setupStarted, SetupHistory.routerLabel(setupMode, identity == null ? "" : identity.model()),
                wan, wifiSaved, joined, java.util.Collections.emptyList());
        String wifi = "Wi-Fi: " + (wifiSaved ? "сеть сохранена в Android" : "сохранение в Android не подтверждено")
                + (joined ? ", имя совпало." : ", имя не подтверждено.");
        long elapsed = Math.max(0, (System.currentTimeMillis() - setupStarted) / 1000);
        lastResult = "Панель роутера отвечает.\n" + wifi + "\n" + wan
                + "\nВремя настройки: " + elapsed / 60 + " мин " + elapsed % 60 + " с.";
        journal.event("assistant", "setup-verified");
        journal.state("success", SetupProgress.Stage.DONE.name(), "", true);
        SetupCheckpoint.clear(this);
        pending = null;
        xiaomiRunning = false;
        xiaomiWaiting = false;
        xiaomiPrepared = false;
        xiaomiPassword = null;
        tendaPassword = null;
        applyingTenda = false;
        tendaPostCheck = false;
        tendaSession++;
        tendaButton.setText("Tenda — настроить");
        renderRouterHeader();
        checkResultInternet();
    }

    private void showResult(SetupProgress.Stage stage, String message) {
        if (headerCollapsed && homeButton.getVisibility() != android.view.View.VISIBLE) setHeaderCollapsed(false);
        progress.show(stage, message);
        homeButton.setVisibility(android.view.View.VISIBLE);
        headerScroll.post(() -> headerScroll.scrollTo(0, 0));
    }

    private void checkResultInternet() {
        if (lastResult == null || survey == null) return;
        verifyButton.setVisibility(android.view.View.VISIBLE);
        verifyButton.setEnabled(false);
        surveyButton.setEnabled(false);
        showResult(SetupProgress.Stage.VERIFY, lastResult + "\nПроверяем сигнал и доступ к сайтам…");
        surveyRun = new SurveyRun(this, surveyTarget, new SurveyRun.Listener() {
            @Override public void reading(int number, WifiLink link) {
                progress.show(SetupProgress.Stage.VERIFY, lastResult + "\nПриёмка Wi-Fi  ·  " + number + " из 5");
            }

            @Override public void finished(Survey.Sample sample) {
                verifyButton.setEnabled(true);
                if (sample == null || !boundWifi()) {
                    showResult(SetupProgress.Stage.DONE, lastResult + "\nWi-Fi сменился. Замер отменён.");
                    return;
                }
                survey = survey.with(Survey.Room.START, sample);
                try (SurveyStore store = new SurveyStore(RouterActivity.this)) {
                    store.save(survey);
                } catch (android.database.sqlite.SQLiteException | org.json.JSONException error) {
                    Toast.makeText(RouterActivity.this, "Не удалось сохранить приёмку", Toast.LENGTH_LONG).show();
                }
                surveyButton.setVisibility(android.view.View.VISIBLE);
                surveyButton.setEnabled(true);
                showResult(SetupProgress.Stage.DONE, lastResult + "\n" + sample.summary());
            }
        });
        surveyRun.start();
    }

    private void openSurvey() {
        if (survey == null) return;
        startActivityForResult(SurveyActivity.live(this, survey, surveyTarget), SURVEY);
    }

    private void evaluateRouterScript(String script, android.webkit.ValueCallback<String> callback) {
        String recorded = journal.script() + "(() => { window.__routerAssistantAction = true; try { return ("
                + script + "); } finally { window.__routerAssistantAction = false; } })()";
        browser.evaluateJavascript(journal.isCapturing() ? recorded : script, callback);
    }

    private void showSupport() {
        String journalAction = journal.isRecording() ? "Остановить и сохранить запись" : "Записать действия настройки";
        new android.app.AlertDialog.Builder(this).setTitle("Диагностика роутера")
                .setItems(new String[]{"История настроек", "Пакет диагностики", "Снимок шага", journalAction, "Сохранить журнал"},
                        (dialog, which) -> {
                            switch (which) {
                                case 0 -> startActivity(new Intent(this, SetupHistoryActivity.class));
                                case 1 -> exportSupport();
                                case 2 -> takeCapture();
                                case 3 -> {
                                    if (journal.isRecording()) { journal.stop(); exportJournal(); }
                                    else {
                                        journal.start();
                                        if (!browserOrigin().isEmpty()) browser.evaluateJavascript(journal.script(), null);
                                    }
                                }
                                case 4 -> exportJournal();
                            }
                        }).show();
    }

    private void exportJournal() {
        try {
            journalExport = journal.export();
            saveJournalDocument("router-actions");
        } catch (java.io.IOException | org.json.JSONException error) {
            Toast.makeText(this, "Журнал ещё не записан или недоступен", Toast.LENGTH_LONG).show();
        }
    }

    private void exportSupport() {
        if (routerLost || browserOrigin().isEmpty() || pageFailed) { packSupport(null); return; }
        browser.evaluateJavascript(CAPTURE, this::packSupport);
    }

    private void packSupport(String result) {
        if (isFinishing() || isDestroyed()) return;
        try {
            JSONObject support = new JSONObject().put("format", 1).put("setup", setupMode)
                    .put("manufacturer", identity == null ? "" : identity.manufacturer())
                    .put("step", xiaomiRunning || setupMode.startsWith("Xiaomi/") ? xiaomiStep : tendaStep);
            try { support.put("journal", new JSONObject(journal.export())); }
            catch (java.io.IOException ignored) { support.put("journal", new JSONObject()); }
            if (result != null && new JSONTokener(result).nextValue() instanceof String details)
                support.put("snapshot", RouterSupport.sanitize(new JSONObject(details)));
            journalExport = support.toString(2);
            saveJournalDocument("router-support");
        } catch (org.json.JSONException error) {
            Toast.makeText(this, "Не удалось собрать пакет диагностики", Toast.LENGTH_LONG).show();
        }
    }

    private void saveJournalDocument(String name) {
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, name + "-" +
                        LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".json"), SAVE_JOURNAL);
    }

    @Override protected void onPause() {
        resumed = false;
        if (journal != null && journal.isRecording()) {
            try { journal.export(); }
            catch (java.io.IOException | org.json.JSONException ignored) { }
        }
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
    }

    private void takeCapture() {
        String url = browser.getUrl();
        if (url == null || !allowed(Uri.parse(url))) return;
        browser.evaluateJavascript(CAPTURE, result -> {
            if (isFinishing() || routerLost || !url.equals(browser.getUrl())
                    || !network.equals(connectivity.getBoundNetworkForProcess())) return;
            try {
                Object json = new JSONTokener(result).nextValue();
                if (!(json instanceof String)) throw new org.json.JSONException("Empty capture");
                JSONObject content = new JSONObject((String) json);
                content.put("capturedAt", java.time.OffsetDateTime.now().toString());
                capture = RouterSupport.sanitize(content).toString(2);
                String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json")
                        .putExtra(Intent.EXTRA_TITLE, "router-step-" + stamp + ".json"), SAVE);
            } catch (org.json.JSONException error) {
                Toast.makeText(this, "Не удалось прочитать страницу", Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == SURVEY && survey != null) {
            Survey latest = SurveyStore.read(this, survey.id());
            if (latest != null) {
                survey = latest;
                showResult(SetupProgress.Stage.DONE, lastResult + "\n" + survey.find(Survey.Room.START).current().summary());
            }
            return;
        }
        if (request == PICK_WIFI) {
            wifiPickerOpen = false;
            updateWifiPicker();
            journal.event("android", "wifi-picker-closed");
            return;
        }
        if (request == SAVE_WIFI) {
            savingWifi = false;
            renderRouterHeader();
            java.util.ArrayList<Integer> codes = data == null ? null : data.getIntegerArrayListExtra(
                    android.provider.Settings.EXTRA_WIFI_NETWORK_RESULT_LIST);
            journal.event("android", "wifi-save-result-" + result);
            boolean saved = result == RESULT_OK && codes != null && !codes.isEmpty()
                    && (codes.get(0) == android.provider.Settings.ADD_WIFI_RESULT_SUCCESS
                    || codes.get(0) == android.provider.Settings.ADD_WIFI_RESULT_ALREADY_EXISTS);
            if (xiaomiRunning && xiaomiPrepared) {
                wifiSaved = saved;
                if (saved) {
                    xiaomiStep = 2;
                    checkpoint();
                    if (routerLost) waitForXiaomiWifi();
                    else runXiaomi();
                }
                else {
                    pauseSetup("Подтверди сохранение сети в Android, чтобы продолжить настройку.");
                }
                return;
            }
            if (tendaPassword != null) {
                wifiSaved = saved;
                checkpoint();
                startTendaPostCheck(tendaSession);
            } else if (pending != null && saved && !pending.targetSsid().isEmpty()) {
                SetupCheckpoint previous = pending;
                pending = new SetupCheckpoint(previous.mode(), previous.profileId(), previous.gateway(),
                        previous.networkHandle(), previous.originalSsid(), previous.targetSsid(), previous.step(),
                        true, previous.verifyWan(), previous.startedAt());
                pending.write(this);
            }
            return;
        }
        if (request == SAVE_JOURNAL) {
            if (result == RESULT_OK && data != null && data.getData() != null && journalExport != null) {
                try (OutputStream output = getContentResolver().openOutputStream(data.getData(), "wt")) {
                    if (output == null) throw new java.io.IOException("No output stream");
                    output.write(journalExport.getBytes(StandardCharsets.UTF_8));
                    Toast.makeText(this, "Журнал сохранён", Toast.LENGTH_LONG).show();
                } catch (java.io.IOException | SecurityException error) {
                    Toast.makeText(this, "Не удалось сохранить журнал. Повтори сохранение.", Toast.LENGTH_LONG).show();
                }
            }
            return;
        }
        if (request != SAVE) return;
        if (result == RESULT_OK && data != null && data.getData() != null && capture != null) {
            try (OutputStream output = getContentResolver().openOutputStream(data.getData(), "wt")) {
                if (output == null) throw new java.io.IOException("No output stream");
                output.write(capture.getBytes(StandardCharsets.UTF_8));
                Toast.makeText(this, "Снимок сохранён", Toast.LENGTH_SHORT).show();
            } catch (java.io.IOException | SecurityException error) {
                Toast.makeText(this, "Не удалось сохранить снимок", Toast.LENGTH_LONG).show();
            }
        }
        capture = null;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("capture", capture);
        state.putBoolean("wifiPickerShown", wifiPickerShown);
        state.putBoolean("wifiPickerOpen", wifiPickerOpen);
        state.putBoolean("headerCollapsed", headerCollapsed);
    }

    @Override public void onBackPressed() {
        if (browser != null && browser.canGoBack()) browser.goBack();
        else finish();
    }

    @Override protected void onDestroy() {
        if (surveyRun != null) surveyRun.cancel();
        qrPassword = null;
        if (setupActive() && progress != null) journal.state("paused", progress.current().name(), "window-closed", true);
        journal.close();
        tendaPassword = null;
        xiaomiPassword = null;
        if (callback != null) connectivity.unregisterNetworkCallback(callback);
        if (browser != null) {
            browser.stopLoading();
            ((LinearLayout) browser.getParent()).removeView(browser);
            browser.destroy();
        }
        if (network != null) connectivity.bindProcessToNetwork(null);
        super.onDestroy();
    }
}
