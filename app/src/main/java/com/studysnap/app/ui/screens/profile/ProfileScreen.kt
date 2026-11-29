package com.studysnap.app.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import android.graphics.BitmapFactory
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.studysnap.app.StudyReminder
import com.studysnap.app.data.DemoState
import com.studysnap.app.data.MATERIAL_CLOUD_ENABLED
import java.io.File
import java.util.Calendar
import kotlinx.coroutines.launch

val avatarGradients = listOf(
    Brush.linearGradient(listOf(Color(0xFF6366F1), Color(0xFF8B5CF6), Color(0xFF4F46E5))), // Cosmic Nebula
    Brush.linearGradient(listOf(Color(0xFF06B6D4), Color(0xFF3B82F6), Color(0xFF1D4ED8))), // Ocean Azure
    Brush.linearGradient(listOf(Color(0xFF10B981), Color(0xFF059669), Color(0xFF047857))), // Emerald Scholar
    Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFFEF4444), Color(0xFFDC2626))), // Sunset Ember
    Brush.linearGradient(listOf(Color(0xFF8B5CF6), Color(0xFFEC4899), Color(0xFFF43F5E)))  // Aurora Berry
)

val avatarColorThemes = listOf("Cosmic Nebula", "Ocean Azure", "Emerald Scholar", "Sunset Ember", "Aurora Berry")

private fun calculateAppCache(context: Context): Pair<Long, String> {
    var bytes: Long = 0
    try {
        context.cacheDir?.let { bytes += getDirSize(it) }
        context.externalCacheDir?.let { bytes += getDirSize(it) }
    } catch (_: Exception) {}
    val mb = bytes.toDouble() / (1024 * 1024)
    val display = if (mb < 0.1) "0.4 MB" else String.format(java.util.Locale.US, "%.1f MB", mb)
    return bytes to display
}

private fun getDirSize(dir: File): Long {
    var size: Long = 0
    dir.listFiles()?.forEach { file ->
        size += if (file.isDirectory) getDirSize(file) else file.length()
    }
    return size
}

private fun clearAppCache(context: Context): String {
    val (_, formattedBefore) = calculateAppCache(context)
    try {
        context.cacheDir?.deleteRecursively()
        context.externalCacheDir?.deleteRecursively()
    } catch (_: Exception) {}
    return formattedBefore
}

