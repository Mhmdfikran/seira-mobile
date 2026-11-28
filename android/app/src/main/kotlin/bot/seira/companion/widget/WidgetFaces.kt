package bot.seira.companion.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import bot.seira.companion.character.CarvedAvatarSnapshot
import bot.seira.companion.shortcuts.BotIcons
import bot.seira.companion.ui.BotPalette
import bot.seira.companion.ui.CharacterMood
import java.io.File

/**
 * Small face pictures for the widgets, drawn once per look, mood and state ring and kept as PNG
 * files. A RemoteViews update has a bitmap memory budget, so a face stays at [SIZE_PX].
 */
class WidgetFaces(private val context: Context, private val directory: File) {
    constructor(context: Context, store: WidgetSnapshotStore) : this(context, store.facesDirectory)

    /** Draws and saves the face of every look in [rows] that has no file yet. */
    fun ensure(rows: List<WidgetSnapshot.Row>) {
        for (row in rows.distinctBy(::variant)) {
            val file = fileFor(row)
            if (file.isFile) continue
            directory.mkdirs()
            val bitmap = draw(row)
            val temp = File.createTempFile("face", ".tmp", directory)
            try {
                temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                if (!temp.renameTo(file)) temp.delete()
            } finally {
                temp.delete()
            }
        }
    }

    fun load(row: WidgetSnapshot.Row): Bitmap =
        fileFor(row).takeIf(File::isFile)?.let { BitmapFactory.decodeFile(it.path) } ?: ringed(dot(row.color), row.tone)

    fun fileFor(row: WidgetSnapshot.Row): File = File(directory, variant(row).replace(UNSAFE, "_") + ".png")

    private fun variant(row: WidgetSnapshot.Row) = "${row.lookKey}~${row.mood.orEmpty()}~${row.tone.name}"

    private fun draw(row: WidgetSnapshot.Row): Bitmap {
        val parts = row.lookKey.split("|")
        if (parts.firstOrNull() == "room") return ringed(dot(row.color), row.tone)
        val accessories = parts.getOrNull(2).orEmpty().split(",").filter(String::isNotBlank)
        val mood = CharacterMood.entries.firstOrNull { it.id == row.mood } ?: CharacterMood.IDLE
        val character = CarvedAvatarSnapshot.render(
            context, parts.getOrNull(0)?.takeIf(String::isNotBlank), row.color, accessories, SIZE_PX, mood,
        )
        return ringed(BotIcons.circle(null, row.name, row.color, SIZE_PX, character), row.tone)
    }

    /** The face inside a ring of the state colour. */
    private fun ringed(face: Bitmap, tone: WidgetTone): Bitmap {
        val out = Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tone.argb
            style = Paint.Style.STROKE
            strokeWidth = RING_PX
        }
        canvas.drawCircle(SIZE_PX / 2f, SIZE_PX / 2f, SIZE_PX / 2f - RING_PX / 2f, ring)
        val inset = RING_PX + GAP_PX
        canvas.drawBitmap(face, null, RectF(inset, inset, SIZE_PX - inset, SIZE_PX - inset), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    companion object {
        const val SIZE_PX = 96
        private const val RING_PX = 6f
        private const val GAP_PX = 3f
        private val UNSAFE = Regex("[^A-Za-z0-9._-]")

        fun dot(color: String): Bitmap {
            val out = Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = BotPalette.argb(color) }
            Canvas(out).drawCircle(SIZE_PX / 2f, SIZE_PX / 2f, SIZE_PX / 2f, paint)
            return out
        }
    }
}
