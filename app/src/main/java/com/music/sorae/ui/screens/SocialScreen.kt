package com.music.sorae.ui.screens

import com.music.sorae.ui.components.spatialRecordBox

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.music.sorae.data.model.Song
import com.music.sorae.data.social.*
import com.music.sorae.ui.components.PillSegmentedControl
import com.music.sorae.ui.components.contentGlassPanel
import com.music.sorae.ui.components.contentGlassRim
import com.music.sorae.ui.components.PAGE_GUTTER
import com.music.sorae.ui.replay.ReplayCreditCard
import com.music.sorae.ui.theme.rememberArtworkPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun SocialExploreSelector(friends: Boolean, onSelect: (Boolean) -> Unit) {
    PillSegmentedControl(listOf("音楽", "友達"), if (friends) 1 else 0,
        onSelect = { onSelect(it == 1) },
        modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 8.dp))
}

/** The Explore friends section and the existing Search tab's People category
 * use this same screen/controller. No second search box or music player. */
@Composable
internal fun SocialScreen(
    client: SocialClient,
    contentPadding: PaddingValues,
    currentSong: Song?,
    replaySummary: String?,
    jamCode: String?,
    searchQuery: String? = null,
    active: Boolean = true,
    reducedMotion: Boolean = false,
    onSearch: () -> Unit,
    onMusic: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onJoin: (String) -> Unit,
    onOpenJam: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember(client) { mutableStateOf(false) }
    var error by remember(client) { mutableStateOf<String?>(null) }
    var feed by remember(client) { mutableStateOf<JSONObject?>(null) }
    var people by remember(client) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selected by remember(client) { mutableStateOf<String?>(null) }
    var person by remember(client) { mutableStateOf<JSONObject?>(null) }
    var conversation by remember(client) { mutableStateOf(false) }
    var messages by remember(client) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var blend by remember(client) { mutableStateOf<JSONObject?>(null) }
    var list by remember(client) { mutableStateOf<JSONObject?>(null) }
    var edit by remember(client) { mutableStateOf(false) }
    var confirmDelete by remember(client) { mutableStateOf(false) }
    val me = client.me
    val listState = rememberLazyListState()
    val ownId = me?.optString("id").orEmpty()
    // Retry transient read failures only; never replay writes or bypass a revoked grant.
    fun canRetry(e: Exception) = e is java.io.IOException ||
        (e is SocialFailure && (e.status == 429 || e.status in 500..599) && e.message != "social_not_configured")
    suspend fun refreshFeed() { feed = client.call("feed") }
    suspend fun refreshPerson(id: String) { person = client.call("profile", JSONObject().put("target", id)) }
    suspend fun refreshMessages(id: String) {
        messages = client.call("messages", JSONObject().put("target", id)).objects("messages")
    }
    fun perform(work: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null
        scope.launch {
            try { work() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = socialErrorText(e) }
            finally { busy = false }
        }
    }
    fun openPerson(id: String) {
        selected = id; person = null; conversation = false; messages = emptyList(); blend = null; list = null
    }
    fun back() {
        when {
            list != null -> list = null
            conversation -> conversation = false
            edit -> edit = false
            else -> { selected = null; person = null; blend = null }
        }
    }
    BackHandler(enabled = active && (selected != null || edit || list != null || conversation), onBack = ::back)
    val google = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { response ->
        perform {
            val token = GoogleSignIn.getSignedInAccountFromIntent(response.data)
                .getResult(com.google.android.gms.common.api.ApiException::class.java).idToken
                ?: error("google_verification_failed")
            client.login(token)
            refreshFeed()
        }
    }
    LaunchedEffect(client, client.token, active) {
        if (!active || client.token == null) return@LaunchedEffect
        try { client.restore(); refreshFeed() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = socialErrorText(e) }
    }
    LaunchedEffect(client, client.token, searchQuery, active) {
        people = emptyList()
        if (!active || client.token == null || searchQuery.isNullOrBlank()) return@LaunchedEffect
        delay(300)
        try { people = client.call("search", JSONObject().put("query", searchQuery)).objects("people") }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = socialErrorText(e) }
    }
    LaunchedEffect(client, selected, conversation, client.token, active) {
        val id = selected ?: return@LaunchedEffect
        if (!active || client.token == null) return@LaunchedEffect
        var backoff = 2_000L
        while (true) {
            try {
                refreshPerson(id)
                if (conversation) refreshMessages(id)
                backoff = 2_000L
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                person = null; messages = emptyList(); error = socialErrorText(e)
                if (!canRetry(e)) break
                delay(backoff); backoff = (backoff * 2).coerceAtMost(60_000L)
                continue
            }
            delay(if (conversation) 5_000 else 15_000)
        }
    }
    LaunchedEffect(client, client.token, selected, searchQuery, active) {
        if (!active || client.token == null || selected != null || searchQuery != null) return@LaunchedEffect
        var backoff = 2_000L
        while (true) {
            try { if (!busy) refreshFeed(); backoff = 2_000L } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                feed = null; error = socialErrorText(e)
                if (!canRetry(e)) break
                delay(backoff); backoff = (backoff * 2).coerceAtMost(60_000L)
                continue
            }
            delay(15_000)
        }
    }
    LaunchedEffect(selected, conversation, edit, list?.optString("id")) { listState.scrollToItem(0) }
    // Refresh the same server-owned list while either collaborator has it
    // open. Revoked access immediately removes the previously loaded screen.
    LaunchedEffect(client, client.token, list?.optString("id"), active) {
        val id = list?.optString("id") ?: return@LaunchedEffect
        if (!active || client.token == null) return@LaunchedEffect
        while (true) {
            delay(8_000)
            if (busy) continue
            try {
                list = client.call("playlist", JSONObject().put("ref", id)).getJSONObject("playlist")
            } catch (e: CancellationException) { throw e }
            catch (e: SocialFailure) {
                if (e.status == 401 || e.status == 403) list = null
                error = socialErrorText(e)
                break
            } catch (e: Exception) { error = socialErrorText(e); break }
        }
    }
    LaunchedEffect(conversation, messages.lastOrNull()?.optString("id")) {
        if (conversation && list == null && messages.isNotEmpty()) {
            val count = listState.layoutInfo.totalItemsCount
            if (count > 0 && (listState.firstVisibleItemIndex == 0 ||
                    (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= count - 3))
                listState.scrollToItem(count - 1)
        }
    }

    val profile = person?.optJSONObject("profile")
    val target = selected
    val currentTrack = currentSong?.socialTrack()
    val members = feed?.objects("people").orEmpty()
    fun relation(action: String, id: String) = perform {
        client.call(action, JSONObject().put("target", id))
        refreshFeed()
        if (selected == id) {
            if (action == "block") { selected = null; person = null; conversation = false }
            else refreshPerson(id)
        }
        if (searchQuery != null && searchQuery.isNotBlank())
            people = client.call("search", JSONObject().put("query", searchQuery)).objects("people")
    }
    fun send(kind: String, text: String = "", track: JSONObject? = null, ref: String? = null, after: () -> Unit = {}) {
        val id = selected ?: return
        perform {
            val data = JSONObject().put("target", id).put("kind", kind).put("text", text)
            if (track != null) data.put("track", track)
            if (ref != null) data.put("ref", ref)
            client.call("send", data); refreshMessages(id); after()
        }
    }

    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (searchQuery == null && target == null && !edit && list == null) {
            item { SocialTitle("見つける"); SocialExploreSelector(true) { if (!it) onMusic() } }
        }
        if (error != null) item {
            Text(error.orEmpty(), color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = PAGE_GUTTER))
        }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER)) }
        if (client.token == null) {
            item {
                SocialPanel {
                    Text("音楽で、つながる。", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("GoogleでSorae IDを作成します。検索には名前とIDのみ表示されます。プロフィールは承認済みフォロワーにのみ公開され、再生状況と好みは初期状態では非公開です。")
                    SocialButton("Googleでログイン", enabled = !busy) {
                        perform {
                            val id = client.clientId()
                            val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                                .requestIdToken(id).requestProfile().build()
                            google.launch(GoogleSignIn.getClient(context, options).signInIntent)
                        }
                    }
                }
            }
        } else if (me == null) {
            item { SocialButton("プロフィールを読み込む", enabled = !busy) { perform { client.restore(); refreshFeed() } } }
        } else if (edit) {
            item {
                SocialButton("戻る") { back() }
                ProfileEditor(me, currentTrack, enabled = !busy,
                    onSave = { data -> perform { client.update(data); edit = false; refreshFeed() } },
                    onLogout = { perform { client.logout(); feed = null; people = emptyList(); edit = false } },
                    onDelete = { confirmDelete = true })
            }
        } else if (list != null) {
            val playlist = list!!
            item {
                SocialButton("戻る") { back() }
                SocialTitle(playlist.optString("title"))
                SocialPanel {
                    val tracks = playlist.objects("tracks")
                    SocialButton("再生", enabled = tracks.isNotEmpty()) { onPlay(tracks.mapNotNull { it.socialSong() }, 0) }
                    SocialButton("再生中の曲を追加", enabled = currentTrack != null && !busy) {
                        perform {
                            list = client.call("append", JSONObject().put("ref", playlist.optString("id"))
                                .put("tracks", listOfNotNull(currentTrack).socialArray())).getJSONObject("playlist")
                            refreshFeed()
                        }
                    }
                    if (playlist.optString("owner") == ownId) SocialButton("共同プレイリストを削除", enabled = !busy) {
                        perform {
                            client.call("delete_playlist", JSONObject().put("ref", playlist.optString("id")))
                            list = null; refreshFeed()
                        }
                    }
                }
            }
            items(playlist.objects("tracks"), key = { it.optString("id") }) { track ->
                SocialTrackRow(track, { track.socialSong()?.let { onPlay(listOf(it), 0) } }) {
                    SocialButton("削除", enabled = !busy) {
                        perform {
                            list = client.call("remove", JSONObject().put("ref", playlist.optString("id"))
                                .put("target", track.optString("id"))).getJSONObject("playlist")
                            refreshFeed()
                        }
                    }
                }
            }
        } else if (target != null) {
            item { SocialButton("戻る") { back() } }
            if (person != null) {
                if (conversation) {
                    item { SocialTitle(person!!.optString("name")) }
                    items(messages, key = { it.optString("id") }) { message ->
                        val mine = message.optString("from") == ownId
                        SocialPanel {
                            Text(if (mine) "あなた" else person!!.optString("name"),
                                style = MaterialTheme.typography.labelSmall)
                            when (message.optString("kind")) {
                                "track" -> message.optJSONObject("track")?.let { track ->
                                    SocialTrackRow(track, { track.socialSong()?.let { onPlay(listOf(it), 0) } })
                                }
                                "replay" -> {
                                    val parts = message.optString("text").split("\n", limit = 3)
                                    ReplayCreditCard(label = if (parts.size > 1) parts[0] else "Replay", value = parts.getOrNull(1) ?: parts[0],
                                        detail = parts.getOrNull(2), artworkUrl = null,
                                        holder = if (mine) me.optString("name") else person!!.optString("name"),
                                        memberSince = null, onClick = null)
                                    Text(message.optString("text"), style = MaterialTheme.typography.bodyMedium)
                                }
                                "jam" -> SocialButton("Listen Togetherに参加") { onJoin(message.optString("ref")) }
                                "playlist" -> SocialButton("共同プレイリストを開く") {
                                    perform { list = client.call("playlist", JSONObject().put("ref", message.optString("ref"))).getJSONObject("playlist") }
                                }
                            }
                            if (message.optString("kind") != "replay" && message.optString("text").isNotBlank())
                                Text(message.optString("text"))
                        }
                    }
                    item {
                        var draft by remember(target) { mutableStateOf("") }
                        SocialPanel {
                            OutlinedTextField(draft, { draft = it.take(1000) }, modifier = Modifier.fillMaxWidth(),
                                label = { Text("メッセージ") })
                            SocialButton("送信", enabled = draft.isNotBlank() && !busy) { send("text", draft, after = { draft = "" }) }
                            SocialButton("再生中の曲を共有", enabled = currentTrack != null && !busy) { send("track", draft, currentTrack, after = { draft = "" }) }
                            SocialButton("Replayを共有", enabled = replaySummary != null && !busy) { replaySummary?.let { send("replay", it) } }
                            SocialButton("Listen Togetherへ招待", enabled = !busy) {
                                if (jamCode != null) send("jam", ref = jamCode) else onOpenJam()
                            }
                        }
                    }
                } else {
                    item {
                        ProfileHeader(person!!.optString("name"), person!!.optString("handle"), profile)
                        SocialPanel {
                            val relationState = person!!.optString("relation")
                            SocialButton(when (relationState) { "approved" -> "フォロー中・解除"; "pending" -> "承認待ち・取り消し"; else -> "フォローする" }, enabled = !busy) {
                                relation(if (relationState.isEmpty()) "follow" else "unfollow", target)
                            }
                            if (person!!.optBoolean("mutual")) {
                                SocialButton("メッセージ") { conversation = true }
                                SocialButton("音楽の相性・Blend", enabled = !busy) {
                                    perform { blend = client.call("blend", JSONObject().put("target", target)) }
                                }
                                var title by remember(target) { mutableStateOf("") }
                                OutlinedTextField(title, { title = it.take(100) }, label = { Text("共同プレイリスト名") }, modifier = Modifier.fillMaxWidth())
                                SocialButton("共同プレイリストを作成", enabled = title.isNotBlank() && !busy) {
                                    perform {
                                        list = client.call("create_playlist", JSONObject().put("title", title)
                                            .put("members", JSONArray().put(target))).getJSONObject("playlist")
                                        title = ""; refreshFeed()
                                    }
                                }
                            }
                            SocialButton("ブロック", enabled = !busy) { relation("block", target) }
                        }
                    }
                    person!!.optJSONObject("playing")?.let { track ->
                        item { SocialTitle("現在再生中"); SocialTrackRow(track, { track.socialSong()?.let { onPlay(listOf(it), 0) } }) }
                    }
                    val favorites = profile?.objects("favorites").orEmpty()
                    if (favorites.isNotEmpty()) item { SocialTitle("Favorite Music"); FavoriteFlow(favorites, reducedMotion, onPlay) }
                    profile?.optJSONObject("song")?.let { track ->
                        item { SocialTitle("プロフィール曲"); SocialTrackRow(track, { track.socialSong()?.let { onPlay(listOf(it), 0) } }) }
                    }
                    blend?.let { result ->
                        item {
                            SocialPanel {
                                Text("Music Compatibility", style = MaterialTheme.typography.titleLarge)
                                Text(if (result.isNull("score")) "共有されたお気に入りがありません" else result.optInt("score").toString() + "%")
                                Text("公開されたお気に入り曲の一致率")
                                val tracks = result.objects("tracks").mapNotNull { it.socialSong() }
                                SocialButton("Blendを再生", enabled = tracks.isNotEmpty()) { onPlay(tracks, 0) }
                            }
                        }
                    }
                }
            }
        } else if (searchQuery != null) {
            item { SocialTitle("ユーザー") }
            if (searchQuery.isBlank()) item { SocialPanel { Text("上の検索欄でSorae IDまたは名前を検索できます。") } }
            else if (people.isEmpty()) item { SocialPanel { Text("一致するユーザーが見つからないか、検索中です。") } }
            items(people, key = { it.optString("id") }) { user -> PersonRow(user) { openPerson(user.optString("id")) } }
        } else {
            item {
                ProfileHeader(me.optString("name"), me.optString("handle"), me)
                SocialPanel {
                    SocialButton("プロフィールを編集") { edit = true }
                    SocialButton("友達を検索", onClick = onSearch)
                    SocialButton("Listen Together", onClick = onOpenJam)
                }
            }
            val requests = feed?.objects("requests").orEmpty()
            if (requests.isNotEmpty()) item { SocialTitle("フォローリクエスト") }
            items(requests, key = { "request:" + it.optString("id") }) { user ->
                SocialPanel {
                    Text(user.optString("name") + "  @" + user.optString("handle"))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SocialButton("承認", enabled = !busy) { relation("approve", user.optString("id")) }
                        SocialButton("拒否", enabled = !busy) { relation("reject", user.optString("id")) }
                    }
                }
            }
            item { SocialTitle("友達・フォロー") }
            if (members.isEmpty()) item { SocialPanel { Text("まだつながりがありません。検索からフォローをリクエストできます。") } }
            items(members, key = { "person:" + it.optString("id") }) { user ->
                PersonRow(user) { openPerson(user.optString("id")) }
            }
            me.optJSONObject("song")?.let { track ->
                item { SocialTitle("プロフィール曲"); SocialPanel { SocialTrackRow(track, { track.socialSong()?.let { onPlay(listOf(it), 0) } }) } }
            }
            replaySummary?.let { summary ->
                item {
                    SocialTitle("My Replay")
                    val parts = summary.split("\n", limit = 3)
                    ReplayCreditCard(label = parts.first(), value = parts.getOrNull(1).orEmpty(),
                        detail = parts.getOrNull(2), artworkUrl = currentSong?.thumbnailUrl,
                        holder = me.optString("name"), memberSince = null, onClick = null,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER))
                }
            }
            val favorites = me.objects("favorites")
            if (favorites.isNotEmpty()) item { SocialTitle("Favorite Music"); FavoriteFlow(favorites, reducedMotion, onPlay) }
            val lists = feed?.objects("playlists").orEmpty()
            if (lists.isNotEmpty()) item { SocialTitle("共同プレイリスト") }
            items(lists, key = { "list:" + it.optString("id") }) { playlist ->
                SocialPanel {
                    SocialButton(playlist.optString("title")) { list = playlist }
                    Text(playlist.objects("tracks").size.toString() + " 曲")
                }
            }
            val blocked = feed?.objects("blocked").orEmpty()
            if (blocked.isNotEmpty()) item { SocialTitle("ブロック中") }
            items(blocked, key = { "blocked:" + it.optString("id") }) { user ->
                SocialPanel { Text(user.optString("name")); SocialButton("解除", enabled = !busy) { relation("unblock", user.optString("id")) } }
            }
        }
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text("Soraeアカウントを削除しますか？") },
        text = { Text("プロフィール、フォロー、メッセージ、所有する共同プレイリストを削除します。YouTubeアカウントや端末の音楽には影響しません。") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; perform { client.deleteAccount(); feed = null; edit = false } }) { Text("削除") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("キャンセル") } })
}