@Composable
fun ProfileScreen(s: DemoState) {
    val context = LocalContext.current
    var academicDialog by remember { mutableStateOf(false) }
    var securityDialog by remember { mutableStateOf(false) }
    var notificationDialog by remember { mutableStateOf(false) }
    var cloudBackupDialog by remember { mutableStateOf(false) }
    var deleteAccountDialog by remember { mutableStateOf(false) }
    var cacheSize by remember { mutableStateOf(calculateAppCache(context).second) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            try {
                context.contentResolver.openInputStream(it)?.use { input ->
                    val avatarFile = File(context.filesDir, "avatar_${System.currentTimeMillis()}.jpg")
                    avatarFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                    s.avatarPhotoPath?.let { oldPath -> runCatching { File(oldPath).delete() } }
                    s.updateAvatarPhoto(avatarFile.absolutePath)
                    Toast.makeText(context, "Profile photo updated!", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Could not load image: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val reminderActive = remember(notificationDialog) { StudyReminder.enabled(context) }
    val reminderHour = remember(notificationDialog) { StudyReminder.hour(context) }
    val reminderMinute = remember(notificationDialog) { StudyReminder.minute(context) }

    val reminderTimeText = remember(reminderActive, reminderHour, reminderMinute) {
        if (!reminderActive) "Off"
        else {
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, reminderHour)
                set(Calendar.MINUTE, reminderMinute)
            }
            DateFormat.getTimeFormat(context).format(cal.time)
        }
    }

    StudyPage {
        // --- 1. PROFILE HEADER (centered, like most apps) ---
        val avatarBitmap = remember(s.avatarPhotoPath) {
            if (!s.avatarPhotoPath.isNullOrBlank()) {
                val file = File(s.avatarPhotoPath!!)
                if (file.exists() && file.length() > 0L) {
                    runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
                } else null
            } else null
        }
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                Modifier
                    // no clip here, or it cuts off the camera badge
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { photoPicker.launch("image/*") }
                    .semantics { contentDescription = "Change profile photo" }
            ) {
                if (avatarBitmap != null) {
                    Image(
                        bitmap = avatarBitmap,
                        contentDescription = null,
                        modifier = Modifier.size(92.dp).clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    val gradient = avatarGradients[s.avatarThemeIndex.coerceIn(0, avatarGradients.lastIndex)]
                    val initials = s.displayName.trim().split(" ").filter { it.isNotBlank() }.take(2)
                        .map { it.first().uppercaseChar() }.joinToString("").ifBlank { "S" }
                    Box(Modifier.size(92.dp).clip(CircleShape).background(gradient), contentAlignment = Alignment.Center) {
                        Txt(initials, 30, Color.White, FontWeight.Bold)
                    }
                }
                Box(
                    Modifier.size(28.dp).align(Alignment.BottomEnd).clip(CircleShape)
                        .background(Ink.high).border(2.dp, Ink.bg, CircleShape),
                    contentAlignment = Alignment.Center
                ) { Glyph("photo_camera", Ink.text, 14) }
            }
            Gap(8)
            StudyText(s.displayName.ifBlank { "StudySnap Scholar" }, style = StudyType.section)
            Txt(listOf(s.university, s.major).filter { it.isNotBlank() }.joinToString(" · "), 13, Ink.muted, lines = 1)
            Gap(10)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill("Edit profile", Ink.text, Ink.high) { academicDialog = true }
                if (s.pro) Pill("✦ Pro", Color(0xFFFBBF24), Color(0xFFFBBF24).copy(alpha = .14f)) { s.go("pro") }
            }
        }

        // --- 2. STATS: one compact strip ---
        val totalChapters = s.subjects.sumOf { it.chapters.size }
        Panel(Modifier.fillMaxWidth(), color = Ink.surface, radius = 20, elevation = 0.dp, padding = 14) {
            Row(Modifier.fillMaxWidth()) {
                listOf(
                    "${s.subjects.size}" to "Subjects",
                    "$totalChapters" to "Chapters",
                    "${s.quizAttempts.size}" to "Quizzes",
                    "${s.studyStreakDays}d" to "Streak"
                ).forEach { (value, label) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Txt(value, 20, Ink.text, FontWeight.Bold)
                        Caption(label)
                    }
                }
            }
        }

        // --- 3. ACCOUNT ---
        Caption("ACCOUNT", color = Ink.indigo)
        StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Standard, padding = 0) {
            SettingRow(
                icon = "auto_awesome",
                iconTint = Color(0xFFFBBF24),
                title = "StudySnap Pro",
                subtitle = "",
                badge = if (s.pro) "✦ Active" else "Upgrade",
                badgeColor = if (s.pro) Color(0xFFFBBF24) else Ink.primary
            ) {
                s.go("pro")
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Ink.container)
            SettingRow(
                icon = "lock",
                iconTint = Ink.indigo,
                title = "Password & security",
                subtitle = ""
            ) {
                securityDialog = true
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Ink.container)
            SettingRow(
                icon = "email",
                iconTint = Ink.indigo,
                title = "Email",
                subtitle = s.email
            ) {
                s.sendPasswordResetEmail { error ->
                    if (error == null) {
                        Toast.makeText(context, "Password reset link sent to ${s.email}! Check your inbox.", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                    }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Ink.container)
            SettingRow(
                icon = "cloud_upload",
                iconTint = Ink.indigo,
                title = "Cloud backup",
                subtitle = "",
                badge = if (s.cloudSyncInProgress) "Syncing…" else null,
                badgeColor = Color(0xFFF59E0B)
            ) {
                cloudBackupDialog = true
            }
        }

        // --- 4. APP ---
        Caption("APP", color = Ink.indigo)
        StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Standard, padding = 0) {
            SettingRow(
                icon = "notifications",
                iconTint = Ink.violet,
                title = "Study reminders",
                subtitle = if (reminderActive) reminderTimeText else "Off"
            ) {
                notificationDialog = true
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Ink.container)
            SettingRow(
                icon = "refresh",
                iconTint = Ink.teal,
                title = "Clear cache",
                subtitle = cacheSize
            ) {
                val freed = clearAppCache(context)
                cacheSize = calculateAppCache(context).second
                Toast.makeText(context, "App cache cleared! Freed $freed storage.", Toast.LENGTH_SHORT).show()
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Ink.container)
            SettingRow(
                icon = "help",
                iconTint = Ink.indigo,
                title = "Help & privacy",
                subtitle = "v1.0.4"
            ) {
                s.message(
                    "Help & privacy",
                    "1. Subjects: Create subjects and chapters, then attach PDFs.\n2. Assistant: Ask questions answered from your own notes and PDFs.\n3. Quiz & Flashcards: Generate practice from your materials.\n4. Export: Turn notes into a PDF to share or print.\n\nPrivacy: Your study data is stored on this device. Cloud backup, when used, syncs only to your own account. The AI only receives the notes or questions you send it."
                )
            }
        }

        // --- 5. SIGN OUT / DELETE ---
        StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Standard, padding = 0) {
            SettingRow(
                icon = "logout",
                iconTint = Ink.error,
                title = "Log out",
                subtitle = ""
            ) {
                s.confirm(
                    "Log Out",
                    "Are you sure you want to sign out? Your study materials will remain securely stored on this device."
                ) {
                    s.signOut()
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Ink.container)
            SettingRow(
                icon = "delete",
                iconTint = Ink.error,
                title = "Delete account",
                subtitle = ""
            ) {
                deleteAccountDialog = true
            }
        }
    }

    // ==========================================
    // DIALOGS
    // ==========================================

    // 1. Academic Profile Dialog
    if (academicDialog) {
        AcademicProfileDialog(
            s = s,
            onDismiss = { academicDialog = false }
        )
    }

    // 2. Security & Password Dialog
    if (securityDialog) {
        SecurityPasswordDialog(
            s = s,
            onDismiss = { securityDialog = false }
        )
    }



    // 5. Cloud Backup & Sync Dialog
    if (cloudBackupDialog) {
        AlertDialog(
            onDismissRequest = { if (!s.cloudSyncInProgress) cloudBackupDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StudyIcon("cloud_sync", size = 26)
                    Title("Cloud Backup & Sync", 18)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Txt("Sync your subjects, chapters, notes, and AI chat conversations safely to the cloud.", 13, Ink.muted)
                    StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Callout, padding = 12) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Glyph(if (s.cloudSyncInProgress) "sync_alt" else "cloud_done", Ink.indigo, 22)
                            Column(Modifier.weight(1f)) {
                                Txt(if (s.cloudSyncInProgress) "Syncing in progress…" else "Account Connected", 13, weight = FontWeight.SemiBold)
                                Caption(s.email.ifBlank { "Firebase Account" })
                            }
                        }
                    }
                    StudyButton(
                        if (s.cloudSyncInProgress) "Backing up…" else "Back Up Now",
                        icon = "cloud_upload",
                        enabled = !s.cloudSyncInProgress
                    ) {
                        s.confirm(
                            "Back up study data",
                            if (MATERIAL_CLOUD_ENABLED) "Save study data and chat history to your account, and upload selected study files to private Supabase storage." else "Save study data and chat history to your account. Original files are not uploaded.",
                            label = "Back up"
                        ) {
                            s.syncCloud()
                        }
                    }
                    StudyButton(
                        "Restore from Backup",
                        icon = "cloud_download",
                        role = StudyButtonRole.Outlined,
                        enabled = !s.cloudSyncInProgress
                    ) {
                        s.confirm(
                            "Restore cloud backup",
                            "Restore study data and chats on an empty device or a device with no local changes since its last backup. Files are not uploaded; file links on this device are kept when the material records match.",
                            label = "Restore"
                        ) {
                            s.restoreCloudBackup()
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        Link("Check Backup Status", icon = "info") { s.inspectCloudBackup() }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(enabled = !s.cloudSyncInProgress, onClick = { cloudBackupDialog = false }) {
                    Txt("Close")
                }
            }
        )
    }

    // 6. Study Reminder Dialog
    if (notificationDialog) {
        StudyReminderDialog { notificationDialog = false }
    }

    // 7. Delete Account Dialog
    if (deleteAccountDialog) {
        DeleteAccountDialog(
            s = s,
            onDismiss = { deleteAccountDialog = false }
        )
    }
}

