package net.cinmnya.minebbs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import net.cinmnya.minebbs.data.ApprovalQueueData
import net.cinmnya.minebbs.data.ApprovalQueueItem
import net.cinmnya.minebbs.data.AuthGate
import net.cinmnya.minebbs.data.ChallengeRequired
import net.cinmnya.minebbs.data.DataRepo
import net.cinmnya.minebbs.data.MineBbs
import net.cinmnya.minebbs.data.ModMetric
import net.cinmnya.minebbs.data.ModNavGroup
import net.cinmnya.minebbs.data.ModSection
import net.cinmnya.minebbs.data.ModTableRow
import net.cinmnya.minebbs.data.ModeratorPanelData

@Composable
fun ModeratorPanelScreen(
    url: String = "${MineBbs.BASE}/moderatorpanel/",
    tabState: MutableIntState = remember { mutableIntStateOf(0) },
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit
) {
    var refreshToken by remember { mutableIntStateOf(0) }
    var tab by tabState
    val (state, _) = rememberLoad(url, refreshToken) { DataRepo.moderatorPanel(url) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        val title = (state as? LoadState.Ok)?.value?.title?.takeIf { it.isNotBlank() } ?: "版主面板"
        TopBar(
            title = title,
            onBack = onBack,
            actions = {
                OpenWebAction { onOpenWeb(url, title) }
                RefreshAction { refreshToken++ }
            }
        )
        StateHost(state, onRetry = { refreshToken++ }) { data ->
            Column(Modifier.fillMaxSize()) {
                if (data.navGroups.isNotEmpty()) {
                    TabRow(
                        selectedTabIndex = tab,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("仪表盘") })
                        Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("工具与日志") })
                    }
                }
                if (tab == 0) {
                    ModeratorDashboard(data, onOpenUrl)
                } else {
                    ModeratorNavList(data.navGroups, onOpenUrl)
                }
            }
        }
    }
}

