package com.studysnap.app.ui

import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.runtime.Composable
import com.studysnap.app.data.DemoState
@Composable fun LoginScreen(s: DemoState) = Auth(s, false)

@Preview(name = "Log In", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun LoginScreenPreview() = PreviewScreen("login")