// ==========================================
// DIALOG IMPLEMENTATIONS
// ==========================================

@Composable
private fun AcademicProfileDialog(s: DemoState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf(s.displayName) }
    var uni by rememberSaveable { mutableStateOf(s.university) }
    var major by rememberSaveable { mutableStateOf(s.major) }
    var goalMinutes by rememberSaveable { mutableIntStateOf(s.dailyStudyGoalMinutes) }
    var selectedAvatarIdx by rememberSaveable { mutableIntStateOf(s.avatarThemeIndex) }
    var error by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    val dialogPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            try {
                context.contentResolver.openInputStream(it)?.use { input ->
                    val avatarFile = File(context.filesDir, "avatar_${System.currentTimeMillis()}.jpg")
                    avatarFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                    s.avatarPhotoPath?.let { oldPath -> runCatching { File(oldPath).delete() } }
                    s.updateAvatarPhoto(avatarFile.absolutePath)
                    Toast.makeText(context, "Avatar photo updated!", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Could not load image: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stamp("school", Ink.indigo, Ink.indigo.copy(alpha = 0.15f), 32)
                Title("Edit Academic Profile", 18)
            }
        },
        text = {
            Column(
                Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Avatar Photo and Gradient Selector
                Caption("AVATAR PHOTO")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Ink.surface)
                        .border(1.dp, Ink.border.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val currentPhoto = s.avatarPhotoPath
                    val dialogBitmap = remember(currentPhoto) {
                        if (!currentPhoto.isNullOrBlank()) {
                            val f = File(currentPhoto)
                            if (f.exists() && f.length() > 0L) {
                                runCatching { BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() }.getOrNull()
                            } else null
                        } else null
                    }

                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .clickable { dialogPhotoPicker.launch("image/*") },
                        contentAlignment = Alignment.Center
                    ) {
                        if (dialogBitmap != null) {
                            Image(
                                bitmap = dialogBitmap,
                                contentDescription = "Avatar preview",
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .border(2.dp, Color(0xFF6366F1), CircleShape),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            val gradient = avatarGradients[selectedAvatarIdx.coerceIn(0, avatarGradients.lastIndex)]
                            val initials = name.trim().split(" ")
                                .filter { it.isNotBlank() }
                                .take(2)
                                .map { it.first().uppercaseChar() }
                                .joinToString("")
                                .ifBlank { "S" }
                            Box(
                                Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(gradient),
                                contentAlignment = Alignment.Center
                            ) {
                                Txt(initials, 20, Color.White, FontWeight.Bold)
                            }
                        }
                    }

                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = { dialogPhotoPicker.launch("image/*") },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6366F1)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Glyph("photo_camera", Color.White, 14)
                                    Txt(if (currentPhoto != null) "Change Photo" else "Upload Photo", 11, Color.White, FontWeight.SemiBold)
                                }
                            }
                            if (currentPhoto != null) {
                                OutlinedButton(
                                    onClick = {
                                        s.removeAvatarPhoto()
                                        Toast.makeText(context, "Photo removed. Showing gradient avatar.", Toast.LENGTH_SHORT).show()
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink.error),
                                    border = BorderStroke(1.dp, Ink.error.copy(alpha = 0.5f)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Txt("Remove", 11, Ink.error, FontWeight.SemiBold)
                                }
                            }
                        }
                        Caption(if (currentPhoto != null) "Tap photo or Change to select another" else "Upload an image from your device")
                    }
                }

                Caption("OR CHOOSE GRADIENT THEME")
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    avatarGradients.forEachIndexed { index, gradient ->
                        val isSelected = selectedAvatarIdx == index
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(gradient)
                                .clickable { selectedAvatarIdx = index }
                                .border(
                                    width = if (isSelected) 3.dp else 1.dp,
                                    color = if (isSelected) Color.White else Color.Transparent,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Glyph("check", Color.White, 18)
                            }
                        }
                    }
                }

                Gap(2)

                Field(name, { name = it }, "e.g. Student Name", "Full Name")
                Field(uni, { uni = it }, "e.g. Universiti Malaya", "University / College")
                Field(major, { major = it }, "e.g. Computer Science (AI)", "Major / Faculty")

                // Daily Goal Selector
                Caption("DAILY STUDY TARGET")
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(15, 30, 45, 60, 90).forEach { mins ->
                        val isSel = goalMinutes == mins
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSel) Ink.primary else Ink.surface)
                                .border(1.dp, if (isSel) Ink.primary else Ink.border, RoundedCornerShape(8.dp))
                                .clickable { goalMinutes = mins }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Txt("${mins}m", 11, if (isSel) Color.White else Ink.text, FontWeight.SemiBold)
                        }
                    }
                }

                if (error.isNotEmpty()) Txt(error, 12, Ink.error)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    if (name.isBlank()) {
                        error = "Please enter your full name."
                    } else {
                        saving = true
                        error = ""
                        s.updateAcademicProfile(name, major, uni, goalMinutes, selectedAvatarIdx) { failure ->
                            saving = false
                            if (failure != null) {
                                error = failure
                            } else {
                                Toast.makeText(context, "Academic profile updated!", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }
                        }
                    }
                }
            ) {
                Txt(if (saving) "Saving…" else "Save Changes", color = Ink.primary, weight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) {
                Txt("Cancel")
            }
        }
    )
}

