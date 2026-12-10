package cc.joycreator.joybrush.android.handoff

import android.content.Context
import android.content.Intent
import java.io.File

/**
 * AVA-k: a picture painted in JoyBrush for another room goes back to it, Studio's DOOR-4 return made generic. The room
 * that opens JoyBrush puts three extras on the drawing's open intent ([withReturn] does it); JoyBrush's Export menu then
 * shows "Back to <label>", writes the drawing's page as a PNG with transparency (no paper) and starts the receiver.
 *
 * Going out, on JoyBrush's intent:
 * - [EXTRA_RECEIVER]: the receiving activity's class name, in this app ("com.fadcam....AvatarPartReturnActivity");
 * - [EXTRA_TOKEN]: whatever the room needs to find its part again (opaque to JoyBrush, handed back unchanged);
 * - [EXTRA_LABEL]: the room's name for the row ("Avatar" makes "Back to Avatar").
 *
 * Coming back, on the receiver's intent: [EXTRA_PNG] the absolute path of the PNG, alone in its own folder under
 * JoyBrush's cache (the receiver copies it and deletes that folder), and [EXTRA_TOKEN] as given. Studio's own return
 * ([StudioReturn]) stays as it is.
 */
object PartReturn {
    const val EXTRA_RECEIVER = "joybrush_return_receiver"
    const val EXTRA_TOKEN = "joybrush_return_token"
    const val EXTRA_LABEL = "joybrush_return_label"
    const val EXTRA_PNG = "joybrush_return_png"

    /** The return a drawing's open intent asks for, or null when it asks for none. */
    class Ask(val receiver: String, val token: String, val label: String)

    @JvmStatic
    fun read(intent: Intent?): Ask? {
        val receiver = intent?.getStringExtra(EXTRA_RECEIVER)?.takeIf { it.isNotEmpty() } ?: return null
        val token = intent.getStringExtra(EXTRA_TOKEN) ?: ""
        val label = intent.getStringExtra(EXTRA_LABEL)?.takeIf { it.isNotBlank() } ?: "where it came from"
        return Ask(receiver, token, label)
    }

    /** For the sending room: [open] (a drawing's open intent, e.g. from StudioReturn.drawingFromFrame's way) returns there. */
    @JvmStatic
    fun withReturn(open: Intent, receiverClass: String, token: String, label: String): Intent =
        open.putExtra(EXTRA_RECEIVER, receiverClass).putExtra(EXTRA_TOKEN, token).putExtra(EXTRA_LABEL, label)

    /** The intent that hands [png] back. */
    @JvmStatic
    fun handBack(context: Context, ask: Ask, png: File): Intent = Intent().setClassName(context.packageName, ask.receiver)
        .putExtra(EXTRA_PNG, png.absolutePath)
        .putExtra(EXTRA_TOKEN, ask.token)
}
