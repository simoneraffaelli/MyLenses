package sr.app.mylenses.utils.notifications.local

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.joda.time.DateTime
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.utils.data.database.AppDatabase
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.data.model.Lens
import sr.app.mylenses.utils.data.model.LensPair
import sr.app.mylenses.utils.data.repository.LensesRepository
import sr.app.mylenses.utils.preferences.ReminderPreferences
import java.io.IOException
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class ReminderManagerTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val receiver = NotificationsBroadcastReceiver()
    private val denied = InstrumentationRegistry.getArguments().getString("denyNotifications") == "true"
    private val name = "reminders-test"
    private val database = AppDatabase.buildDatabase(context, name, name)
    private val job = Job()
    private val file = context.preferencesDataStoreFile(name)
    private val store = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(Dispatchers.IO + job), produceFile = { file }
    )
    private val preferences = ReminderPreferences(store)
    private var now = ZonedDateTime.of(2032, 1, 8, 8, 0, 0, 0, ZoneId.of("Europe/Rome"))
    private val manager = ReminderManager(context, database, preferences) { now }
    private val repository = LensesRepository(database.lensesDao()) { manager.refresh() }
    private val notifications = requireNotNull(context.getSystemService(NotificationManager::class.java))

    @Before
    fun setUp() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !denied) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName, Manifest.permission.POST_NOTIFICATIONS
            )
        }
    }

    @After
    fun cleanUp() = runBlocking<Unit> {
        NotificationScheduler(context).schedule(null)
        NotificationsHelper(context).clearObsolete(emptyList())
        database.close()
        job.cancelAndJoin()
        file.delete()
        context.deleteDatabase(name)
        context.deleteSharedPreferences(name)
    }

    private fun pair(right: Duration = Duration.biWeekly, id: Long = 0): LensPair {
        val start = DateTime(2032, 1, 1, 20, 45)
        return LensPair(
            Lens(Type.Left, Duration.weekly, start),
            Lens(Type.Right, right, start),
            isActive = true, id = id
        )
    }

    private suspend fun active() = requireNotNull(database.lensesDao().getActiveLensPair())

    private fun pending(code: Int = 0, action: String? = actionReminder): PendingIntent? =
        PendingIntent.getBroadcast(
            context, code, Intent(context, NotificationsBroadcastReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
        )

    private suspend fun expectNotifications(vararg expected: Int) {
        val ids = setOf(leftLensNotificationId, rightLensNotificationId, lensesNotificationId)
        withTimeout(5000) {
            while (notifications.activeNotifications.map { it.id }.filter { it in ids }.toSet() != expected.toSet()) {
                delay(50)
            }
        }
    }

    @Test
    fun retrySameTimeAfterTheSettingWasSavedButTheAlarmWriteFailed() = runBlocking {
        repository.addPair(pair())
        val originalSlot = preferences.settings.first().scheduledAt
        var writes = 0
        val partial = object : DataStore<Preferences> by store {
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
                if (++writes == 2) throw IOException("alarm write failed")
                return store.updateData(transform)
            }
        }
        val subject = ReminderManager(context, database, ReminderPreferences(partial)) { now }
        val selected = LocalTime.of(10, 0)
        try {
            subject.setTime(selected)
            fail("Expected a failed alarm write")
        } catch (_: IOException) {
            assertEquals(selected, subject.time.first())
            assertEquals(originalSlot, preferences.settings.first().scheduledAt)
            assertNotNull(pending(NotificationScheduler.retryCode))
        }
        subject.setTime(selected)
        assertEquals(now.withHour(10).toInstant().toEpochMilli(), preferences.settings.first().scheduledAt)
        assertNull(pending(NotificationScheduler.retryCode))
        assertNotNull(pending())
    }

    @Test
    fun failedRearmAfterDeliverySchedulesRecoveryWithoutReplayingTheNotification() = runBlocking {
        repository.addPair(pair())
        now = now.withHour(10)
        val failing = object : DataStore<Preferences> by store {
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
                throw IOException("cannot persist next slot")
            }
        }
        val broken = ReminderManager(context, database, ReminderPreferences(failing)) { now }
        receiver.handle(Intent(actionReminder), broken)
        expectNotifications(leftLensNotificationId)
        assertNotNull(pending(NotificationScheduler.retryCode))
        notifications.cancel(leftLensNotificationId)
        expectNotifications()
        receiver.handle(Intent(actionReminder), manager)
        expectNotifications()
        assertNull(pending(NotificationScheduler.retryCode))
        assertEquals(now.plusDays(1).withHour(9).toInstant().toEpochMilli(), preferences.settings.first().scheduledAt)
    }

    @Test
    fun permissionControlsSchedulingAndDelivery() = runBlocking {
        assertEquals(!denied, NotificationsHelper(context).enabled())
        repository.addPair(pair())
        assertEquals(!denied, pending() != null)
        now = now.withHour(9)
        manager.refresh()
        if (denied) {
            assertNull(active().leftLens.remindedOn)
            assertNull(preferences.settings.first().scheduledAt)
            expectNotifications()
        } else {
            assertEquals("2032-01-08", active().leftLens.remindedOn)
            expectNotifications(leftLensNotificationId)
        }
    }

    @Test
    fun separateRemindersRepeatUntilSilencedWithoutChangingHistory() = runBlocking {
        repository.addPair(pair())
        val first = active()
        assertEquals(LocalTime.of(9, 0), manager.time.first())
        assertEquals(now.withHour(9).toInstant().toEpochMilli(), preferences.settings.first().scheduledAt)
        manager.refresh()
        expectNotifications()
        now = now.withHour(10)
        manager.refresh()
        expectNotifications(leftLensNotificationId)
        assertNull(active().rightLens.remindedOn)
        assertEquals(now.plusDays(1).withHour(9).toInstant().toEpochMilli(), preferences.settings.first().scheduledAt)

        notifications.cancel(leftLensNotificationId)
        expectNotifications()
        manager.refresh()
        expectNotifications()
        now = now.plusDays(1)
        manager.refresh()
        expectNotifications(leftLensNotificationId)
        assertEquals("2032-01-09", active().leftLens.remindedOn)
        val key = notifications.activeNotifications.single { it.id == leftLensNotificationId }
            .notification.extras.getString(reminderKey)
        receiver.handle(Intent(actionSilence).putExtra(reminderKey, requireNotNull(key)), manager)
        expectNotifications()
        val saved = active()
        assertEquals(first.pair.id, saved.pair.id)
        assertTrue(saved.leftLens.reminderMuted)
        assertFalse(saved.rightLens.reminderMuted)
        assertNull(saved.leftLens.endDate)
        assertNull(saved.rightLens.endDate)
        now = now.withDayOfMonth(15)
        manager.refresh()
        expectNotifications(rightLensNotificationId)
        assertEquals("2032-01-09", active().leftLens.remindedOn)
    }

    @Test
    fun sharedSilenceSurvivesReconciliationButNotReplacementOrChangedExpiry() = runBlocking {
        repository.addPair(pair(Duration.weekly))
        now = now.withHour(9)
        manager.refresh()
        expectNotifications(lensesNotificationId)
        val old = active()
        val key = old.reminders().single().key
        receiver.handle(Intent(actionSilence).putExtra(reminderKey, key), manager)
        assertTrue(active().leftLens.reminderMuted)
        assertTrue(active().rightLens.reminderMuted)
        assertNull(pending())
        expectNotifications()

        repository.editActivePair(pair(Duration.monthly, old.pair.id))
        assertTrue(active().leftLens.reminderMuted)
        assertFalse(active().rightLens.reminderMuted)
        assertNotNull(pending())
        repository.addPair(pair(Duration.weekly))
        receiver.handle(Intent(actionSilence).putExtra(reminderKey, key), manager)
        assertNotEquals(old.pair.id, active().pair.id)
        assertFalse(active().leftLens.reminderMuted)
        assertFalse(active().rightLens.reminderMuted)
        repository.deactivateActiveLenses()
        manager.refresh()
        assertNull(pending())
        assertNull(preferences.settings.first().scheduledPair)
        expectNotifications()
    }

    @Test
    fun restoresTheSelectedTimeAfterLegacyAlarmBootOrZoneChange() = runBlocking {
        val old = PendingIntent.getBroadcast(
            context, leftLensNotificationId, Intent(context, NotificationsBroadcastReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        requireNotNull(context.getSystemService(AlarmManager::class.java)).setRepeating(
            AlarmManager.RTC, now.toInstant().toEpochMilli(), AlarmManager.INTERVAL_DAY, old
        )
        repository.addPair(pair())
        assertNull(pending(leftLensNotificationId, null))
        manager.setTime(LocalTime.of(17, 25))
        val restarted = ReminderManager(context, database, preferences) { now }
        for (event in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) {
            NotificationScheduler(context).schedule(null)
            assertNull(pending())
            receiver.handle(Intent(event), restarted)
            assertNotNull(pending())
            assertEquals(now.withHour(17).withMinute(25).toInstant().toEpochMilli(), preferences.settings.first().scheduledAt)
        }
        now = now.withZoneSameInstant(ZoneId.of("Asia/Shanghai"))
        receiver.handle(Intent(Intent.ACTION_TIMEZONE_CHANGED), restarted)
        assertNotNull(pending())
        assertEquals(now.withHour(17).withMinute(25).toInstant().toEpochMilli(), preferences.settings.first().scheduledAt)
        now = now.withHour(18)
        receiver.handle(Intent(actionReminder), restarted)
        expectNotifications(leftLensNotificationId)
        repository.deactivateActiveLenses()
        expectNotifications()
    }
}
