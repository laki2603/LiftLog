package io.liftlog.mobile

import android.app.*
import android.content.*
import android.os.Build
import androidx.core.app.NotificationCompat
import io.liftlog.core.RestTimer

interface TimerAlert { fun schedule(deadline:Long); fun cancel() }
class AndroidTimerAlert(private val context:Context):TimerAlert {
    private val alarm=context.getSystemService(AlarmManager::class.java)
    private fun pending():PendingIntent=PendingIntent.getBroadcast(context,54,Intent(context,RestAlarmReceiver::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    override fun schedule(deadline:Long) {
        cancel()
        // No exact-alarm permission needed. OS may deliver this later in Doze.
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,deadline,pending())
    }
    override fun cancel(){alarm.cancel(pending())}
}
class TimerStorage(context:Context) {
    private val pref=context.getSharedPreferences("timer",Context.MODE_PRIVATE)
    fun load():RestTimer = RestTimer(pref.getLong("duration",90000),pref.getLong("remaining",90000),pref.getLong("deadline",-1).takeIf{it>=0})
    fun save(t:RestTimer){pref.edit().putLong("duration",t.durationMs()).putLong("remaining",t.remainingMs()).putLong("deadline",t.deadlineMs()?:-1).apply()}
}
class RestAlarmReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        val timer=TimerStorage(context).load()
        if(timer.deadlineMs()==null||timer.left(System.currentTimeMillis())>0)return
        val manager=context.getSystemService(NotificationManager::class.java)
        val channel=NotificationChannel("rest","Rest timer",NotificationManager.IMPORTANCE_HIGH).apply{enableVibration(true)}
        manager.createNotificationChannel(channel)
        val open=PendingIntent.getActivity(context,0,Intent(context,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if(Build.VERSION.SDK_INT<33||context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==android.content.pm.PackageManager.PERMISSION_GRANTED){
            manager.notify(54,NotificationCompat.Builder(context,"rest").setSmallIcon(R.drawable.ic_liftlog).setContentTitle("Rest complete").setContentText("Your next set is ready.").setContentIntent(open).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH).build())
        }
    }
}
