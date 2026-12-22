package cc.joycreator.joybrush.core.bench

/** The one line a probe writes so its result names the device without anyone's chat (PP-b). No serial or account. */
object DeviceLine {
    fun of(model: String?, soc: String?, renderer: String?, version: String?, ramMb: Long, api: Int): String {
        fun s(v: String?) = v?.takeIf { it.isNotBlank() } ?: "?"
        return "device: model=${s(model)} soc=${s(soc)} gl=${s(renderer)} glv=${s(version)} ram=${ramMb}MB api=$api"
    }
}
