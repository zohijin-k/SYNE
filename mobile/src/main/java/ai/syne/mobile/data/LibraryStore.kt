package ai.syne.mobile.data

import ai.syne.core.share.AlbumBundle
import ai.syne.core.share.RemoteSync
import ai.syne.core.share.SharedTrack
import ai.syne.core.share.SyncState
import ai.syne.core.share.SyncStatus
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 모바일 보관함(오프라인 우선). 차량에서 내보낸 번들(.syne)을 가져와 filesDir/library 아래에 둔다.
 *  - 같은 uid(= 같은 곡)를 다시 가져오면 덮어쓴다 → 몇 번을 옮겨도 중복되지 않는다.
 *  - 앨범 아트·하이라이트는 차량이 만든 파일 그대로(다시 그리지 않는다) — 차량과 같은 작품.
 *  - 실시간 서버 동기화는 없다(RemoteSync = NOT_CONFIGURED). 화면은 이를 그대로 표시한다.
 */
class LibraryStore(context: Context) {
    private val app = context.applicationContext
    private val root = File(app.filesDir, "library").apply { mkdirs() }
    private val index = File(root, "index.json")

    private val _tracks = MutableStateFlow<List<SharedTrack>>(emptyList())
    /** 최신 곡이 먼저 */
    val tracks: StateFlow<List<SharedTrack>> = _tracks.asStateFlow()

    private val _bundle = MutableStateFlow(SyncStatus("번들 파일", SyncState.IDLE))
    /** 파일 가져오기 상태(실제로 동작하는 유일한 통로) */
    val bundleStatus: StateFlow<SyncStatus> = _bundle.asStateFlow()
    val remoteStatus: SyncStatus = RemoteSync.status()

    suspend fun load() = withContext(Dispatchers.IO) {
        if (!index.exists()) return@withContext
        runCatching {
            val o = JSONObject(index.readText())
            val arr = o.getJSONArray("tracks")
            _tracks.value = List(arr.length()) { AlbumBundle.trackFrom(arr.getJSONObject(it)) }.sortedByDescending { it.startedAt }
            _bundle.value = SyncStatus("번들 파일", SyncState.DONE, o.optLong("lastImportAt").takeIf { it > 0 }, o.optString("source", null))
        }
    }

    /** 번들 가져오기. @return 새로 들어온 곡 수(덮어쓴 곡 제외) */
    suspend fun import(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        _bundle.value = _bundle.value.copy(state = SyncState.WORKING, message = null)
        runCatching {
            val tmp = File(app.cacheDir, "import-${System.currentTimeMillis()}").apply { mkdirs() }
            val manifest = app.contentResolver.openInputStream(uri)?.use { AlbumBundle.read(it, tmp) } ?: error("파일을 열 수 없어요")
            val known = _tracks.value.associateBy { it.uid }.toMutableMap()
            var added = 0
            manifest.tracks.forEach { t ->
                fun move(rel: String?): String? {
                    rel ?: return null
                    val src = File(tmp, rel).takeIf { it.exists() } ?: return null
                    val dst = File(root, rel).apply { parentFile?.mkdirs() }
                    src.copyTo(dst, overwrite = true)
                    return rel
                }
                if (t.uid !in known) added++
                known[t.uid] = t.copy(coverFile = move(t.coverFile), audioFile = move(t.audioFile))
            }
            tmp.deleteRecursively()
            val list = known.values.sortedByDescending { it.startedAt }
            val now = System.currentTimeMillis()
            index.writeText(
                JSONObject().put("lastImportAt", now).put("source", manifest.source)
                    .put("tracks", JSONArray().apply { list.forEach { put(AlbumBundle.trackJson(it)) } }).toString(),
            )
            _tracks.value = list
            _bundle.value = SyncStatus("번들 파일", SyncState.DONE, now, manifest.source)
            added
        }.onFailure { _bundle.value = SyncStatus("번들 파일", SyncState.ERROR, _bundle.value.lastAt, it.message ?: "가져오기 실패") }
    }

    fun file(rel: String?): File? = rel?.let { File(root, it) }?.takeIf { it.exists() }
}
