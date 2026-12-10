import cc.joycreator.joybrush.core.markdoc.DocCssTest
import cc.joycreator.joybrush.core.markdoc.DocLayoutTest
import cc.joycreator.joybrush.core.markdoc.MarkDocParseTest

/** DOC-1 engine suites on the PC (the same checks the cloud jb-core run makes); exits 1 on any failure. */
fun main() {
    MarkDocParseTest.run()
    DocLayoutTest.run()
    DocCssTest.run()
    val pass = MarkDocParseTest.pass + DocLayoutTest.pass + DocCssTest.pass
    val fail = MarkDocParseTest.fail + DocLayoutTest.fail + DocCssTest.fail
    println("$pass passed, $fail failed")
    if (fail > 0) kotlin.system.exitProcess(1)
}
