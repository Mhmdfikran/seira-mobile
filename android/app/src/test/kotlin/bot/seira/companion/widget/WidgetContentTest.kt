package bot.seira.companion.widget

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import bot.seira.companion.R
import bot.seira.companion.widget.WidgetFixture.NOW
import kotlin.test.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetContentTest {
    private val context get() = RuntimeEnvironment.getApplication() as Application
    private val face = { _: WidgetSnapshot.Row -> Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888) }
    private val big = DpSize(300.dp, 200.dp)

    private fun s(id: Int) = context.getString(id)

    private fun model(
        snapshot: WidgetSnapshot?,
        feedback: (String) -> WidgetFeedback.State? = { null },
        latestChip: WidgetFeedback.State? = null,
    ) = WidgetModel(snapshot, NOW, face, feedback, latestChip)

    private fun approval() = WidgetFixture.row().copy(
        ask = WidgetSnapshot.Ask(WidgetSnapshot.AskKind.APPROVAL, "request-1", "Run a command", "git push"),
    )

    private fun question() = WidgetFixture.row().copy(
        ask = WidgetSnapshot.Ask(WidgetSnapshot.AskKind.QUESTION, "request-2", "Which branch?", "", listOf("main", "dev")),
    )

    private fun routine(id: String, name: String, at: Long) = WidgetSnapshot.RoutineRow(id, name, "bot-1", "Scout", nextRunAt = at, schedule = "Every day")

    @Test
    fun `Needs you shows Deny Allow once and Open chat for an approval that fits`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(big)
        provideComposable { NeedsYouContent(model(WidgetFixture.snapshot(listOf(approval())))) }

        onNode(hasText(s(R.string.glance_deny))).assertExists()
        onNode(hasText(s(R.string.glance_allow_once))).assertExists()
        onNode(hasText(s(R.string.glance_open_chat))).assertExists()
        onNode(hasText("git push")).assertExists()
    }

    @Test
    fun `Needs you hides Allow once when the whole text does not fit the widget`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(300.dp, 110.dp))
        provideComposable { NeedsYouContent(model(WidgetFixture.snapshot(listOf(approval())))) }

        onNode(hasText(s(R.string.glance_allow_once))).assertDoesNotExist()
        onNode(hasText(s(R.string.widget_open_to_answer))).assertExists()
        onNode(hasText(s(R.string.glance_deny))).assertExists()
        onNode(hasText(s(R.string.glance_open_chat))).assertExists()
    }

    @Test
    fun `Needs you shows the options of a question and never Allow once`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(big)
        provideComposable { NeedsYouContent(model(WidgetFixture.snapshot(listOf(question())))) }

        onNode(hasText("main")).assertExists()
        onNode(hasText("dev")).assertExists()
        onNode(hasText(s(R.string.glance_allow_once))).assertDoesNotExist()
        onNode(hasText(s(R.string.glance_open_chat))).assertExists()
    }

    @Test
    fun `Needs you keeps Open chat and says Could not send after a failed answer`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(big)
        val failed = { target: String -> if (target == WidgetFeedback.ask("request-1")) WidgetFeedback.State.FAILED else null }
        provideComposable { NeedsYouContent(model(WidgetFixture.snapshot(listOf(approval())), failed)) }

        onNode(hasText(s(R.string.glance_could_not_send))).assertExists()
        onNode(hasText(s(R.string.glance_open_chat))).assertExists()
    }

    @Test
    fun `Needs you is quiet when nothing asks and says to pair when unpaired`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(big)
        provideComposable { NeedsYouContent(model(WidgetFixture.snapshot(listOf(WidgetFixture.working())))) }
        onNode(hasText(s(R.string.widget_all_quiet))).assertExists()
    }

    @Test
    fun `an unpaired phone shows the pair line on every widget`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(big)
        provideComposable {
            androidx.glance.layout.Column {
                CrewContent(model(null))
                TodayContent(model(null))
                QuickTaskContent(model(null))
                RoutinesContent(model(null))
            }
        }

        onAllNodes(hasText(s(R.string.widget_open_to_pair))).assertCountEquals(4)
    }

    @Test
    fun `Today shows the three numbers and the New task field`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(DpSize(250.dp, 200.dp))
        val snapshot = WidgetFixture.snapshot(listOf(approval(), WidgetFixture.working())).copy(routinesToday = 4)
        provideComposable { TodayContent(model(snapshot)) }

        onNode(hasText(s(R.string.widget_today_working))).assertExists()
        onNode(hasText(s(R.string.widget_today_waiting))).assertExists()
        onNode(hasText(s(R.string.widget_today_routines))).assertExists()
        onNode(hasText("4")).assertExists()
        onNode(hasText(s(R.string.widget_new_task))).assertExists()
    }

    @Test
    fun `Quick task shows the last prompts as chips and the result of the last send`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(QuickTaskWidget.TWO_ROWS)
        val snapshot = WidgetFixture.snapshot().copy(prompts = listOf(WidgetSnapshot.Prompt("Fix the build", "bot-1", "Scout")))
        provideComposable { QuickTaskContent(model(snapshot, latestChip = WidgetFeedback.State.SENT)) }

        onNode(hasText("Fix the build")).assertExists()
        onNode(hasText(s(R.string.widget_sent))).assertExists()
    }

    @Test
    fun `Quick task shows 80 characters and an ellipsis for a long prompt`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(QuickTaskWidget.TWO_ROWS)
        val long = "abcdefghij".repeat(12)
        val snapshot = WidgetFixture.snapshot().copy(prompts = listOf(WidgetSnapshot.Prompt(long, "bot-1", "Scout")))
        provideComposable { QuickTaskContent(model(snapshot)) }

        onNode(hasText(long.take(80) + "…")).assertExists()
    }

    @Test
    fun `Quick task says Could not send when a chip failed`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(QuickTaskWidget.TWO_ROWS)
        val snapshot = WidgetFixture.snapshot().copy(prompts = listOf(WidgetSnapshot.Prompt("Fix the build", "bot-1", "Scout")))
        provideComposable { QuickTaskContent(model(snapshot, latestChip = WidgetFeedback.State.FAILED)) }

        onNode(hasText(s(R.string.widget_send_failed))).assertExists()
        onNode(hasText("Fix the build")).assertExists()
    }

    @Test
    fun `Routines shows the next routine with Run now and the later ones when wide`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(RoutinesWidget.WIDE)
        val snapshot = WidgetFixture.snapshot().copy(
            routines = listOf(routine("r1", "Nightly", NOW + 600_000), routine("r2", "Weekly", NOW + 7_200_000)),
        )
        provideComposable { RoutinesContent(model(snapshot)) }

        onNode(hasText("Nightly")).assertExists()
        onNode(hasText("Weekly")).assertExists()
        onNode(hasText(s(R.string.routine_run_now))).assertExists()
    }

    @Test
    fun `Routines says Could not start after a failed Run now and keeps the button`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(RoutinesWidget.SMALL)
        val snapshot = WidgetFixture.snapshot().copy(routines = listOf(routine("r1", "Nightly", NOW + 600_000)))
        val failed = { target: String -> if (target == WidgetFeedback.routine("r1")) WidgetFeedback.State.FAILED else null }
        provideComposable { RoutinesContent(model(snapshot, failed)) }

        onNode(hasText(s(R.string.routine_could_not_start))).assertExists()
        onNode(hasText(s(R.string.routine_run_now))).assertExists()
    }

    @Test
    fun `Routines says so when none is planned`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(RoutinesWidget.SMALL)
        provideComposable { RoutinesContent(model(WidgetFixture.snapshot())) }

        onNode(hasText(s(R.string.widget_routines_none))).assertExists()
    }

    @Test
    fun `Crew shows the working bots`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(big)
        provideComposable { CrewContent(model(WidgetFixture.snapshot(listOf(WidgetFixture.working().copy(name = "Maren"))))) }

        onNode(hasText("Maren")).assertExists()
    }
}
