package cc.joycreator.joybrush.core.chrome

/**
 * Is the board export sheet's "Include paper" box ticked before the person touches it? A file follows the drawing's
 * own paper setting. A send to Studio follows the remembered choice of the menu's "Send to Studio" (paper on until
 * turned off): without paper, dark lines land on Studio's black stage and cannot be seen. A drawing that came from
 * Studio goes back over its own picture, so it follows the drawing.
 */
object SendPaper {
    fun ticked(toStudio: Boolean, drawingIncludesPaper: Boolean, screenTransparent: Boolean,
               menuChoice: Boolean, cameFromStudio: Boolean): Boolean = when {
        screenTransparent -> false
        toStudio && !cameFromStudio -> menuChoice
        else -> drawingIncludesPaper
    }
}
