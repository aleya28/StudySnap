package com.studysnap.app

import com.studysnap.app.ui.symbolCodes
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// Glyph() silently falls back to the "description" icon for unknown names, so catch them here.
class SymbolCodesTest {
    @Test fun everyIconNameUsedInSourceIsMapped() {
        val pattern = Regex("""(?:Glyph|StudyIcon|IconTap|Stamp)\(\s*"([a-z_0-9]+)"|icon\s*=\s*"([a-z_0-9]+)"""")
        val used = File("src/main/java").walk().filter { it.extension == "kt" }
            .flatMap { f -> pattern.findAll(f.readText()).map { it.groupValues.drop(1).first(String::isNotEmpty) } }
            .toSet()
        assertTrue("checked no files", used.isNotEmpty())
        val missing = used - symbolCodes.keys
        assertTrue("Unmapped icons: $missing", missing.isEmpty())
    }
}
