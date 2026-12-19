package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.util.IntentUtils

@Composable
fun PrivacyPolicyScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    DocumentScreenLayout(
        title = stringResource(R.string.settings_privacy_policy),
        onBack = onBack,
        modifier = modifier
    ) {
        InfoSectionCard(
            title = "No advertisements or trackers",
            body = "Tik Saver by Shotblix is completely advertisement-free. It contains no banner ads, interstitial ads, rewarded ads, pop-ups, or advertising SDKs."
        )
        InfoSectionCard(
            title = "Local-only storage",
            body = "Videos you save and your download history are stored strictly on your device inside Movies/TikSaver and local app storage. Tik Saver does not upload your saved videos or personal files to any server."
        )
        InfoSectionCard(
            title = "Network requests & security",
            body = "When you paste or share a link, Tik Saver connects directly over secure HTTPS to retrieve public metadata or download an authorized video file you explicitly request. Insecure HTTP links are rejected."
        )
        InfoSectionCard(
            title = "Clipboard & permissions",
            body = "Tik Saver only checks your clipboard when you tap Paste or when Auto-detect copied link is enabled in Settings. On modern Android versions, no broad storage permissions are requested."
        )
        InfoSectionCard(
            title = "Contact",
            body = "If you have questions about privacy, email bsbsgbsge@gmail.com or reach out on Telegram at @tpwxyzz."
        )
    }
}

@Composable
fun TermsOfServiceScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    DocumentScreenLayout(
        title = stringResource(R.string.settings_terms_of_service),
        onBack = onBack,
        modifier = modifier
    ) {
        InfoSectionCard(
            title = "Authorized use only",
            body = "You may only use Tik Saver to save content you own, have created, or are explicitly authorized to download. Always respect creator permissions, copyright law, and platform terms of service."
        )
        InfoSectionCard(
            title = "No bypassing restrictions",
            body = "Tik Saver does not bypass private-video settings, DRM, encryption, or platform technical protections. Where a platform restricts direct downloads, Tik Saver lets you open the original post to use the platform's built-in Save option if enabled by the creator."
        )
        InfoSectionCard(
            title = "User responsibility",
            body = "You are solely responsible for the links you submit and how you store, share, or redistribute downloaded videos."
        )
        InfoSectionCard(
            title = "Service availability",
            body = "Tik Saver is provided \"as is\" by Shotblix without warranties of uninterrupted availability or compatibility with third-party websites."
        )
        InfoSectionCard(
            title = "Developer contact",
            body = "Questions regarding these terms may be sent to bsbsgbsge@gmail.com or @tpwxyzz on Telegram."
        )
    }
}

@Composable
fun HelpSupportScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    DocumentScreenLayout(
        title = stringResource(R.string.settings_help_support),
        onBack = onBack,
        modifier = modifier
    ) {
        InfoSectionCard(
            title = "How to save a video",
            body = "Copy an authorized video link (HTTPS), open Tik Saver, tap Paste, and tap Download. Saved videos appear immediately inside the Downloads tab and in Movies/TikSaver on your device."
        )
        InfoSectionCard(
            title = "Sharing directly from another app",
            body = "Tap Share in another app and choose Tik Saver. The link is automatically populated, validated, and ready to check or save."
        )
        InfoSectionCard(
            title = "Why can't some TikTok links download directly?",
            body = "Tik Saver respects creator permissions and platform terms and never bypasses technical protections. For TikTok post links, Tik Saver checks public post details and gives you a quick button to open the video and use TikTok's native Save option if the creator allows downloads."
        )
        InfoSectionCard(
            title = "Managing storage",
            body = "Open Settings → Storage to check how much space your saved videos use and clear history (with or without deleting files)."
        )

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Need more help?",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Contact Shotblix support directly by email or Telegram.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { IntentUtils.sendSupportEmail(context) },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("help_email_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Email,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Email")
                    }
                    FilledTonalButton(
                        onClick = { IntentUtils.openTelegram(context) },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("help_telegram_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Telegram")
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentScreenLayout(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val scrollState = rememberScrollState()
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("doc_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            content()

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun InfoSectionCard(
    title: String,
    body: String
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
