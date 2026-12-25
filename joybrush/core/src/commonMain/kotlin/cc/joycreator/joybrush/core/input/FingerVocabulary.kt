package cc.joycreator.joybrush.core.input

/** JB-FINGERS: the words [FingerWords] knows. A sentence with any other word in it is about something else. */
internal object FingerVocabulary {

    /** How a person says each job, the narrow ones first: "the last brush" is not the brush's size. */
    val SAID: Map<FingerJob, String> = linkedMapOf(
        FingerJob.HARDNESS to "\\b(hard|harder|hardness|soft|softer|softness|crisp|crispness|edge|edges|sharpness|blur|blurry|blurriness)\\b",
        FingerJob.LAYER_OPACITY to "\\b(opacity|opaque|fade|fades|fading|see through|transparent|transparency)\\b",
        FingerJob.PICK_COLOUR to "\\b(pick|picks|picking|take|takes|grab|grabs|sample|samples|get|gets)\\b.*\\bcolou?rs?\\b|\\beye ?dropper\\b|\\bcolou?r (pick|picker|picks)\\b",
        FingerJob.LAST_COLOUR to "\\b(last|previous|other|swap|swaps|switch|back)\\b.*\\bcolou?rs?\\b|\\bcolou?rs? (i (had|used) )?before\\b",
        FingerJob.LAST_TOOL to "\\b(last|previous|other|swap|swaps|switch|back)\\b.*\\b(tool|tools|brush|brushes)\\b(?! size)|\\b(tool|brush) (i (had|used) )?before\\b",
        FingerJob.NEXT_MODE to "\\b(next|switch|change|swap)( to)?( the| my)?( next)? modes?\\b",
        FingerJob.HIDE to "\\b(hide|hides|hiding|clear|clears|disappear|vanish)\\b|\\b(show|shows|toggle) (the |my )?(buttons|tools|menus?|ui|interface)\\b",
        FingerJob.WHOLE_PAGE to "\\b(whole|entire|full|fit|fits)\\b.*\\b(page|canvas|picture|screen)\\b|\\bfit(s)? (it )?to (the )?screen\\b",
        FingerJob.UNDO to "\\bundo(es|ing)?\\b",
        FingerJob.REDO to "\\bredo(es|ing)?\\b",
        FingerJob.HISTORY to "\\b(history|time|undo|undoing|redo|redoing|back and forth|steps)\\b",
        FingerJob.SELECT to "\\bselect(s|ing|ion)?\\b|\\blasso\\b",
        FingerJob.NUDGE to "\\bnudg(e|es|ing)\\b|\\bpush(es|ing)?( the| my)? lines?\\b",
        FingerJob.MOVE_PAGE to "\\b(move|moves|moving|scroll|scrolls|scrolling|slide|slides|sliding|drag|drags|dragging)( around)?( the| my| a)? (page|canvas|paper|screen)\\b|\\bpan(s|ning)?\\b",
        FingerJob.BRUSH_SIZE to "\\b(size|sizes|bigger|smaller|thicker|thinner|thickness|width|wider|narrower|brush)\\b",
        FingerJob.ERASE to "\\b(erase|erases|eraser|erasing|rub|rubs)\\b",
        FingerJob.PAINT to "\\b(paint|draw)(s|ing)?\\b",
        FingerJob.NOTHING to "\\b(nothing|ignored?|disabled?)\\b|\\b(turn|turned|switch|switched|be) off\\b|\\boff$",
    )

    /** Other names for our modes. */
    val ALIASES = mapOf(
        FingerModes.PRESENT to "presenting|presentation|lecture|teaching|recording|screen recording",
        FingerModes.KIDS to "kid|child|children|toddlers?|kid's|kids'|children's",
        FingerModes.DRAW to "drawing|painting",
    )

