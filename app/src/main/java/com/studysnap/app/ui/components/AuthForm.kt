package com.studysnap.app.ui

import androidx.activity.compose.BackHandler
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.compose.ui.platform.LocalContext
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import kotlinx.coroutines.launch
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.studysnap.app.R
import com.studysnap.app.data.DemoState
import kotlinx.coroutines.delay

@Composable fun Brand(stacked:Boolean=false) {
    val entrance = rememberBrandEntrance()
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
        if(stacked) { Box(entrance.icon()){Logo(56)};Gap(8);Box(entrance.wordmark()){StudyWordmark(26)} }
        else Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){Box(entrance.icon()){Logo(42)};Box(entrance.wordmark()){StudyWordmark(26)}}
        Gap(8);StudyText("ORGANIZE • LEARN • SHARE",style=StudyType.metadata,color=Ink.muted)
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable fun Auth(s:DemoState,signup:Boolean) {
    var name by rememberSaveable { mutableStateOf("") };var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") };var confirm by rememberSaveable { mutableStateOf("") }
    var accepted by rememberSaveable { mutableStateOf(false) };var error by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) };var resetDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun googleSignIn() {
        val clientId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (!s.authentication.configured || clientId == 0) {
            error = "Google Sign-In is not configured yet. Please use email and password."
            return
        }
        busy = true
        error = ""
        scope.launch {
            try {
                val option = GetSignInWithGoogleOption.Builder(context.getString(clientId)).build()
                val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
                val credential = CredentialManager.create(context).getCredential(context, request).credential
                if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                    s.authentication.signInWithGoogle(token) { user, message ->
                        busy = false
                        if (user != null) s.completeAuthentication(user) else error = message.orEmpty()
                    }
                } else { busy = false; error = "Google Sign-In could not be completed." }
            } catch (_: GetCredentialCancellationException) {
                busy = false
            } catch (_: GetCredentialException) {
                busy = false; error = "Google Sign-In could not be completed. Please try again."
            } catch (_: GoogleIdTokenParsingException) {
                busy = false; error = "Google Sign-In could not be completed. Please try again."
            }
        }
    }
    fun submit() {
        error=when{signup&&name.isBlank()->"Enter your full name.";!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()->"Enter a valid email address.";password.length<6->"Use at least 6 characters for your password.";signup&&password!=confirm->"Passwords do not match.";signup&&!accepted->"Please agree to the terms to continue.";else->""}
        if(error.isNotEmpty()||busy)return
        if(s.authentication.configured) {
            busy=true
            val complete: (com.google.firebase.auth.FirebaseUser?,String?)->Unit={user,message->
                busy=false
                if(user!=null)s.completeAuthentication(user,if(signup)name.trim() else null) else error=message.orEmpty()
            }
            if(signup)s.authentication.signUp(name.trim(),email.trim(),password,complete)
            else s.authentication.signIn(email.trim(),password,complete)
        } else error="Firebase configuration is missing. Reconnect Firebase to access this account."
    }
    StudyPage {
        Box(Modifier.fillMaxWidth().padding(12.dp)){Brand()}
        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
            Box(Modifier.width(32.dp).height(3.dp).background(Ink.iris,CircleShape));Gap(12)
            StudyText(if(signup)"Create Your Account" else "Welcome Back",style=StudyType.screen.copy(textAlign=TextAlign.Center))
            Txt(if(signup)"Keep your coursework in one place." else "Log in to open your study workspace.",14,Ink.muted,align=TextAlign.Center)
        }
        if(signup)Field(name,{name=it},"Alex Morgan","Full Name","person",tag="auth_name")
        Field(email,{email=it},"student@university.edu","Email Address","mail",email=true,tag="auth_email")
        Field(password,{password=it},"••••••••","Password","lock",password=true,tag="auth_password")
        if(signup)Field(confirm,{confirm=it},"••••••••","Confirm Password","lock",password=true,tag="auth_confirm")
        if(signup) Row(verticalAlignment=Alignment.CenterVertically) {
            Checkbox(accepted,{accepted=it},Modifier.testTag("terms"),colors=CheckboxDefaults.colors(checkedColor=Ink.indigo))
            Box(Modifier.weight(1f)){Link("I agree to the Terms & Privacy Policy") {s.message("Terms & Privacy Policy",if(s.authentication.configured)"Authentication is handled by Firebase. Study materials remain on this device unless you explicitly share them." else "This local mode does not create an account on a server or store a password. Files stay on this device unless you explicitly share them.")}}
        } else Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){Link("Forgot Password?"){if(s.authentication.configured)resetDialog=true else s.message("Reset password","Password reset becomes available after Firebase is configured.")}}
        if(!s.authentication.configured)Caption("Firebase configuration is required to sign in.")
        if(error.isNotEmpty())Txt(error,12,Ink.error)
        StudyButton(if(busy)"Please wait…" else if(signup)"Create Account" else "Log In",Modifier.testTag("auth_submit"),"arrow_forward",enabled=!busy){submit()}
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){HorizontalDivider(Modifier.weight(1f),color=Ink.border);Caption("OR");HorizontalDivider(Modifier.weight(1f),color=Ink.border)}
        StudySurface(Modifier.fillMaxWidth().heightIn(min=48.dp),role=StudySurfaceRole.Standard,onClick={if(!busy)googleSignIn()}) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){Image(painterResource(R.drawable.google_mark),null,Modifier.size(20.dp));Spacer(Modifier.width(12.dp));Txt("Continue with Google",14,weight=FontWeight.SemiBold)}
        }
        FlowRow(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom=StudySpacing.md),
            horizontalArrangement=Arrangement.spacedBy(4.dp,Alignment.CenterHorizontally)) {
            Txt(if(signup)"Already have an account?" else "Don’t have an account?",13,Ink.muted,modifier=Modifier.align(Alignment.CenterVertically),align=TextAlign.Center)
            Box(Modifier.align(Alignment.CenterVertically)) { Link(if(signup)"Log In" else "Sign Up"){s.go(if(signup)"login" else "signup")} }
        }
    }
    if(resetDialog) {
        var resetEmail by rememberSaveable { mutableStateOf(email) }
        var resetError by remember { mutableStateOf("") }
        var sending by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest={if(!sending)resetDialog=false},title={Title("Reset password")},
            text={Column{Txt("Enter your account email and we will send a reset link.");Gap(12);Field(resetEmail,{resetEmail=it;resetError=""},"student@university.edu","Email Address",email=true);if(resetError.isNotEmpty())Txt(resetError,12,Ink.error)}},
            confirmButton={TextButton(enabled=!sending,onClick={
                if(!android.util.Patterns.EMAIL_ADDRESS.matcher(resetEmail.trim()).matches())resetError="Enter a valid email address."
                else {sending=true;s.authentication.resetPassword(resetEmail.trim()){message->sending=false;if(message==null){resetDialog=false;s.message("Check your email","If an account exists for this address, follow the reset link sent to your email.")}else resetError=message}}
            }){Txt(if(sending)"Sending…" else "Send reset link",color=Ink.indigo)}},
            dismissButton={TextButton(enabled=!sending,onClick={resetDialog=false}){Txt("Cancel")}})
    }
}


