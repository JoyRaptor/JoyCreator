package cc.joycreator.joybrush.androidkit.gl

/** The real constructor's narrow driver seam, so faults exercise its actual ownership flow. */
internal interface GlProgramDriver {
    fun current(): Boolean
    fun createShader(type: Int): Int
    fun compile(shader: Int, source: String)
    fun shaderCompiled(shader: Int): Boolean
    fun shaderLog(shader: Int): String
    fun createProgram(): Int
    fun attach(program: Int, shader: Int)
    fun link(program: Int)
    fun linked(program: Int): Boolean
    fun programLog(program: Int): String
    fun deleteShader(shader: Int)
    fun deleteProgram(program: Int)
    /** The driver's identity for program binaries (vendor, renderer, version, build); null = binaries unsupported. */
    fun binaryIdentity(): String? = null
    /** Asks the driver to keep the binary retrievable; before link. */
    fun hintRetrievable(program: Int) {}
    fun loadBinary(program: Int, binary: GlProgramBinary) {}
    fun binaryOf(program: Int): GlProgramBinary? = null
}

internal object GlProgramConstruction {
    fun build(
        vertex: String, fragment: String, label: String, driver: GlProgramDriver,
        store: GlProgramBinaryStore? = GlProgramBinaries.active(),
    ): Int = build(listOf(Stage(0x8B31, "vertex", vertex), Stage(0x8B30, "fragment", fragment)), label, driver, store)

    /** A compute program: one stage, owned, cached and rolled back as the others are. */
    fun buildCompute(source: String, label: String, driver: GlProgramDriver, store: GlProgramBinaryStore? = GlProgramBinaries.active()): Int =
        build(listOf(Stage(0x91B9, "compute", source)), label, driver, store)

    private class Stage(val type: Int, val name: String, val source: String)

    private fun build(stages: List<Stage>, label: String, driver: GlProgramDriver, store: GlProgramBinaryStore?): Int {
        val owned = GlInitOwnership(driver::current, { kind, name ->
            when (kind) {
                GlInitOwnership.Kind.SHADER -> driver.deleteShader(name)
                GlInitOwnership.Kind.PROGRAM -> driver.deleteProgram(name)
                else -> error("Unexpected shader construction resource")
            }
        }, programs = 1, shaders = stages.size)
        try {
            check(driver.current()) { "No current context for program $label" }
            val key = store?.let { driver.binaryIdentity()?.let { id -> GlProgramBinaries.key(id, stages[0].source, stages.getOrNull(1)?.source ?: "") } }
            val saved = key?.let { store.read(it) }
            if (saved != null) {
                // MED-d: the driver's own binary from an earlier start; one it refuses is dropped and compiled again.
                val program = driver.createProgram()
                owned.programNames[0] = program
                check(program != 0) { "Could not create program ($label)" }
                driver.loadBinary(program, saved)
                check(driver.current()) { "Program context changed during initialization" }
                if (driver.linked(program)) {
                    owned.programNames[0] = 0
                    GlProgramBinaries.loaded++
                    return program
                }
                owned.programNames[0] = 0
                driver.deleteProgram(program)
                store.forget(key)
            }
            for ((i, stage) in stages.withIndex()) {
                val shader = driver.createShader(stage.type)
                owned.shaderNames[i] = shader
                check(shader != 0) { "Could not create shader ($label)" }
                driver.compile(shader, stage.source)
                check(driver.shaderCompiled(shader)) {
                    "compile failed ($label, ${stage.name}): ${driver.shaderLog(shader)}"
                }
            }
            val program = driver.createProgram()
            owned.programNames[0] = program
            check(program != 0) { "Could not create program ($label)" }
            for (shader in owned.shaderNames) driver.attach(program, shader)
            if (key != null) driver.hintRetrievable(program)
            driver.link(program)
            check(driver.linked(program)) { "link failed ($label): ${driver.programLog(program)}" }
            for (i in owned.shaderNames.indices) {
                check(driver.current()) { "Program context changed during initialization" }
                val shader = owned.shaderNames[i]
                owned.shaderNames[i] = 0
                driver.deleteShader(shader)
            }
            check(driver.current()) { "Program context changed during initialization" }
            owned.programNames[0] = 0 // Transfer only a fully linked program.
            GlProgramBinaries.compiled++
            if (key != null) driver.binaryOf(program)?.let { store.write(key, it) }
            return program
        } catch (failure: Throwable) {
            owned.rollback(failure)
            throw failure
        }
    }
}
