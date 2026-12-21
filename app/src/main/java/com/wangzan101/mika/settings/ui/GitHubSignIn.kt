package com.wangzan101.mika.settings.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.Column
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.settings.GitHubAuth
import com.wangzan101.mika.settings.GitHubStore
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.RowValue
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

@Composable
fun GitHubSignInRow(store: GitHubStore, first: Boolean = false, onDone: () -> Unit = {}) {
    val context = LocalContext.current
    GitHubAuth.bind(store)
    var dialog by remember { mutableStateOf(false) }
    var account by remember(store) { mutableStateOf(store.account) }
    val signedIn = account != null
    ListRow(
        MikaIcons.Person,
        stringResource(R.string.github_title),
        stringResource(if (signedIn) R.string.github_signed_in_as else R.string.github_not_signed_in, account?.login ?: ""),
        first = first,
        onClick = { dialog = true },
    ) {
        account?.let { acc ->
            RowValue("@${acc.login}")
            RowChevron()
        }
    }
    if (dialog) {
        GitHubSignInDialog(
            store = store,
            onDismissRequest = { dialog = false },
            onDone = { account = store.account; onDone() },
        )
    }
}

@Composable
private fun GitHubSignInDialog(
    store: GitHubStore,
    onDismissRequest: () -> Unit,
    onDone: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by GitHubAuth.state.collectAsState()
    val account by remember(store) { mutableStateOf(store.account) }

    MikaDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(R.string.github_title)) },
        text = {
            Column(
                modifier = Modifier.widthIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (val s = state) {
                    is GitHubAuth.State.Idle -> {
                        Text(text = stringResource(R.string.github_intro), style = MikaType.Body)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                onClick = { scope.launch { GitHubAuth.signIn() } },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.github_sign_in)) }
                            TextButton(onClick = onDismissRequest) { Text(stringResource(R.string.github_cancel)) }
                        }
                    }
                    is GitHubAuth.State.Code -> {
                        Text(text = stringResource(R.string.github_code, s.userCode))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(text = s.url, style = MikaType.Caption, modifier = Modifier.fillMaxWidth())
                            IconButton(onClick = { copyUrl(context, s.url) }) {
                                Icon(imageVector = MikaIcons.Copy, contentDescription = stringResource(R.string.github_copy))
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(onClick = { GitHubAuth.cancel(); onDismissRequest() }) { Text(stringResource(R.string.github_cancel)) }
                        }
                    }
                    is GitHubAuth.State.Working -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(Modifier.size(16.dp))
                            Text(text = s.step, style = MikaType.Body)
                        }
                    }
                    GitHubAuth.State.Done -> {
                        Text(text = stringResource(R.string.github_signed_in_as, (store.account ?: account)?.login ?: ""))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onDismissRequest(); onDone() }) { Text(stringResource(R.string.github_done)) }
                        }
                    }
                    is GitHubAuth.State.Failed -> {
                        Text(text = stringResource(R.string.github_failed, s.message))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { scope.launch { GitHubAuth.signIn() } }) { Text(stringResource(R.string.github_retry)) }
                            TextButton(onClick = onDismissRequest) { Text(stringResource(R.string.github_cancel)) }
                        }
                    }
                }
            }
        },
    )
}

private fun copyUrl(context: Context, url: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("github_url", url))
    android.widget.Toast.makeText(context, context.getString(R.string.github_copied), android.widget.Toast.LENGTH_SHORT).show()
}
