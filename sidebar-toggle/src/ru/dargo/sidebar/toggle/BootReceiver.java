package ru.dargo.sidebar.toggle;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Автозапуск оверлей-панели после перезагрузки ГУ.
 * Сервис поднимается в свёрнутом состоянии и раскрывается свайпом от левого края.
 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            Log.d("OverlayPanel", "BootReceiver: starting OverlayPanelService");
            try {
                Intent service = new Intent(context, OverlayPanelService.class);
                service.setAction(OverlayPanelService.ACTION_BOOT);
                context.startForegroundService(service);
            } catch (Throwable t) {
                Log.w("OverlayPanel", "BootReceiver: start failed: " + t);
            }
        }
    }
}
