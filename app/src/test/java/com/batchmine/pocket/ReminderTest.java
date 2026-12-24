package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;

import android.app.AlarmManager;
import android.app.Application;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowLooper;

/** The daily reminder after a restart of the phone: set again, and not shown just because the phone started. */
@RunWith(RobolectricTestRunner.class)
public class ReminderTest {
    @Test public void isSetAgainWhenThePhoneStarts() {
        Application c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences("pocket", Context.MODE_PRIVATE).edit().putBoolean("rem_on", true).commit();
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        assertEquals(0, Shadows.shadowOf(am).getScheduledAlarms().size());
        c.sendBroadcast(new Intent(Intent.ACTION_BOOT_COMPLETED).setPackage(c.getPackageName()));
        ShadowLooper.idleMainLooper();
        assertEquals(1, Shadows.shadowOf(am).getScheduledAlarms().size());
        assertEquals(0, Shadows.shadowOf((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).size());
    }
}
