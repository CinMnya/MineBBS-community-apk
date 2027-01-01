package net.cinmnya.minebbs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.cinmnya.minebbs.data.AccountManager
import net.cinmnya.minebbs.data.AccountStore
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.MineBbs
import net.cinmnya.minebbs.data.SavedAccount

/** 账号管理：查看本机保存的账号、切换账号、添加账号和移除账号。 */
@Composable
fun AccountsScreen(
    onBack: () -> Unit,
    onAddAccount: () -> Unit,
    onSwitched: () -> Unit
) {
    var accounts by remember { mutableStateOf(AccountStore.list()) }
    var currentId by remember { mutableStateOf(AccountStore.currentId()) }
    val gate = AuthGate.finished.value
    var loggedIn by remember { mutableStateOf(MineBbs.isLoggedIn()) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<SavedAccount?>(null) }
    val scope = rememberCoroutineScope()

    // 页面打开期间登录态可能变化（比如刚添加完账号回来），这里同步一下列表
    androidx.compose.runtime.LaunchedEffect(gate) {
        accounts = AccountStore.list()
        currentId = AccountStore.currentId()
        loggedIn = MineBbs.isLoggedIn()
    }

    fun switchTo(acc: SavedAccount) {
        if (busyId != null || (MineBbs.isLoggedIn() && acc.id == currentId)) return
        busyId = acc.id
        error = null
        scope.launch {
            val ok = withContext(Dispatchers.IO) { AccountManager.switchTo(acc) }
            busyId = null
            if (ok) {
                onSwitched()
            } else {
                error = "切换失败，这个账号的登录状态可能已经失效，请移除后重新登录"
            }
        }
    }

    fun remove(acc: SavedAccount) {
        val wasCurrent = acc.id == currentId
        AccountStore.remove(acc.id)
        accounts = AccountStore.list()
        currentId = AccountStore.currentId()
        if (wasCurrent) {
            MineBbs.clearAuth()
            DataRepo.clear()
            onSwitched()
        }
    }

    removing?.let { acc ->
        AppConfirmDialog(
            onDismissRequest = { removing = null },
            title = "移除账号",
            message = if (acc.id == currentId) "移除后当前账号会退出登录，本机不再保存它的登录信息。"
            else "本机将不再保存「${acc.name}」的登录信息。",
            confirmText = "移除",
            cancelText = "取消",
            destructive = true,
            onConfirm = {
                val target = acc
                removing = null
                remove(target)
            }
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        TopBar(title = "账号管理", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (accounts.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "还没有保存的账号。登录一次后会自动记在这里，方便以后切换。",
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp)
                    )
                }
            } else {
                item(key = "accounts-card") {
                    CardGroup(Modifier.padding(top = 8.dp)) {
                        accounts.forEachIndexed { idx, acc ->
                            if (idx > 0) RowDivider(horizontalPadding = 16.dp)
                            val active = loggedIn && acc.id == currentId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = busyId == null) { switchTo(acc) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!acc.avatar.isNullOrBlank()) {
                                    AsyncImage(
                                        model = acc.avatar,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.Person,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = acc.name,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (active) {
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "当前",
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .background(MaterialTheme.colorScheme.secondaryContainer)
                                                    .padding(horizontal = 7.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    if (!active) {
                                        Text(
                                            text = "点击切换",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
                                }
                                if (busyId == acc.id) {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                } else {
                                    TextButton(onClick = { removing = acc }) { Text("移除", fontSize = 12.5.sp) }
                                }
                            }
                        }
                    }
                }
            }
            item(key = "actions") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                    if (error != null) {
                        Text(
                            text = error.orEmpty(),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                    }
                    Button(
                        onClick = onAddAccount,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) { Text("添加账号") }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "账号信息只保存在这台手机上，不会上传到其他服务器；这里存的只是站点的登录状态，没有保存密码。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
