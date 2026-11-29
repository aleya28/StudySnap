package com.studysnap.app.data

import android.app.Application
import android.content.SharedPreferences
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest

/** Firebase authentication and the owner of the original on-device library. */
class StudyAuthentication(app: Application, private val prefs: SharedPreferences) {
    private val auth: FirebaseAuth? = if (prefs.getBoolean("preview_mode", false)) null else
        runCatching { if (FirebaseApp.getApps(app).isEmpty()) null else FirebaseAuth.getInstance() }.getOrNull()

    val configured get() = auth != null
    val localDemoAllowed get() = !configured && prefs.getString(OWNER_KEY, null) == null

    fun restoreSession(): FirebaseUser? {
        val current = auth?.currentUser ?: return null
        return current
    }

    fun signIn(email: String, password: String, complete: (FirebaseUser?, String?) -> Unit) {
        val service = auth ?: return complete(null, "Firebase is not configured for this app.")
        service.signInWithEmailAndPassword(email, password).addOnCompleteListener { task ->
            val user = if (task.isSuccessful) task.result?.user else null
            if (!task.isSuccessful || user == null) complete(null, errorMessage(task.exception))
            else finishSession(service, user, complete)
        }
    }

    fun signInWithGoogle(idToken: String, complete: (FirebaseUser?, String?) -> Unit) {
        val service = auth ?: return complete(null, "Firebase is not configured for this app.")
        service.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).addOnCompleteListener { task ->
            val user = if (task.isSuccessful) task.result?.user else null
            if (!task.isSuccessful || user == null) complete(null, errorMessage(task.exception))
            else finishSession(service, user, complete)
        }
    }

    fun signUp(name: String, email: String, password: String, complete: (FirebaseUser?, String?) -> Unit) {
        val service = auth ?: return complete(null, "Firebase is not configured for this app.")
        service.createUserWithEmailAndPassword(email, password).addOnCompleteListener { task ->
            val user = if (task.isSuccessful) task.result?.user else null
            if (!task.isSuccessful || user == null) complete(null, errorMessage(task.exception))
            else {
                user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name).build())
                    .addOnCompleteListener { finishSession(service, user, complete) }
            }
        }
    }

    fun resetPassword(email: String, complete: (String?) -> Unit) {
        val service = auth ?: return complete("Firebase is not configured for this app.")
        service.sendPasswordResetEmail(email).addOnCompleteListener { task ->
            complete(if (task.isSuccessful) null else errorMessage(task.exception))
        }
    }

    fun sendPasswordReset(complete: (String?) -> Unit) {
        val service = auth ?: return complete("Firebase is not configured for this app.")
        val email = service.currentUser?.email ?: return complete("No email registered for current session.")
        service.sendPasswordResetEmail(email).addOnCompleteListener { task ->
            complete(if (task.isSuccessful) null else errorMessage(task.exception))
        }
    }

    fun changePassword(oldPassword: String, newPassword: String, complete: (String?) -> Unit) {
        val service = auth ?: return complete("Firebase is not configured for this app.")
        val user = service.currentUser ?: return complete("No active user session. Please log in.")
        val email = user.email ?: return complete("No email registered for this account.")
        val credential = EmailAuthProvider.getCredential(email, oldPassword)
        user.reauthenticate(credential).addOnCompleteListener { reauthTask ->
            if (!reauthTask.isSuccessful) {
                val error = when (reauthTask.exception) {
                    is FirebaseAuthInvalidCredentialsException -> "Current password is incorrect."
                    is FirebaseNetworkException -> "Network error. Please check your internet connection."
                    else -> "Verification failed. Check your current password."
                }
                complete(error)
                return@addOnCompleteListener
            }
            user.updatePassword(newPassword).addOnCompleteListener { updateTask ->
                if (updateTask.isSuccessful) {
                    complete(null)
                } else {
                    val error = when (updateTask.exception) {
                        is FirebaseAuthWeakPasswordException -> "New password is too weak. Minimum 6 characters required."
                        is FirebaseNetworkException -> "Network error. Please check your internet connection."
                        else -> "Failed to update password. Try again later."
                    }
                    complete(error)
                }
            }
        }
    }

    /** Re-checks the password; account data is only wiped after this succeeds. */
    fun verifyPassword(password: String, complete: (String?) -> Unit) {
        val service = auth ?: return complete("Firebase is not configured for this app.")
        val user = service.currentUser ?: return complete("No active user session.")
        val email = user.email ?: return complete("No email registered for this account.")
        user.reauthenticate(EmailAuthProvider.getCredential(email, password)).addOnCompleteListener { task ->
            complete(if (task.isSuccessful) null else "Password verification failed. Incorrect password.")
        }
    }

    fun deleteUser(complete: (String?) -> Unit) {
        val user = auth?.currentUser ?: return complete("No active user session.")
        user.delete().addOnCompleteListener { task ->
            complete(if (task.isSuccessful) null else "Failed to delete account. Try again later.")
        }
    }

    fun updateDisplayName(name: String, complete: (String?) -> Unit) {
        val user = auth?.currentUser ?: return complete("Please log in again to update your profile.")
        user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name).build())
            .addOnCompleteListener { task ->
                complete(if (task.isSuccessful) null else if (task.exception is FirebaseNetworkException)
                    "Unable to connect. Check your internet connection and try again."
                else "Could not update your profile. Please try again.")
            }
    }

    fun signOut() { auth?.signOut() }

    // Keep the original library for its original owner; other accounts get their own store.
    fun librarySuffix(): String {
        val uid = auth?.currentUser?.uid ?: return ""
        var owner = prefs.getString(OWNER_KEY, null)
        if (owner == null) {
            if (!prefs.edit().putString(OWNER_KEY, uid).commit()) {
                // Failure to record ownership must never expose the original library.
                return accountSuffix(uid)
            }
            owner = uid
        }
        return if (owner == uid) "" else accountSuffix(uid)
    }

    private fun accountSuffix(uid: String): String = "_" +
        java.security.MessageDigest.getInstance("SHA-256").digest(uid.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun finishSession(service: FirebaseAuth, user: FirebaseUser, complete: (FirebaseUser?, String?) -> Unit) {
        complete(user, null)
    }

    private fun errorMessage(error: Exception?): String = when (error) {
        is FirebaseNetworkException -> "Unable to connect. Check your internet connection and try again."
        is FirebaseAuthWeakPasswordException -> "Choose a stronger password."
        is FirebaseAuthUserCollisionException -> "This email is already registered. Try logging in."
        is FirebaseAuthInvalidCredentialsException -> "The email or password is invalid."
        else -> "Authentication could not be completed. Please try again."
    }

    companion object { private const val OWNER_KEY = "library_owner_uid" }
}
