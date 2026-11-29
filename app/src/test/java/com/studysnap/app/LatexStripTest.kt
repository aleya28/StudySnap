package com.studysnap.app

import com.studysnap.app.ui.latexInline
import com.studysnap.app.ui.tidyMarkdownLines
import com.studysnap.app.ui.plainMath
import org.junit.Assert.assertEquals
import org.junit.Test

class LatexStripTest {
    private fun strip(s: String) = s.replace(latexInline, "$1")

    @Test fun stripsMathKeepsMoney() {
        assertEquals("left child is at index 2i + 1 and i", strip("left child is at index \$2i + 1\$ and \$i\$"))
        assertEquals("O(n log n)", strip("\$\$O(n log n)\$\$"))
        assertEquals("costs \$5 and \$10", strip("costs \$5 and \$10"))
    }

    @Test fun materialDetailFixesFrozenLabel() {
        val d = com.studysnap.app.ui.materialDetail("m1793043886519_x", "8 KB • Added just now")
        assertEquals(false, d.contains("just now"))
        assertEquals("8 KB • Added 2 days ago", com.studysnap.app.ui.materialDetail("sub_m1", "8 KB • Added 2 days ago"))
    }

    @Test fun markdownPreview() {
        assertEquals("Trees are fast. Balanced: O(log n)",
            com.studysnap.app.ui.plainPreview("# Executive Summary\n\nTrees are fast.\n---\n- **Balanced**: O(log n)"))
    }

    @Test fun exportCleanup() {
        assertEquals("BF must be ∈ {-1, 0, 1}. Uses O(N).",
            com.studysnap.app.ui.cleanAiText("BF must be \$\\in \\{-1, 0, 1\\}\$. Uses \$O(N)\$ [Doc: a.pdf, Page 1]."))
    }

    @Test fun bareLatexCommands() {
        assertEquals("height log_2 N, O(n × m) ≤ k", plainMath("height \\log_2 N, \$O(n \\times m)\$ \\leq k"))
    }

    @Test fun tidiesAiMarkdown() {
        val raw = "\nIntro:\n\n- a\n\n- b\n\n\n---\nEnd\n\n"
        assertEquals(listOf("Intro:", "", "- a", "- b", "", "End"), tidyMarkdownLines(raw))
        assertEquals(listOf("Trees are fast."), tidyMarkdownLines("Trees are fast [Doc: CS201.pdf, Page 1]."))
    }
}
