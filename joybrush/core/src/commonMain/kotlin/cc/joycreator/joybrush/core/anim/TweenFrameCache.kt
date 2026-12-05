package cc.joycreator.joybrush.core.anim

/** STUB (failing-first). */
class TweenFrameCache<K : Any, V : Any>(
    private val budgetBytes: Long,
    private val bytesOf: (V) -> Long,
    private val release: (V) -> Unit,
) {
    val heldBytes: Long get() = -1L
    fun get(key: K): V? = null
    fun put(key: K, value: V): Boolean = true
    fun show(key: K?) {}
    fun clear() {}
}
