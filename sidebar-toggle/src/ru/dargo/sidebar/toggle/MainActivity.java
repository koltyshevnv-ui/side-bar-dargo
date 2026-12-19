package ru.dargo.sidebar.toggle;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.IBinder;
import android.os.PowerManager;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final String OVERLAY_PACKAGE = "ru.dargo.sidebar.overlay";
    private static final String SYSTEMUI_PACKAGE = "com.android.systemui";
    private static final String ACTION_INSTALL_RESULT = "ru.dargo.sidebar.toggle.INSTALL_RESULT";
    private static final String ACTION_UNINSTALL_RESULT = "ru.dargo.sidebar.toggle.UNINSTALL_RESULT";
    private static final String OVERLAY_ASSET = "overlay.apk";

    private Button toggleButton;
    private Button rebootButton;
    private Button installButton;
    private Button removeButton;
    private Button panelServiceButton;
    private Button deleteAppButton;
    private TextView statusText;
    private TextView titleText;
    private TextView installStatusText;
    private ProgressBar installProgress;
    private Spinner naviSpinner;

    private Object overlayManager;
    private boolean overlayEnabled;
    private boolean overlayPresent;
    private boolean receiverRegistered;
    private boolean installReceiverRegistered;
    private boolean uninstallReceiverRegistered;
    private boolean isPanelServiceRunning = false;
    private boolean installing = false;
    private boolean naviSpinnerReady = false;
    private final List<String> naviPackages = new ArrayList<String>();
    private final List<String> naviLabels = new ArrayList<String>();

    private final BroadcastReceiver panelServiceReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (OverlayPanelService.ACTION_STATUS_BROADCAST.equals(intent.getAction())) {
                isPanelServiceRunning = intent.getBooleanExtra(OverlayPanelService.EXTRA_RUNNING, false);
                updatePanelServiceButton();
            }
        }
    };

    private final BroadcastReceiver installReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            installing = false;
            showInstallProgress(false, 0);
            if (status == PackageInstaller.STATUS_SUCCESS) {
                installStatusText.setText("Оверлей установлен.\nТолько после перезагрузки штатная левая навигационная панель будет скрыта.");
                Toast.makeText(MainActivity.this, "Оверлей установлен", Toast.LENGTH_SHORT).show();
            } else {
                installStatusText.setText(describeInstallError(status, message));
            }
            refreshState();
        }
    };

    private final BroadcastReceiver uninstallReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            installing = false;
            showInstallProgress(false, 0);
            if (status == PackageInstaller.STATUS_SUCCESS) {
                installStatusText.setText("Оверлей удалён.\nШтатная левая-навигационная панель будет видна после перезагрузки ГУ.");
            } else {
                installStatusText.setText("Ошибка удаления оверлея: "
                        + (message != null ? message : ("код " + status)));
            }
            refreshState();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        titleText = findViewById(R.id.title_text);
        toggleButton = findViewById(R.id.toggle_button);
        rebootButton = findViewById(R.id.reboot_button);
        installButton = findViewById(R.id.install_button);
        removeButton = findViewById(R.id.remove_button);
        panelServiceButton = findViewById(R.id.panel_service_button);
        deleteAppButton = findViewById(R.id.delete_app_button);
        statusText = findViewById(R.id.status_text);
        installStatusText = findViewById(R.id.install_status_text);
        installProgress = findViewById(R.id.install_progress);
        naviSpinner = findViewById(R.id.navi_spinner);

        titleText.setTypeface(null, Typeface.BOLD);
        titleText.setText("Сайдбар " + getVersionName());

        overlayManager = getOverlayManager();
        toggleButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onToggleClicked();
            }
        });
        installButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                installOverlay();
            }
        });
        removeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                uninstallOverlay();
            }
        });
        rebootButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                rebootDevice();
            }
        });
        panelServiceButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePanelService();
            }
        });
        deleteAppButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onDeleteAppClicked();
            }
        });

        try {
            registerReceiver(panelServiceReceiver,
                    new IntentFilter(OverlayPanelService.ACTION_STATUS_BROADCAST));
            receiverRegistered = true;
        } catch (Throwable t) {
            receiverRegistered = false;
        }
        try {
            registerReceiver(installReceiver, new IntentFilter(ACTION_INSTALL_RESULT));
            installReceiverRegistered = true;
        } catch (Throwable t) {
            installReceiverRegistered = false;
        }
        try {
            registerReceiver(uninstallReceiver, new IntentFilter(ACTION_UNINSTALL_RESULT));
            uninstallReceiverRegistered = true;
        } catch (Throwable t) {
            uninstallReceiverRegistered = false;
        }

        loadNaviApps();
        refreshState();
    }

    @Override
    protected void onResume() {
        super.onResume();
        isPanelServiceRunning = isPanelServiceAlive();
        updatePanelServiceButton();
        refreshState();
    }

    @Override
    protected void onDestroy() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(panelServiceReceiver);
            } catch (Throwable t) {
                // ignore
            }
            receiverRegistered = false;
        }
        if (installReceiverRegistered) {
            try {
                unregisterReceiver(installReceiver);
            } catch (Throwable t) {
                // ignore
            }
            installReceiverRegistered = false;
        }
        if (uninstallReceiverRegistered) {
            try {
                unregisterReceiver(uninstallReceiver);
            } catch (Throwable t) {
                // ignore
            }
            uninstallReceiverRegistered = false;
        }
        super.onDestroy();
    }

    // --- Права ---

    private boolean hasSystemRights() {
        try {
            if (android.os.Process.myUid() == android.os.Process.SYSTEM_UID) {
                return true;
            }
        } catch (Throwable ignored) {
            // ignore
        }
        try {
            return checkSelfPermission(android.Manifest.permission.INSTALL_PACKAGES)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    // --- Выбор приложения для кнопки «Навигация» ---

    private void loadNaviApps() {
        if (naviSpinnerReady) {
            return;
        }
        final List<String[]> entries = new ArrayList<String[]>();
        try {
            PackageManager pm = getPackageManager();
            List<PackageInfo> installed = pm.getInstalledPackages(0);
            for (PackageInfo pi : installed) {
                if (getPackageName().equals(pi.packageName)) {
                    continue;
                }
                if (pi.applicationInfo == null) {
                    continue;
                }
                if (pm.getLaunchIntentForPackage(pi.packageName) == null) {
                    continue;
                }
                CharSequence label = pm.getApplicationLabel(pi.applicationInfo);
                entries.add(new String[]{label != null ? label.toString() : pi.packageName,
                        pi.packageName});
            }
            Collections.sort(entries, new Comparator<String[]>() {
                @Override
                public int compare(String[] a, String[] b) {
                    boolean na = isNaviPackage(a[1]);
                    boolean nb = isNaviPackage(b[1]);
                    if (na != nb) {
                        return na ? -1 : 1;
                    }
                    return a[0].compareToIgnoreCase(b[0]);
                }
            });
        } catch (Throwable t) {
            // список останется пустым
        }

        naviLabels.clear();
        naviPackages.clear();
        naviLabels.add("Ничего не делать");
        naviPackages.add("");
        for (String[] e : entries) {
            naviLabels.add(e[0] + " (" + e[1] + ")");
            naviPackages.add(e[1]);
        }

        ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_item, naviLabels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        naviSpinner.setAdapter(adapter);

        final SharedPreferences prefs = getSharedPreferences(OverlayPanelService.PREFS_NAME, MODE_PRIVATE);
        String saved = prefs.getString(OverlayPanelService.PREF_NAVI_PACKAGE, "");
        int pos = naviPackages.indexOf(saved);
        if (pos < 0) {
            pos = 0;
        }
        naviSpinner.setSelection(pos, false);
        naviSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                prefs.edit().putString(OverlayPanelService.PREF_NAVI_PACKAGE,
                        naviPackages.get(position)).apply();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                // ignore
            }
        });
        naviSpinnerReady = true;
    }

    private boolean isNaviPackage(String pkg) {
        String p = pkg.toLowerCase(Locale.ROOT);
        return p.contains("navi") || p.contains("amap") || p.contains("wecar")
                || p.contains("yandex") || p.contains("map") || p.contains("gps")
                || p.contains("navigation");
    }

    // --- Сервис оверлей-панели ---

    private boolean isPanelServiceAlive() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) {
                return false;
            }
            for (ActivityManager.RunningServiceInfo info : am.getRunningServices(Integer.MAX_VALUE)) {
                if (OverlayPanelService.class.getName().equals(info.service.getClassName())) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
            // ignore
        }
        return false;
    }

    private void updatePanelServiceButton() {
        if (panelServiceButton == null) {
            return;
        }
        panelServiceButton.setText("Показать/Скрыть оверлей панель");
    }

    private void togglePanelService() {
        Intent intent = new Intent(this, OverlayPanelService.class);
        if (isPanelServiceRunning) {
            // Команда скрытия: сервис остаётся работать в фоне
            intent.setAction(OverlayPanelService.ACTION_COLLAPSE);
            startService(intent);
        } else {
            intent.setAction(OverlayPanelService.ACTION_EXPAND);
            startService(intent);
            isPanelServiceRunning = true;
        }
        updatePanelServiceButton();
    }

    private String getVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "1.9";
        }
    }

    private Object getOverlayManager() {
        try {
            Class<?> serviceManager = Class.forName("android.os.ServiceManager");
            Method getService = serviceManager.getMethod("getService", String.class);
            IBinder binder = (IBinder) getService.invoke(null, "overlay");
            if (binder == null) {
                return null;
            }
            Class<?> stub = Class.forName("android.content.om.IOverlayManager$Stub");
            Method asInterface = stub.getMethod("asInterface", IBinder.class);
            return asInterface.invoke(null, binder);
        } catch (Throwable t) {
            return null;
        }
    }

    private void refreshState() {
        overlayPresent = false;
        overlayEnabled = false;

        if (overlayManager == null) {
            statusText.setText("Штатная левая-навигационная панель: неизвестно (сервис overlay недоступен)");
            showInstallButton(false);
            showToggleButton(false);
            showRemoveButton(false);
            showRebootButton(false);
            return;
        }

        String target = SYSTEMUI_PACKAGE;
        int priority = -1;
        try {
            Method getOverlayInfo = overlayManager.getClass().getMethod("getOverlayInfo", String.class, int.class);
            Object info = getOverlayInfo.invoke(overlayManager, OVERLAY_PACKAGE, 0);
            if (info != null) {
                overlayPresent = true;
                overlayEnabled = readEnabled(info);
                try {
                    Field targetField = info.getClass().getField("targetPackageName");
                    Object value = targetField.get(info);
                    if (value instanceof String && !((String) value).isEmpty()) {
                        target = (String) value;
                    }
                } catch (Throwable ignored) {
                    // поле может отсутствовать в конкретной версии платформы
                }
                try {
                    Field priorityField = info.getClass().getField("priority");
                    priority = priorityField.getInt(info);
                } catch (Throwable ignored) {
                    // необязательное поле
                }
            }
        } catch (Throwable t) {
            statusText.setText("Штатная левая-навигационная панель: видна (ошибка чтения состояния: " + t + ")");
            showToggleButton(false);
            showInstallButton(!installing);
            showRemoveButton(false);
            showRebootButton(false);
            return;
        }

        if (!overlayPresent) {
            statusText.setText("Штатная левая-навигационная панель: видна\nОверлей не установлен (" + OVERLAY_PACKAGE + ", цель: " + target + ")");
            showToggleButton(false);
            showInstallButton(!installing);
            showRemoveButton(false);
            showRebootButton(false);
            return;
        }

        showInstallButton(false);
        showRemoveButton(!installing);
        showToggleButton(true);
        showRebootButton(true);
        toggleButton.setText("Показать/Скрыть штатную панель");

        StringBuilder sb = new StringBuilder();
        sb.append("Штатная левая-навигационная панель: ");
        sb.append(overlayEnabled ? "скрыта" : "видна");
        sb.append("\nОверлей: ").append(OVERLAY_PACKAGE);
        sb.append("\nЦель: ").append(target);
        if (priority >= 0) {
            sb.append("\nПриоритет: ").append(priority);
        }
        statusText.setText(sb.toString());
    }

    // Android 9: OverlayInfo.state (int) и метод isEnabled(); поле isEnabled и константа
    // STATE_ENABLED_IMMUTABLE появились только в API 29. Поддерживаем оба варианта.
    private boolean readEnabled(Object info) {
        try {
            Method isEnabledMethod = info.getClass().getMethod("isEnabled");
            Object value = isEnabledMethod.invoke(info);
            if (value instanceof Boolean) {
                return (Boolean) value;
            }
        } catch (Throwable ignored) {
            // метода нет — читаем поле state
        }
        try {
            Field stateField = info.getClass().getField("state");
            Object value = stateField.get(info);
            if (value instanceof Integer) {
                int state = (Integer) value;
                int enabled = 3;       // STATE_ENABLED в Android 9
                int enabledStatic = 6; // STATE_ENABLED_STATIC в Android 9
                try {
                    Class<?> cls = Class.forName("android.content.om.OverlayInfo");
                    enabled = cls.getField("STATE_ENABLED").getInt(null);
                    try {
                        enabledStatic = cls.getField("STATE_ENABLED_STATIC").getInt(null);
                    } catch (Throwable ignored) {
                        enabledStatic = cls.getField("STATE_ENABLED_IMMUTABLE").getInt(null);
                    }
                } catch (Throwable ignored) {
                    // остаются значения Android 9
                }
                return state == enabled || state == enabledStatic;
            }
        } catch (Throwable ignored) {
            // поля state нет — читаем поле isEnabled (API 29+)
        }
        try {
            Field isEnabledField = info.getClass().getField("isEnabled");
            return isEnabledField.getBoolean(info);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void showToggleButton(boolean visible) {
        toggleButton.setVisibility(visible ? View.VISIBLE : View.GONE);
        toggleButton.setEnabled(visible);
    }

    private void showInstallButton(boolean visible) {
        installButton.setVisibility(visible ? View.VISIBLE : View.GONE);
        installButton.setEnabled(visible);
    }

    private void showRemoveButton(boolean visible) {
        removeButton.setVisibility(visible ? View.VISIBLE : View.GONE);
        removeButton.setEnabled(visible);
    }

    private void showRebootButton(boolean visible) {
        rebootButton.setVisibility(visible ? View.VISIBLE : View.GONE);
        rebootButton.setEnabled(visible);
    }

    private void showInstallProgress(boolean visible, int percent) {
        if (installProgress == null) {
            return;
        }
        installProgress.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) {
            installProgress.setIndeterminate(percent <= 0);
            if (percent > 0) {
                installProgress.setProgress(percent);
            }
        }
    }

    private void onToggleClicked() {
        if (overlayManager == null) {
            statusText.setText("Сервис overlay недоступен");
            return;
        }
        final boolean newEnabled = !overlayEnabled;
        try {
            Method setEnabled = overlayManager.getClass().getMethod("setEnabled", String.class, boolean.class, int.class);
            Object result = setEnabled.invoke(overlayManager, OVERLAY_PACKAGE, newEnabled, 0);
            if (result instanceof Boolean && !((Boolean) result)) {
                statusText.setText("Штатная левая-навигационная панель: система отклонила переключение оверлея");
                return;
            }
        } catch (Throwable t) {
            statusText.setText("Не удалось переключить: " + t);
            return;
        }
        overlayEnabled = newEnabled;
        statusText.setText("Штатная левая-навигационная панель: "
                + (newEnabled ? "скрыта" : "видна")
                + "\nИзменение применится после перезагрузки ГУ.");
        showRebootButton(true);
        refreshState();
        // refreshState перезапишет statusText текущим состоянием — вернём пояснение
        statusText.setText("Штатная левая-навигационная панель: "
                + (newEnabled ? "скрыта" : "видна")
                + "\nИзменение применится после перезагрузки ГУ.");
    }

    private void rebootDevice() {
        try {
            rebootButton.setEnabled(false);
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            pm.reboot(null);
        } catch (Throwable t) {
            rebootButton.setEnabled(true);
            installStatusText.setText("Не удалось перезагрузить: " + t);
        }
    }

    // --- Установка оверлея ---

    private void installOverlay() {
        if (installing) {
            return;
        }
        if (!hasSystemRights()) {
            installStatusText.setText("Требуются права системы");
            Toast.makeText(this, "Требуются права системы", Toast.LENGTH_SHORT).show();
            return;
        }
        installing = true;
        showInstallButton(false);
        showRemoveButton(false);
        showInstallProgress(true, 0);
        installStatusText.setText("Копирование APK оверлея во временную папку…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                doInstallOverlay();
            }
        }).start();
    }

    private void doInstallOverlay() {
        PackageInstaller installer = null;
        int sessionId = -1;
        try {
            // 1. Копируем вложенный в assets APK во временную (кэш) папку приложения
            final File tmp = new File(getCacheDir(), OVERLAY_PACKAGE + ".apk");
            InputStream in = getAssets().open(OVERLAY_ASSET);
            try {
                FileOutputStream out = new FileOutputStream(tmp);
                try {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                } finally {
                    out.close();
                }
            } finally {
                in.close();
            }
            final long size = tmp.length();
            if (size <= 0) {
                finishInstall("Не найден встроенный оверлей (" + OVERLAY_ASSET + ")");
                return;
            }

            setInstallStage("Установка пакета…", 20);

            // 2. Установка сессией PackageInstaller (аналог adb install-multiple на устройстве)
            installer = getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params =
                    new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(OVERLAY_PACKAGE);
            params.setSize(size);
            sessionId = installer.createSession(params);
            PackageInstaller.Session session = installer.openSession(sessionId);
            try {
                FileInputStream fin = new FileInputStream(tmp);
                try {
                    OutputStream out = session.openWrite("base.apk", 0, size);
                    try {
                        byte[] buffer = new byte[16384];
                        int read;
                        long done = 0;
                        while ((read = fin.read(buffer)) != -1) {
                            out.write(buffer, 0, read);
                            done += read;
                            setInstallStage("Запись пакета…", 20 + (int) (done * 70 / size));
                        }
                        session.fsync(out);
                    } finally {
                        out.close();
                    }
                } finally {
                    fin.close();
                }
                setInstallStage("Завершение установки…", 95);
                Intent resultIntent = new Intent(ACTION_INSTALL_RESULT).setPackage(getPackageName());
                PendingIntent pendingIntent = PendingIntent.getBroadcast(this, 0, resultIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT);
                session.commit(pendingIntent.getIntentSender());
            } finally {
                session.close();
            }
        } catch (Throwable t) {
            if (installer != null && sessionId >= 0) {
                try {
                    installer.abandonSession(sessionId);
                } catch (Throwable ignored) {
                    // ignore
                }
            }
            finishInstall("Не удалось установить оверлей: " + t);
        }
    }

    private void setInstallStage(final String text, final int percent) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (installStatusText != null) {
                    installStatusText.setText(text);
                }
                showInstallProgress(true, percent);
            }
        });
    }

    private void finishInstall(final String text) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                installing = false;
                showInstallProgress(false, 0);
                if (installStatusText != null) {
                    installStatusText.setText(text);
                }
                refreshState();
            }
        });
    }

    private String describeInstallError(int status, String message) {
        String lower = message != null ? message.toLowerCase(Locale.ROOT) : "";
        if (lower.contains("signature") || lower.contains("inconsistent")
                || lower.contains("shared user") || lower.contains("skipped")) {
            return "Ошибка подписи пакета оверлея.\n" + (message != null ? message : ("код " + status));
        }
        if (lower.contains("space") || lower.contains("storage") || lower.contains("insufficient")) {
            return "Недостаточно места на устройстве.\n" + (message != null ? message : ("код " + status));
        }
        if (lower.contains("whitelist") || lower.contains("not allowed")
                || lower.contains("permission") || lower.contains("denied")) {
            return "Система запрещает установку оверлея из приложения.\n"
                    + (message != null ? message : ("код " + status));
        }
        return "Ошибка установки оверлея: "
                + (message != null ? message : ("код " + status));
    }

    // --- Удаление оверлея ---

    private void uninstallOverlay() {
        if (installing) {
            return;
        }
        if (!hasSystemRights()) {
            installStatusText.setText("Требуются права системы");
            Toast.makeText(this, "Требуются права системы", Toast.LENGTH_SHORT).show();
            return;
        }
        installing = true;
        showInstallProgress(true, 0);
        installStatusText.setText("Удаление оверлея…");
        try {
            PackageInstaller installer = getPackageManager().getPackageInstaller();
            Intent resultIntent = new Intent(ACTION_UNINSTALL_RESULT).setPackage(getPackageName());
            PendingIntent pendingIntent = PendingIntent.getBroadcast(this, 1, resultIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT);
            installer.uninstall(OVERLAY_PACKAGE, pendingIntent.getIntentSender());
        } catch (Throwable t) {
            // Запасной вариант — системная команда pm uninstall
            new Thread(new Runnable() {
                @Override
                public void run() {
                    String result = runPmUninstall();
                    finishInstall(result);
                }
            }).start();
        }
    }

    private String runPmUninstall() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"pm", "uninstall", OVERLAY_PACKAGE});
            InputStream in = p.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int r;
            while ((r = in.read(buf)) != -1) {
                out.write(buf, 0, r);
            }
            int code = p.waitFor();
            String text = out.toString("UTF-8").trim();
            if (code == 0 && text.contains("Success")) {
                return "Оверлей удалён.\nШтатная левая-навигационная панель будет видна после перезагрузки ГУ.";
            }
            return "Ошибка удаления оверлея: " + text + " (код " + code + ")";
        } catch (Throwable t) {
            return "Ошибка удаления оверлея: " + t;
        }
    }

    // --- Предупреждение при удалении приложения ---

    private void onDeleteAppClicked() {
        if (overlayPresent && overlayEnabled) {
            new AlertDialog.Builder(this)
                    .setTitle("Удаление приложения")
                    .setMessage("Внимание! Оверлей панели всё ещё активен. Штатная левая панель навигации останется скрытой. Отключите оверлей перед удалением?")
                    .setPositiveButton("Отключить оверлей", new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialog, int which) {
                            disableOverlayForRemoval();
                        }
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        } else {
            new AlertDialog.Builder(this)
                    .setTitle("Удаление приложения")
                    .setMessage("Оверлей не активен — штатная панель навигации видна. Приложение можно удалить без последствий:\nНастройки → Приложения → Сайдбар → Удалить.")
                    .setPositiveButton("Понятно", null)
                    .show();
        }
    }

    private void disableOverlayForRemoval() {
        try {
            Method setEnabled = overlayManager.getClass().getMethod("setEnabled", String.class, boolean.class, int.class);
            setEnabled.invoke(overlayManager, OVERLAY_PACKAGE, false, 0);
        } catch (Throwable t) {
            // ignore
        }
        overlayEnabled = false;
        refreshState();
        new AlertDialog.Builder(this)
                .setTitle("Оверлей отключён")
                .setMessage("Штатная левая панель вернётся после перезагрузки ГУ.\nПосле перезагрузки приложение можно удалить: Настройки → Приложения → Сайдбар → Удалить.")
                .setPositiveButton("Понятно", null)
                .show();
    }
}
