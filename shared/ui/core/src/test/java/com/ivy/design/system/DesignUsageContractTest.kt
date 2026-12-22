package com.ivy.design.system

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignUsageContractTest {
    @Test fun `application screens use shared sizes and corner shapes`() {
        val root = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile && File(it, "feature").isDirectory }
        val rules = mapOf(
            "Use a typography role for font size" to Regex("""\bfontSize\s*=\s*(?:if\s*\([^)]*\)\s*)?\d+(?:\.\d+)?\.sp\b"""),
            "Use the bundled font-family tokens" to Regex("""\bFontFamily\s*\("""),
            "Use a shared corner shape" to Regex("""\bRoundedCornerShape\s*\("""),
        )
        val featurePadding = Regex("""\.padding\(\s*(?:\w+\s*=\s*)?(?:4|8|12|16|24)\.dp\s*[,)]""")
        val violations = listOf("app", "feature", "widget").flatMap { module ->
            File(root, module).walkTopDown()
                .onEnter { it.name !in setOf("build", ".gradle") }
                .filter { it.extension == "kt" && "/src/main/" in it.invariantSeparatorsPath }
                .flatMap { file ->
                    file.readLines().asSequence().flatMapIndexed { index, line ->
                        val code = line.substringBefore("//")
                        val applicable = if (module == "feature") rules + ("Use JvySpacing for standard padding" to featurePadding) else rules
                        applicable.filterValues { it.containsMatchIn(code) }.keys.asSequence().map { rule ->
                            "${file.relativeTo(root)}:${index + 1} $rule"
                        }
                    }
                }.toList()
        }
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
    }

    @Test fun `home dashboard cards share Material surface and Jvy typography`() {
        val root = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile && File(it, "feature").isDirectory }
        val home = File(root, "feature/home/src/main/java/com/ivy/home")
        val cards = listOf(
            "MoneyComingUpCard.kt", "SafeToSpendCard.kt", "HomeCompactActivity.kt",
            "HomeSavedReportsCard.kt", "FinancialHealthHomeCard.kt", "HomeTrendCard.kt",
            "HomeSpendingBreakdown.kt", "HomeAccountSummary.kt", "HomeTimelineControls.kt",
        )
        val violations = mutableListOf<String>()
        cards.forEach { name ->
            val file = File(home, name)
            assertTrue("Missing Home card $name", file.isFile)
            val text = file.readText()
            if (Regex("""\bUI\.(?:colors|typo|shapes)\.""").containsMatchIn(text)) {
                violations += "$name uses legacy UI colors/type/shapes"
            }
            if (!text.contains("surfaceVariant")) {
                violations += "$name must use the shared surfaceVariant card surface"
            }
        }
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
    }
}
