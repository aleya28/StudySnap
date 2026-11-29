package com.studysnap.app

import com.studysnap.app.data.calculateChapterProgress
import com.studysnap.app.data.calculateSubjectProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class StudyProgressTest {
    @Test fun chapterProgressReflectsCompletedStudyActivities() {
        assertEquals(0,calculateChapterProgress(0,false,false,false))
        assertEquals(25,calculateChapterProgress(1,false,false,false))
        assertEquals(70,calculateChapterProgress(2,true,true,false))
        assertEquals(100,calculateChapterProgress(1,true,true,true))
    }

    @Test fun subjectProgressUsesItsCurrentChapters() {
        assertEquals(0,calculateSubjectProgress(emptyList()))
        assertEquals(50,calculateSubjectProgress(listOf(25,75)))
    }
}
