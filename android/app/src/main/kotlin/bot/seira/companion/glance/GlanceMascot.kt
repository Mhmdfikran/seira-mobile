package bot.seira.companion.glance

import android.content.Context
import android.graphics.Bitmap
import bot.seira.companion.character.CarvedAvatarSnapshot
import bot.seira.companion.core.Bot
import bot.seira.companion.core.GlanceState
import bot.seira.companion.core.SeiraLook
import bot.seira.companion.shortcuts.BotIcons
import bot.seira.companion.shortcuts.BotIdentity
import bot.seira.companion.ui.CharacterMood

/** The carved mascot head, in the mood of the state, for a bot that has no photo. */
object GlanceMascot {
    private const val SIZE_PX = 192

    internal fun moodOf(state: GlanceState): CharacterMood = when (state) {
        GlanceState.WORKING -> CharacterMood.WORKING
        GlanceState.NEEDS -> CharacterMood.SURPRISED
        GlanceState.QUESTION -> CharacterMood.CURIOUS
        GlanceState.FAILED -> CharacterMood.SAD
        GlanceState.DONE -> CharacterMood.HAPPY
    }

    fun render(context: Context, bot: Bot, state: GlanceState): Bitmap {
        val identity = BotIdentity.of(bot)
        val look = SeiraLook.of(identity.mascotBody, identity.color, accessories = identity.mascotAccessories)
        val head = CarvedAvatarSnapshot.render(context, look.hair, look.color, look.accessories, SIZE_PX, moodOf(state))
        return BotIcons.circle(null, bot.name, identity.color, SIZE_PX, head)
    }
}