@Composable
private fun ModeratorDashboard(
    data: ModeratorPanelData,
    onOpenUrl: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        if (data.metrics.isNotEmpty()) {
            item(key = "metrics") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    data.metrics.forEach { m ->
                        MetricCard(
                            metric = m,
                            modifier = Modifier.weight(1f),
                            onClick = { m.url?.let(onOpenUrl) }
                        )
                    }
                }
            }
        }

        if (data.sections.isEmpty()) {
            item(key = "empty") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "暂无面板数据",
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            data.sections.forEachIndexed { secIdx, section ->
                item(key = "sec-hdr-$secIdx") {
                    SectionHeader(section.title)
                }
                if (section.rows.isEmpty()) {
                    item(key = "sec-empty-$secIdx") {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surface)
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Text(
                                text = section.emptyMessage ?: "暂无记录",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        RowDivider()
                    }
                } else {
                    itemsIndexed(
                        section.rows,
                        key = { i, r -> "sec-$secIdx-$i-${r.primary}-${r.primaryUrl.orEmpty()}" }
                    ) { _, row ->
                        ModTableRowCard(row = row, onOpenUrl = onOpenUrl)
                        RowDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCard(
    metric: ModMetric,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(enabled = !metric.url.isNullOrBlank(), onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = metric.value,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = metric.label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ModeratorNavList(
    groups: List<ModNavGroup>,
    onOpenUrl: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        groups.forEachIndexed { gIdx, group ->
            item(key = "nav-hdr-$gIdx") {
                SectionHeader(group.title)
            }
            itemsIndexed(
                group.items,
                key = { i, item -> "nav-$gIdx-$i-${item.url}" }
            ) { _, item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { onOpenUrl(item.url) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.label,
                        fontSize = 14.5.sp,
                        fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (item.selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "›",
                        fontSize = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                RowDivider()
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
    )
}

@Composable
private fun ModTableRowCard(
    row: ModTableRow,
    onOpenUrl: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(enabled = !row.primaryUrl.isNullOrBlank()) {
                row.primaryUrl?.let(onOpenUrl)
            }
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!row.avatar.isNullOrBlank()) {
                AsyncImage(
                    model = row.avatar,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = row.primary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!row.actionLabel.isNullOrBlank() && !row.actionUrl.isNullOrBlank()) {
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = { onOpenUrl(row.actionUrl) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(row.actionLabel, fontSize = 12.5.sp)
                }
            }
        }
        if (row.cells.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            row.cells.forEach { (k, v) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = "$k：",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(72.dp)
                    )
                    Text(
                        text = v,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
fun ModeratorSubPageScreen(
    url: String,
    fallbackTitle: String,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit
) {
    var currentUrl by remember(url) { mutableStateOf(url) }
    var refreshToken by remember { mutableIntStateOf(0) }
    val (state, _) = rememberLoad(currentUrl, refreshToken) {
        DataRepo.moderatorSubPage(currentUrl, fallbackTitle, force = refreshToken > 0)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        val title = (state as? LoadState.Ok)?.value?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
        TopBar(
            title = title,
            onBack = onBack,
            actions = {
                OpenWebAction { onOpenWeb(currentUrl, title) }
                RefreshAction { refreshToken++ }
            }
        )
        StateHost(state, onRetry = { refreshToken++ }) { page ->
            if (page.rows.isEmpty() && page.sections.isEmpty() && page.simpleItems.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = page.emptyMessage ?: "暂无记录",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = { onOpenWeb(currentUrl, title) }) {
                            Text("在应用内网页查看")
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    if (page.rows.isNotEmpty()) {
                        itemsIndexed(
                            page.rows,
                            key = { i, r -> "row-$i-${r.primary}-${r.primaryUrl.orEmpty()}" }
                        ) { _, row ->
                            ModTableRowCard(row = row, onOpenUrl = onOpenUrl)
                            RowDivider()
                        }
                    } else if (page.sections.isNotEmpty()) {
                        page.sections.forEachIndexed { secIdx, section ->
                            item(key = "sub-sec-hdr-$secIdx") {
                                SectionHeader(section.title)
                            }
                            itemsIndexed(
                                section.rows,
                                key = { i, r -> "sub-sec-$secIdx-$i-${r.primary}" }
                            ) { _, row ->
                                if (row.cells.isEmpty() && row.actionUrl.isNullOrBlank() && !row.actionLabel.isNullOrBlank()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.surface)
                                            .clickable(enabled = !row.primaryUrl.isNullOrBlank()) {
                                                row.primaryUrl?.let(onOpenUrl)
                                            }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = row.primary,
                                            fontSize = 14.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = row.actionLabel,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                } else {
                                    ModTableRowCard(row = row, onOpenUrl = onOpenUrl)
                                }
                                RowDivider()
                            }
                        }
                    } else {
                        itemsIndexed(
                            page.simpleItems,
                            key = { i, item -> "item-$i-${item.url.orEmpty()}-${item.title}" }
                        ) { _, item ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface)
                                    .clickable(enabled = !item.url.isNullOrBlank()) {
                                        item.url?.let(onOpenUrl)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = item.title,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                item.subtitle?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        text = it,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 3.dp)
                                    )
                                }
                                item.snippet?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        text = it,
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                            RowDivider()
                        }
                    }

                    if (!page.prevPageUrl.isNullOrBlank() || !page.nextPageUrl.isNullOrBlank()) {
                        item(key = "pager") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (!page.prevPageUrl.isNullOrBlank()) {
                                    OutlinedButton(
                                        onClick = { currentUrl = page.prevPageUrl },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("上一页") }
                                }
                                if (!page.nextPageUrl.isNullOrBlank()) {
                                    Button(
                                        onClick = { currentUrl = page.nextPageUrl },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("下一页") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ApprovalQueueScreen(
    url: String = "${MineBbs.BASE}/approval-queue/",
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit
) {
    var refreshToken by remember { mutableIntStateOf(0) }
    val (state, _) = rememberLoad(url, refreshToken) { DataRepo.approvalQueue(url) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        val title = (state as? LoadState.Ok)?.value?.title?.takeIf { it.isNotBlank() } ?: "审批队列"
        TopBar(
            title = title,
            onBack = onBack,
            actions = {
                OpenWebAction { onOpenWeb(url, title) }
                RefreshAction { refreshToken++ }
            }
        )
        StateHost(state, onRetry = { refreshToken++ }) { queue ->
            ApprovalQueueContent(
                queue = queue,
                onOpenUrl = onOpenUrl,
                onOpenWeb = { onOpenWeb(url, title) },
                onSubmitted = { refreshToken++ }
            )
        }
    }
}

@Composable
private fun ApprovalQueueContent(
    queue: ApprovalQueueData,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: () -> Unit,
    onSubmitted: () -> Unit
) {
    if (queue.items.isEmpty()) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = queue.emptyMessage ?: "目前没有内容等待批准。",
                    fontSize = 14.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                OutlinedButton(onClick = onSubmitted) { Text("刷新队列") }
            }
        }
        return
    }

    val scope = rememberCoroutineScope()
    val decisions = remember(queue) {
        mutableStateMapOf<String, String>().apply {
            queue.items.forEach { put(it.fieldName, it.defaultAction) }
        }
    }
    val reasons = remember(queue) { mutableStateMapOf<String, String>() }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val activeCount = decisions.values.count { it.isNotBlank() }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    queue.items.forEach { item ->
                        val approveOpt = item.actions.firstOrNull {
                            it.value == "approve" || it.label.contains("批准")
                        }
                        if (approveOpt != null) decisions[item.fieldName] = approveOpt.value
                    }
                    error = null
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) { Text("一键批准", fontSize = 12.5.sp) }

            OutlinedButton(
                onClick = {
                    queue.items.forEach { decisions[it.fieldName] = "" }
                    reasons.clear()
                    error = null
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) { Text("重置操作", fontSize = 12.5.sp) }

            Spacer(Modifier.weight(1f))
            Text(
                text = "共 ${queue.items.size} 项",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        RowDivider()

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            itemsIndexed(queue.items, key = { _, item -> item.id }) { _, item ->
                ApprovalItemCard(
                    item = item,
                    selected = decisions[item.fieldName].orEmpty(),
                    reason = item.reasonFieldName?.let { reasons[it].orEmpty() }.orEmpty(),
                    onSelect = {
                        decisions[item.fieldName] = it
                        error = null
                    },
                    onReasonChange = { r ->
                        item.reasonFieldName?.let { reasons[it] = r }
                    },
                    onOpenUrl = onOpenUrl
                )
                RowDivider()
            }
        }

        if (error != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = error.orEmpty(),
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onOpenWeb) { Text("用网页", fontSize = 12.sp) }
            }
        }

        RowDivider()
        Button(
            onClick = {
                if (submitting) return@Button
                if (activeCount == 0) {
                    error = "请至少为一条记录选择处理方式"
                    return@Button
                }
                submitting = true
                error = null
                scope.launch {
                    try {
                        val r = DataRepo.submitApprovalQueue(queue, decisions.toMap(), reasons.toMap())
                        if (r.ok) {
                            onSubmitted()
                        } else {
                            error = r.message ?: "提交失败"
                        }
                    } catch (e: ChallengeRequired) {
                        AuthGate.open(e.url)
                        error = "需要完成安全验证"
                    } catch (e: Exception) {
                        error = e.message?.takeIf { it.isNotBlank() } ?: "提交失败"
                    } finally {
                        submitting = false
                    }
                }
            },
            enabled = !submitting,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .height(46.dp)
        ) {
            if (submitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text(if (activeCount > 0) "提交审批（已选 $activeCount 项）" else "提交审批")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApprovalItemCard(
    item: ApprovalQueueItem,
    selected: String,
    reason: String,
    onSelect: (String) -> Unit,
    onReasonChange: (String) -> Unit,
    onOpenUrl: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !item.url.isNullOrBlank()) { item.url?.let(onOpenUrl) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!item.typeLabel.isNullOrBlank()) {
                PrefixTag(item.typeLabel, Modifier.padding(end = 6.dp))
            }
            Text(
                text = item.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        val meta = listOfNotNull(item.author, item.date).joinToString(" · ")
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        if (!item.snippet.isNullOrBlank()) {
            Text(
                text = item.snippet,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        if (item.actions.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                item.actions.forEach { opt ->
                    FilterChip(
                        selected = selected == opt.value,
                        onClick = { onSelect(opt.value) },
                        label = { Text(opt.label, fontSize = 12.5.sp) }
                    )
                }
            }
        }
        if (!item.reasonFieldName.isNullOrBlank() && selected.isNotBlank() && selected != "approve") {
            OutlinedTextField(
                value = reason,
                onValueChange = onReasonChange,
                label = { Text("处理原因（可选）") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            )
        }
    }
}

@Composable
fun ModeratorUserSearchScreen(
    url: String = "${MineBbs.BASE}/moderatorpanel/user/search",
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val (formState, reload) = rememberLoad(url) { DataRepo.genericForm(url) }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var exactMatch by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<net.cinmnya.minebbs.data.ModeratorSubPageData?>(null) }

    fun doSearch(token: String) {
        if (searching) return
        searching = true
        error = null
        scope.launch {
            try {
                result = DataRepo.searchModUsers(
                    token = token,
                    username = username,
                    exactMatch = exactMatch,
                    email = email
                )
            } catch (e: ChallengeRequired) {
                AuthGate.open(e.url)
                error = "需要完成安全验证"
            } catch (e: Exception) {
                error = e.message?.takeIf { it.isNotBlank() } ?: "搜索失败"
            } finally {
                searching = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        TopBar(
            title = "搜索用户",
            onBack = onBack,
            actions = {
                OpenWebAction { onOpenWeb(url, "搜索用户") }
            }
        )
        when (val fs = formState) {
            is LoadState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is LoadState.Error -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(fs.message, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = reload) { Text("重试") }
                }
            }
            is LoadState.Ok -> {
                val token = fs.value.hidden["_xfToken"].orEmpty()
                Column(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("用户名") },
                            placeholder = { Text("输入要查找的用户名") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("邮箱（可选）") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = exactMatch,
                                onClick = { exactMatch = !exactMatch },
                                label = { Text("完全匹配") }
                            )
                            Spacer(Modifier.weight(1f))
                            Button(
                                enabled = !searching,
                                shape = RoundedCornerShape(12.dp),
                                onClick = { doSearch(token) }
                            ) {
                                if (searching) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Text("搜索")
                                }
                            }
                        }
                        if (error != null) {
                            Text(
                                text = error.orEmpty(),
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    RowDivider()

                    val r = result
                    if (r == null) {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = "输入用户名或邮箱后点击搜索",
                                fontSize = 13.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (r.rows.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = r.emptyMessage ?: "没有找到匹配的用户",
                                fontSize = 13.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            item(key = "count") {
                                Text(
                                    text = "共找到 ${r.rows.size} 位用户",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                            }
                            itemsIndexed(
                                r.rows,
                                key = { i, row -> "u-$i-${row.primaryUrl.orEmpty()}-${row.primary}" }
                            ) { _, row ->
                                ModTableRowCard(row = row, onOpenUrl = onOpenUrl)
                                RowDivider(horizontalPadding = 14.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}
