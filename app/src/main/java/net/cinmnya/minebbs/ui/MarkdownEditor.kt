package net.cinmnya.minebbs.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Markdown 模式开关。
 * MineBBS 的 Markdown 需要用 [MD]...[/MD] 包住正文，由站点脚本在前端渲染；
 * 原生发帖/回帖打开这个开关后会自动套上标签。
 */
@Composable
fun MarkdownSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(start = 14.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "Markdown 模式",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (checked) {
                    "支持 **粗体**、# 标题、`代码`、表格等，自动以 [MD] 发送"
                } else {
                    "普通文本，换行原样保留"
                },
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.scale(0.82f)
        )
    }
}

/** 紧凑的 Markdown 开关按钮，和附件等工具并排放。 */
@Composable
fun MarkdownToggleChip(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val padding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
    val shape = RoundedCornerShape(8.dp)
    if (checked) {
        Button(
            onClick = { onCheckedChange(false) },
            contentPadding = padding,
            modifier = modifier.height(32.dp),
            shape = shape
        ) { Text("Markdown", fontSize = 12.sp) }
    } else {
        OutlinedButton(
            onClick = { onCheckedChange(true) },
            contentPadding = padding,
            modifier = modifier.height(32.dp),
            shape = shape
        ) { Text("Markdown", fontSize = 12.sp) }
    }
}

/** Markdown 快捷语法工具栏：点击后在光标处插入对应语法。 */
@Composable
fun MarkdownToolbar(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier
) {
    val actions: List<Pair<String, (TextFieldValue) -> TextFieldValue>> = remember {
        listOf(
            "标题" to { v -> prefixLines(v, "## ") },
            "粗体" to { v -> wrapSelection(v, "**", "**", "粗体文字") },
            "斜体" to { v -> wrapSelection(v, "*", "*", "斜体文字") },
            "删除线" to { v -> wrapSelection(v, "~~", "~~", "删除线") },
            "链接" to { v -> wrapSelection(v, "[", "](https://example.com)", "链接文字") },
            "图片" to { v -> wrapSelection(v, "![", "](https://example.com/a.png)", "图片说明") },
            "引用" to { v -> prefixLines(v, "> ") },
            "列表" to { v -> prefixLines(v, "- ") },
            "行内代码" to { v -> wrapSelection(v, "`", "`", "代码") },
            "代码块" to { v -> insertCodeBlock(v) }
        )
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        actions.forEach { (label, op) ->
            OutlinedButton(
                onClick = { onValueChange(op(value)) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(label, fontSize = 12.sp)
            }
        }
    }
}

/** Markdown 工具栏 + 正文输入框。外层有固定高度或权重时自动填满。 */
@Composable
fun MarkdownEditorField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    markdownEnabled: Boolean,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    maxLength: Int = 40000,
    fontSize: TextUnit = 15.sp,
    focusRequester: FocusRequester? = null
) {
    Column(modifier = modifier) {
        if (markdownEnabled) {
            MarkdownToolbar(value = value, onValueChange = onValueChange)
            Spacer(Modifier.height(6.dp))
        }
        OutlinedTextField(
            value = value,
            onValueChange = { if (it.text.length <= maxLength) onValueChange(it) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
            placeholder = { Text(placeholder, fontSize = 13.5.sp) },
            textStyle = TextStyle(fontSize = fontSize, lineHeight = 23.sp),
            shape = RoundedCornerShape(10.dp)
        )
    }
}

/** 在选区两侧加语法；没有选区时插入占位文字并选中，方便直接改写。 */
internal fun wrapSelection(
    value: TextFieldValue,
    prefix: String,
    suffix: String,
    placeholder: String
): TextFieldValue {
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(0, text.length)
    val selected = text.substring(start, end)
    val inner = selected.ifEmpty { placeholder }
    val newText = text.substring(0, start) + prefix + inner + suffix + text.substring(end)
    val innerStart = start + prefix.length
    val innerEnd = innerStart + inner.length
    return TextFieldValue(newText, TextRange(innerStart, innerEnd))
}

/** 给选区覆盖的每一行加/去行首前缀（标题、引用、列表）。 */
internal fun prefixLines(value: TextFieldValue, prefix: String): TextFieldValue {
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(0, text.length)
    val lineStart = if (start == 0) 0 else text.lastIndexOf('\n', start - 1) + 1
    val searchFrom = if (end > start && text.getOrNull(end - 1) == '\n') end - 1 else end
    val nl = text.indexOf('\n', searchFrom)
    val lineEnd = if (nl < 0) text.length else nl
    val block = text.substring(lineStart, lineEnd)
    val lines = block.split('\n')
    val allPrefixed = lines.all { it.startsWith(prefix) }
    val newLines = lines.map { line ->
        when {
            allPrefixed -> line.removePrefix(prefix)
            line.startsWith(prefix) -> line
            else -> prefix + line
        }
    }
    val newBlock = newLines.joinToString("\n")
    val newText = text.substring(0, lineStart) + newBlock + text.substring(lineEnd)

    fun mapPos(pos: Int): Int {
        val orig = text.substring(lineStart, pos)
        val parts = orig.split('\n')
        val lineIdx = (parts.size - 1).coerceIn(0, lines.lastIndex)
        val col = parts.last().length
        var out = lineStart
        for (i in 0 until lineIdx) out += newLines[i].length + 1
        val changed = newLines[lineIdx].length - lines[lineIdx].length
        val newCol = if (col == 0 && changed > 0) changed else col.coerceIn(0, newLines[lineIdx].length)
        return out + newCol
    }

    val a = mapPos(start)
    val b = mapPos(end)
    return TextFieldValue(newText, TextRange(a, b))
}

/** 在光标处插入围栏代码块；如果光标不在行首会自动换行。 */
internal fun insertCodeBlock(value: TextFieldValue): TextFieldValue {
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(0, text.length)
    val selected = text.substring(start, end).ifEmpty { "代码" }
    val before = if (start == 0 || text[start - 1] == '\n') "```\n" else "\n```\n"
    val after = "\n```\n"
    val newText = text.substring(0, start) + before + selected + after + text.substring(end)
    val innerStart = start + before.length
    return TextFieldValue(newText, TextRange(innerStart, innerStart + selected.length))
}
