package com.studysnap.app.ui

import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.runtime.Composable
import com.studysnap.app.data.DemoState
@Composable fun SignUpScreen(s: DemoState) = Auth(s, true)

@Preview(name = "Sign Up", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable private fun SignUpScreenPreview() = PreviewScreen("signup")
