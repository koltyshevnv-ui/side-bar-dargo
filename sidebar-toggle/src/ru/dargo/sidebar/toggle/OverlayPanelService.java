package ru.dargo.sidebar.toggle;

import android.app.ActivityManager;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.InputEvent;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;

import java.util.Arrays;
import java.util.List;

public class OverlayPanelService extends Service {

    private static final String TAG = "OverlayPanel";

    public static final String ACTION_EXPAND = "ru.dargo.sidebar.toggle.ACTION_EXPAND";
    public static final String ACTION_COLLAPSE = "ru.dargo.sidebar.toggle.ACTION_COLLAPSE";
    public static final String ACTION_BOOT = "ru.dargo.sidebar.toggle.ACTION_BOOT";
    public static final String ACTION_STATUS_BROADCAST = "ru.dargo.sidebar.toggle.PANEL_SERVICE_STATUS";
    public static final String EXTRA_RUNNING = "running";

    // Общие настройки с MainActivity: выбранное приложение для кнопки «Навигация»
    public static final String PREFS_NAME = "sidebar_prefs";
    public static final String PREF_NAVI_PACKAGE = "navi_app";

    private static final int OVERLAY_WIDTH_DP = 100;
    private static final int GRAB_ZONE_DP = 40;
    private static final int SWIPE_THRESHOLD_DP = 20;
    private static final long ANIM_DURATION_MS = 180;
    private static final long FAST_CLICK_MS = 500;
    private static final long SELECTION_POLL_MS = 300;

    // Пакеты, при которых штатная панель подсвечивает кнопку «Музыка» (см. DockPresenter.mMusicPackageName)
    private static final String[] MUSIC_PACKAGES = {
            "com.gwmv3.radio",
            "com.gwmv3.media",
            "com.tencent.wecarflow",
            "com.edog.car",
            "com.gwm.app.onlinevideo",
            "com.ss.android.ugc.aweme",
            "net.easyconn"
    };
    private static final String VEHICLE_ACTIVITY_PREFIX = "com.gwmv3.vehicle.screen.vehicle";

    // Пакеты приложений штатных кнопок (см. DockPresenter)
    private static final String PKG_SYSTEMUI = "com.android.systemui";
    private static final String PKG_VEHICLE = "com.gwmv3.vehicle";
    private static final String PKG_MEDIA = "com.gwmv3.media";
    private static final String PKG_NAVI = "com.autonavi.amapauto";
    private static final String PKG_NAVI_FALLBACK = "com.tencent.wecar";
    private static final String ACTION_ENTER_VEHICLE = "com.gwmv3.vehicle.enter_vehicle_setting";
    private static final String ACTION_APPS = "android.intent.action.apps";
    private static final String ACTION_START_USB_AUDIO = "START_USB_AUDIO";
    private static final String CLS_APPS_ACTIVITY = "com.gwmv3.sidemenu.view.AppsActivity";

    private WindowManager windowManager;
    private View overlayView;
    private View panelContent;
    private WindowManager.LayoutParams params;
    private boolean isExpanded = false;
    private float density;

    private float downRawX;
    private float downRawY;
    private long lastClickTime;

    private ActivityManager activityManager;
    private Handler handler;
    private boolean selApps;
    private boolean selCar;
    private boolean selMusic;
    private boolean selNavi;

