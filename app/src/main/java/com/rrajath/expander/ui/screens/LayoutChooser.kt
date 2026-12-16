package com.rrajath.expander.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.rrajath.expander.data.Snippet
import com.rrajath.expander.service.*

@Composable
internal fun LayoutChooser(selected: SuggestionMenuLayout, choose: (SuggestionMenuLayout) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .4f
    var sample by remember(selected) { mutableStateOf("") }
    val examples = remember {
        listOf("국민은행", "토스뱅크", "신한은행", "카카오뱅크", "우리은행", "하나은행").mapIndexed { i, bank ->
            Snippet(trigger = "계좌${i + 1}", expansion = "1000-0000-000${i + 1}", alias = bank)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SuggestionMenuLayout.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { layout ->
                    val active = selected == layout
                    Surface(selected = active, onClick = { choose(layout) }, modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                        color = if (active) colors.primary else colors.background,
                        contentColor = if (active) colors.onPrimary else colors.onSurface) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(when(layout) {
                                SuggestionMenuLayout.CARD_GRID -> "카드"
                                SuggestionMenuLayout.NUMBER_STRIP -> "번호 줄"
                                SuggestionMenuLayout.LIST -> "퀵 독"
                                SuggestionMenuLayout.FULL -> "전체 목록"
                            }, style = MaterialTheme.typography.titleSmall)
                            Text(when(layout) {
                                SuggestionMenuLayout.CARD_GRID -> "카드로 한눈에"
                                SuggestionMenuLayout.NUMBER_STRIP -> "번호로 골라 입력"
                                SuggestionMenuLayout.LIST -> "한 줄씩 넘기기"
                                SuggestionMenuLayout.FULL -> "전체 목록 펼치기"
                            }, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        Surface(shape = MaterialTheme.shapes.large, color = colors.background) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val width = constraints.maxWidth
                key(selected, dark, width) {
                    AndroidView(modifier = Modifier.fillMaxWidth().heightIn(max = 290.dp), factory = { context ->
                        val picked: (Snippet) -> Unit = { sample = it.alias + "  ·  " + it.expansion }
                        val panels = SuggestionPanels(context, examples, "계좌", dark, colors.onSurface.toArgb(), width, select = picked)
                        when (selected) {
                            SuggestionMenuLayout.CARD_GRID -> panels.grid()
                            SuggestionMenuLayout.NUMBER_STRIP -> panels.strip()
                            else -> android.widget.LinearLayout(context).apply {
                                orientation = android.widget.LinearLayout.VERTICAL
                                val d = resources.displayMetrics.density
                                examples.take(if (selected == SuggestionMenuLayout.LIST) 1 else 6).forEachIndexed { i, row ->
                                    addView(android.widget.TextView(context).apply {
                                        text = if (selected == SuggestionMenuLayout.LIST) "국민은행    1000-0000-0001    1/6  ⌃"
                                               else "${i + 1}     ${row.alias}    ${row.expansion}"
                                        setTextColor(colors.onSurface.toArgb())
                                        setPadding((14*d).toInt(), (12*d).toInt(), (14*d).toInt(), (12*d).toInt())
                                        setOnClickListener { picked(row) }
                                    }, -1, -2)
                                }
                            }
                        }
                    })
                }
            }
        }
        Text(sample.ifBlank { "예시 계좌로 메뉴를 눌러 보세요." }, style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant)
    }
}
