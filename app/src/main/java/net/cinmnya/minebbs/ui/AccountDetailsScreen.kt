package net.cinmnya.minebbs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AccountDetails
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.ForumParser
import net.cinmnya.minebbs.data.FormResult

/** 原生「账户详情」页：修改邮件选项、所在地、主页、自我介绍和自定义身份字段。 */
@Composable
fun AccountDetailsScreen(
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: () -> Unit
) {
    var refreshToken by remember { mutableIntStateOf(0) }
    val (state, _) = rememberLoad("account-details", refreshToken) { DataRepo.accountDetails() }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        TopBar(
            title = "账户设置",
            onBack = onBack,
            actions = {
                OpenWebAction(contentDescription = "在网页中查看更多设置", onClick = onOpenWeb)
            }
        )
        StateHost(
            state = state,
            onRetry = { refreshToken++ },
            loadingContent = { FormSkeleton() }
        ) { details ->
            AccountDetailsForm(
                details = details,
                onOpenUrl = onOpenUrl,
                onOpenWeb = onOpenWeb
            )
        }
    }
}

@Composable
private fun AccountDetailsForm(
    details: AccountDetails,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var receiveNews by remember(details) { mutableStateOf(details.receiveNews) }
    var activitySummary by remember(details) { mutableStateOf(details.activitySummary) }
    var showBirthday by remember(details) { mutableStateOf(details.showBirthday) }
    var showBirthYear by remember(details) { mutableStateOf(details.showBirthYear) }
    var location by remember(details) { mutableStateOf(details.location) }
    var website by remember(details) { mutableStateOf(details.website) }
    var about by remember(details) { mutableStateOf(details.about) }
    var customValues by remember(details) {
        mutableStateOf(details.customFields.map { it.name to it.value })
    }
    var submitting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var needWeb by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp)
    ) {
        // 基本账号信息
        CardGroup(Modifier.padding(top = 8.dp)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                InfoRow(label = "用户名", value = details.username.ifBlank { "-" })
                details.usernameNote?.let { note ->
                    Text(
                        text = note,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                RowDivider()
                InfoRow(
                    label = "手机号码",
                    value = details.phone?.takeIf { it.isNotBlank() } ?: "未绑定",
                    action = "更改",
                    onAction = {
                        onOpenUrl(details.phoneChangeUrl ?: "https://www.minebbs.com/account/sms-verification")
                    }
                )
                RowDivider()
                InfoRow(
                    label = "邮箱",
                    value = details.email?.takeIf { it.isNotBlank() } ?: "未绑定",
                    action = "更改",
                    onAction = {
                        onOpenUrl(details.emailChangeUrl ?: "https://www.minebbs.com/account/email")
                    }
                )
                RowDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenUrl(details.avatarChangeUrl ?: "https://www.minebbs.com/account/avatar") }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "头像",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "点击更换头像",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                    if (!details.avatar.isNullOrBlank()) {
                        AsyncImage(
                            model = details.avatar,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        )
                    }
                }
            }
        }

        AccountSectionTitle("邮件选项")
        CardGroup {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                CheckRow("接收新闻和更新电子邮件", receiveNews) { receiveNews = it }
                CheckRow("接收活动摘要电子邮件", activitySummary) { activitySummary = it }
            }
        }

        AccountSectionTitle("生日与地区")
        CardGroup {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!details.birthday.isNullOrBlank()) {
                    InfoRow(label = "出生日期", value = details.birthday)
                    details.birthdayNote?.let { note ->
                        Text(
                            text = note,
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                CheckRow("显示生日", showBirthday) { showBirthday = it }
                CheckRow("显示出生年份", showBirthYear) { showBirthYear = it }
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("所在地（必填）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = website,
                    onValueChange = { website = it },
                    label = { Text("主页") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = about,
                    onValueChange = { about = it },
                    label = { Text("自我介绍") },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (details.customFields.isNotEmpty()) {
            AccountSectionTitle("其他身份")
            CardGroup {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    details.customFields.forEachIndexed { index, field ->
                        OutlinedTextField(
                            value = customValues.getOrNull(index)?.second.orEmpty(),
                            onValueChange = { value ->
                                customValues = customValues.toMutableList().also {
                                    if (index < it.size) it[index] = field.name to value
                                }
                            },
                            label = { Text(field.label) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = if (field.isUrl) KeyboardType.Uri else KeyboardType.Text
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        message?.let {
            Text(
                text = it,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        error?.let {
            Text(
                text = it,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        if (needWeb) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                TextButton(onClick = onOpenWeb) { Text("改用网页保存") }
            }
        }

        Button(
            onClick = {
                if (submitting) return@Button
                submitting = true
                message = null
                error = null
                needWeb = false
                val fields = mutableListOf<Pair<String, String>>()
                if (receiveNews) fields.add("option[receive_admin_email]" to "1")
                if (activitySummary) fields.add("enable_activity_summary_email" to "1")
                if (showBirthday) fields.add("option[show_dob_date]" to "1")
                if (showBirthYear) fields.add("option[show_dob_year]" to "1")
                fields.add("profile[location]" to location.trim())
                fields.add("profile[website]" to website.trim())
                fields.add("about_html" to ForumParser.plainToHtml(about.trim()))
                details.customFields.forEachIndexed { index, field ->
                    fields.add(field.name to (customValues.getOrNull(index)?.second.orEmpty().trim()))
                }
                scope.launch {
                    try {
                        val result = DataRepo.saveAccountDetails(details, fields)
                        if (result.ok) {
                            message = result.message ?: "已保存"
                        } else {
                            error = result.message ?: "保存失败"
                            needWeb = result.needWeb
                        }
                    } catch (e: Exception) {
                        error = e.message?.takeIf { it.isNotBlank() } ?: "保存失败"
                        needWeb = true
                    } finally {
                        submitting = false
                    }
                }
            },
            enabled = !submitting,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .height(48.dp)
        ) {
            if (submitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text("提交")
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                fontSize = 14.5.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        if (action != null && onAction != null) {
            TextButton(onClick = onAction) { Text(action, fontSize = 13.sp) }
        }
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Spacer(Modifier.width(2.dp))
        Text(
            text = label,
            fontSize = 13.5.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun AccountSectionTitle(text: String) {
    Text(
        text = text,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp)
    )
}