    // Штатная панель (SideMenuManger.changeBtnSelect + DockPresenter.getSelectBtn) не переключает
    // selected по клику, а берёт его из реально открытого приложения. Повторяем это опросом top-задачи.
    private final Runnable selectionPoll = new Runnable() {
        @Override
        public void run() {
            refreshSelection();
            if (handler != null) {
                handler.postDelayed(this, SELECTION_POLL_MS);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        startForeground(1, OverlayUtils.createNotification(this));
        activityManager = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        handler = new Handler(Looper.getMainLooper());
        initOverlay();
        handler.post(selectionPoll);
        sendStatus(true);
    }

    private void initOverlay() {
        windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        density = getResources().getDisplayMetrics().density;

        LayoutInflater inflater = (LayoutInflater) getSystemService(Context.LAYOUT_INFLATER_SERVICE);
        overlayView = inflater.inflate(R.layout.overlay_panel, null);
        panelContent = overlayView.findViewById(R.id.panel_content);

        final int widthPx = dpToPx(OVERLAY_WIDTH_DP);
        final int grabPx = dpToPx(GRAB_ZONE_DP);

        // В скрытом состоянии окно занимает только зону захвата 40dp у левого края,
        // поэтому область 40-100dp не перекрывается окном и клики проходят в приложение.
        params = new WindowManager.LayoutParams(
                grabPx,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL |
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN |
                        WindowManager.LayoutParams.FLAG_FULLSCREEN,
                PixelFormat.TRANSLUCENT);

        params.gravity = Gravity.START | Gravity.BOTTOM;
        params.x = 0;
        params.y = 0;

        // Панель сдвинута за левый край, но окно не удаляется
        panelContent.setTranslationX(-widthPx);
        isExpanded = false;

        setupButtons();

        SwipeFrameLayout root = (SwipeFrameLayout) overlayView;
        root.setListener(new SwipeFrameLayout.Listener() {
            @Override
            public boolean canStartSwipe(float rawX, float rawY) {
                // Ручная отсечка зоны захвата 40dp: в скрытом состоянии
                // касания правее 40dp нашей панели не принадлежат.
                return isExpanded || rawX <= grabPx;
            }

            @Override
            public void onSwipeStart(float rawX, float rawY) {
                downRawX = rawX;
                downRawY = rawY;
                panelContent.animate().cancel();
            }

            @Override
            public void onSwipeMove(float rawX, float rawY) {
                float dx = rawX - downRawX;
                if (!isExpanded) {
                    // Скрытая панель: вытягиваем только вправо из зоны захвата
                    if (dx <= 0) {
                        return;
                    }
                    if (params.width != widthPx) {
                        params.width = widthPx;
                        windowManager.updateViewLayout(overlayView, params);
                    }
                    float t = -widthPx + dx;
                    if (t > 0) {
                        t = 0;
                    }
                    panelContent.setTranslationX(t);
                } else {
                    // Раскрытая панель: задвигаем влево
                    if (dx >= 0) {
                        return;
                    }
                    float t = dx;
                    if (t < -widthPx) {
                        t = -widthPx;
                    }
                    panelContent.setTranslationX(t);
                }
            }

            @Override
            public void onSwipeEnd(float rawX, float rawY, boolean cancelled) {
                float dx = rawX - downRawX;
                if (cancelled) {
                    if (isExpanded) {
                        expandPanel();
                    } else {
                        collapsePanel();
                    }
                    return;
                }
                if (!isExpanded) {
                    if (dx > dpToPx(SWIPE_THRESHOLD_DP)) {
                        expandPanel();
                    } else {
                        collapsePanel();
                    }
                } else {
                    if (dx < -dpToPx(SWIPE_THRESHOLD_DP)) {
                        collapsePanel();
                    } else {
                        expandPanel();
                    }
                }
            }
        });

        windowManager.addView(overlayView, params);

        // Платформа размещает окно за зарезервированной полосой штатной панели
        // (display appBounds начинается со 100px), даже если полоса скрыта RRO.
        // После первого layout измеряем фактический сдвиг и прижимаем окно к левому краю.
        overlayView.post(new Runnable() {
            @Override
            public void run() {
                snapToLeftEdge();
            }
        });
    }

    private void snapToLeftEdge() {
        if (overlayView == null || params == null) {
            return;
        }
        int[] loc = new int[2];
        overlayView.getLocationOnScreen(loc);
        if (loc[0] != 0) {
            Log.d(TAG, "snapToLeftEdge: shift x by " + (-loc[0]));
            params.x -= loc[0];
            windowManager.updateViewLayout(overlayView, params);
        }
    }

    private void setupButtons() {
        // Кнопки и их действия повторяют SideMenuManger.onClick + DockPresenter.
        // Состояние selected (подсветка) не выставляется вручную: его обновляет refreshSelection()
        // по реально открытому приложению, как это делает штатный changeBtnSelect().
        bindButton(R.id.btn_apps, new Runnable() {
            @Override
            public void run() {
                if (isSelected(R.id.btn_apps)) {
                    sendBackKey();
                } else {
                    startApps();
                }
            }
        });
        bindButton(R.id.btn_car, new Runnable() {
            @Override
            public void run() {
                if (isSelected(R.id.btn_car)) {
                    sendBackKey();
                } else {
                    startCar();
                }
            }
        });
        bindButton(R.id.btn_music, new Runnable() {
            @Override
            public void run() {
                if (isSelected(R.id.btn_music)) {
                    sendHome();
                } else {
                    startMusic();
                }
            }
        });
        bindButton(R.id.btn_navi, new Runnable() {
            @Override
            public void run() {
                if (!isSelected(R.id.btn_navi)) {
                    startNavi();
                }
            }
        });
        bindButton(R.id.btn_home, new Runnable() {
            @Override
            public void run() {
                sendHome();
            }
        });
        bindButton(R.id.btn_back, new Runnable() {
            @Override
            public void run() {
                sendBackKey();
            }
        });
    }

    private boolean isSelected(int id) {
        View v = overlayView != null ? overlayView.findViewById(id) : null;
        return v != null && v.isSelected();
    }

    private void refreshSelection() {
        String pkg = null;
        String cls = null;
        try {
            List<ActivityManager.RunningTaskInfo> tasks = activityManager.getRunningTasks(1);
            if (tasks != null && !tasks.isEmpty() && tasks.get(0).topActivity != null) {
                pkg = tasks.get(0).topActivity.getPackageName();
                cls = tasks.get(0).topActivity.getClassName();
            }
        } catch (Throwable t) {
            Log.w(TAG, "getRunningTasks failed: " + t);
        }

        boolean apps = cls != null && CLS_APPS_ACTIVITY.equals(cls);
        boolean car = cls != null && cls.startsWith(VEHICLE_ACTIVITY_PREFIX);
        String naviPackage = getNaviPackage();
        boolean navi = naviPackage != null && !naviPackage.isEmpty() && naviPackage.equals(pkg);
        boolean music = pkg != null && Arrays.asList(MUSIC_PACKAGES).contains(pkg);

        if (apps != selApps || car != selCar || music != selMusic || navi != selNavi) {
            selApps = apps;
            selCar = car;
            selMusic = music;
            selNavi = navi;
            Log.d(TAG, "selection apps=" + apps + " car=" + car + " music=" + music
                    + " navi=" + navi + " top=" + pkg + "/" + cls);
        }
        applySelected(R.id.btn_apps, apps);
        applySelected(R.id.btn_car, car);
        applySelected(R.id.btn_music, music);
        applySelected(R.id.btn_navi, navi);
    }

    private void applySelected(int id, boolean selected) {
        if (overlayView == null) {
            return;
        }
        View v = overlayView.findViewById(id);
        if (v != null && v.isSelected() != selected) {
            v.setSelected(selected);
        }
    }

    private void bindButton(int id, final Runnable action) {
        View v = overlayView.findViewById(id);
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                long now = SystemClock.uptimeMillis();
                if (now - lastClickTime < FAST_CLICK_MS) {
                    return;
                }
                lastClickTime = now;
                action.run();
            }
        });
    }

    // --- Действия кнопок (копия DockPresenter / SideMenuManger) ---

    private void startApps() {
        Intent intent = new Intent();
        intent.setComponent(new ComponentName(PKG_SYSTEMUI, CLS_APPS_ACTIVITY));
        intent.setAction(ACTION_APPS);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (Throwable ignored) {
            // ignore
        }
    }

    private void startCar() {
        Intent intent = new Intent();
        intent.setPackage(PKG_SYSTEMUI);
        intent.setAction(ACTION_ENTER_VEHICLE);
        try {
            sendBroadcast(intent);
        } catch (Throwable ignored) {
            // ignore
        }
    }

    private void startMusic() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(PKG_MEDIA);
        if (launch == null) {
            return;
        }
        launch.setAction(ACTION_START_USB_AUDIO);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launch);
        } catch (Throwable ignored) {
            // ignore
        }
    }

    private String getNaviPackage() {
        try {
            return getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    .getString(PREF_NAVI_PACKAGE, "");
        } catch (Throwable t) {
            return "";
        }
    }

    private void startNavi() {
        // Приложение выбирается в настройках приложения «Сайдбар».
        // Если не выбрано — ничего не делаем (fallback отсутствует).
        String naviPackage = getNaviPackage();
        if (naviPackage == null || naviPackage.isEmpty()) {
            Log.d(TAG, "startNavi: navigation app is not selected");
            return;
        }
        Intent launch = getPackageManager().getLaunchIntentForPackage(naviPackage);
        if (launch == null) {
            Log.w(TAG, "startNavi: no launch intent for " + naviPackage);
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launch);
        } catch (Throwable t) {
            Log.w(TAG, "startNavi failed: " + t);
        }
    }

    private void sendHome() {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_HOME);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (Throwable ignored) {
            // ignore
        }
    }

    private void sendBackKey() {
        sendKey(KeyEvent.KEYCODE_BACK);
    }

    private void sendKey(int keyCode) {
        try {
            Class<?> imClass = Class.forName("android.hardware.input.InputManager");
            Object im = imClass.getMethod("getInstance").invoke(null);
            long now = SystemClock.uptimeMillis();
            KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0);
            KeyEvent up = new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0);
            java.lang.reflect.Method inject = imClass.getMethod(
                    "injectInputEvent", InputEvent.class, int.class);
            inject.invoke(im, down, 0);
            inject.invoke(im, up, 0);
        } catch (Throwable t) {
            // Запасной вариант для system uid
            try {
                Runtime.getRuntime().exec(new String[]{"input", "keyevent", String.valueOf(keyCode)});
            } catch (Throwable ignored) {
                // ignore
            }
        }
    }

    private void expandPanel() {
        final int widthPx = dpToPx(OVERLAY_WIDTH_DP);
        isExpanded = true;
        if (params.width != widthPx) {
            params.width = widthPx;
            windowManager.updateViewLayout(overlayView, params);
            overlayView.post(new Runnable() {
                @Override
                public void run() {
                    snapToLeftEdge();
                }
            });
        }
        panelContent.animate().cancel();
        panelContent.animate()
                .translationX(0f)
                .setDuration(ANIM_DURATION_MS)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    private void collapsePanel() {
        final int widthPx = dpToPx(OVERLAY_WIDTH_DP);
        final int grabPx = dpToPx(GRAB_ZONE_DP);
        isExpanded = false;
        panelContent.animate().cancel();
        panelContent.animate()
                .translationX(-widthPx)
                .setDuration(ANIM_DURATION_MS)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (isExpanded || overlayView == null) {
                            return;
                        }
                        // Сужаем окно до зоны захвата: область 40-100dp освобождается для приложения
                        params.width = grabPx;
                        windowManager.updateViewLayout(overlayView, params);
                    }
                })
                .start();
    }

    private int dpToPx(int dp) {
        return Math.round(dp * density);
    }

    private void sendStatus(boolean running) {
        Intent intent = new Intent(ACTION_STATUS_BROADCAST);
        intent.setPackage(getPackageName());
        intent.putExtra(EXTRA_RUNNING, running);
        sendBroadcast(intent);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_EXPAND.equals(action)) {
            expandPanel();
        } else if (ACTION_COLLAPSE.equals(action)) {
            collapsePanel();
        } else if (ACTION_BOOT.equals(action)) {
            // После перезагрузки панель стартует свёрнутой: раскрывается свайпом от края
            Log.d(TAG, "started after boot");
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (handler != null) {
            handler.removeCallbacks(selectionPoll);
            handler = null;
        }
        sendStatus(false);
        if (overlayView != null && windowManager != null) {
            try {
                windowManager.removeView(overlayView);
            } catch (Throwable ignored) {
                // ignore
            }
        }
        overlayView = null;
        panelContent = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
