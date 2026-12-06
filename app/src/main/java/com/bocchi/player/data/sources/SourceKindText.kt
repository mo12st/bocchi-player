package com.bocchi.player.data.sources

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bocchi.player.R

/**
 * What the sources screen shows for a kind, in the app's language.
 * Names of services (JioSaavn, YouTube Music) are proper names and stay as they are.
 */
@Composable
fun SourceKind.displayLabel(): String = when (this) {
    SourceKind.ADDON -> stringResource(R.string.source_kind_addon)
    SourceKind.CUSTOM_MODULE -> stringResource(R.string.source_kind_custom_module)
    SourceKind.MODULE -> stringResource(R.string.source_kind_module)
    else -> label
}

/** The quality and feature tags under a source: file formats stay, words are translated. */
@Composable
fun SourceKind.displayTags(): List<String> = labels.map { tag ->
    when (tag) {
        "Lossless" -> stringResource(R.string.source_tag_lossless)
        "Hi-Res" -> stringResource(R.string.source_tag_hi_res)
        "Plugins" -> stringResource(R.string.source_tag_plugins)
        "High Quality" -> stringResource(R.string.source_tag_high_quality)
        "Lossy" -> stringResource(R.string.source_tag_lossy)
        "Full catalogue" -> stringResource(R.string.source_tag_full_catalogue)
        "Radio" -> stringResource(R.string.source_tag_radio)
        else -> tag
    }
}

private fun sourceMessageRes(text: String): Int? = when (text) {
    "An addon URL is required" -> R.string.source_msg_addon_url_required
    "A module index URL is required" -> R.string.source_msg_module_url_required
    "Could not reach the module index" -> R.string.source_msg_no_module_index
    "No manifest · search works" -> R.string.source_msg_no_manifest
    "Could not reach the addon" -> R.string.source_msg_no_addon
    "Failed" -> R.string.source_msg_failed
    AddonSource.NEEDS_LOSSLESS_OUTPUT -> R.string.source_msg_needs_lossless_output
    else -> null
}

/** A health message the sources code wrote in English, shown in the app's language. */
@Composable
fun localizedSourceMessage(text: String): String = sourceMessageRes(text)?.let { stringResource(it) } ?: text

/** The same, for code that is not composable. */
fun localizedSourceMessage(context: android.content.Context, text: String): String =
    sourceMessageRes(text)?.let { context.getString(it) } ?: text

fun SourceKind.displayLabel(context: android.content.Context): String = when (this) {
    SourceKind.ADDON -> context.getString(R.string.source_kind_addon)
    SourceKind.CUSTOM_MODULE -> context.getString(R.string.source_kind_custom_module)
    SourceKind.MODULE -> context.getString(R.string.source_kind_module)
    else -> label
}

/** [SourceConfig.displayName], with the generic kind word in the app's language. */
@Composable
fun SourceConfig.localizedName(): String = label.ifBlank {
    baseUrl.takeIf { it.isNotBlank() }
        ?.let { runCatching { android.net.Uri.parse(it).host }.getOrNull() }
        ?: kind.displayLabel()
}
