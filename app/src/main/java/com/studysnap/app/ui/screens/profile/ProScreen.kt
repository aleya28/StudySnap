package com.studysnap.app.ui

import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.studysnap.app.BuildConfig
import com.studysnap.app.data.DemoState

@Composable fun ProScreen(s: DemoState) {
    LaunchedEffect(Unit) {
        s.refreshSubscription()
    }

    val quota = s.subscriptionStatus
    val isPro = s.isPro

    StudyPage {
        // Hero Banner
        Column(
            Modifier
                .fillMaxWidth()
                .background(Ink.proGradient, RoundedCornerShape(28.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            StudyIcon(if (isPro) "workspace_premium" else "school", color = Ink.onAction, size = 32)
            Gap(12)
            Txt(if (isPro) "StudySnap Pro Active" else "StudySnap Subscription", 24, Ink.onAction, FontWeight.Bold)
            Gap(8)
            Txt(
                if (isPro) "All unlimited AI features, document limits, and PDF exports are active."
                else "Essential study tools included. Upgrade to unlock unlimited AI learning.",
                14,
                Color(0xFFE3DFFF),
                align = androidx.compose.ui.text.style.TextAlign.Center
            )
        }

        // Current Plan & Live Usage Counters
        StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Standard, padding = 20) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Title(if (isPro) "Active Tier: PRO" else "Active Tier: FREE", 20, Modifier.weight(1f))
                Pill(
                    if (isPro) "✦ PRO" else "FREE PLAN",
                    icon = if (isPro) "verified" else "person"
                )
            }
            Gap(8)
            Txt(
                if (isPro) "Unlimited academic learning with StudySnap AI"
                else "Free tier quotas apply. Reset daily at 00:00 UTC.",
                13,
                Ink.muted
            )
            Gap(16)

            Title("Usage & Allowances", 16)
            Gap(8)

            val features = listOf(
                Triple("chat_queries", "AI Assistant Queries", if (isPro) "Unlimited" else "${quota?.getUsed("chat_queries") ?: 0} / ${quota?.getLimit("chat_queries") ?: 10}"),
                Triple("quiz_generations", "AI Practice Quizzes", if (isPro) "Unlimited" else "${quota?.getUsed("quiz_generations") ?: 0} / ${quota?.getLimit("quiz_generations") ?: 3}"),
                Triple("flashcard_generations", "AI Revision Flashcards", if (isPro) "Unlimited" else "${quota?.getUsed("flashcard_generations") ?: 0} / ${quota?.getLimit("flashcard_generations") ?: 3}"),
                Triple("summary_generations", "AI Summaries & Points", if (isPro) "Unlimited" else "${quota?.getUsed("summary_generations") ?: 0} / ${quota?.getLimit("summary_generations") ?: 3}"),
                Triple("document_uploads", "Document Uploads (Total)", if (isPro) "Unlimited" else "${quota?.getUsed("document_uploads") ?: 0} / ${quota?.getLimit("document_uploads") ?: 5}"),
                Triple("pdf_exports", "PDF Note Exports", if (isPro) "Unlimited" else "${quota?.getUsed("pdf_exports") ?: 0} / ${quota?.getLimit("pdf_exports") ?: 5}")
            )

            features.forEach { (key, label, usageStr) ->
                val remaining = quota?.getRemaining(key) ?: 0
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Txt(label, 13, Ink.text, FontWeight.Medium)
                        if (!isPro) {
                            Txt(
                                if (remaining <= 0) "Limit reached for today" else "$remaining remaining today",
                                11,
                                if (remaining <= 0) Ink.error else Ink.muted
                            )
                        }
                    }
                    Pill(usageStr)
                }
                HorizontalDivider(color = Ink.border.copy(alpha = 0.3f))
            }
            Gap(8)
            Txt("Server-side reset: Daily at 00:00 UTC", 11, Ink.muted)
        }

        // Plan Comparison Table
        Title("Plan Comparison", 18)
        StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Standard) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt("Features", 13, weight = FontWeight.Bold, modifier = Modifier.weight(1.8f))
                Txt("Free", 13, Ink.indigo, FontWeight.Bold, Modifier.weight(1f))
                Txt("Pro", 13, Ink.violet, FontWeight.Bold, Modifier.weight(1f))
            }
            Gap(10)
            HorizontalDivider(color = Ink.border)

            listOf(
                Triple("AI Assistant Queries", "10 / day", "Unlimited"),
                Triple("Practice Quizzes", "3 / day", "Unlimited"),
                Triple("Revision Flashcards", "3 / day", "Unlimited"),
                Triple("Summaries & Key Points", "3 / day", "Unlimited"),
                Triple("Document Storage", "5 docs total", "Unlimited"),
                Triple("PDF Note Exports", "5 / day", "Unlimited"),
                Triple("Grounding Citations", "Included", "Priority RAG")
            ).forEach { (f, a, b) ->
                Gap(12)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt(f, 13, modifier = Modifier.weight(1.8f))
                    Txt(a, 13, Ink.muted, modifier = Modifier.weight(1f))
                    Txt(b, 13, Ink.violet, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                }
                Gap(8)
                HorizontalDivider(color = Ink.border.copy(alpha = .3f))
            }
        }

        // Upgrade / Status Action
        if (!isPro) {
            StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Flagship) {
                StudyText("Upgrade to StudySnap Pro", style = StudyType.screen)
                Gap(8)
                Txt("RM 9.90 / month", 24, Ink.primary, FontWeight.Bold)
                Caption("Google Play Billing integration in Stage 6")
                Gap(14)
                StudyButton("Upgrade to Pro", icon = "auto_awesome") {
                    s.message(
                        "Upgrade to StudySnap Pro",
                        "StudySnap Pro subscription payment via Google Play Billing will be available in Stage 6. For development testing and evaluation, please use the Developer Entitlement Override below."
                    )
                }
            }
        }

        // Safe Pro Testing Controls (Debug Only)
        if (BuildConfig.DEBUG) {
            var pendingTierOverride by remember { mutableStateOf<String?>(null) }
            var adminSecretInput by remember { mutableStateOf("") }

            if (pendingTierOverride != null) {
                AlertDialog(
                    onDismissRequest = { pendingTierOverride = null },
                    title = {
                        Txt("Admin Authorization Required", 18, Ink.text, FontWeight.Bold)
                    },
                    text = {
                        Column {
                            Txt(
                                "Enter the backend developer secret to override subscription entitlement to ${pendingTierOverride}:",
                                13,
                                Ink.muted
                            )
                            Gap(12)
                            Field(
                                value = adminSecretInput,
                                onChange = { adminSecretInput = it },
                                placeholder = "STUDYSNAP_DEV_ADMIN_SECRET",
                                icon = "key"
                            )
                        }
                    },
                    confirmButton = {
                        StudyButton("Authorize & Apply", icon = "lock_open") {
                            val tier = pendingTierOverride ?: return@StudyButton
                            val sec = adminSecretInput.trim()
                            pendingTierOverride = null
                            s.devSetSubscriptionTier(tier, sec)
                        }
                    },
                    dismissButton = {
                        Link("Cancel") { pendingTierOverride = null }
                    },
                    containerColor = Ink.surface
                )
            }

            Title("Developer Entitlement Controls", 16)
            StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Callout, color = Ink.container) {
                Caption("SECURE DEVELOPMENT OVERRIDE", color = Ink.violet)
                Gap(6)
                Txt(
                    "Switch this disposable account's subscription tier directly on the FastAPI backend using secure server-side validation. Not available in release builds.",
                    12,
                    Ink.muted
                )
                Gap(14)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(Modifier.weight(1f)) {
                        StudyButton(
                            "Set PRO",
                            icon = "workspace_premium",
                            enabled = !isPro
                        ) {
                            adminSecretInput = ""
                            pendingTierOverride = "PRO"
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        StudyButton(
                            "Set FREE",
                            icon = "person",
                            role = StudyButtonRole.Secondary,
                            enabled = isPro
                        ) {
                            adminSecretInput = ""
                            pendingTierOverride = "FREE"
                        }
                    }
                }
                Gap(8)
                StudyButton(
                    "Refresh Server Quota",
                    icon = "sync",
                    role = StudyButtonRole.Secondary
                ) {
                    s.refreshSubscription()
                }
            }
        }

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Link("Back to Workspace", onClick = s::back)
        }
    }
}

@Preview(name = "StudySnap Pro", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun ProScreenPreview() = PreviewScreen("pro")
