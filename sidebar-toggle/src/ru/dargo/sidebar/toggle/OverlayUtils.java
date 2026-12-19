package ru.dargo.sidebar.toggle;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;

public class OverlayUtils {

    private static final String CHANNEL_ID = "overlay_panel_service_channel";
    private static final int NOTIFICATION_ID = 1;

    public static Notification createNotification(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Оверлей-панель",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Сервис оверлей-панели слева");
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            manager.createNotificationChannel(channel);
        }

        return new Notification.Builder(context, CHANNEL_ID)
                .setContentTitle("Оверлей-панель")
                .setContentText("Панель выдвинута/скрыта свайпом")
                .setSmallIcon(android.R.drawable.ic_menu_more)
                .setOngoing(true)
                .build();
    }
}