// One finite timeline per composition entry. Native Animatable observes Android's
// MotionDurationScale; previews and restored completed entrances start settled.
@Composable internal fun rememberBrandEntrance(strong: Boolean = false): BrandEntrance {
    val preview = androidx.compose.ui.platform.LocalInspectionMode.current
    var finished by rememberSaveable(strong) { mutableStateOf(false) }
    val timeline = remember(strong) { androidx.compose.animation.core.Animatable(if(preview || finished) 1f else 0f) }
    LaunchedEffect(strong) {
        if(!preview && !finished) {
            timeline.animateTo(1f, androidx.compose.animation.core.tween(
                durationMillis=if(strong)900 else 720,
                easing=androidx.compose.animation.core.LinearEasing))
            finished = true
        }
    }
    return remember(timeline, strong) { BrandEntrance(timeline, strong) }
}

internal class BrandEntrance(
    private val timeline: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    private val strong: Boolean
) {
    private fun segment(start: Float, end: Float): Float =
        androidx.compose.animation.core.FastOutSlowInEasing.transform(((timeline.value-start)/(end-start)).coerceIn(0f,1f))

    fun icon(modifier: Modifier = Modifier): Modifier = modifier.graphicsLayer {
        val p=segment(0f,if(strong)500f/900f else 560f/720f)
        alpha=p; scaleX=.9f+.1f*p; scaleY=scaleX
        translationY=(1f-p)*(if(strong)8.dp else 5.dp).toPx()
    }.drawBehind {
        // Draw-only halo, outside the measured logo bounds; zero at rest.
        val start=if(strong)250f/900f else 80f/720f
        val peak=if(strong)500f/900f else 320f/720f
        val halo=segment(start,peak)*(1f-segment(peak,1f))
        if(halo>0f) {
            val radius=size.maxDimension*.88f
            drawCircle(Brush.radialGradient(listOf(Ink.violet.copy(alpha=halo*if(strong).20f else .12f),Color.Transparent),center,radius),radius)
        }
    }

    fun wordmark(modifier: Modifier = Modifier): Modifier = modifier.graphicsLayer {
        val p=segment(if(strong).5f else 140f/720f,1f)
        alpha=p; translationY=(1f-p)*(if(strong)6.dp else 3.dp).toPx()
    }
}
