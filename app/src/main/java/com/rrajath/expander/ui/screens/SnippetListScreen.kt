package com.rrajath.expander.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rrajath.expander.data.Snippet
import com.rrajath.expander.service.TextExpansionService
import com.rrajath.expander.ui.SnippetSortMode
import com.rrajath.expander.ui.components.EmptyState
import com.rrajath.expander.ui.components.SearchBar
import com.rrajath.expander.ui.components.StatusDot
import com.rrajath.expander.ui.theme.LocalAccents
import com.rrajath.expander.ui.theme.TriggerStyle
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnippetListScreen(
    snippets: List<Snippet>,
    searchQuery: String,
    sortMode: SnippetSortMode,
    onSearchQueryChange: (String) -> Unit,
    onSortModeChange: (SnippetSortMode) -> Unit,
    onSnippetClick: (Long) -> Unit,
    onSnippetDelete: (Snippet) -> Unit,
    onSnippetToggle: (Snippet) -> Unit,
    onAddClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onSnippetRestore: (Snippet) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val colors = MaterialTheme.colorScheme
    val accents = LocalAccents.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Both values can change in other screens (system settings, our settings).
    // Re-read them on every resume so the status line is never stale.
    var access by remember { mutableStateOf(TextExpansionService.isAccessibilityServiceEnabled(context)) }
    var switchedOn by remember { mutableStateOf(TextExpansionService.isServiceEnabled(context)) }
    val running = access && switchedOn
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val enabledCount = remember(snippets) { snippets.count { it.isEnabled } }
    val visible = remember(snippets, filter) {
        when (filter) {
            1 -> snippets.filter { it.isEnabled }
            2 -> snippets.filterNot { it.isEnabled }
            else -> snippets
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                access = TextExpansionService.isAccessibilityServiceEnabled(context)
                switchedOn = TextExpansionService.isServiceEnabled(context)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    fun delete(snippet: Snippet) {
        onSnippetDelete(snippet)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar("‘${snippet.trigger}’ 삭제됨", actionLabel = "되돌리기",
                duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) onSnippetRestore(snippet)
        }
    }

    Scaffold(
        containerColor = colors.background,
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(data, containerColor = colors.inverseSurface, contentColor = colors.inverseOnSurface,
                    actionColor = accents.bloom, shape = MaterialTheme.shapes.medium)
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onAddClick, containerColor = colors.primary,
                contentColor = colors.onPrimary, shape = CircleShape,
                elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("새 문구", style = MaterialTheme.typography.labelLarge) })
        }
    ) { paddingValues ->
        Column(modifier.fillMaxSize().padding(paddingValues).consumeWindowInsets(paddingValues)
            .padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 4.dp), verticalAlignment = Alignment.Top) {
                Text(buildAnnotatedString {
                    append("EXPANDER")
                    withStyle(SpanStyle(color = accents.bloom)) { append(" ✿") }
                }, style = MaterialTheme.typography.displaySmall, modifier = Modifier.weight(1f))
                IconButton(onClick = onSettingsClick,
                    modifier = Modifier.border(1.dp, accents.hairline, CircleShape)) {
                    Icon(Icons.Default.Settings, "설정")
                }
            }
            Row(Modifier.clickable(onClickLabel = if (access) "설정 열기" else "접근성 설정 열기") {
                if (access) onSettingsClick()
                else context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusDot(running)
                Spacer(Modifier.width(8.dp))
                Text(when {
                    !access -> "접근성 권한이 필요해요  →"
                    running -> "자동 입력 켜짐"
                    else -> "자동 입력 꺼짐  →"
                }, style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.2.sp), color = colors.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Text("${snippets.size}개 문구", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.2.sp),
                    color = colors.onSurfaceVariant.copy(alpha = .6f))
            }
            Spacer(Modifier.height(14.dp))
            SearchBar(query = searchQuery, onQueryChange = onSearchQueryChange)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val tabs = listOf("전체" to snippets.size, "사용 중" to enabledCount, "꺼짐" to snippets.size - enabledCount)
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    tabs.forEachIndexed { index, (title, count) ->
                        val active = index == filter
                        Surface(selected = active, onClick = { filter = index }, shape = CircleShape,
                            color = if (active) colors.primary else Color.Transparent,
                            contentColor = if (active) colors.onPrimary else colors.onSurfaceVariant) {
                            Text("$title $count", Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                SortMenu(sortMode, onSortModeChange)
            }

            if (visible.isEmpty()) {
                if (searchQuery.isEmpty() && filter == 0) {
                    EmptyState("아직 비어 있어요", "자주 쓰는 문구를 등록해 보세요.\n예: 계좌1 + 스페이스 → 계좌번호")
                } else {
                    EmptyState("찾는 문구가 없어요", "검색어나 필터를 바꿔 보세요.")
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().imePadding(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 112.dp)
                ) {
                    items(items = visible, key = { it.id }) { snippet ->
                        SnippetItem(
                            snippet = snippet,
                            onClick = { onSnippetClick(snippet.id) },
                            onDelete = { delete(snippet) },
                            onToggle = { onSnippetToggle(snippet) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SortMenu(sortMode: SnippetSortMode, onSortModeChange: (SnippetSortMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, colors = ButtonDefaults.textButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurface)) {
            Text(if (sortMode == SnippetSortMode.RECENTLY_ADDED) "최신순 ↓" else "이름순 ↓",
                style = MaterialTheme.typography.labelLarge)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf(SnippetSortMode.RECENTLY_ADDED to "최신순", SnippetSortMode.NAME to "이름순").forEach { (mode, label) ->
                DropdownMenuItem(
                    text = { Text(if (mode == sortMode) "●  $label" else "    $label") },
                    onClick = { onSortModeChange(mode); open = false }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SnippetItem(
    snippet: Snippet,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalAccents.current
    var open by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(onClickLabel = "편집", onClick = onClick,
                    onLongClickLabel = "메뉴", onLongClick = { open = true })
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // The dot is the switch: filled = on, hollow = off.
            Box(Modifier.size(40.dp).clickable(role = Role.Switch, onClick = onToggle)
                .semantics {
                    contentDescription = "${snippet.trigger} 사용"
                    stateDescription = if (snippet.isEnabled) "켜짐" else "꺼짐"
                }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(14.dp).then(
                    if (snippet.isEnabled) Modifier.background(accents.on, CircleShape)
                    else Modifier.border(BorderStroke(1.5.dp, colors.onSurfaceVariant), CircleShape)))
            }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f).alpha(if (snippet.isEnabled) 1f else .45f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(snippet.trigger, style = TriggerStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textDecoration = if (snippet.isEnabled) null else TextDecoration.LineThrough,
                        modifier = Modifier.weight(1f, fill = false))
                    snippet.alias?.let {
                        Text("  /  $it", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = remember(snippet.expansion) { snippet.expansion.take(260).replace('\n', ' ') },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = colors.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, "${snippet.trigger} 관리") }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    DropdownMenuItem(text = { Text("편집") }, onClick = { open = false; onClick() })
                    DropdownMenuItem(text = { Text(if (snippet.isEnabled) "사용 중지" else "다시 사용") },
                        onClick = { open = false; onToggle() })
                    DropdownMenuItem(text = { Text("삭제", color = colors.error) },
                        onClick = { open = false; onDelete() })
                }
            }
        }
        HorizontalDivider(color = accents.hairline, thickness = 1.dp)
    }
}
