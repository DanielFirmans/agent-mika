package com.wangzan101.mika.settings.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.R
import com.wangzan101.mika.settings.GitHubAuth
import com.wangzan101.mika.settings.GitHubStore
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.RowValue
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

@Composable
fun GitHubSignInRow(store: GitHubStore, first: Boolean = false, onDone: () -> Unit = {}) {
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
    val c = MikaTheme.colors
    val context = LocalContext.current
    val state by GitHubAuth.state.collectAsState()
    val account by remember(store) { mutableStateOf(store.account) }

    MikaDialog(
        onDismissRequest = {
            if (state is GitHubAuth.State.Code) GitHubAuth.cancel()
            onDismissRequest()
        },
        title = { Text(text = stringResource(R.string.github_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (val s = state) {
                    is GitHubAuth.State.Idle -> {
                        Text(text = stringResource(R.string.github_intro), style = MikaType.Body, color = c.ink2)
                    }
                    is GitHubAuth.State.Code -> {
                        Text(
                            text = "Tap the code below to copy, then paste it in your browser to sign in:",
                            style = MikaType.Caption,
                            color = c.ink3,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.fill)
                                .border(1.dp, c.hair, RoundedCornerShape(14.dp))
                                .clickable { copyText(context, "github_code", s.userCode, "Code copied: ${s.userCode}") }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = s.userCode,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 2.sp,
                                color = c.ink,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(MikaIcons.Copy, contentDescription = "Copy code", tint = c.accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy", style = MikaType.Caption, color = c.accent, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { copyText(context, "github_url", s.url, context.getString(R.string.github_copied)) }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = s.url,
                                style = MikaType.Caption,
                                color = c.ink3,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { copyText(context, "github_url", s.url, context.getString(R.string.github_copied)) },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(MikaIcons.Copy, contentDescription = stringResource(R.string.github_copy), tint = c.ink3, modifier = Modifier.size(16.dp))
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = c.accent)
                            Text("Waiting for authorization…", style = MikaType.Caption, color = c.ink3)
                        }
                    }
                    is GitHubAuth.State.Working -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = c.accent)
                            Text(text = s.step, style = MikaType.Body, color = c.ink)
                        }
                    }
                    GitHubAuth.State.Done -> {
                        Text(
                            text = stringResource(R.string.github_signed_in_as, (store.account ?: account)?.login ?: ""),
                            style = MikaType.Body,
                            color = c.ink,
                        )
                    }
                    is GitHubAuth.State.Failed -> {
                        Text(
                            text = stringResource(R.string.github_failed, s.message),
                            style = MikaType.Body,
                            color = c.bad,
                        )
                    }
                }
            }
        },
        actions = {
            when (val s = state) {
                is GitHubAuth.State.Idle -> SymmetricDialogButtons(
                    leftLabel = stringResource(R.string.github_cancel),
                    onLeft = onDismissRequest,
                    rightLabel = "Login",
                    onRight = { GitHubAuth.startSignIn() },
                )
                is GitHubAuth.State.Code -> SymmetricDialogButtons(
                    leftLabel = stringResource(R.string.github_cancel),
                    onLeft = { GitHubAuth.cancel(); onDismissRequest() },
                    rightLabel = "Open browser",
                    onRight = {
                        copyText(context, "github_code", s.userCode, "Code copied: ${s.userCode}")
                        openDeviceBrowser(context, s.url)
                    },
                )
                is GitHubAuth.State.Working -> Row(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.fill)
                        .border(1.dp, c.hair, RoundedCornerShape(12.dp))
                        .clickable { GitHubAuth.cancel(); onDismissRequest() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(stringResource(R.string.github_cancel), style = MikaType.BodyStrong, color = c.ink, maxLines = 1)
                }
                GitHubAuth.State.Done -> Row(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.accent)
                        .clickable { onDismissRequest(); onDone() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(stringResource(R.string.github_done), style = MikaType.BodyStrong, color = c.onAccent, maxLines = 1)
                }
                is GitHubAuth.State.Failed -> SymmetricDialogButtons(
                    leftLabel = stringResource(R.string.github_cancel),
                    onLeft = onDismissRequest,
                    rightLabel = stringResource(R.string.github_retry),
                    onRight = { GitHubAuth.startSignIn() },
                )
            }
        },
    )
}

@Composable
private fun SymmetricDialogButtons(
    leftLabel: String,
    onLeft: () -> Unit,
    rightLabel: String,
    onRight: () -> Unit,
) {
    val c = MikaTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier
                .weight(1f)
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(c.fill)
                .border(1.dp, c.hair, RoundedCornerShape(12.dp))
                .clickable(onClick = onLeft),
            contentAlignment = Alignment.Center,
        ) {
            Text(leftLabel, style = MikaType.BodyStrong, color = c.ink, maxLines = 1)
        }
        androidx.compose.foundation.layout.Box(
            Modifier
                .weight(1f)
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(c.accent)
                .clickable(onClick = onRight),
            contentAlignment = Alignment.Center,
        ) {
            Text(rightLabel, style = MikaType.BodyStrong, color = c.onAccent, maxLines = 1)
        }
    }
}

private fun copyText(context: Context, label: String, value: String, toast: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
    Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
}

private fun openDeviceBrowser(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        Toast.makeText(context, "Could not open browser", Toast.LENGTH_SHORT).show()
    }
}
