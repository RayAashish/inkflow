package com.antigravity.note.ui.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private enum class CalcTab(val label: String) {
    CALC("Calc"),
    SOLVER("Solver"),
    MATRIX("Matrix"),
    CALCULUS("d/dx & ∫"),
    STATS("Stats/Base")
}

/**
 * Floating, draggable, resizable & minimizable Advanced Scientific Calculator overlay
 * for engineering & competitive mathematics.
 */
@Composable
fun ScientificCalculatorOverlay(
    isDarkMode: Boolean,
    onInsertResultToPage: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isMinimized by remember { mutableStateOf(false) }
    var offsetX by remember { mutableFloatStateOf(40f) }
    var offsetY by remember { mutableFloatStateOf(160f) }
    var widthDp by remember { mutableFloatStateOf(360f) }
    var heightDp by remember { mutableFloatStateOf(520f) }

    var activeTab by remember { mutableStateOf(CalcTab.CALC) }
    var angleMode by remember { mutableStateOf(AngleMode.DEG) }
    var expression by remember { mutableStateOf("") }
    var resultText by remember { mutableStateOf("0") }
    var lastAns by remember { mutableDoubleStateOf(0.0) }
    var memoryVal by remember { mutableDoubleStateOf(0.0) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val history = remember { mutableStateListOf<Pair<String, String>>() }

    val surfaceBg = if (isDarkMode) Color(0xF0111924) else Color(0xF2FFFDF9)
    val cardBg = if (isDarkMode) Color(0xFF1A2636) else Color(0xFFF3EFE8)
    val keyBg = if (isDarkMode) Color(0xFF213044) else Color(0xFFFFFFFF)
    val keyOpBg = if (isDarkMode) Color(0xFF2B3C54) else Color(0xFFE7EFFA)
    val accent = if (isDarkMode) Color(0xFFF59E42) else Color(0xFF2563EB)
    val textPrimary = if (isDarkMode) Color(0xFFF1F5F9) else Color(0xFF0F172A)
    val textMuted = if (isDarkMode) Color(0xFF94A3B8) else Color(0xFF64748B)
    val borderColor = if (isDarkMode) Color(0x3894C2D4) else Color(0x280F172A)

    fun evaluateNow() {
        if (expression.isBlank()) return
        try {
            val v = ScientificExpressionEvaluator.evaluate(expression, angleMode, lastAns)
            val fmt = ScientificExpressionEvaluator.formatResult(v)
            lastAns = v
            resultText = fmt
            errorMsg = null
            history.add(0, expression to fmt)
            if (history.size > 25) history.removeAt(history.lastIndex)
        } catch (e: Exception) {
            errorMsg = e.message ?: "Error"
        }
    }

    fun copyText(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("InkFlow Calc", text))
        Toast.makeText(context, "Copied: $text", Toast.LENGTH_SHORT).show()
    }

    Box(
        modifier = modifier.offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
    ) {
        if (isMinimized) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = surfaceBg,
                border = BorderStroke(1.2.dp, accent.copy(alpha = 0.65f)),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .pointerInput(Unit) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            offsetX += drag.x
                            offsetY += drag.y
                        }
                    }
                    .clickable { isMinimized = false }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Calculate, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text("Calc · $resultText", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = textPrimary, maxLines = 1)
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = textMuted, modifier = Modifier.size(16.dp).clickable { onClose() })
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = surfaceBg,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .width(widthDp.dp)
                    .height(heightDp.dp)
                    .shadow(16.dp, RoundedCornerShape(20.dp))
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Draggable Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(cardBg)
                            .pointerInput(Unit) {
                                detectDragGestures { change, drag ->
                                    change.consume()
                                    offsetX += drag.x
                                    offsetY += drag.y
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.DragHandle, contentDescription = null, tint = textMuted, modifier = Modifier.size(16.dp))
                            Icon(Icons.Default.Calculate, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
                            Text("Sci Calc", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = textPrimary)
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = accent.copy(alpha = 0.16f),
                                modifier = Modifier.clickable {
                                    angleMode = when (angleMode) {
                                        AngleMode.DEG -> AngleMode.RAD
                                        AngleMode.RAD -> AngleMode.GRAD
                                        AngleMode.GRAD -> AngleMode.DEG
                                    }
                                }
                            ) {
                                Text(
                                    text = angleMode.name,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            listOf("S" to (310f to 440f), "M" to (370f to 530f), "L" to (460f to 620f)).forEach { (lbl, dims) ->
                                Text(
                                    text = lbl,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (kotlin.math.abs(widthDp - dims.first) < 15f) accent else textMuted,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .clickable { widthDp = dims.first; heightDp = dims.second }
                                        .padding(horizontal = 5.dp, vertical = 3.dp)
                                )
                            }
                            IconButton(onClick = { isMinimized = true }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.Minimize, contentDescription = "Minimize", tint = textMuted, modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = onClose, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Close", tint = textMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    // Mode Tabs
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        CalcTab.entries.forEach { tab ->
                            val sel = tab == activeTab
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (sel) accent else cardBg,
                                modifier = Modifier.clickable { activeTab = tab }
                            ) {
                                Text(
                                    text = tab.label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sel) Color(0xFF101318) else textPrimary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // Tab Body
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (activeTab) {
                            CalcTab.CALC -> CalcMainTab(
                                expression = expression,
                                resultText = resultText,
                                errorMsg = errorMsg,
                                memoryVal = memoryVal,
                                history = history,
                                cardBg = cardBg,
                                keyBg = keyBg,
                                keyOpBg = keyOpBg,
                                accent = accent,
                                textPrimary = textPrimary,
                                textMuted = textMuted,
                                onExprChange = { expression = it; errorMsg = null },
                                onEvaluate = { evaluateNow() },
                                onCopy = { copyText(it) },
                                onInsert = { onInsertResultToPage(it) },
                                onMemory = { op ->
                                    when (op) {
                                        "MC" -> memoryVal = 0.0
                                        "MR" -> expression += ScientificExpressionEvaluator.formatResult(memoryVal)
                                        "M+" -> memoryVal += resultText.toDoubleOrNull() ?: lastAns
                                        "M-" -> memoryVal -= resultText.toDoubleOrNull() ?: lastAns
                                    }
                                }
                            )
                            CalcTab.SOLVER -> SolverTab(textPrimary, textMuted, cardBg, accent, onInsertResultToPage)
                            CalcTab.MATRIX -> MatrixTab(textPrimary, textMuted, cardBg, accent, onInsertResultToPage)
                            CalcTab.CALCULUS -> CalculusTab(angleMode, textPrimary, textMuted, cardBg, accent, onInsertResultToPage)
                            CalcTab.STATS -> StatsAndBaseTab(textPrimary, textMuted, cardBg, accent, onInsertResultToPage)
                        }
                    }

                    // Resize corner grip
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Icon(
                            imageVector = Icons.Default.OpenInFull,
                            contentDescription = "Resize Calculator",
                            tint = textMuted,
                            modifier = Modifier
                                .size(16.dp)
                                .pointerInput(Unit) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        widthDp = (widthDp + drag.x / density).coerceIn(290f, 640f)
                                        heightDp = (heightDp + drag.y / density).coerceIn(380f, 760f)
                                    }
                                }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalcMainTab(
    expression: String,
    resultText: String,
    errorMsg: String?,
    memoryVal: Double,
    history: List<Pair<String, String>>,
    cardBg: Color,
    keyBg: Color,
    keyOpBg: Color,
    accent: Color,
    textPrimary: Color,
    textMuted: Color,
    onExprChange: (String) -> Unit,
    onEvaluate: () -> Unit,
    onCopy: (String) -> Unit,
    onInsert: (String) -> Unit,
    onMemory: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Display
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(cardBg)
                .padding(10.dp)
        ) {
            if (history.isNotEmpty()) {
                Text(
                    text = "${history.first().first} = ${history.first().second}",
                    fontSize = 10.5.sp,
                    color = textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().clickable { onExprChange(history.first().first) },
                    textAlign = TextAlign.End
                )
            }
            OutlinedTextField(
                value = expression,
                onValueChange = onExprChange,
                singleLine = true,
                placeholder = { Text("Enter expression…", fontSize = 12.sp, color = textMuted) },
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 15.sp,
                    color = textPrimary,
                    textAlign = TextAlign.End
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { onCopy(resultText) }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = textMuted, modifier = Modifier.size(14.dp))
                    }
                    Text(
                        text = "Paste",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier.clickable { onInsert(if (expression.isBlank()) resultText else "$expression = $resultText") }.padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                    if (memoryVal != 0.0) {
                        Text("M", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = accent, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                Text(
                    text = errorMsg ?: resultText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = if (errorMsg != null) 12.sp else 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (errorMsg != null) Color(0xFFEF4444) else textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Memory + Advanced Scientific Rows (scrollable)
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val advRows = listOf(
                listOf("MC", "MR", "M+", "M-", "Ans"),
                listOf("sin(", "cos(", "tan(", "ln(", "log("),
                listOf("asin(", "acos(", "atan(", "sinh(", "cosh("),
                listOf("√(", "∛(", "^", "!", "π"),
                listOf("(", ")", "nCr(", "nPr(", "e")
            )
            advRows.forEachIndexed { rIdx, row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { k ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = keyOpBg,
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                                .clickable {
                                    when {
                                        rIdx == 0 && k != "Ans" -> onMemory(k)
                                        else -> onExprChange(expression + if (k == "Ans") "ans" else k)
                                    }
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(k.removeSuffix("("), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                            }
                        }
                    }
                }
            }

            // Main Numeric Pad
            val numRows = listOf(
                listOf("AC", "⌫", "%", "÷"),
                listOf("7", "8", "9", "×"),
                listOf("4", "5", "6", "−"),
                listOf("1", "2", "3", "+"),
                listOf("0", ".", ",", "=")
            )
            numRows.forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { k ->
                        val isEq = k == "="
                        val isAc = k == "AC"
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = when {
                                isEq -> accent
                                isAc -> Color(0xFFEF4444).copy(alpha = 0.2f)
                                k in listOf("÷", "×", "−", "+", "%") -> keyOpBg
                                else -> keyBg
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clickable {
                                    when (k) {
                                        "AC" -> onExprChange("")
                                        "⌫" -> if (expression.isNotEmpty()) onExprChange(expression.dropLast(1))
                                        "=" -> onEvaluate()
                                        else -> onExprChange(expression + k)
                                    }
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (k == "⌫") {
                                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Backspace", tint = textPrimary, modifier = Modifier.size(16.dp))
                                } else {
                                    Text(
                                        text = k,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = when {
                                            isEq -> Color(0xFF101318)
                                            isAc -> Color(0xFFEF4444)
                                            else -> textPrimary
                                        }
                                    )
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
private fun SolverTab(
    textPrimary: Color,
    textMuted: Color,
    cardBg: Color,
    accent: Color,
    onInsert: (String) -> Unit
) {
    var a by remember { mutableStateOf("1") }
    var b by remember { mutableStateOf("-5") }
    var c by remember { mutableStateOf("6") }
    var out by remember { mutableStateOf("") }

    var l11 by remember { mutableStateOf("2") }; var l12 by remember { mutableStateOf("1") }; var lc1 by remember { mutableStateOf("5") }
    var l21 by remember { mutableStateOf("1") }; var l22 by remember { mutableStateOf("-1") }; var lc2 by remember { mutableStateOf("1") }
    var linOut by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cardBg).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Quadratic: ax² + bx + c = 0", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactNumField("a", a, { a = it }, Modifier.weight(1f))
                CompactNumField("b", b, { b = it }, Modifier.weight(1f))
                CompactNumField("c", c, { c = it }, Modifier.weight(1f))
            }
            Button(
                onClick = {
                    val sol = ScientificExpressionEvaluator.solveQuadratic(a.toDoubleOrNull() ?: 0.0, b.toDoubleOrNull() ?: 0.0, c.toDoubleOrNull() ?: 0.0)
                    out = "${sol.summary}\n${sol.roots.joinToString("\n")}"
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF101318)),
                modifier = Modifier.fillMaxWidth().height(34.dp)
            ) { Text("Solve Quadratic", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            if (out.isNotEmpty()) {
                Text(out, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = textPrimary)
                Text("Paste to Page", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = accent, modifier = Modifier.clickable { onInsert(out) })
            }
        }

        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cardBg).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("2×2 Linear System: ax + by = c", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CompactNumField("a₁", l11, { l11 = it }, Modifier.weight(1f))
                CompactNumField("b₁", l12, { l12 = it }, Modifier.weight(1f))
                CompactNumField("c₁", lc1, { lc1 = it }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CompactNumField("a₂", l21, { l21 = it }, Modifier.weight(1f))
                CompactNumField("b₂", l22, { l22 = it }, Modifier.weight(1f))
                CompactNumField("c₂", lc2, { lc2 = it }, Modifier.weight(1f))
            }
            Button(
                onClick = {
                    val mat = arrayOf(
                        doubleArrayOf(l11.toDoubleOrNull() ?: 0.0, l12.toDoubleOrNull() ?: 0.0),
                        doubleArrayOf(l21.toDoubleOrNull() ?: 0.0, l22.toDoubleOrNull() ?: 0.0)
                    )
                    val rhs = doubleArrayOf(lc1.toDoubleOrNull() ?: 0.0, lc2.toDoubleOrNull() ?: 0.0)
                    val res = ScientificExpressionEvaluator.solveLinearSystem(mat, rhs)
                    linOut = if (res == null) "No unique solution (singular matrix)" else "x = ${ScientificExpressionEvaluator.formatResult(res[0])}\ny = ${ScientificExpressionEvaluator.formatResult(res[1])}"
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF101318)),
                modifier = Modifier.fillMaxWidth().height(34.dp)
            ) { Text("Solve System", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            if (linOut.isNotEmpty()) {
                Text(linOut, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = textPrimary)
                Text("Paste to Page", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = accent, modifier = Modifier.clickable { onInsert(linOut) })
            }
        }
        Text("Tip: Switch to Calculus tab for derivatives & definite integrals.", fontSize = 10.5.sp, color = textMuted)
    }
}

@Composable
private fun MatrixTab(
    textPrimary: Color,
    textMuted: Color,
    cardBg: Color,
    accent: Color,
    onInsert: (String) -> Unit
) {
    var m00 by remember { mutableStateOf("4") }; var m01 by remember { mutableStateOf("7") }
    var m10 by remember { mutableStateOf("2") }; var m11 by remember { mutableStateOf("6") }
    var out by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cardBg).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("2×2 Matrix Operations", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactNumField("a₁₁", m00, { m00 = it }, Modifier.weight(1f))
                CompactNumField("a₁₂", m01, { m01 = it }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactNumField("a₂₁", m10, { m10 = it }, Modifier.weight(1f))
                CompactNumField("a₂₂", m11, { m11 = it }, Modifier.weight(1f))
            }
            fun readM() = arrayOf(
                doubleArrayOf(m00.toDoubleOrNull() ?: 0.0, m01.toDoubleOrNull() ?: 0.0),
                doubleArrayOf(m10.toDoubleOrNull() ?: 0.0, m11.toDoubleOrNull() ?: 0.0)
            )
            fun fmt(m: Array<DoubleArray>) = m.joinToString("\n") { r -> r.joinToString("  ") { ScientificExpressionEvaluator.formatResult(it) } }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { out = "det(A) = ${ScientificExpressionEvaluator.formatResult(ScientificExpressionEvaluator.determinant(readM()))}" }, modifier = Modifier.weight(1f).height(34.dp), colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF101318))) { Text("det(A)", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                Button(onClick = {
                    val inv = ScientificExpressionEvaluator.inverse2x2(readM())
                    out = if (inv == null) "Singular (no inverse)" else "A⁻¹ =\n${fmt(inv)}"
                }, modifier = Modifier.weight(1f).height(34.dp)) { Text("A⁻¹", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                Button(onClick = { out = "Aᵀ =\n${fmt(ScientificExpressionEvaluator.transpose(readM()))}" }, modifier = Modifier.weight(1f).height(34.dp)) { Text("Aᵀ", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
            if (out.isNotEmpty()) {
                Text(out, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = textPrimary)
                Text("Paste to Page", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = accent, modifier = Modifier.clickable { onInsert(out) })
            }
        }
        Text("Supports Determinant, Inverse (A⁻¹), and Transpose (Aᵀ).", fontSize = 10.5.sp, color = textMuted)
    }
}

@Composable
private fun CalculusTab(
    angleMode: AngleMode,
    textPrimary: Color,
    textMuted: Color,
    cardBg: Color,
    accent: Color,
    onInsert: (String) -> Unit
) {
    var fx by remember { mutableStateOf("x^2 + sin(x)") }
    var x0 by remember { mutableStateOf("1") }
    var a by remember { mutableStateOf("0") }
    var b by remember { mutableStateOf("pi") }
    var out by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cardBg).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Function f(x)", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = textPrimary)
            OutlinedTextField(value = fx, onValueChange = { fx = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            CompactNumField("x₀ (for d/dx)", x0, { x0 = it }, Modifier.fillMaxWidth())
            Button(
                onClick = {
                    out = try {
                        val xv = ScientificExpressionEvaluator.evaluate(x0, angleMode)
                        val df = ScientificExpressionEvaluator.numericalDerivative(fx, xv, angleMode)
                        "f'(${ScientificExpressionEvaluator.formatResult(xv)}) ≈ ${ScientificExpressionEvaluator.formatResult(df)}"
                    } catch (e: Exception) { "Error: ${e.message}" }
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF101318)),
                modifier = Modifier.fillMaxWidth().height(34.dp)
            ) { Text("Compute Derivative f'(x₀)", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactNumField("Lower a", a, { a = it }, Modifier.weight(1f))
                CompactNumField("Upper b", b, { b = it }, Modifier.weight(1f))
            }
            Button(
                onClick = {
                    out = try {
                        val av = ScientificExpressionEvaluator.evaluate(a, angleMode)
                        val bv = ScientificExpressionEvaluator.evaluate(b, angleMode)
                        val area = ScientificExpressionEvaluator.numericalIntegral(fx, av, bv, 200, angleMode)
                        "∫[${ScientificExpressionEvaluator.formatResult(av)}, ${ScientificExpressionEvaluator.formatResult(bv)}] f(x)dx ≈ ${ScientificExpressionEvaluator.formatResult(area)}"
                    } catch (e: Exception) { "Error: ${e.message}" }
                },
                modifier = Modifier.fillMaxWidth().height(34.dp)
            ) { Text("Definite Integral ∫ₐᵇ f(x)dx", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }

            if (out.isNotEmpty()) {
                Text(out, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = textPrimary)
                Text("Paste to Page", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = accent, modifier = Modifier.clickable { onInsert(out) })
            }
        }
        Text("Uses 5-point central difference & Simpson's rule (n=200).", fontSize = 10.5.sp, color = textMuted)
    }
}

@Composable
private fun StatsAndBaseTab(
    textPrimary: Color,
    textMuted: Color,
    cardBg: Color,
    accent: Color,
    onInsert: (String) -> Unit
) {
    var dataInput by remember { mutableStateOf("10, 12, 23, 23, 16, 23, 21, 16") }
    var statsOut by remember { mutableStateOf("") }
    var decInput by remember { mutableStateOf("42") }
    val decVal = decInput.toLongOrNull() ?: 0L

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cardBg).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Statistics (comma-separated)", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = textPrimary)
            OutlinedTextField(value = dataInput, onValueChange = { dataInput = it }, maxLines = 2, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = {
                    val nums = dataInput.split(",", " ", "\n").mapNotNull { it.trim().toDoubleOrNull() }
                    val st = ScientificExpressionEvaluator.computeStats(nums)
                    statsOut = if (st == null) "Enter numeric values" else buildString {
                        appendLine("n = ${st.count} · Σ = ${ScientificExpressionEvaluator.formatResult(st.sum)}")
                        appendLine("μ = ${ScientificExpressionEvaluator.formatResult(st.mean)} · Median = ${ScientificExpressionEvaluator.formatResult(st.median)}")
                        appendLine("σ² = ${ScientificExpressionEvaluator.formatResult(st.variance)} · σ = ${ScientificExpressionEvaluator.formatResult(st.stdDev)}")
                        append("Min = ${ScientificExpressionEvaluator.formatResult(st.min)} · Max = ${ScientificExpressionEvaluator.formatResult(st.max)}")
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF101318)),
                modifier = Modifier.fillMaxWidth().height(34.dp)
            ) { Text("Calculate Stats", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            if (statsOut.isNotEmpty()) {
                Text(statsOut, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, color = textPrimary)
                Text("Paste to Page", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = accent, modifier = Modifier.clickable { onInsert(statsOut) })
            }
        }

        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cardBg).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Number Base Converter (DEC)", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = textPrimary)
            CompactNumField("Decimal Integer", decInput, { decInput = it }, Modifier.fillMaxWidth())
            Text("HEX: 0x${java.lang.Long.toHexString(decVal).uppercase()}", fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, color = textPrimary)
            Text("BIN: 0b${java.lang.Long.toBinaryString(decVal)}", fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, color = textPrimary)
            Text("OCT: 0o${java.lang.Long.toOctalString(decVal)}", fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, color = textMuted)
        }
    }
}

@Composable
private fun CompactNumField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 10.sp) },
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
        modifier = modifier
    )
}
