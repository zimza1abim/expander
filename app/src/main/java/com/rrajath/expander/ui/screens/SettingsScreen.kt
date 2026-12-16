package com.rrajath.expander.ui.screens

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import com.rrajath.expander.ui.components.SectionLabel
import com.rrajath.expander.ui.theme.LocalAccents
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rrajath.expander.service.TextExpansionService
import com.rrajath.expander.service.SuggestionMenuLayout
import com.rrajath.expander.service.SuggestionResultColor
import com.rrajath.expander.util.ThemeMode
import com.rrajath.expander.util.ThemePreferences

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit,
    onThemeChanged: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var serviceEnabled by remember { mutableStateOf(TextExpansionService.isServiceEnabled(context)) }
    var smartPunctuationEnabled by remember { mutableStateOf(TextExpansionService.isSmartPunctuationEnabled(context)) }
    var smartPunctuationChars by remember { mutableStateOf(TextExpansionService.getSmartPunctuationCharsRaw(context)) }
    var partialSuggestionsEnabled by remember { mutableStateOf(TextExpansionService.arePartialSuggestionsEnabled(context)) }
    var partialSuggestionsMinLength by remember { mutableIntStateOf(TextExpansionService.getPartialSuggestionsMinLength(context)) }
    var partialSuggestionsMaxResults by remember { mutableStateOf(TextExpansionService.getPartialSuggestionsMaxResults(context).takeUnless { it == Int.MAX_VALUE }?.toString().orEmpty()) }
    var selectedLayout by remember {
        mutableStateOf(TextExpansionService.getSuggestionMenuLayout(context))
    }
    var resultColor by remember { mutableStateOf(TextExpansionService.getSuggestionResultColor(context)) }
    var customResultColor by remember { mutableIntStateOf(TextExpansionService.getCustomResultColor(context)) }
    var currentTheme by remember { mutableStateOf(ThemePreferences.getThemeMode(context)) }
    var showThemeDialog by remember { mutableStateOf(false) }

    if (showThemeDialog) {
        ThemeSelectionDialog(
            currentTheme = currentTheme,
            onDismiss = { showThemeDialog = false },
            onThemeSelected = { theme ->
                currentTheme = theme
                ThemePreferences.setThemeMode(context, theme)
                onThemeChanged()
                showThemeDialog = false
            }
        )
    }

    val colors = MaterialTheme.colorScheme
    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text("설정", style = MaterialTheme.typography.titleLarge) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues).consumeWindowInsets(paddingValues).imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            SettingsGroup("EXPAND  ·  자동 입력") {
                SettingSwitch("자동 입력", "트리거 뒤에 스페이스를 누르면 문구로 바뀝니다.", serviceEnabled) {
                    serviceEnabled = it
                    TextExpansionService.setServiceEnabled(context, it)
                }
                Divider()
                SettingsItem("접근성 설정", "안드로이드에서 Expander 권한 관리  →", {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                })
            }
            SettingsGroup("SUGGEST  ·  추천 메뉴") {
                SettingSwitch("입력 중 추천", "트리거 앞부분을 입력하면 후보가 떠요.", partialSuggestionsEnabled) {
                    partialSuggestionsEnabled = it
                    TextExpansionService.setPartialSuggestionsEnabled(context, it)
                }
                Divider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("최소 글자 수", style = MaterialTheme.typography.bodyLarge)
                        Text("이만큼 입력해야 메뉴가 열려요.", style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                    fun changeMinimum(delta: Int) {
                        val next = (partialSuggestionsMinLength + delta).coerceIn(1, 20)
                        TextExpansionService.setPartialSuggestionsMinLength(context, next)
                        partialSuggestionsMinLength = TextExpansionService.getPartialSuggestionsMinLength(context)
                    }
                    Stepper(partialSuggestionsMinLength, partialSuggestionsEnabled,
                        canDecrease = partialSuggestionsMinLength > 1, canIncrease = partialSuggestionsMinLength < 20,
                        onDecrease = { changeMinimum(-1) }, onIncrease = { changeMinimum(1) })
                }
                TextField(
                    value = partialSuggestionsMaxResults,
                    onValueChange = { value ->
                        val digits = value.filter { it.isDigit() }.take(4)
                        val limit = digits.toIntOrNull()
                        if (digits.isEmpty() || (limit != null && limit > 0)) {
                            partialSuggestionsMaxResults = digits
                            TextExpansionService.setPartialSuggestionsMaxResults(context, limit ?: Int.MAX_VALUE)
                        }
                    },
                    enabled = partialSuggestionsEnabled,
                    label = { Text("최대 표시 개수") },
                    placeholder = { Text("비우면 전체") },
                    trailingIcon = if (partialSuggestionsMaxResults.isNotEmpty()) {
                        { TextButton(onClick = {
                            partialSuggestionsMaxResults = ""
                            TextExpansionService.setPartialSuggestionsMaxResults(context, Int.MAX_VALUE)
                        }, enabled = partialSuggestionsEnabled) { Text("전체") } }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.background, unfocusedContainerColor = colors.background,
                        disabledContainerColor = colors.background,
                        focusedIndicatorColor = colors.primary, unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent),
                    modifier = Modifier.fillMaxWidth()
                )
                Divider()
                Text("메뉴 모양", style = MaterialTheme.typography.bodyLarge)
                LayoutChooser(selectedLayout) { layout ->
                    selectedLayout = layout
                    TextExpansionService.setSuggestionMenuLayout(context, layout)
                }
            }
            SettingsGroup("LOOK  ·  화면과 색상") {
                SettingsItem("테마", when(currentTheme) {
                    ThemeMode.SYSTEM -> "시스템 설정"
                    ThemeMode.LIGHT -> "라이트 · Bone"
                    ThemeMode.DARK -> "다크 · Ink"
                }, { showThemeDialog = true })
                Divider()
                ResultColorPicker(
                    selected = resultColor,
                    customColor = customResultColor,
                    enabled = partialSuggestionsEnabled,
                    dark = currentTheme == ThemeMode.DARK ||
                        (currentTheme == ThemeMode.SYSTEM && isSystemInDarkTheme()),
                    onSelected = {
                        resultColor = it
                        TextExpansionService.setSuggestionResultColor(context, it)
                    },
                    onCustomColor = {
                        customResultColor = it
                        resultColor = SuggestionResultColor.CUSTOM
                        TextExpansionService.setCustomResultColor(context, it)
                    }
                )
            }
            SettingsGroup("PUNCTUATION  ·  문장 부호") {
                SettingSwitch("자동 띄어쓰기", "‘안녕 ?’처럼 부호 앞 공백을 ‘안녕? ’으로 고쳐요.", smartPunctuationEnabled) {
                    smartPunctuationEnabled = it
                    TextExpansionService.setSmartPunctuationEnabled(context, it)
                }
                if (smartPunctuationEnabled) TextField(
                    value = smartPunctuationChars,
                    onValueChange = {
                        smartPunctuationChars = it
                        TextExpansionService.setSmartPunctuationCharsRaw(context, it)
                    },
                    label = { Text("공백으로 구분한 문장 부호") }, singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.background, unfocusedContainerColor = colors.background,
                        focusedIndicatorColor = colors.primary, unfocusedIndicatorColor = Color.Transparent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            SettingsGroup("BACKUP  ·  백업과 복원") {
                SettingsItem("전체 문구 백업", "꺼진 문구도 포함해요. 암호화되지 않은 JSON이니 안전한 곳에 보관하세요.", onExportClick)
                Divider()
                SettingsItem("문구 불러오기", "추가될 문구와 중복 개수를 먼저 보여 드려요.", onImportClick)
            }
            val version = remember(context) {
                runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
            }
            Text("EXPANDER ✿ ${version.orEmpty()}", style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp, bottom = 28.dp))
        }
    }
}

