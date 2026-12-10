package do_.linux.lindo

import do_.linux.lindo.ui.extractFootnotesFromHtml
import do_.linux.lindo.ui.hasLikelyFootnoteMarkup
import do_.linux.lindo.ui.resolveFootnoteForAnchor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CpuOptimizationUnitRegressionTest {

    @Test
    fun footnoteFastPathSkipsCodePostsContainingFn() {
        val rustPost = """
            <p>Rust 示例代码：</p>
            <pre><code class="lang-rust">fn main() {
                let fn_ptr = helper;
                println!("hello");
            }
            fn helper(x: i32) -&gt; i32 { x + 1 }</code></pre>
        """.trimIndent()
        assertFalse(hasLikelyFootnoteMarkup(rustPost), "Rust `fn main()` must skip Jsoup footnote parsing")
        assertTrue(extractFootnotesFromHtml(rustPost).isEmpty())

        val jsPythonPost = """
            <p>Calling <code>fn()</code> and <code>def fn_render(): pass</code> in plain prose.</p>
        """.trimIndent()
        assertFalse(hasLikelyFootnoteMarkup(jsPythonPost), "Generic `fn` tokens must skip Jsoup footnote parsing")
        assertTrue(extractFootnotesFromHtml(jsPythonPost).isEmpty())
    }

    @Test
    fun footnoteParserStillExtractsRealDiscourseFootnotes() {
        val discourseHtml = """
            <p>正文引用<sup class="footnote-ref"><a href="#fn1" id="fnref1">[1]</a></sup></p>
            <section class="footnotes">
              <ol class="footnotes-list">
                <li id="fn1" class="footnote-item"><p>第一条真实脚注 <a href="#fnref1" class="footnote-backref">↩︎</a></p></li>
              </ol>
            </section>
        """.trimIndent()
        assertTrue(hasLikelyFootnoteMarkup(discourseHtml))
        val parsed = extractFootnotesFromHtml(discourseHtml)
        val fn1 = resolveFootnoteForAnchor(parsed, "#fn1")
        assertNotNull(fn1)
        assertEquals("脚注 [1]", fn1.label)
        assertEquals("第一条真实脚注", fn1.text)

        val singleQuotedHtml = """<ol><li id='fn2'><p>单引号脚注内容</p></li></ol>"""
        assertTrue(hasLikelyFootnoteMarkup(singleQuotedHtml))
        val parsedSingle = extractFootnotesFromHtml(singleQuotedHtml)
        val fn2 = resolveFootnoteForAnchor(parsedSingle, "#fn2")
        assertNotNull(fn2)
        assertEquals("单引号脚注内容", fn2.text)
    }
}
