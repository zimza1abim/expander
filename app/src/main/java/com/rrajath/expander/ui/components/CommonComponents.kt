package com.rrajath.expander.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.rrajath.expander.ui.theme.LocalAccents

@Composable
fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "트리거, 별칭, 문구 검색"
) {
    val colors = MaterialTheme.colorScheme
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text(placeholder, color = colors.onSurfaceVariant) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Default.Close, contentDescription = "검색어 지우기")
                }
            }
        },
        shape = MaterialTheme.shapes.medium,
        singleLine = true,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            cursorColor = LocalAccents.current.bloom
        )
    )
}

/**
 * Small section label. Only the Latin part ("EXPAND · 자동 입력") gets the wide
 * tracking; spaced-out Hangul reads as separate syllables.
 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val split = text.indexOf('·').takeIf { it > 0 } ?: text.length.takeIf { text.none { it in '가'..'힣' } } ?: 0
    Text(buildAnnotatedString {
        withStyle(SpanStyle(letterSpacing = 2.2.sp)) { append(text.substring(0, split)) }
        append(text.substring(split))
    }, modifier = modifier, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.3.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun EmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("✿", style = MaterialTheme.typography.displaySmall, color = LocalAccents.current.bloom)
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
fun StatusDot(on: Boolean, modifier: Modifier = Modifier) {
    val accents = LocalAccents.current
    Box(modifier.size(8.dp).background(if (on) accents.on else MaterialTheme.colorScheme.error, CircleShape))
}