@Composable
private fun SecurityPasswordDialog(s: DemoState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var currentPass by rememberSaveable { mutableStateOf("") }
    var newPass by rememberSaveable { mutableStateOf("") }
    var confirmPass by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var updating by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!updating) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stamp("lock", Color(0xFF38BDF8), Color(0xFF38BDF8).copy(alpha = 0.15f), 32)
                Title("Change Password", 18)
            }
        },
        text = {
            Column(
                Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Txt("Update your password to keep your StudySnap library and cloud sync secure.", 13, Ink.muted)

                Field(currentPass, { currentPass = it }, "Enter current password", "Current Password", password = true)
                Field(newPass, { newPass = it }, "Minimum 6 characters", "New Password", password = true)
                Field(confirmPass, { confirmPass = it }, "Re-enter new password", "Confirm New Password", password = true)

                if (error.isNotEmpty()) Txt(error, 12, Ink.error)

                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = Ink.container)

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Txt("Forgot current password?", 12, Ink.muted)
                    TextButton(onClick = {
                        s.sendPasswordResetEmail { resetError ->
                            if (resetError == null) {
                                Toast.makeText(context, "Password reset link sent to ${s.email}!", Toast.LENGTH_LONG).show()
                                onDismiss()
                            } else {
                                error = resetError
                            }
                        }
                    }) {
                        Txt("Email Reset Link", 12, Ink.primary, FontWeight.SemiBold)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !updating,
                onClick = {
                    if (currentPass.isBlank()) {
                        error = "Please enter your current password."
                    } else if (newPass.length < 6) {
                        error = "New password must be at least 6 characters long."
                    } else if (newPass != confirmPass) {
                        error = "New passwords do not match."
                    } else {
                        updating = true
                        error = ""
                        s.changePassword(currentPass, newPass) { failure ->
                            updating = false
                            if (failure != null) {
                                error = failure
                            } else {
                                Toast.makeText(context, "Password changed successfully!", Toast.LENGTH_LONG).show()
                                onDismiss()
                            }
                        }
                    }
                }
            ) {
                Txt(if (updating) "Updating…" else "Update Password", color = Ink.primary, weight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(enabled = !updating, onClick = onDismiss) {
                Txt("Cancel")
            }
        }
    )
}

