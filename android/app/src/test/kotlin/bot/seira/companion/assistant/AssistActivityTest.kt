package bot.seira.companion.assistant

import android.Manifest
import android.app.Application
import android.app.KeyguardManager
import android.app.role.RoleManager
import android.content.Intent
import android.provider.Settings
import bot.seira.companion.MainActivity
import bot.seira.companion.notifications.LocalNotificationPoster
import bot.seira.companion.tile.TalkIntents
import bot.seira.companion.widget.WidgetSnapshot
import bot.seira.companion.widget.WidgetSnapshotStore
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AssistActivityTest {
    private lateinit var context: Application

    @BeforeTest
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test
    fun `android finds seira as an assistant app`() {
        val found = context.packageManager.resolveActivity(Intent(Intent.ACTION_ASSIST).setPackage(context.packageName), 0x00010000)

        assertEquals(AssistActivity::class.java.name, assertNotNull(found).activityInfo.name)
        assertTrue(found.activityInfo.exported)
    }

    @Test
    fun `the gesture only opens the app and drops what came with the intent`() {
        val sent = Intent(Intent.ACTION_ASSIST)
            .putExtra(Intent.EXTRA_ASSIST_PACKAGE, "com.example.bank")
            .putExtra(LocalNotificationPoster.EXTRA_BOT_ID, "other-bot")
            .putExtra(LocalNotificationPoster.EXTRA_THREAD_ID, "other-thread")
        val activity = Robolectric.buildActivity(AssistActivity::class.java, sent).create().get()

        val opened = assertNotNull(shadowOf(activity).nextStartedActivity)
        // The launcher alias, which opens MainActivity.
        val target = context.packageManager.getActivityInfo(assertNotNull(opened.component), 0)
        assertEquals(MainActivity::class.java.name, target.targetActivity ?: target.name)
        assertFalse(opened.hasExtra(Intent.EXTRA_ASSIST_PACKAGE))
        assertNull(opened.getStringExtra(LocalNotificationPoster.EXTRA_BOT_ID))
        assertTrue(opened.action != TalkIntents.ACTION_TALK)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `another app cannot start dictation when seira is not the assistant`() {
        WidgetSnapshotStore.forContext(context).write(
            WidgetSnapshot(writtenAt = 1, connectionId = "c", chief = WidgetSnapshot.Chief("chief", "Seira", threadId = "chief-thread")),
        )
        fun gesture() = Robolectric.buildActivity(AssistActivity::class.java, Intent(Intent.ACTION_ASSIST)).create()

        gesture()
        assertNull(AssistDictation.requests.value)

        val roles = shadowOf(context.getSystemService(RoleManager::class.java))
        roles.addAvailableRole(RoleManager.ROLE_ASSISTANT)
        roles.addHeldRole(RoleManager.ROLE_ASSISTANT)
        gesture()
        assertEquals("chief-thread", AssistDictation.requests.value?.threadId)
        assertTrue(AssistDictation.take("chief-thread"))
    }

    /** Seira is the assistant, may use the microphone and knows its chief of staff. */
    private fun ready() {
        WidgetSnapshotStore.forContext(context).write(
            WidgetSnapshot(writtenAt = 1, connectionId = "c", chief = WidgetSnapshot.Chief("chief", "Seira", threadId = "chief-thread")),
        )
        shadowOf(context).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val roles = shadowOf(context.getSystemService(RoleManager::class.java))
        roles.addAvailableRole(RoleManager.ROLE_ASSISTANT)
        roles.addHeldRole(RoleManager.ROLE_ASSISTANT)
    }

    @Test
    fun `the gesture shows the panel over the app, and the gesture again or leaving closes it`() {
        ready()
        val again = Robolectric.buildActivity(AssistActivity::class.java, Intent(Intent.ACTION_ASSIST)).setup()
        assertNull(shadowOf(again.get()).nextStartedActivity)
        assertFalse(again.get().isFinishing)
        again.newIntent(Intent(Intent.ACTION_ASSIST))
        assertTrue(again.get().isFinishing)

        // The running app has no computer, and cleared the saved chief.
        ready()
        val left = Robolectric.buildActivity(AssistActivity::class.java, Intent(Intent.ACTION_ASSIST)).setup()
        left.pause()
        assertFalse(left.get().isFinishing)
        left.stop()
        assertTrue(left.get().isFinishing)
    }

    @Test
    fun `on a locked phone the panel waits for the unlock`() {
        ready()
        val keyguard = shadowOf(context.getSystemService(KeyguardManager::class.java))
        keyguard.setKeyguardLocked(true)
        val panel = Robolectric.buildActivity(AssistActivity::class.java, Intent(Intent.ACTION_ASSIST)).create().start().stop()
        assertFalse(panel.get().isFinishing)
        keyguard.setKeyguardLocked(false)
        panel.restart().start().resume().pause().stop()
        assertTrue(panel.get().isFinishing)
    }

    @Test
    fun `one chat takes a fresh request once`() {
        AssistDictation.request("a", now = 100)
        assertFalse(AssistDictation.take("b", now = 100))
        assertTrue(AssistDictation.take("a", now = 200))
        assertFalse(AssistDictation.take("a", now = 200))
        AssistDictation.request("a", now = 100)
        assertFalse(AssistDictation.take("a", now = 60_000))
    }

    @Test
    fun `settings knows when seira holds the role`() {
        val roles = shadowOf(context.getSystemService(RoleManager::class.java))
        assertFalse(DefaultAssistant.available(context))
        roles.addAvailableRole(RoleManager.ROLE_ASSISTANT)
        assertTrue(DefaultAssistant.available(context))

        assertFalse(DefaultAssistant.isSeira(context))
        roles.addHeldRole(RoleManager.ROLE_ASSISTANT)
        assertTrue(DefaultAssistant.isSeira(context))
    }

    @Test
    @Config(sdk = [28])
    fun `before android 10 the secure setting names the assistant`() {
        assertTrue(DefaultAssistant.available(context))
        assertFalse(DefaultAssistant.isSeira(context))
        Settings.Secure.putString(context.contentResolver, DefaultAssistant.LEGACY_SETTING, "com.other/.Assist")
        assertFalse(DefaultAssistant.isSeira(context))
        Settings.Secure.putString(
            context.contentResolver,
            DefaultAssistant.LEGACY_SETTING,
            "${context.packageName}/${AssistActivity::class.java.name}",
        )
        assertTrue(DefaultAssistant.isSeira(context))
    }

    @Test
    fun `the row opens the system page or the general page`() {
        DefaultAssistant.openSystemPage(context)
        assertEquals(Settings.ACTION_VOICE_INPUT_SETTINGS, shadowOf(context).nextStartedActivity?.action)

        shadowOf(context).checkActivities(true)
        DefaultAssistant.openSystemPage(context)
        assertNull(shadowOf(context).nextStartedActivity)
    }
}
