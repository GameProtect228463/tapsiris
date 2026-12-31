package com.TJPK.tapsiris.presentation.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.exceptions.*
import com.TJPK.tapsiris.BuildConfig
import com.TJPK.tapsiris.R
import com.TJPK.tapsiris.data.local.UserProfile
import com.TJPK.tapsiris.data.localSource
import com.TJPK.tapsiris.data.remote.GoogleSignIn
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(
    onAuthenticate: suspend (String, String) -> Result<UserProfile>,
    onAuthSuccess: (UserProfile) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var login by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    fun submit(action: suspend () -> Result<UserProfile>) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            action().onSuccess(onAuthSuccess).onFailure {
                error = when (it) {
                    is GetCredentialCancellationException -> R.string.google_cancel
                    is NoCredentialException -> R.string.google_account
                    is GetCredentialException -> R.string.google_service
                    is com.TJPK.tapsiris.data.remote.LicenseDenied -> R.string.auth_license
                    is java.io.IOException -> R.string.auth_network
                    else -> R.string.auth_denied
                }
            }
            busy = false
        }
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = androidx.compose.ui.Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Tapsiris", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.tab_login), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(login, { login = it }, Modifier.fillMaxWidth(), enabled = !busy,
                label = { Text(stringResource(R.string.label_login_id)) }, singleLine = true)
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), enabled = !busy,
                label = { Text(stringResource(R.string.label_password)) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation())
            Button({ submit { onAuthenticate(login, password) } }, Modifier.fillMaxWidth(),
                enabled = !busy && login.isNotBlank() && password.isNotEmpty()) {
                Text(stringResource(R.string.btn_sign_in))
            }
            if (localSource == null) {
                OutlinedButton({
                    if (BuildConfig.GOOGLE_CLIENT_ID.isBlank()) error = R.string.google_service
                    else submit { GoogleSignIn.signIn(context) }
                }, Modifier.fillMaxWidth(), enabled = !busy) { Text(stringResource(R.string.google_login)) }
            }
            com.TJPK.tapsiris.data.QuickLogin(!busy) { id, secret ->
                submit { onAuthenticate(id, secret) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        }
    }
}