@Composable private fun SocialTitle(title: String) {
    Text(title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 6.dp))
}
@Composable private fun SocialPanel(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 3.dp)
        .contentGlassPanel(shape, MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .65f)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}
@Composable private fun SocialButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = CircleShape
    Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .38f),
        modifier = Modifier.clip(shape).contentGlassPanel(shape, MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = enabled, onClick = onClick).heightIn(min = 48.dp).wrapContentHeight()
            .padding(horizontal = 16.dp, vertical = 8.dp))
}
@Composable private fun ProfileHeader(name: String, handle: String, profile: JSONObject?) {
    val avatar = profile?.optString("avatar")?.takeIf { it.isNotBlank() }
    val palette = rememberArtworkPalette(avatar)
    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(palette.elevated, MaterialTheme.colorScheme.background)))
        .padding(horizontal = PAGE_GUTTER, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(132.dp).clip(CircleShape).contentGlassRim(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            if (avatar != null) AsyncImage(avatar, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Text(name.take(1), style = MaterialTheme.typography.displayLarge)
        }
        Text(name, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("@" + handle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (profile == null) Text("非公開プロフィール")
        else Text(profile.optString("bio"), textAlign = TextAlign.Center)
    }
}
@Composable private fun PersonRow(user: JSONObject, onClick: () -> Unit) {
    val profile = user.optJSONObject("profile")
    val avatar = profile?.optString("avatar")?.takeIf { it.isNotBlank() }
    val playing = user.optJSONObject("playing")
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center) {
            if (avatar != null) AsyncImage(avatar, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Text(user.optString("name").take(1))
        }
        Column(Modifier.weight(1f)) {
            Text(user.optString("name"), fontWeight = FontWeight.SemiBold)
            Text("@" + user.optString("handle"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (playing != null) Text("再生中 · " + playing.optString("title"), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("›", style = MaterialTheme.typography.headlineSmall)
    }
}
@Composable private fun SocialTrackRow(track: JSONObject, onPlay: () -> Unit, action: @Composable () -> Unit = {}) {
    val song = track.socialSong()
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AsyncImage(song?.thumbnailUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.size(54.dp).clip(RoundedCornerShape(8.dp)))
        Column(Modifier.weight(1f).clickable(onClick = onPlay)) {
            Text(track.optString("title"), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(track.optString("artist"), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SocialButton("▶", onClick = onPlay)
        action()
    }
}
@Composable private fun FavoriteFlow(tracks: List<JSONObject>, reducedMotion: Boolean, play: (List<Song>, Int) -> Unit) {
    CenteredArtworkRow(tracks, tracks.map { it.optString("id") }, reducedMotion,
        artwork = { it.socialSong()?.thumbnailUrl?.let { url -> EditorialArtwork(url = url) } }) { track, modifier ->
        val song = track.socialSong()
        Column(modifier.clickable { song?.let { play(listOf(it), 0) } }, horizontalAlignment = Alignment.CenterHorizontally) {
            val shape = RoundedCornerShape(12.dp)
            AsyncImage(song?.thumbnailUrl, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f).spatialRecordBox().clip(shape).contentGlassRim(shape))
            Text(track.optString("title"), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text(track.optString("artist"), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}
@Composable private fun ProfileEditor(profile: JSONObject, current: JSONObject?, enabled: Boolean,
    onSave: (JSONObject) -> Unit, onLogout: () -> Unit, onDelete: () -> Unit) {
    var name by remember(profile) { mutableStateOf(profile.optString("name")) }
    var handle by remember(profile) { mutableStateOf(profile.optString("handle")) }
    var bio by remember(profile) { mutableStateOf(profile.optString("bio")) }
    var playing by remember(profile) { mutableStateOf(profile.optBoolean("sharePlaying")) }
    var taste by remember(profile) { mutableStateOf(profile.optBoolean("shareTaste")) }
    var favorites by remember(profile) { mutableStateOf(profile.objects("favorites")) }
    var song by remember(profile) { mutableStateOf(profile.optJSONObject("song")) }
    SocialTitle("プロフィール編集")
    SocialPanel {
        OutlinedTextField(name, { name = it.take(60) }, label = { Text("表示名") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(handle, { handle = it.take(24) }, label = { Text("Sorae ID") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(bio, { bio = it.take(280) }, label = { Text("自己紹介") }, modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("再生状況を承認済みフォロワーに共有", Modifier.weight(1f)); Switch(playing, { playing = it })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("お気に入りを共有・Blendに使用", Modifier.weight(1f)); Switch(taste, { taste = it })
        }
        Text("プロフィール曲: " + (song?.optString("title") ?: "未設定"))
        SocialButton("再生中の曲をプロフィール曲に", enabled = current != null) { song = current }
        if (song != null) SocialButton("プロフィール曲を解除") { song = null }
        SocialButton("再生中の曲をお気に入りに追加", enabled = current != null) {
            current?.let { favorites = (favorites + it).distinctBy { item -> item.optString("id") }.take(40) }
        }
        favorites.forEach { track ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(track.optString("title"), Modifier.weight(1f))
                SocialButton("削除") { favorites = favorites.filterNot { it.optString("id") == track.optString("id") } }
            }
        }
        SocialButton("保存", enabled = enabled && name.isNotBlank() && handle.isNotBlank()) {
            onSave(JSONObject().put("name", name).put("handle", handle).put("bio", bio)
                .put("sharePlaying", playing).put("shareTaste", taste).put("favorites", favorites.socialArray())
                .apply { if (song != null) put("track", song) })
        }
        Text("非公開アカウント。承認したフォロワーだけがプロフィールを閲覧できます。DMと共同編集は相互フォロー制です。")
        SocialButton("ログアウト", enabled, onLogout)
        SocialButton("Soraeアカウントを削除", enabled, onDelete)
    }
}

internal data class SocialShare(val kind: String, val text: String = "", val track: JSONObject? = null)

/** Recipient picker in the existing poster share flow, not a second share system. */
@Composable
internal fun SocialRecipientPicker(client: SocialClient, payload: SocialShare, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var friends by remember(client) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var playlists by remember(client) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember(client) { mutableStateOf(true) }
    var failure by remember(client) { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    LaunchedEffect(client) {
        try {
            val feed = client.call("feed")
            friends = feed.objects("people").filter { it.optBoolean("mutual") }
            playlists = feed.objects("playlists")
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { failure = socialErrorText(e) }
        finally { loading = false }
    }
    fun deliver(action: suspend () -> Unit) {
        if (loading) return
        loading = true; failure = null
        scope.launch {
            try { action(); onDismiss() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { failure = socialErrorText(e) }
            finally { loading = false }
        }
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 580.dp),
        contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { SocialTitle("友達に共有") }
        if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER)) }
        if (failure != null) item { SocialPanel { Text(failure.orEmpty()) } }
        if (payload.kind == "track") item {
            SocialPanel {
                Text(payload.track?.optString("title").orEmpty(), fontWeight = FontWeight.Bold)
                OutlinedTextField(note, { note = it.take(1000) }, label = { Text("メッセージ（任意）") }, modifier = Modifier.fillMaxWidth())
            }
        }
        if (!loading && friends.isEmpty()) item { SocialPanel { Text("相互フォローの友達がいません。") } }
        items(friends, key = { it.optString("id") }) { friend ->
            SocialPanel {
                Text(friend.optString("name") + "  @" + friend.optString("handle"))
                SocialButton("送信", enabled = !loading) {
                    deliver {
                        client.call("send", JSONObject().put("target", friend.optString("id")).put("kind", payload.kind)
                            .put("text", if (payload.kind == "track") note else payload.text)
                            .apply { if (payload.track != null) put("track", payload.track) })
                    }
                }
            }
        }
        if (payload.track != null && playlists.isNotEmpty()) item { SocialTitle("共同プレイリストに追加") }
        if (payload.track != null) items(playlists, key = { "playlist:" + it.optString("id") }) { playlist ->
            SocialPanel {
                Text(playlist.optString("title"))
                SocialButton("追加", enabled = !loading) {
                    deliver { client.call("append", JSONObject().put("ref", playlist.optString("id"))
                        .put("tracks", listOfNotNull(payload.track).socialArray())) }
                }
            }
        }
    }
}