    private const val I_AM = "(?:i'm|i am|im|i'll be|i'll|we're|we are|i will be)(?: just| about to| going to| gonna| doing| giving| starting| making| here to)*"
    private const val SHOWS = "(?:presenting|present|presentation|teaching|teach|lecturing|lecture|demoing|demo|recording|record|screen recording|screen sharing|sharing|share|talk|lesson|class)"
    private const val PAINTS = "(?:paint|paints|painting|draw|draws|drawing|play|playing|try|doodle|doodling|scribble|scribbling)"
    private const val LITTLE = "(?:the |my |our )?(?:kids?|child|children|toddlers?|little ones?|son|daughter|baby)"

    /** What someone says they are about to do, as a whole sentence, and the mode for it. */
    val INTENTS = mapOf(
        FingerModes.PRESENT to "^$I_AM (?:a |my |the )?(?:screen )?$SHOWS(?: (?:a |my |the )?(?:screen|lecture|lesson|class|talk|video|demo|presentation|recording))?(?: now| today| to (?:my |the )?(?:class|students))?$",
        FingerModes.KIDS to "^$LITTLE (?:(?:want|wants|would like|is|are|will|is going|are going|can|gets?)(?: to| here to)? )?(?:$PAINTS|here)(?: (?:here|too|with me|on this))?$|" +
            "^(?:this is |it's )?for $LITTLE(?: to $PAINTS)?$|^let $LITTLE $PAINTS$|^(?:it's )?$LITTLE turn$",
        FingerModes.DRAW to "^$I_AM (?:drawing|painting|draw|paint|sketching|sketch)(?: now| again| today)?$",
    )

    /** What people ask of a gesture that no gesture here does. */
    const val DOES = "(?:play|open|show|start|stop|copy|paste|delete|save|flip|close|export|duplicate|cut|bring|mirror|crop|share|take|add|insert|group|merge)"

    /** Every word a sentence about these settings may have. */
    val KNOWN: Set<String> = ("a an the my our your their its it it's that this these those them they i i'm me we is are be was were am has have had do does did doing done " +
        "to for of on in into at by with from and or but as so if when while until over than through between about both round what whatever which " +
        "make makes making let lets set sets change changes changing control controls adjust adjusts use uses using used give gives want wants would like could can should will need get gets got put puts turn turns turning turned " +
        "switch switches switched work works mean go goes going start keep back again always only just instead also too now please anymore any more less every all each other another something way ways job thing things " +
        "one two three four five six ten single 1 2 3 4 5 6 10 finger fingers finger's fingertip gesture gestures touch touches touching little " +
        "tap taps tapping tapped double twice quick quickly hold holds holding held press presses pressing long still rest resting down up upwards downwards upward downward vertical vertically " +
        "side sides sideways sidewards across left right horizontal horizontally direction drag drags dragging swipe swipes swiping slide slides sliding scroll scrolls scrolling pull pulls pulling move moves moving push pushes pushing " +
        "nothing off no not don't dont doesn't shouldn't can't stop stops never disable disabled ignore ignored lock locks locked locking unlock unlocks unlocked enable allow without prevent " +
        "paint paints painting draw draws drawing page canvas paper screen pan pans panning around select selects selecting selection lasso nudge nudges nudging line lines " +
        "pick picks picking picker take takes grab grabs sample samples eyedropper eye dropper color colour colors colours under undo undoes undoing redo redoes redoing hide hides hiding disappear vanish show shows toggle clear clears buttons button tools tool menu menus ui interface everything " +
        "next mode modes profile last previous swap swaps before size sizes bigger smaller thicker thinner thickness width wider narrower brush brushes brush's travel travels travelling traveling time history forth step steps forward forwards backward backwards " +
        "hard harder hardness soft softer softness crisp crispness edge edges sharpness blur blurry blurriness opacity opaque fade fades fading see transparency transparent layer layer's erase erases eraser erasing rub rubs end top " +
        "whole entire full fit fits picture " +
        "rotate rotates rotating rotation twist twists twisting spin spins spinning zoom zooms zooming pinch pinches pinching " +
        "pen pen's stylus knife flip flips reset default defaults normal how came setting settings longer shorter quicker faster slower sooner later slow").split(' ').toSet()
}
