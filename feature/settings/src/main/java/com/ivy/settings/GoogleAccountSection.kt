package com.ivy.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTextButton
import com.ivy.design.system.JvyTypography
import kotlinx.coroutines.launch

@Composable
internal fun GoogleAccountSection(
    email: String?,
    onAccountChanged: (String?) -> Unit,
    enabled: Boolean,
) {
    val clientId = BuildConfig.GOOGLE_WEB_CLIENT_ID
    if (clientId.isBlank() && email == null) return

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val credentials = remember(context) { CredentialManager.create(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, JvyShapes.Control)
            .padding(JvySpacing.Related),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
    ) {
            Text(stringResource(R.string.google_account_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.google_account_help), style = JvyTypography.Supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (email == null) {
                JvyOutlinedButton(onClick = {
                    if (enabled && activity != null && !busy) {
                        error = null
                        busy = true
                        scope.launch {
                            try {
                                val option = GetSignInWithGoogleOption.Builder(clientId).build()
                                val response = credentials.getCredential(activity, GetCredentialRequest(listOf(option)))
                                val credential = response.credential
                                val account = if (credential is CustomCredential &&
                                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                                    GoogleIdTokenCredential.createFrom(credential.data).id.takeIf { it.isNotBlank() }
                                } else null
                                if (account != null) onAccountChanged(account)
                                else error = R.string.google_account_failed
                            } catch (_: GetCredentialCancellationException) {
                                // Dismissing Google's picker leaves the wallet and profile untouched.
                            } catch (_: NoCredentialException) {
                                error = R.string.google_account_unavailable
                            } catch (_: GetCredentialException) {
                                error = R.string.google_account_failed
                            } catch (_: GoogleIdTokenParsingException) {
                                error = R.string.google_account_failed
                            } finally {
                                busy = false
                            }
                        }
                    }
                }, enabled = enabled && !busy && activity != null) {
                    Icon(painterResource(R.drawable.ic_google_sign_in), contentDescription = null, tint = Color.Unspecified)
                    Spacer(Modifier.width(JvySpacing.Related))
                    Text(stringResource(R.string.google_account_sign_in))
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_google_sign_in), null, tint = Color.Unspecified)
                    Text(email, style = JvyTypography.Body)
                }
                JvyTextButton({
                    if (enabled && !busy) {
                        error = null
                        busy = true
                        onAccountChanged(null)
                        scope.launch {
                            try {
                                credentials.clearCredentialState(ClearCredentialStateRequest())
                            } catch (_: ClearCredentialException) {
                                // The local connection is already removed even if Google is unavailable.
                            } finally {
                                busy = false
                            }
                        }
                    }
                }, enabled = enabled && !busy) { Text(stringResource(R.string.google_account_disconnect)) }
            }
            error?.let { Text(stringResource(it), style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.error) }
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
