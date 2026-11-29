package app.jskmusic.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.jskmusic.ui.theme.JskColors

/**
 * Shown on the next launch after an uncaught failure: the real stack trace, a
 * copy button and a share button, so a bug report carries evidence instead of a
 * description. "Dismiss" keeps the log readable in Settings until cleared.
 */
@Composable
fun CrashReportDialog(report: String, onDismiss: () -> Unit) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = JskColors.SurfaceHighest,
        title = { Text("The app crashed last time", color = JskColors.TextPrimary) },
        text = {
            Column {
                Text(
                    "This is the exact error, captured on your device. Copy or share it and the " +
                        "bug can be fixed properly.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = JskColors.TextSecondary
                )
                Spacer(Modifier.padding(top = 10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(JskColors.Surface)
                        .padding(10.dp)
                ) {
                    Text(
                        text = report,
                        color = JskColors.TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                copyToClipboard(context, report, "JSK Music crash report")
                onDismiss()
            }) { Text("Copy", color = JskColors.Accent) }
        },
        dismissButton = {
            TextButton(onClick = {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "JSK Music crash report")
                    putExtra(Intent.EXTRA_TEXT, report)
                }
                runCatching {
                    context.startActivity(Intent.createChooser(intent, "Share crash report"))
                }
                onDismiss()
            }) { Text("Share", color = JskColors.TextSecondary) }
        }
    )
}

fun copyToClipboard(context: Context, text: String, label: String) {
    runCatching {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}
