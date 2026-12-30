package net.cinmnya.minebbs.data

import android.content.Context
import android.content.SharedPreferences
import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** 本地保存的一个账号：只存站点的登录 Cookie 与展示信息，不保存密码。 */
data class SavedAccount(
    val id: String,
    val name: String,
    val avatar: String?,
    val cookie: String,
    val savedAt: Long
)

/** 多账号的本地存储。 */
object AccountStore {
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences("accounts", Context.MODE_PRIVATE)
        }
    }

    fun list(): List<SavedAccount> {
        val raw = prefs?.getString("list", null)?.takeIf { it.isNotBlank() } ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id")
                val cookie = o.optString("cookie")
                val name = o.optString("name")
                if (id.isBlank() || cookie.isBlank() || name.isBlank()) null
                else SavedAccount(
                    id = id,
                    name = name,
                    avatar = o.optString("avatar").takeIf { it.isNotBlank() },
                    cookie = cookie,
                    savedAt = o.optLong("savedAt")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun write(list: List<SavedAccount>) {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("name", a.name)
                    .put("avatar", a.avatar ?: "")
                    .put("cookie", a.cookie)
                    .put("savedAt", a.savedAt)
            )
        }
        prefs?.edit()?.putString("list", arr.toString())?.apply()
    }

    fun upsert(account: SavedAccount) {
        val next = list().filter { it.id != account.id } + account
        write(next.sortedByDescending { it.savedAt })
    }

    fun remove(id: String) {
        write(list().filter { it.id != id })
        if (currentId() == id) setCurrent(null)
    }

    fun currentId(): String? = prefs?.getString("current", null)?.takeIf { it.isNotBlank() }

    fun setCurrent(id: String?) {
        prefs?.edit()?.apply {
            if (id == null) remove("current") else putString("current", id)
        }?.apply()
    }

    fun current(): SavedAccount? {
        val id = currentId() ?: return null
        return list().firstOrNull { it.id == id }
    }
}

/** 多账号的切换与保存逻辑。 */
object AccountManager {

    /** 把当前登录态保存到账号列表（以站点的用户 id 为键）。 */
    suspend fun saveCurrentSession(): SavedAccount? = withContext(Dispatchers.IO) {
        if (!MineBbs.isLoggedIn()) return@withContext null
        val cookie = MineBbs.cookie().orEmpty()
        if (cookie.isBlank()) return@withContext null
        val info = runCatching { ForumParser.parseAccount(MineBbs.get("${MineBbs.BASE}/account/")) }.getOrNull()
            ?: return@withContext null
        val userId = info.userId?.takeIf { it.isNotBlank() } ?: return@withContext null
        val acc = SavedAccount(
            id = userId,
            name = info.username?.takeIf { it.isNotBlank() } ?: "MineBBS 用户",
            avatar = info.avatar,
            cookie = cookie,
            savedAt = System.currentTimeMillis()
        )
        AccountStore.upsert(acc)
        AccountStore.setCurrent(acc.id)
        acc
    }

    /** 切换到本地保存的账号：清掉当前登录 Cookie，再写入该账号的 Cookie。 */
    fun switchTo(account: SavedAccount): Boolean {
        val pairs = account.cookie.split(";")
            .map { it.trim() }
            .filter { it.contains("=") && !it.startsWith("=") }
        if (pairs.isEmpty()) return false
        MineBbs.clearAuth()
        val cm = CookieManager.getInstance()
        pairs.forEach { pair -> cm.setCookie(MineBbs.BASE, "$pair; Path=/") }
        cm.flush()
        if (!MineBbs.isLoggedIn()) return false
        AccountStore.setCurrent(account.id)
        DataRepo.clear()
        return true
    }

    /** 添加账号前：先让调用方保存当前账号，这里只清掉当前登录态，等新账号登录成功后再保存。 */
    fun clearForNewAccount() {
        MineBbs.clearAuth()
        DataRepo.clear()
    }

    /** 放弃添加账号或退出登录后，清掉当前登录态并把当前账号指回原来保存的账号（如果还在）。 */
    fun restoreCurrent(): Boolean {
        val acc = AccountStore.current() ?: return false
        return switchTo(acc)
    }
}
