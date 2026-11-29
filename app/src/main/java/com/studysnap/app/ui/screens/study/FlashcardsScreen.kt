package com.studysnap.app.ui

import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.studysnap.app.data.DemoState

@Composable
fun FlashcardsScreen(s: DemoState) {
    val currentChapter = s.chapter ?: return
    val cards = s.revisionCards
    val context = LocalContext.current

    var currentIndex by rememberSaveable(currentChapter.id) { mutableIntStateOf(0) }
    var isFlipped by rememberSaveable(currentIndex, currentChapter.id) { mutableStateOf(false) }

    // Clamp current index if card count changes
    val totalCards = cards.size
    LaunchedEffect(cards.size) {
        if (currentIndex >= cards.size && cards.isNotEmpty()) {
            currentIndex = cards.size - 1
        }
    }

    // 3D Flip animation
    val rotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = tween(durationMillis = 350),
        label = "flashcard_flip"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("screen_flashcards")
    ) {
        StudyPage(modifier = Modifier.weight(1f)) {
            // Header Info Pill & Progress
            StudySurface(
                modifier = Modifier.fillMaxWidth(),
                role = StudySurfaceRole.Callout
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Title(
                            text = if (totalCards > 0) "Card ${currentIndex + 1} of $totalCards" else "Flashcards",
                            size = 18
                        )
                        Caption(
                            text = "${currentChapter.title} • Active Recall",
                            color = Ink.muted
                        )
                    }

                    if (totalCards > 0) {
                        Pill(
                            text = "${((currentIndex + 1) * 100) / totalCards}%",
                            color = Ink.primary,
                            bg = Ink.container
                        )
                    }
                }

                if (totalCards > 0) {
                    Gap(12)
                    Progress(
                        value = ((currentIndex + 1) * 100) / totalCards,
                        height = 6
                    )
                }
            }

            Gap(8)

            // Empty state or generating state
            if (s.revisionCardsGenerating) {
                StudySurface(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 280.dp),
                    role = StudySurfaceRole.Callout,
                    padding = 24
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = Ink.indigo, modifier = Modifier.size(40.dp))
                        Gap(16)
                        Title("Generating AI Flashcards...", 16)
                        Gap(6)
                        Txt(
                            text = "Extracting key terms, formulas, and definitions from ${currentChapter.title} materials.",
                            size = 13,
                            color = Ink.muted,
                            align = TextAlign.Center
                        )
                    }
                }
            } else if (cards.isEmpty()) {
                val hasMaterials = s.hasRealMaterials(currentChapter)
                StudyEmptyState(
                    icon = "style",
                    title = if (hasMaterials) "No Flashcards Generated Yet" else "No Learning Materials",
                    description = if (hasMaterials) {
                        "Generate high-yield interactive flashcards directly from ${currentChapter.title} materials."
                    } else {
                        "Please upload a study PDF or add notes to ${currentChapter.title} before generating flashcards."
                    },
                    actionLabel = if (hasMaterials) "Generate Flashcards" else "Add Study Material",
                    onAction = {
                        if (hasMaterials) {
                            s.generateRevisionCards()
                        } else {
                            s.startMaterialCreate()
                        }
                    }
                )
            } else {
                // Interactive Flip Card
                val card = cards[currentIndex.coerceIn(0, cards.lastIndex)]

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 300.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .graphicsLayer {
                            rotationY = rotation
                            cameraDistance = 14f * density
                        }
                        .background(if (isFlipped) Ink.surface else Ink.reading)
                        .border(
                            width = 1.5.dp,
                            color = if (isFlipped) Ink.teal.copy(alpha = 0.5f) else Ink.indigo.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(20.dp)
                        )
                        .clickable {
                            isFlipped = !isFlipped
                        }
                        .semantics {
                            role = Role.Button
                        }
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (rotation <= 90f) {
                        // FRONT VIEW: Question / Term
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Pill(
                                    text = "QUESTION / CONCEPT",
                                    color = Ink.indigo,
                                    bg = Ink.container
                                )
                                if (card.locationLabel.isNotBlank()) {
                                    Pill(
                                        text = card.locationLabel,
                                        color = Ink.muted,
                                        bg = Ink.low
                                    )
                                }
                            }

                            Gap(20)

                            Txt(
                                text = card.question,
                                size = 18,
                                weight = FontWeight.SemiBold,
                                color = Ink.primary,
                                align = TextAlign.Center
                            )

                            Gap(18)

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                if (card.sourceDocument.isNotBlank()) {
                                    Txt(
                                        text = "Source: ${card.sourceDocument}",
                                        size = 11,
                                        color = Ink.muted,
                                        align = TextAlign.Center
                                    )
                                    Gap(4)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Glyph("touch_app", Ink.indigo, 14)
                                    Caption("Tap card to flip to answer", color = Ink.indigo)
                                }
                            }
                        }
                    } else {
                        // BACK VIEW: Answer (Mirror rotation to read correctly)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { rotationY = 180f },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Pill(
                                    text = "ANSWER / EXPLANATION",
                                    color = Ink.teal,
                                    bg = Ink.teal.copy(alpha = 0.15f)
                                )
                                if (card.locationLabel.isNotBlank()) {
                                    Pill(
                                        text = card.locationLabel,
                                        color = Ink.muted,
                                        bg = Ink.low
                                    )
                                }
                            }

                            Gap(20)

                            Txt(
                                text = card.answer,
                                size = 16,
                                weight = FontWeight.Normal,
                                color = Ink.text,
                                align = TextAlign.Center
                            )

                            Gap(18)

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Glyph("sync", Ink.teal, 14)
                                Caption("Tap card to flip back", color = Ink.teal)
                            }
                        }
                    }
                }

                Gap(16)

                // Action Bar (Save Deck & Regenerate)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Link("Save Deck", icon = "bookmark") {
                        s.saveRevisionCardsToPrefs(currentChapter.id, cards.toList())
                        Toast.makeText(context, "Flashcard deck saved for this chapter!", Toast.LENGTH_SHORT).show()
                    }

                    Link("Regenerate Cards", icon = "auto_awesome", color = Ink.cyan) {
                        s.generateRevisionCards()
                    }

                    Link("Restart Deck", icon = "replay") {
                        currentIndex = 0
                        isFlipped = false
                    }
                }
            }
        }

        // Bottom Navigation Bar
        if (cards.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Ink.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StudyButton(
                    text = "Previous",
                    modifier = Modifier.weight(1f),
                    icon = "arrow_back",
                    role = StudyButtonRole.Secondary,
                    enabled = currentIndex > 0,
                    onClick = {
                        if (currentIndex > 0) {
                            currentIndex--
                            isFlipped = false
                        }
                    }
                )

                StudyButton(
                    text = if (isFlipped) "Show Front" else "Flip Card",
                    modifier = Modifier.weight(1.3f),
                    icon = "flip",
                    role = StudyButtonRole.Primary,
                    onClick = {
                        isFlipped = !isFlipped
                    }
                )

                StudyButton(
                    text = if (currentIndex == totalCards - 1) "Finish Deck" else "Next",
                    modifier = Modifier.weight(1f),
                    icon = if (currentIndex == totalCards - 1) "check" else "arrow_forward",
                    role = StudyButtonRole.Secondary,
                    onClick = {
                        if (currentIndex < totalCards - 1) {
                            currentIndex++
                            isFlipped = false
                        } else {
                            s.saveRevisionCardsToPrefs(currentChapter.id, cards.toList())
                            Toast.makeText(context, "Completed revision deck! All cards saved.", Toast.LENGTH_SHORT).show()
                            s.back()
                        }
                    }
                )
            }
        }
    }
}
