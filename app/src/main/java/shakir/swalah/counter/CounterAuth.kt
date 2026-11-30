package shakir.swalah.counter

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.GoogleAuthProvider
import shakir.swalah.BuildConfig

/** Same sign-in choices as the web Counter: Google (same account = same data) or Guest (anonymous). */
object CounterAuth {

    /** Shows the Google account picker. [activityContext] must be an Activity. Null = OK or cancelled. */
    suspend fun signInWithGoogle(activityContext: Context, onDone: (error: String?) -> Unit) {
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(BuildConfig.FIREBASE_WEB_CLIENT_ID).build())
            .build()
        val credential = try {
            CredentialManager.create(activityContext).getCredential(activityContext, request).credential
        } catch (_: GetCredentialCancellationException) {
            return onDone(null)
        } catch (e: Exception) {
            return onDone(e.message ?: "Google sign-in failed")
        }
        if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            return onDone("Unexpected sign-in response")
        }
        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
        CounterRepo.auth(activityContext).signInWithCredential(GoogleAuthProvider.getCredential(token, null))
            .addOnCompleteListener { onDone(it.exception?.message) }
    }

    fun signInAsGuest(context: Context, onDone: (error: String?) -> Unit) {
        CounterRepo.auth(context).signInAnonymously().addOnCompleteListener { onDone(it.exception?.message) }
    }

    suspend fun signOut(context: Context) {
        CounterRepo.auth(context).signOut()
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }
}
