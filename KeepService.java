package app.pcv;
import android.app.*;
import android.content.Intent;
import android.os.IBinder;
public class KeepService extends Service {
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int f, int id) {
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("v", "Viewing", NotificationManager.IMPORTANCE_LOW));
        startForeground(2, new Notification.Builder(this, "v").setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("Connected to another phone")
            .setContentIntent(PendingIntent.getActivity(this, 3, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
        return START_NOT_STICKY;
    }
}
