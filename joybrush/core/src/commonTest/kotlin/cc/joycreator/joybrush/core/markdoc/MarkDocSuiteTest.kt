package cc.joycreator.joybrush.core.markdoc

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * DOC-1 A0 under Gradle (the cloud jb-core run). The checks themselves are plain objects so the PC runner
 * (tools/jvm-harness/run-markdoc.sh, no Gradle) runs the very same ones.
 */
class MarkDocSuiteTest {
    @Test fun parse() { MarkDocParseTest.pass = 0; MarkDocParseTest.fail = 0; MarkDocParseTest.run(); assertEquals(0, MarkDocParseTest.fail, "parse checks failed (see output)") }
    @Test fun css() { DocCssTest.pass = 0; DocCssTest.fail = 0; DocCssTest.run(); assertEquals(0, DocCssTest.fail, "css/looks checks failed (see output)") }
    @Test fun layout() { DocLayoutTest.pass = 0; DocLayoutTest.fail = 0; DocLayoutTest.run(); assertEquals(0, DocLayoutTest.fail, "layout checks failed (see output)") }
}
