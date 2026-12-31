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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.FormField
import net.cinmnya.minebbs.data.GenericForm

/**
 * 原生表单页：注册、找回密码等 XenForo 表单页直接渲染成原生输入框并提交。
 * 遇到人机验证或无法识别的结构时，右上角和提示里都提供应用内网页兜底。
 */
@Composable
fun GenericFormScreen(
    url: String,
    fallbackTitle: String,
    onBack: () -> Unit,
    onOpenWeb: () -> Unit,
    onOpenNext: (String) -> Unit = {}
) {
    var refreshToken by remember { mutableStateOf(0) }
    val (state, reload) = rememberLoad(url, refreshToken) { DataRepo.genericForm(url) }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding()
    ) {
        val title = (state as? LoadState.Ok)?.value?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
        TopBar(
            title = title,
            onBack = onBack,
            actions = { OpenWebAction(onClick = onOpenWeb) }
        )
        when (val s = state) {
            is LoadState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is LoadState.Error -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = s.message,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { reload() }) { Text("重试") }
                    if (s.needLogin) {
                        OutlinedButton(onClick = { AuthGate.requestLogin() }) { Text("去登录") }
                    }
                    OutlinedButton(onClick = onOpenWeb) { Text("在应用内网页打开") }
                }
            }
            is LoadState.Ok -> GenericFormContent(
                form = s.value,
                onOpenWeb = onOpenWeb,
                onRetry = { reload() },
                onBack = onBack,
                onOpenNext = onOpenNext
            )
        }
    }
}

