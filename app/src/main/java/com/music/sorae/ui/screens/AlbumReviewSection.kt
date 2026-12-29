package com.music.sorae.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.music.sorae.ui.components.PAGE_GUTTER
import com.music.sorae.ui.components.contentGlassPanel
import androidx.compose.foundation.shape.RoundedCornerShape
import java.security.MessageDigest
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/** Private device-local notes. Never uploads listening history or opinions. */
@Composable
internal fun AlbumReviewSection(albumId: String, account: String) {
    val context = LocalContext.current
    val prefs = remember(context) { context.applicationContext.getSharedPreferences("sorae_album_reviews", Context.MODE_PRIVATE) }
    val key = remember(albumId, account) {
        MessageDigest.getInstance("SHA-256").digest((account + "\u0000" + albumId).toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
    val stored = remember(key) { runCatching { JSONObject(prefs.getString(key, "{}") ?: "{}") }.getOrElse { JSONObject() } }
    var rating by remember(key) { mutableIntStateOf(stored.optInt("rating").coerceIn(0, 5)) }
    var note by remember(key) { mutableStateOf(stored.optString("note")) }
    var saved by remember(key) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var saving by remember(key) { mutableStateOf(false) }
    var expanded by remember(key) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 8.dp)
        .contentGlassPanel(RoundedCornerShape(20.dp), MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .4f)).padding(14.dp)) {
        Text("Album Review", style = MaterialTheme.typography.titleLarge)
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (rating > 0) "★".repeat(rating) + "☆".repeat(5 - rating) + "  編集" else "自分の評価を記録")
        }
        if (expanded) {
            Text("端末内に保存する非公開の評価です。")
            Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                (1..5).forEach { n ->
                    TextButton(onClick = { rating = n; saved = false }, contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.weight(1f)) { Text(if (n <= rating) "★" else "☆", style = MaterialTheme.typography.titleLarge) }
                }
            }
            OutlinedTextField(note, { note = it.take(2000); saved = false }, modifier = Modifier.fillMaxWidth(),
                label = { Text("感想") }, minLines = 2)
            Row {
                TextButton(onClick = {
                    val payload = JSONObject().put("rating", rating).put("note", note).toString()
                    saving = true
                    scope.launch {
                        try {
                            saved = withContext(Dispatchers.IO) { prefs.edit().putString(key, payload).commit() }
                        } finally { saving = false }
                    }
                }, enabled = !saving && (rating > 0 || note.isNotBlank())) { Text(if (saved) "保存済み" else "保存") }
                TextButton(enabled = !saving, onClick = { prefs.edit().remove(key).apply(); rating = 0; note = ""; saved = false }) { Text("削除") }
            }
        }
    }
}
