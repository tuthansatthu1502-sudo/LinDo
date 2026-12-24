package do_.linux.lindo.core.export

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TopicExportPlainTextTest {

    @Test
    fun cookedHtmlToPlainTextAndMarkdownPreserveCdnImageUrlsAndExcludeQuoteAvatar() {
        val html = """
            <h2>测试标题</h2>
            <p>第一段内容 <strong>加粗</strong> 与 <code>inline()</code> <img class="emoji" src="/images/emoji/smile.png" alt=":smile:"></p>
            <aside class="quote" data-username="alice" data-post="3">
              <div class="title"><img class="avatar" src="https://cdn.example/avatar/alice.png" alt="">alice:</div>
              <blockquote><p>引用正文</p></blockquote>
            </aside>
            <div class="lightbox-wrapper">
              <a class="lightbox" href="https://cdn.ldstatic.com/uploads/full-demo.png" title="demo">
                <img src="https://cdn.ldstatic.com/uploads/thumb-demo.png" data-full-src="https://cdn.ldstatic.com/uploads/cdn-full-demo.png" alt="截图">
                <div class="meta"><span class="filename">meta-only-label 1200x800</span></div>
              </a>
            </div>
            <p>外链：<a href="https://example.com/docs">查看文档</a></p>
            <pre><code class="language-kotlin">val answer = 42</code></pre>
            <ul><li>条目一</li><li>条目二</li></ul>
        """.trimIndent()

        val plain = TopicExportEngine.cookedHtmlToPlainText(html)
        assertTrue(plain.contains("测试标题"), "heading missing: $plain")
        assertTrue(plain.contains("第一段内容 加粗 与 inline()"), "paragraph missing: $plain")
        assertTrue(plain.contains("https://cdn.ldstatic.com/uploads/cdn-full-demo.png"), "full CDN image url missing: $plain")
        assertFalse(plain.contains("https://cdn.example/avatar/alice.png"), "quote avatar must be excluded: $plain")
        assertFalse(plain.contains("meta-only-label"), "lightbox meta must be excluded: $plain")
        assertTrue(plain.contains("@alice (#3):\n引用正文"), "quote text missing: $plain")
        assertTrue(plain.contains("查看文档 (https://example.com/docs)"), "link label + url missing: $plain")
        assertTrue(plain.contains("val answer = 42"), "code body missing: $plain")
        assertFalse(plain.contains("```"), "plain text must not wrap code fences: $plain")
        assertFalse(plain.contains("**"), "plain text must not contain bold markers: $plain")
        assertFalse(plain.contains("## "), "plain text must not contain heading markers: $plain")
        assertTrue(plain.contains("- 条目一\n- 条目二"), "list items missing: $plain")

        val md = TopicExportEngine.cookedHtmlToMarkdown(html)
        assertTrue(md.contains("## 测试标题"), "markdown heading missing: $md")
        assertTrue(md.contains("![截图](https://cdn.ldstatic.com/uploads/cdn-full-demo.png)"), "markdown CDN image missing: $md")
        assertTrue(md.contains("```kotlin\nval answer = 42\n```"), "markdown code fence missing: $md")
    }

    @Test
    fun cookedHtmlToPlainTextHandlesEmptyAndRelativeImages() {
        assertEquals("", TopicExportEngine.cookedHtmlToPlainText("   "))
        val plain = TopicExportEngine.cookedHtmlToPlainText("""<p>看图 <img src="/uploads/default/pic.png" alt="示意图"></p>""")
        assertTrue(plain.contains("https://linux.do/uploads/default/pic.png"), "relative image should resolve to absolute URL: $plain")
    }
}
