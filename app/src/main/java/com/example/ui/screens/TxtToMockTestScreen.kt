package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ParsedTxtQuestion
import com.example.data.local.TxtMockTestConfig
import com.example.data.local.TxtParseResult
import com.example.data.local.TxtToHtmlMockTestConverter
import com.example.data.model.FullLengthExam
import com.example.data.model.FullLengthExamDefaults
import com.example.ui.components.Tactile3DBadge
import com.example.ui.components.Tactile3DCard
import com.example.ui.components.TactileIconOrb
import com.example.ui.theme.BrandColors
import com.example.ui.theme.LocalStudyTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TxtToMockTestScreen(
    fullLengthExams: List<FullLengthExam>,
    onReadTxtUri: (Uri, onLoaded: (fileName: String, rawText: String) -> Unit) -> Unit,
    onCreateAndLaunchMockTest: (examId: String, examName: String, title: String, htmlContent: String) -> Unit,
    onSaveHtmlToUri: (Uri, htmlContent: String, label: String) -> Unit,
    onShareHtml: (title: String, htmlContent: String) -> Unit,
    onSaveLaptopStudioToUri: (Uri) -> Unit,
    onShareLaptopStudio: () -> Unit,
    onBack: () -> Unit,
) {
    val theme = LocalStudyTheme.current
    val exams = remember(fullLengthExams) { fullLengthExams.ifEmpty { FullLengthExamDefaults.builtInExams } }

    var rawTxt by remember { mutableStateOf("") }
    var uploadedFileName by remember { mutableStateOf<String?>(null) }
    var testTitle by remember { mutableStateOf("MPPSC & GK Mock Test") }
    var selectedExamId by remember(exams) { mutableStateOf(exams.first().id) }
    var durationStr by remember { mutableStateOf("30") }
    var posMarksStr by remember { mutableStateOf("2") }
    var negMarksStr by remember { mutableStateOf("0") }

    val selectedExam = remember(exams, selectedExamId) {
        exams.firstOrNull { it.id == selectedExamId } ?: exams.first()
    }

    val parseResult: TxtParseResult = remember(rawTxt) {
        TxtToHtmlMockTestConverter.parseTxt(rawTxt)
    }

    fun currentConfig(): TxtMockTestConfig = TxtMockTestConfig(
        title = testTitle.trim().ifBlank { "Learn Talent CBT Mock Test" },
        examName = selectedExam.name,
        durationMinutes = (durationStr.toIntOrNull() ?: 30).coerceIn(1, 300),
        positiveMarks = (posMarksStr.toDoubleOrNull() ?: 2.0).coerceAtLeast(0.5),
        negativeMarks = (negMarksStr.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0),
    )

    fun buildCurrentHtml(): String =
        TxtToHtmlMockTestConverter.generateStandaloneHtml(currentConfig(), parseResult.questions)

    val txtPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            onReadTxtUri(uri) { name, content ->
                uploadedFileName = name
                val cleanTitle = name.substringBeforeLast('.').replace(Regex("[_-]+"), " ").trim()
                if (cleanTitle.isNotBlank()) testTitle = cleanTitle
                rawTxt = content
            }
        }
    }

    val saveHtmlLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html")
    ) { destUri ->
        if (destUri != null && parseResult.questions.isNotEmpty()) {
            val html = buildCurrentHtml()
            onSaveHtmlToUri(destUri, html, "${testTitle.trim().ifBlank { "MockTest" }}.html")
        }
    }

    val saveLaptopStudioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html")
    ) { destUri ->
        if (destUri != null) {
            onSaveLaptopStudioToUri(destUri)
        }
    }

    BackHandler(onBack = onBack)

    Scaffold(
        containerColor = theme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BrandColors.DeepNavy,
                    titleContentColor = BrandColors.PureWhite,
                    navigationIconContentColor = BrandColors.PureWhite,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("txt_converter_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = ".TXT → Mock Test & HTML Studio",
                            style = MaterialTheme.typography.titleMedium,
                            color = BrandColors.PureWhite,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Upload .txt • Instant CBT Mock Test • Download .HTML for Laptop",
                            style = MaterialTheme.typography.labelSmall,
                            color = BrandColors.PremiumGold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val isWideScreen = maxWidth >= 860.dp

            val inputColumn: @Composable (Modifier) -> Unit = { colModifier ->
                Column(
                    modifier = colModifier,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Hero Upload Card
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = BrandColors.DeepNavy,
                        shadowElevation = 5.dp,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(BrandColors.DeepNavy, BrandColors.RoyalBlue)
                                    )
                                )
                                .padding(16.dp)
                        ) {
                            Text(
                                text = "1. अपनी .TXT फ़ाइल अपलोड करें",
                                style = MaterialTheme.typography.titleMedium,
                                color = BrandColors.PureWhite,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Hindi & English MCQ .txt (Q1./1./प्र.1, A-D/(क)-(घ), Ans:/उत्तर:, Answer Key) सीधे Mock Test और .HTML फ़ाइल में बदल जाएंगे।",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFDCEBFF),
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { txtPicker.launch(arrayOf("text/plain", "*/*")) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = BrandColors.PremiumGold,
                                        contentColor = BrandColors.DeepNavy,
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("upload_txt_file_btn")
                                ) {
                                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Upload .TXT File", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        uploadedFileName = "sample_bilingual.txt"
                                        testTitle = "MPPSC & GK Sample Mock Test"
                                        rawTxt = TxtToHtmlMockTestConverter.SAMPLE_BILINGUAL_TXT
                                    },
                                    border = BorderStroke(1.dp, BrandColors.SkyBlue),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("load_sample_txt_btn")
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = BrandColors.SkyBlue, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Sample", color = BrandColors.PureWhite)
                                }
                            }
                            if (uploadedFileName != null) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Loaded: $uploadedFileName",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BrandColors.SkyBlue,
                                )
                            }
                        }
                    }

                    // Test Settings Card
                    Tactile3DCard(accentColor = theme.primary, modifier = Modifier.fillMaxWidth()) {
                        Text("2. Mock Test Settings", style = MaterialTheme.typography.titleSmall, color = theme.primary, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = testTitle,
                            onValueChange = { testTitle = it },
                            label = { Text("Mock Test Title") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("txt_test_title_input")
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("Exam Category:", style = MaterialTheme.typography.labelMedium, color = theme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(exams, key = { it.id }) { exam ->
                                FilterChip(
                                    selected = selectedExamId == exam.id,
                                    onClick = { selectedExamId = exam.id },
                                    label = { Text(exam.name) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = theme.primary,
                                        selectedLabelColor = theme.onPrimary,
                                    )
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = durationStr,
                                onValueChange = { durationStr = it.filter { c -> c.isDigit() } },
                                label = { Text("Min") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = posMarksStr,
                                onValueChange = { posMarksStr = it.filter { c -> c.isDigit() || c == '.' } },
                                label = { Text("+Marks") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = negMarksStr,
                                onValueChange = { negMarksStr = it.filter { c -> c.isDigit() || c == '.' } },
                                label = { Text("-Neg") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("या .TXT प्रश्न यहाँ Paste / Edit करें:", style = MaterialTheme.typography.labelMedium, color = theme.onSurfaceVariant)
                            if (rawTxt.isNotBlank()) {
                                TextButton(onClick = { rawTxt = ""; uploadedFileName = null }) {
                                    Text("Clear", color = theme.error)
                                }
                            }
                        }
                        OutlinedTextField(
                            value = rawTxt,
                            onValueChange = { rawTxt = it },
                            placeholder = {
                                Text("Q1. आपका प्रश्न...\nA) विकल्प 1\nB) विकल्प 2\nC) विकल्प 3\nD) विकल्प 4\nAns: B")
                            },
                            minLines = 5,
                            maxLines = 10,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("txt_raw_input")
                        )
                    }

                    // Laptop Studio Export Card
                    Tactile3DCard(accentColor = theme.goldAccent, modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TactileIconOrb(icon = Icons.Rounded.Computer, tint = theme.goldAccent, size = 42.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Complete Laptop App (.HTML)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = theme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "पूरा LEARN TALENT ऐप अब लैपटॉप (Windows/Mac) पर ऑफलाइन चलाएँ — 12 Subjects, PDF Notes, .TXT → HTML Mock Test Studio, CBT Arena और Analytics सहित।",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = theme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { saveLaptopStudioLauncher.launch("LearnTalent-Laptop-App.html") },
                                colors = ButtonDefaults.buttonColors(containerColor = BrandColors.DeepNavy, contentColor = BrandColors.PremiumGold),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).testTag("download_laptop_studio_btn")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save Laptop App", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onShareLaptopStudio,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("share_laptop_studio_btn")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share Laptop Studio", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Send to PC")
                            }
                        }
                    }
                }
            }

            val previewAndActionHeader: @Composable () -> Unit = {
                val hasQuestions = parseResult.questions.isNotEmpty()
                val totalMarks = parseResult.questions.size * (posMarksStr.toDoubleOrNull() ?: 2.0)

                Tactile3DCard(accentColor = if (hasQuestions) theme.success else theme.secondary, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "3. Live Conversion & Download",
                        style = MaterialTheme.typography.titleSmall,
                        color = theme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Tactile3DBadge(text = "${parseResult.questions.size} Questions", color = theme.primary)
                        Tactile3DBadge(text = "${parseResult.answeredCount} Answers", color = theme.success)
                        Tactile3DBadge(text = "${totalMarks.toInt()} Marks", color = theme.goldAccent)
                    }

                    if (parseResult.warnings.isNotEmpty() && rawTxt.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = theme.goldAccent.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, theme.goldAccent.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = theme.goldAccent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = parseResult.warnings.joinToString(" "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = theme.onSurface
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            val html = buildCurrentHtml()
                            onCreateAndLaunchMockTest(
                                selectedExam.id,
                                selectedExam.name,
                                testTitle.trim().ifBlank { "TXT Mock Test" },
                                html
                            )
                        },
                        enabled = hasQuestions,
                        colors = ButtonDefaults.buttonColors(containerColor = theme.primary, contentColor = theme.onPrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("launch_converted_mock_test_btn")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save & Start Mock Test Now", fontWeight = FontWeight.Bold)
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val safeName = testTitle.trim().replace(Regex("[^a-zA-Z0-9._-]+"), "_").trim('_').ifBlank { "LearnTalent_MockTest" }
                                saveHtmlLauncher.launch("$safeName.html")
                            },
                            enabled = hasQuestions,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).testTag("download_converted_html_btn")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Download .HTML")
                        }
                        OutlinedButton(
                            onClick = {
                                onShareHtml(testTitle.trim().ifBlank { "LearnTalent_MockTest" }, buildCurrentHtml())
                            },
                            enabled = hasQuestions,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).testTag("share_converted_html_btn")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share .HTML")
                        }
                    }
                }
            }

            if (isWideScreen) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 1280.dp)
                        .fillMaxSize()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    inputColumn(
                        Modifier
                            .weight(0.48f)
                            .verticalScroll(rememberScrollState())
                    )
                    LazyColumn(
                        modifier = Modifier.weight(0.52f).fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item { previewAndActionHeader() }
                        if (parseResult.questions.isEmpty()) {
                            item { EmptyPreviewCard() }
                        } else {
                            items(parseResult.questions, key = { it.number }) { q ->
                                ParsedQuestionPreviewCard(q)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
                    contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 40.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item { inputColumn(Modifier.fillMaxWidth()) }
                    item { previewAndActionHeader() }
                    if (parseResult.questions.isEmpty()) {
                        item { EmptyPreviewCard() }
                    } else {
                        items(parseResult.questions.take(40), key = { it.number }) { q ->
                            ParsedQuestionPreviewCard(q)
                        }
                        if (parseResult.questions.size > 40) {
                            item {
                                Text(
                                    text = "+ ${parseResult.questions.size - 40} more questions ready in the generated HTML Mock Test.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = theme.primary,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyPreviewCard() {
    val theme = LocalStudyTheme.current
    Tactile3DCard(accentColor = theme.secondary, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "अभी कोई प्रश्न प्रीव्यू नहीं है",
            style = MaterialTheme.typography.titleSmall,
            color = theme.onSurface,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "'Upload .TXT File' से अपनी टेक्स्ट फ़ाइल चुनें या 'Sample' बटन दबाएं — सभी प्रश्न और विकल्प तुरंत यहाँ दिख जाएंगे।",
            style = MaterialTheme.typography.bodySmall,
            color = theme.onSurfaceVariant
        )
    }
}

@Composable
private fun ParsedQuestionPreviewCard(question: ParsedTxtQuestion) {
    val theme = LocalStudyTheme.current
    val letters = listOf("A", "B", "C", "D", "E")
    Tactile3DCard(
        accentColor = if (question.correctIndex >= 0) theme.success else theme.secondary,
        lipDepth = 3.dp,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp)
    ) {
        Text(
            text = "Q${question.number}. ${question.questionText}",
            style = MaterialTheme.typography.titleSmall,
            color = theme.onSurface,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            question.options.forEachIndexed { idx, opt ->
                val isCorrect = idx == question.correctIndex
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (isCorrect) theme.success.copy(alpha = 0.14f) else theme.surfaceElevated,
                    border = BorderStroke(
                        1.dp,
                        if (isCorrect) theme.success.copy(alpha = 0.65f) else theme.outline.copy(alpha = 0.4f)
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${letters.getOrElse(idx) { "${idx + 1}" }}) $opt",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isCorrect) theme.success else theme.onSurface,
                            fontWeight = if (isCorrect) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        if (isCorrect) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Correct option",
                                tint = theme.success,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
        if (question.explanation.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "व्याख्या: ${question.explanation}",
                style = MaterialTheme.typography.bodySmall,
                color = theme.primary
            )
        }
    }
}
