package com.example

import com.example.recording.recordingFitsCall
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UploadRecordingTest {
    @Test fun ringingBeforeTheAnswerIsAllowed() {
        assertTrue(recordingFitsCall(audioSeconds = 75, callSeconds = 28))
        assertTrue(recordingFitsCall(audioSeconds = 5_640, callSeconds = 5_613))
    }

    @Test fun anHourOfAudioIsNotAnElevenSecondCall() {
        assertFalse(recordingFitsCall(audioSeconds = 3_600, callSeconds = 11))
    }
}
