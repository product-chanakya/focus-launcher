package app.focushome

import android.app.NotificationManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import app.focushome.data.HeldRow
import app.focushome.work.DigestWorker
import app.focushome.work.UsageSaveWorker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class WorkersTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun digestPostsOneSummaryNotification() {
        Shell.run("pm grant app.focushome android.permission.POST_NOTIFICATIONS")
        Shell.resetSettings { it.copy(screening = true) }
        val dao = Shell.app.db.dao()
        runBlocking {
            dao.markAllShown()
            val now = System.currentTimeMillis()
            dao.hold(HeldRow("t1", "com.android.shell", "Sale", "Big sale", now))
            dao.hold(HeldRow("t2", "com.android.shell", "News", "Headline", now))
        }
        val result = runBlocking { TestListenableWorkerBuilder<DigestWorker>(Shell.app).build().doWork() }
        assertEquals(ListenableWorker.Result.success(), result)

        val nm = ctx.getSystemService(NotificationManager::class.java)
        val posted = Shell.waitFor { nm.activeNotifications.any { it.id == 1001 } }
        assertTrue("Digest notification was not posted", posted)
        val n = nm.activeNotifications.first { it.id == 1001 }.notification
        assertEquals("2 notifications waiting", n.extras.getCharSequence("android.title")?.toString())
        assertNotNull("Digest has no tap action", n.contentIntent)

        nm.cancel(1001)
        runBlocking { dao.markAllShown() }
        Shell.resetSettings()
    }

    @Test fun usageSaveWritesTodaysSummary() {
        Shell.run("appops set app.focushome GET_USAGE_STATS allow")
        Shell.resetSettings { it.copy(budgetMinutes = 120) }
        val result = runBlocking { TestListenableWorkerBuilder<UsageSaveWorker>(Shell.app).build().doWork() }
        assertEquals(ListenableWorker.Result.success(), result)
        val row = runBlocking { Shell.app.db.dao().summary(LocalDate.now().toString()) }
        assertNotNull("No summary saved for today", row)
        assertEquals(120, row!!.budgetMinutes)
    }
}