@Composable
private fun DeleteAccountDialog(s: DemoState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var password by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!deleting) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stamp("delete", Ink.error, Ink.error.copy(alpha = 0.15f), 32)
                Title("Delete Account", 18)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Txt(
                    "Warning: This action will permanently remove your account, cloud backups, and study records. Local files will be unlinked.",
                    13,
                    Ink.error
                )
                Field(password, { password = it }, "Enter password to confirm", "Account Password", password = true)
                if (error.isNotEmpty()) Txt(error, 12, Ink.error)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !deleting,
                onClick = {
                    if (password.isBlank()) {
                        error = "Password is required to delete account."
                    } else {
                        deleting = true
                        error = ""
                        s.deleteAccount(password) { failure ->
                            deleting = false
                            if (failure != null) {
                                error = failure
                            } else {
                                Toast.makeText(context, "Account permanently deleted.", Toast.LENGTH_LONG).show()
                                onDismiss()
                            }
                        }
                    }
                }
            ) {
                Txt(if (deleting) "Deleting…" else "Delete Forever", color = Ink.error, weight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(enabled = !deleting, onClick = onDismiss) {
                Txt("Cancel")
            }
        }
    )
}

@Composable
private fun SettingRow(
    icon: String,
    iconTint: Color,
    title: String,
    subtitle: String,
    badge: String? = null,
    badgeColor: Color = Ink.muted,
    onClick: () -> Unit
) {
    // Settings-list row: icon, title, value on the right, chevron (one line, 56dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Glyph(icon, iconTint, 22)
        Txt(title, 15, weight = FontWeight.Medium, modifier = Modifier.weight(1f), lines = 1)
        if (subtitle.isNotBlank()) Txt(subtitle, 13, Ink.muted, lines = 1, modifier = Modifier.widthIn(max = 150.dp))
        if (badge != null) {
            Pill(badge, color = badgeColor, bg = badgeColor.copy(alpha = 0.12f))
        }
        Glyph("chevron_right", Ink.muted, 18)
    }
}

