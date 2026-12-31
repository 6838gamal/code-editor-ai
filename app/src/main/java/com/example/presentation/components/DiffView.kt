package com.example.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.CodeBg
import com.example.ui.theme.CodeHeaderBg
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.DiffAddBg
import com.example.ui.theme.DiffAddGutter
import com.example.ui.theme.DiffAddText
import com.example.ui.theme.DiffRemoveBg
import com.example.ui.theme.DiffRemoveGutter
import com.example.ui.theme.DiffRemoveText
import com.example.ui.theme.InkTertiary
import com.example.utils.DiffCalculator
import com.example.utils.DiffLine
import com.example.utils.DiffLineType

@Composable
fun DiffView(
    originalContent: String,
    proposedContent: String,
    modifier: Modifier = Modifier
) {
    val diff = remember(originalContent, proposedContent) {
        DiffCalculator.calculate(originalContent, proposedContent)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CodeBg)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
    ) {
        // Diff summary header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CodeHeaderBg)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "+${diff.addedCount}",
                style = MaterialTheme.typography.labelMedium,
                color = DiffAddText
            )
            Text(
                text = "-${diff.removedCount}",
                style = MaterialTheme.typography.labelMedium,
                color = DiffRemoveText
            )
            Text(
                text = stringResource(R.string.diff_unchanged_count, diff.unchangedCount),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (diff.addedCount == 0 && diff.removedCount == 0) {
            Text(
                text = stringResource(R.string.diff_no_changes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        } else {
            val hScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(hScroll)
                    .padding(vertical = 6.dp)
            ) {
                diff.lines.forEach { line ->
                    DiffLineRow(line = line)
                }
            }
        }
    }
}

@Composable
private fun DiffLineRow(line: DiffLine) {
    val bg: Color
    val gutterBg: Color
    val textColor: Color
    val prefix: String

    when (line.type) {
        DiffLineType.ADDED -> {
            bg = DiffAddBg
            gutterBg = DiffAddGutter
            textColor = DiffAddText
            prefix = "+"
        }
        DiffLineType.REMOVED -> {
            bg = DiffRemoveBg
            gutterBg = DiffRemoveGutter
            textColor = DiffRemoveText
            prefix = "-"
        }
        DiffLineType.UNCHANGED -> {
            bg = Color.Transparent
            gutterBg = Color.Transparent
            textColor = MaterialTheme.colorScheme.onSurface
            prefix = " "
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg)
            .padding(end = 16.dp),
        verticalAlignment = Alignment.Top
    ) {
        Row(
            modifier = Modifier
                .background(gutterBg)
                .padding(horizontal = 6.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = line.oldLineNumber?.toString() ?: "",
                style = CodeTextStyle,
                color = InkTertiary,
                textAlign = TextAlign.End,
                modifier = Modifier.width(30.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = line.newLineNumber?.toString() ?: "",
                style = CodeTextStyle,
                color = InkTertiary,
                textAlign = TextAlign.End,
                modifier = Modifier.width(30.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = prefix,
                style = CodeTextStyle,
                color = textColor,
                modifier = Modifier.width(12.dp)
            )
        }
        Text(
            text = line.content.ifEmpty { " " },
            style = CodeTextStyle,
            color = textColor,
            softWrap = false,
            modifier = Modifier.padding(start = 8.dp, top = 1.dp, bottom = 1.dp)
        )
    }
}
