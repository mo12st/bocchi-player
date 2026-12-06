package com.bocchi.player.ui.components

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bocchi.player.R

/**
 * Shown over Home and Library with the Local source while audio read
 * permission is missing. One button: ask, or, when the system will not ask
 * any more, open this app's own settings page.
 */
@Composable
fun MediaPermissionCard(
    permanentlyDenied: Boolean,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 4.dp,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.perm_media_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.perm_media_body), style = MaterialTheme.typography.bodyMedium)
            if (permanentlyDenied) {
                Text(stringResource(R.string.perm_media_denied), style = MaterialTheme.typography.bodyMedium)
            }
            Button(onClick = if (permanentlyDenied) onOpenSettings else onRequest) {
                Text(
                    stringResource(
                        if (permanentlyDenied) R.string.perm_media_open_settings else R.string.perm_media_allow,
                    ),
                )
            }
        }
    }
}

fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

/** True when the system will no longer show its dialog for [permission]. */
fun isPermanentlyDenied(activity: Activity?, permission: String, askedBefore: Boolean): Boolean =
    activity != null && askedBefore &&
        androidx.core.content.ContextCompat.checkSelfPermission(activity, permission) !=
        android.content.pm.PackageManager.PERMISSION_GRANTED &&
        !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
