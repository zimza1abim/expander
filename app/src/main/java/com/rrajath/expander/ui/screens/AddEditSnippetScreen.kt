package com.rrajath.expander.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rrajath.expander.data.Snippet
import com.rrajath.expander.service.SnippetProcessor
import com.rrajath.expander.ui.components.SectionLabel
import com.rrajath.expander.ui.theme.LocalAccents
import com.rrajath.expander.ui.theme.TriggerStyle

/** Inserts [code] at the cursor (replacing any selection) and puts the cursor after it. */
internal fun TextFieldValue.insertAtCursor(code: String): TextFieldValue {
    val start = selection.min.coerceIn(0, text.length)
    val end = selection.max.coerceIn(0, text.length)
    return TextFieldValue(text.replaceRange(start, end, code), TextRange(start + code.length))
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditSnippetScreen(
    snippet: Snippet?,
    onSave: (String, String, String?) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialExpansion: String? = null,
    existingTriggers: Set<String> = emptySet()
) {
    val original = snippet?.expansion ?: initialExpansion.orEmpty()
    var trigger by rememberSaveable { mutableStateOf(snippet?.trigger.orEmpty()) }
    var expansion by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(original, TextRange(original.length)))
    }
    var alias by rememberSaveable { mutableStateOf(snippet?.alias.orEmpty()) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val dirty = trigger != snippet?.trigger.orEmpty() || expansion.text != original || alias != snippet?.alias.orEmpty()
    val bad = trigger.trim().any { it.isWhitespace() }
    val duplicate = !bad && trigger.isNotBlank() && trigger.trim().lowercase() in existingTriggers
    val canSave = !saving && !bad && trigger.isNotBlank() && expansion.text.isNotBlank()
    val colors = MaterialTheme.colorScheme
    val accents = LocalAccents.current
    fun back() {
        if (!saving) {
            if (dirty) confirm = true else onNavigateBack()
        }
    }
    fun save() {
        if (canSave) {
            saving = true
            onSave(trigger.trim(), expansion.text, alias.trim().ifEmpty { null })
        }
    }
    BackHandler { back() }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("변경 사항을 버릴까요?") },
        confirmButton = { TextButton(onClick = { confirm = false; onNavigateBack() }) { Text("버리기", color = colors.error) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("계속 편집") } })
    Scaffold(containerColor = colors.background, topBar = {
        TopAppBar(title = { Text(if (snippet == null) "새 문구" else "문구 편집", style = MaterialTheme.typography.titleLarge) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
            navigationIcon = {
                IconButton(onClick = { back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
            }, actions = {
                Button(onClick = { save() }, enabled = canSave, shape = CircleShape,
                    modifier = Modifier.padding(end = 12.dp)) { Text("저장") }
            })
    }) { padding ->
        Column(modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)) {
            // The poster: exactly what lands in the other app.
            Surface(color = colors.inverseSurface, contentColor = colors.inverseOnSurface,
                shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(trigger.trim().ifBlank { "트리거" }, style = TriggerStyle, color = accents.bloom,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Text("  →", style = TriggerStyle, color = colors.inverseOnSurface.copy(alpha = .5f))
                    }
                    val preview = remember(expansion.text) { SnippetProcessor.process(expansion.text.take(400)) }
                    Text(preview.ifBlank { "입력할 내용이 여기에 표시됩니다." },
                        style = MaterialTheme.typography.headlineSmall, maxLines = 4,
                        color = if (preview.isBlank()) colors.inverseOnSurface.copy(alpha = .45f) else colors.inverseOnSurface,
                        overflow = TextOverflow.Ellipsis)
                    if (alias.isNotBlank()) Text(alias.trim(), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.2.sp),
                        color = colors.inverseOnSurface.copy(alpha = .6f))
                }
            }
            val fieldColors = TextFieldDefaults.colors(
                focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface,
                errorContainerColor = colors.surface,
                focusedIndicatorColor = colors.primary, unfocusedIndicatorColor = Color.Transparent,
                cursorColor = accents.bloom)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("TRIGGER  ·  트리거")
                TextField(value = trigger, onValueChange = { trigger = it }, singleLine = true,
                    textStyle = TriggerStyle, colors = fieldColors, shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(), placeholder = { Text("예: 계좌1") }, isError = bad,
                    supportingText = when {
                        bad -> {{ Text("트리거에는 공백을 넣을 수 없어요.") }}
                        duplicate -> {{ Text("같은 트리거가 이미 있어요. 스페이스는 최근 편집한 문구로 바꾸고, 추천 메뉴에는 둘 다 보여요.",
                            color = accents.bloom) }}
                        else -> null
                    })
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("ALIAS  ·  별칭 (선택)")
                TextField(value = alias, onValueChange = { alias = it }, singleLine = true,
                    colors = fieldColors, shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(), placeholder = { Text("예: 생활비 계좌") })
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("TEXT  ·  입력할 문구")
                TextField(value = expansion, onValueChange = { expansion = it },
                    colors = fieldColors, shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 10)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("날짜" to "{{date}}", "시간" to "{{time}}", "요일" to "{{day}}", "3일 뒤" to "{{date+3d}}").forEach { (label, code) ->
                        AssistChip(onClick = { expansion = expansion.insertAtCursor(code) },
                            label = { Text("+ $label") }, shape = CircleShape,
                            border = AssistChipDefaults.assistChipBorder(true, borderColor = accents.hairline))
                    }
                }
            }
            TextButton(onClick = { help = !help }) { Text(if (help) "날짜 형식 접기" else "날짜 형식 더 보기  →") }
            if (help) Text("날짜와 시간  {{datetime}}\n요일  {{day_long}}\n월  {{month}} · {{month_long}}\n연도  {{year}} · {{year_short}}\n주차  {{week_num}}\n날짜 형식  {{date:dd/MM/yyyy}}\n3일 뒤  {{date+3d}}\n2주 전  {{date-2w}}\n내년  {{date+1y:dd/MM/yyyy}}",
                style = TriggerStyle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal, fontSize = MaterialTheme.typography.bodySmall.fontSize),
                color = colors.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
        }
    }
}
