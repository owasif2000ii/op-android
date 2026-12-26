package com.op.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val TERMS = """
1. Age. You must be at least 14 years old to use One Peice.

2. Your account. One phone number may have one account. Give true information, keep your password secret, and do not use another person's phone number.

3. Acceptable use. Do not harass, threaten, scam, spam or impersonate anyone. Do not share illegal or sexually exploitative content, including in pictures, voice messages or groups, and do not attack or misuse the service.

4. Enforcement. The admin may block or delete accounts that break these terms.

5. Official channel. Service notices are posted in the One Peice official channel.

6. No warranty. One Peice is a small personal project provided as it is. It may be unavailable, lose data or stop at any time.

7. Changes. These terms may change. Important changes are announced in the official channel.

Developer: MD BAITUL OWASIF (Telegram: @silentowasif)
"""

private const val PRIVACY = """
What we collect: your phone number (not verified), name, username, Gmail address, profile picture, protected (hashed) passwords and PINs, friend list, groups, messages, pictures, voice messages, reactions, block/mute settings, a notification device ID, join date and last seen time.

Where it is kept: on Cloudflare servers. Verification emails are sent through Google Apps Script.

Important: messages, pictures and voice messages are NOT end-to-end encrypted. The developer controls the server and could technically access stored data. Secret snow messages and Private chats are only hidden on screen.

Microphone and camera: used only when you record a voice message or take a picture. Camera pictures are also saved in your gallery.

Notifications: delivered by Google Firebase Cloud Messaging. The sender or group name and message text pass through Google for this.

Admin panel: shows your name, username, phone number, Gmail, join date, last seen and online status, plus total message counts. It does not display message content or passwords.

Other users see: your name, username, profile picture, join date and, unless you block or restrict them, your online status.

Translation: uses Google ML Kit on your phone. Message text is not sent to a translation server, but Google may receive technical usage data.

Sharing: we do not sell your data or show ads.

Deletion: you can delete your account from Settings. Copies that others forwarded or saved may remain as text.

Contact: Telegram @silentowasif
"""

@Composable
fun LegalScreen(page: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        TextButton(onClick = onBack) { Text("← Back") }
        Text(if (page == "terms") "Terms of Service" else "Privacy Policy", fontSize = 26.sp)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(if (page == "terms") TERMS else PRIVACY)
        }
    }
}
