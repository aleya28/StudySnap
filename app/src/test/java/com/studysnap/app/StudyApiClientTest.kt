package com.studysnap.app

import com.studysnap.app.data.*
import org.junit.Assert.*
import org.junit.Test

class StudyApiClientTest {

    @Test
    fun citationDtoPropertiesAndFormatting() {
        val citation = CitationDto(
            filename = "Operating_Systems_Chapter1.pdf",
            pageNumber = 12,
            locationLabel = "Page 12",
            excerpt = "A process is a program in execution.",
            similarityScore = 0.88f
        )
        assertEquals("Operating_Systems_Chapter1.pdf", citation.filename)
        assertEquals(12, citation.pageNumber)
        assertEquals("Page 12", citation.locationLabel)
        assertEquals("A process is a program in execution.", citation.excerpt)
        assertEquals(0.88f, citation.similarityScore, 0.001f)
    }

    @Test
    fun chatMessageWithCitationsSerializationBackwardCompatibility() {
        val citations = listOf(
            CitationDto(
                filename = "Database_Systems.docx",
                pageNumber = null,
                locationLabel = "Section 2 (ACID Properties)",
                excerpt = "Atomicity ensures that all operations succeed or none do.",
                similarityScore = 0.92f
            )
        )
        val ragMessage = ChatMessage(
            user = false,
            text = "Atomicity is one of the ACID properties.",
            citations = citations,
            isRagAnswer = true
        )
        val userMessage = ChatMessage(
            user = true,
            text = "What is atomicity?"
        )

        val context = ChatContext("s1", "c1", "Databases", "Transactions")
        val conversation = ChatConversation(
            id = "conv_1",
            title = "Atomicity inquiry",
            context = context,
            createdAt = 1000L,
            updatedAt = 2000L,
            messages = listOf(userMessage, ragMessage)
        )

        // Encode to JSON
        val encoded = ChatHistoryJson.encode(listOf(conversation), "conv_1")
        assertTrue(encoded.contains("ACID Properties"))
        assertTrue(encoded.contains("isRagAnswer"))

        // Decode back
        val (decodedList, activeId) = ChatHistoryJson.decode(encoded)
        assertEquals("conv_1", activeId)
        assertEquals(1, decodedList.size)

        val decodedConv = decodedList.first()
        assertEquals(2, decodedConv.messages.size)

        val decodedUser = decodedConv.messages[0]
        assertTrue(decodedUser.user)
        assertEquals("What is atomicity?", decodedUser.text)
        assertTrue(decodedUser.citations.isEmpty())
        assertFalse(decodedUser.isRagAnswer)

        val decodedRag = decodedConv.messages[1]
        assertFalse(decodedRag.user)
        assertTrue(decodedRag.isRagAnswer)
        assertEquals(1, decodedRag.citations.size)
        assertEquals("Database_Systems.docx", decodedRag.citations[0].filename)
        assertNull(decodedRag.citations[0].pageNumber)
        assertEquals("Section 2 (ACID Properties)", decodedRag.citations[0].locationLabel)
    }

    @Test
    fun legacyChatJsonWithoutCitationsDecodesSafely() {
        val legacyJson = """
            {
                "conversations": [
                    {
                        "id": "leg_1",
                        "title": "Old conversation",
                        "subjectId": "s1",
                        "chapterId": "c1",
                        "subjectName": "Math",
                        "chapterName": "Calculus",
                        "createdAt": 100,
                        "updatedAt": 200,
                        "messages": [
                            {"user": true, "text": "What is a derivative?"},
                            {"user": false, "text": "The rate of change of a function."}
                        ]
                    }
                ],
                "activeId": "leg_1"
            }
        """.trimIndent()

        val (decoded, active) = ChatHistoryJson.decode(legacyJson)
        assertEquals("leg_1", active)
        assertEquals(1, decoded.size)
        val msg = decoded[0].messages[1]
        assertEquals("The rate of change of a function.", msg.text)
        assertTrue(msg.citations.isEmpty())
        assertFalse(msg.isRagAnswer)
    }

    @Test
    fun quizDtoGroundingConversion() {
        val dto = QuizQuestionDto(
            prompt = "What algorithm prevents deadlocks in multi-resource environments?",
            answers = listOf("Banker's Algorithm", "Round Robin", "First Come First Served", "Peterson's Algorithm"),
            correct = 0,
            explanation = "Dijkstra's Banker's Algorithm tests for safe states.",
            sourceDocument = "OS_Concepts.pdf",
            locationLabel = "Page 45",
            pageNumber = 45
        )

        val citSuffix = " (Source: ${dto.sourceDocument}, ${dto.locationLabel})"
        val question = Question(
            prompt = dto.prompt,
            answers = dto.answers,
            correct = dto.correct,
            explanation = dto.explanation + citSuffix
        )

        assertEquals("What algorithm prevents deadlocks in multi-resource environments?", question.prompt)
        assertEquals(4, question.answers.size)
        assertEquals(0, question.correct)
        assertTrue(question.explanation.contains("Banker's Algorithm"))
        assertTrue(question.explanation.contains("Source: OS_Concepts.pdf, Page 45"))
    }

    @Test
    fun flashcardDtoGroundingConversion() {
        val dto = FlashcardDto(
            front = "Binary Search Complexity",
            back = "O(log n) time complexity in a sorted array.",
            sourceDocument = "Algorithms.pdf",
            locationLabel = "Page 14",
            pageNumber = 14
        )

        val srcTag = "\n\n[Source: ${dto.sourceDocument}, ${dto.locationLabel}]"
        val card = RevisionCard(dto.front, dto.back + srcTag)

        assertEquals("Binary Search Complexity", card.question)
        assertTrue(card.answer.contains("O(log n)"))
        assertTrue(card.answer.contains("[Source: Algorithms.pdf, Page 14]"))
    }
}