@Composable
private fun GenericFormContent(
    form: GenericForm,
    onOpenWeb: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onOpenNext: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val values = remember(form.action, form.pageUrl) {
        mutableStateMapOf<String, String>().apply {
            form.fields.forEach { f -> put(f.name, if (f.type == "checkbox") "" else f.value) }
        }
    }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var needWeb by remember { mutableStateOf(false) }
    var success by remember { mutableStateOf<String?>(null) }
    var nextUrl by remember { mutableStateOf<String?>(null) }
    var showPassword by remember { mutableStateOf(false) }

    if (success != null) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "✓",
                fontSize = 34.sp,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = success.orEmpty(),
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(Modifier.height(18.dp))
            val next = nextUrl
            if (!next.isNullOrBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { onOpenNext(next) }) { Text("查看") }
                    OutlinedButton(onClick = onBack) { Text("完成") }
                }
            } else {
                Button(onClick = onBack) { Text("完成") }
            }
        }
        return
    }

    if (form.hasCaptcha || form.fields.isEmpty()) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = if (form.hasCaptcha) {
                    "这个页面需要人机验证，无法在原生界面直接提交，请在应用内网页里完成。"
                } else {
                    "没有识别到这个页面里的表单，可以用应用内网页打开。"
                },
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            if (!form.message.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = form.message,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onOpenWeb) { Text("在应用内网页完成") }
                TextButton(onClick = onRetry) { Text("刷新") }
            }
        }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        if (!form.description.isNullOrBlank()) {
            Text(
                text = form.description,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
        }
        if (!form.message.isNullOrBlank()) {
            Text(
                text = form.message,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(8.dp))
        }
        if (form.hasFileUpload) {
            Text(
                text = "这个页面有文件或图片上传项，原生表单不能选择文件；需要上传的话请点右上角「用网页」。",
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        form.fields.forEach { f ->
            when (f.type) {
                "checkbox" -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                values[f.name] = if (values[f.name] == "1") "" else "1"
                                error = null
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = values[f.name] == "1",
                            onCheckedChange = {
                                values[f.name] = if (it) "1" else ""
                                error = null
                            }
                        )
                        Text(
                            text = f.label,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                "select" -> SelectField(
                    field = f,
                    value = values[f.name].orEmpty(),
                    onSelect = {
                        values[f.name] = it
                        error = null
                    }
                )
                "radio" -> ChoiceField(
                    field = f,
                    value = values[f.name].orEmpty(),
                    onSelect = {
                        values[f.name] = it
                        error = null
                    }
                )
                else -> {
                    val isPassword = f.type == "password"
                    val keyboardType = when (f.type) {
                        "email" -> KeyboardType.Email
                        "number", "tel" -> KeyboardType.Phone
                        "url" -> KeyboardType.Uri
                        else -> KeyboardType.Text
                    }
                    Column(Modifier.padding(bottom = 10.dp)) {
                        OutlinedTextField(
                            value = values[f.name].orEmpty(),
                            onValueChange = {
                                values[f.name] = it
                                error = null
                            },
                            label = { Text(f.label + if (f.required) " *" else "") },
                            placeholder = if (f.placeholder.isNotBlank()) {
                                { Text(f.placeholder, fontSize = 12.5.sp) }
                            } else null,
                            singleLine = f.type != "textarea",
                            minLines = if (f.type == "textarea") 4 else 1,
                            visualTransformation = if (isPassword && !showPassword) {
                                PasswordVisualTransformation()
                            } else VisualTransformation.None,
                            trailingIcon = if (isPassword) {
                                {
                                    TextButton(onClick = { showPassword = !showPassword }) {
                                        Text(if (showPassword) "隐藏" else "显示", fontSize = 12.sp)
                                    }
                                }
                            } else null,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = if (isPassword) KeyboardType.Password else keyboardType,
                                imeAction = ImeAction.Next
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        if (error != null) {
            Text(
                text = error.orEmpty(),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            if (needWeb) {
                TextButton(
                    onClick = onOpenWeb,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.padding(bottom = 6.dp)
                ) { Text("用应用内网页完成") }
            }
        }
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = {
                if (submitting) return@Button
                val missing = form.fields.firstOrNull { f ->
                    f.required && (f.type == "checkbox" && values[f.name] != "1" || f.type != "checkbox" && values[f.name].isNullOrBlank())
                }
                if (missing != null) {
                    error = "请填写：${missing.label}"
                    return@Button
                }
                submitting = true
                error = null
                needWeb = false
                scope.launch {
                    try {
                        val r = DataRepo.submitGenericForm(form, values.toMap())
                        if (r.ok) {
                            val isUserSearch = form.pageUrl.contains("/moderatorpanel/user/search") ||
                                form.action.contains("/moderatorpanel/user/")
                            if (isUserSearch && !r.nextUrl.isNullOrBlank()) {
                                onOpenNext(r.nextUrl)
                            } else {
                                success = r.message ?: "提交成功"
                                nextUrl = r.nextUrl
                            }
                        } else {
                            error = r.message ?: "提交失败"
                            needWeb = r.needWeb
                        }
                    } catch (e: ChallengeRequired) {
                        AuthGate.open(e.url)
                        error = "需要完成安全验证"
                        needWeb = true
                    } catch (e: Exception) {
                        error = e.message?.takeIf { it.isNotBlank() } ?: "提交失败"
                        needWeb = true
                    } finally {
                        submitting = false
                    }
                }
            },
            enabled = !submitting,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            if (submitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text(form.submitLabel)
            }
        }
        Text(
            text = "表单直接提交给 minebbs.com，不经过任何第三方服务器。",
            fontSize = 11.5.sp,
            lineHeight = 17.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.padding(top = 10.dp, bottom = 20.dp)
        )
    }
}

@Composable
private fun SelectField(field: FormField, value: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val current = field.options.firstOrNull { it.value == value }?.label
        ?: field.options.firstOrNull()?.label.orEmpty()
    Column(Modifier.padding(bottom = 10.dp)) {
        Text(
            text = field.label + if (field.required) " *" else "",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = current.ifBlank { "请选择" },
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text("▾", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                field.options.forEach { opt ->
                    DropdownMenuItem(
                        text = { Text(opt.label) },
                        onClick = {
                            expanded = false
                            onSelect(opt.value)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ChoiceField(field: FormField, value: String, onSelect: (String) -> Unit) {
    Column(Modifier.padding(bottom = 6.dp)) {
        Text(
            text = field.label + if (field.required) " *" else "",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 2.dp)
        )
        field.options.forEach { opt ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(opt.value) }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = value == opt.value,
                    onClick = { onSelect(opt.value) }
                )
                Text(
                    text = opt.label,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
