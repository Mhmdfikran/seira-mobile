package bot.seira.companion.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import bot.seira.companion.R
import bot.seira.companion.SeiraApp
import bot.seira.companion.core.Bot
import bot.seira.companion.core.Chat
import kotlinx.coroutines.launch

/** Lets the person pick the bot that a Bot widget follows. The widget stays off the screen until a bot is picked. */
class BotWidgetConfigActivity : ComponentActivity() {
    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appWidgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val bots = (application as? SeiraApp)?.session?.state?.value?.bots.orEmpty()
            .filter { it.hidden != true && it.name.isNotBlank() }
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(getString(R.string.widget_bot_config_title), style = MaterialTheme.typography.titleLarge)
                        if (bots.isEmpty()) {
                            Text(getString(R.string.widget_open_to_pair), modifier = Modifier.padding(top = 16.dp))
                        } else {
                            LazyColumn(modifier = Modifier.padding(top = 8.dp)) {
                                items(bots, key = { it.id }) { bot ->
                                    Text(
                                        bot.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.fillMaxWidth().clickable { choose(bot) }.padding(vertical = 14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun choose(bot: Bot) {
        BotWidgetChoice(this).save(
            appWidgetId,
            BotWidgetChoice.Pick(bot.id, bot.threadId, bot.name, bot.color, lookKey(Chat.BotChat(bot))),
        )
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        lifecycleScope.launch {
            try {
                val id = GlanceAppWidgetManager(this@BotWidgetConfigActivity).getGlanceIdBy(appWidgetId)
                WidgetRefresh.refresh(this@BotWidgetConfigActivity, BotWidget(), id)
            } catch (_: Exception) {
            }
            setResult(RESULT_OK, result)
            finish()
        }
    }
}