@Composable
private fun Divider() = HorizontalDivider(color = LocalAccents.current.hairline)

@Composable
private fun Stepper(value: Int, enabled: Boolean, canDecrease: Boolean, canIncrease: Boolean,
                    onDecrease: () -> Unit, onIncrease: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.border(1.dp, LocalAccents.current.hairline, CircleShape)) {
        IconButton(onClick = onDecrease, enabled = enabled && canDecrease) {
            Text("−", style = MaterialTheme.typography.titleLarge)
        }
        Text(value.toString(), style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.widthIn(min = 22.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        IconButton(onClick = onIncrease, enabled = enabled && canIncrease) {
            Text("+", style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(title, Modifier.padding(start = 4.dp))
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun SettingSwitch(title: String, note: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, colors = SwitchDefaults.colors(
            checkedTrackColor = LocalAccents.current.on, checkedThumbColor = MaterialTheme.colorScheme.surface))
    }
}

@Composable
fun SettingsItem(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ResultColorPicker(
    selected: SuggestionResultColor,
    customColor: Int,
    enabled: Boolean,
    dark: Boolean,
    onSelected: (SuggestionResultColor) -> Unit,
    onCustomColor: (Int) -> Unit
) {
    var draftColor by rememberSaveable(customColor) { mutableIntStateOf(customColor) }
    val previewSurface = if (dark) 0xFF151515.toInt() else 0xFFF8F6F2.toInt()
    val previewInk = SuggestionResultColor.readable(
        if (selected == SuggestionResultColor.CUSTOM) draftColor else selected.argb(dark), previewSurface)
    Text("문구 색상", style = MaterialTheme.typography.bodyLarge)
    Text("추천 메뉴의 본문 색이에요. 읽기 어려운 색은 자동으로 진하게(또는 밝게) 보정돼요.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(8.dp))
    SuggestionResultColor.entries.filter { it != SuggestionResultColor.CUSTOM }.chunked(3).forEach { colors ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            colors.forEach { color ->
                FilterChip(
                    selected = color == selected,
                    onClick = { onSelected(color) },
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                    label = { Text(listOf("기본", "파랑", "청록", "보라", "장미", "호박", "직접 선택")[color.ordinal], maxLines = 1) },
                    leadingIcon = {
                        if (color == selected) Icon(Icons.Default.Check, contentDescription = "선택됨", Modifier.size(16.dp))
                        else Box(Modifier.size(12.dp).background(Color(color.argb(dark)), CircleShape))
                    }
                )
            }
        }
    }
    FilterChip(
        selected = selected == SuggestionResultColor.CUSTOM,
        onClick = { onSelected(SuggestionResultColor.CUSTOM) },
        enabled = enabled,
        label = { Text("직접 선택") },
        leadingIcon = {
            if (selected == SuggestionResultColor.CUSTOM) Icon(Icons.Default.Check, "선택됨", Modifier.size(16.dp))
            else Box(Modifier.size(12.dp).background(Color(customColor), CircleShape))
        }
    )
    if (selected == SuggestionResultColor.CUSTOM) {
        ColorWheelPicker(initialColor = customColor, enabled = enabled, onColorChange = { draftColor = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(Modifier.size(28.dp).semantics { contentDescription = "고른 색" },
                shape = RoundedCornerShape(8.dp), color = Color(draftColor),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {}
            Text(SuggestionResultColor.formatHex(draftColor), modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { onCustomColor(draftColor) }, enabled = enabled) {
                Text("적용")
            }
        }
        if (SuggestionResultColor.contrast(draftColor, if (dark) 0xFF151515.toInt() else 0xFFF8F6F2.toInt()) < 4.5) {
            Text("배경과 대비가 낮아요. 추천 메뉴에서는 읽을 수 있게 자동 보정돼요.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(8.dp))
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = Color(previewSurface),
        border = BorderStroke(1.dp, Color(if (dark) 0xFF2A2A2A else 0xFFD8D2C8))
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text("이메일1", color = Color(if (dark) 0xFF9B968E else 0xFF6E6961),
                style = com.rrajath.expander.ui.theme.TriggerStyle)
            Text("hello@example.com", color = Color(previewInk), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun ThemeSelectionDialog(
    currentTheme: ThemeMode,
    onDismiss: () -> Unit,
    onThemeSelected: (ThemeMode) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("테마") },
        text = {
            Column {
                ThemeOption(
                    title = "라이트",
                    selected = currentTheme == ThemeMode.LIGHT,
                    onClick = { onThemeSelected(ThemeMode.LIGHT) }
                )
                ThemeOption(
                    title = "다크",
                    selected = currentTheme == ThemeMode.DARK,
                    onClick = { onThemeSelected(ThemeMode.DARK) }
                )
                ThemeOption(
                    title = "시스템 설정",
                    selected = currentTheme == ThemeMode.SYSTEM,
                    onClick = { onThemeSelected(ThemeMode.SYSTEM) }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("취소")
            }
        }
    )
}

@Composable
fun ThemeOption(
    title: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}
