package com.deba.operrmini;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/** Foreground service so Android does not kill Operr Mini while minimized. */
public class KeepAliveService extends Service {
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "general")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Operr Mini")
            .setContentText("Running in background — tap to return")
            .setContentIntent(pi)
            .setOngoing(true)
            .build();
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(77, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else
            startForeground(77, n);
        return START_STICKY;
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