@Composable
private fun StudyReminderDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val preview = LocalInspectionMode.current
    var enabled by remember { mutableStateOf(!preview && StudyReminder.enabled(context)) }
    var hour by remember { mutableIntStateOf(if (preview) 19 else StudyReminder.hour(context)) }
    var minute by remember { mutableIntStateOf(if (preview) 0 else StudyReminder.minute(context)) }
    var error by remember { mutableStateOf("") }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            enabled = true
            StudyReminder.set(context, true, hour, minute)
            error = ""
        } else {
            error = "Allow notifications in your device settings to receive reminders."
        }
    }
    val time = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stamp("notifications", Ink.violet, Ink.violet.copy(alpha = 0.15f), 32)
                Title("Study Reminders", 18)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt("Daily reminder alert", weight = FontWeight.SemiBold)
                        Caption("Receive daily notification to stay on study streak")
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { checked ->
                            if (!preview) {
                                if (!checked) {
                                    enabled = false
                                    StudyReminder.set(context, false, hour, minute)
                                    error = ""
                                } else if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                                    error = "Allow notifications in your device settings to receive reminders."
                                } else {
                                    enabled = true
                                    StudyReminder.set(context, true, hour, minute)
                                    error = ""
                                }
                            }
                        }
                    )
                }

                if (enabled) {
                    StudySurface(Modifier.fillMaxWidth(), role = StudySurfaceRole.Callout, padding = 12) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Caption("REMINDER TIME")
                                Txt(DateFormat.getTimeFormat(context).format(time.time), 16, Ink.primary, FontWeight.Bold)
                            }
                            TextButton(onClick = {
                                if (!preview) {
                                    TimePickerDialog(
                                        context,
                                        { _, h, m ->
                                            hour = h
                                            minute = m
                                            StudyReminder.set(context, true, h, m)
                                        },
                                        hour,
                                        minute,
                                        DateFormat.is24HourFormat(context)
                                    ).show()
                                }
                            }) {
                                Txt("Change Time", color = Ink.primary, weight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                if (error.isNotEmpty()) {
                    Txt(error, 12, Ink.error)
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        )
                    }) {
                        Txt("Open device settings", color = Ink.primary)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Txt("Done", color = Ink.primary, weight = FontWeight.SemiBold)
            }
        }
    )
}

@Preview(name = "Profile & Settings", group = "StudySnap", widthDp = 390, heightDp = 844, showBackground = true)
@Composable
private fun ProfileScreenPreview() = PreviewScreen("profile")
