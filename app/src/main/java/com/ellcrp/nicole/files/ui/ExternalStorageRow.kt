package com.ellcrp.nicole.files.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ellcrp.nicole.R
import com.ellcrp.nicole.files.ExternalStorage
import com.ellcrp.nicole.ui.components.ListRow
import com.ellcrp.nicole.ui.components.RowChevron
import com.ellcrp.nicole.ui.components.RowValue
import com.ellcrp.nicole.ui.components.ValueTone
import com.ellcrp.nicole.ui.theme.MikaIcons
import androidx.compose.ui.res.stringResource

/** Settings row: grant full access to the phone's shared storage (All files access). */
@Composable
fun ExternalStorageRow(first: Boolean = false) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(ExternalStorage.isGranted(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = ExternalStorage.isGranted(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    ListRow(
        MikaIcons.Folder,
        stringResource(R.string.ext_storage_title),
        stringResource(R.string.ext_storage_sub),
        first = first,
        onClick = { runCatching { context.startActivity(ExternalStorage.requestIntent(context)) } },
    ) {
        RowValue(
            stringResource(if (granted) R.string.ext_storage_granted else R.string.ext_storage_denied),
            if (granted) ValueTone.Ok else ValueTone.Warn,
        )
        RowChevron()
    }
}
