package vn.ehutech.pro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.ehutech.pro.data.model.CourseSection
import vn.ehutech.pro.domain.AcademicAnalyzer
import vn.ehutech.pro.ui.AcademicsSubTab
import vn.ehutech.pro.ui.AppUiState
import vn.ehutech.pro.ui.StudyNoteActionResult
import vn.ehutech.pro.ui.StudyNoteUiRevision
import vn.ehutech.pro.ui.StudyNoteEditor
import vn.ehutech.pro.ui.components.BentoCard
import vn.ehutech.pro.ui.components.SectionHeader
import vn.ehutech.pro.ui.components.StatusPill
import vn.ehutech.pro.ui.theme.HutechColors

@Composable
fun AcademicsScreen(
    state: AppUiState,
    onSelectSubTab: (AcademicsSubTab) -> Unit,
    onExportGradesCsv: () -> Unit,
    onSelectSemester: (String) -> Unit,
    onSelectSection: (CourseSection?) -> Unit,
    onOpenStudyEditor: () -> Unit,
    onEditStudySubject: (Long,String) -> Unit,
    onEditStudyContent: (Long,String) -> Unit,
    onNextStudyEditor: () -> Unit,
    onAddStudyNote: (StudyNoteEditor,StudyNoteUiRevision?) -> Unit,
    onRemoveStudyNote: suspend (String, StudyNoteUiRevision?) -> StudyNoteActionResult,
    onImportStudyFile: () -> Unit,
) {
    var targetGpaInput by remember { mutableStateOf("3.60") }
    var remainingCreditsInput by remember { mutableStateOf("30") }
    var selectedGradeSemKey by remember { mutableStateOf<String?>(null) }
    val activeCodes = remember(state.schedule) {
        state.schedule.map { it.subjectCode.trim().uppercase() }.toSet()
    }
    val scheduleByCode = remember(state.schedule) {
        state.schedule.associateBy { it.subjectCode.trim().uppercase() }
    }
    val creditsByCode = remember(state.grades) {
        state.grades.flatMap { it.courses }
            .filter { it.subjectCode.isNotBlank() && it.credits > 0 }
            .associate { it.subjectCode.trim().uppercase() to it.credits.toString() }
    }
    var studyQuery by remember { mutableStateOf("") }
    var showAddNoteBox by remember { mutableStateOf(false) }
    var noteSaving by remember { mutableStateOf(false) } // delete intent only
    val noteScope=rememberCoroutineScope()
    val editor=state.studyEditor
    LaunchedEffect(editor?.id){
        if(editor==null)showAddNoteBox=false
        else if(editor.draft.subject.isNotEmpty()||editor.draft.content.isNotEmpty())showAddNoteBox=true
    }
    var flippedCardIdx by remember { mutableStateOf<Int?>(null) }
    val studyAnswers = remember(studyQuery, state.studyNotes) {
        if (studyQuery.isBlank()) emptyList() else vn.ehutech.pro.domain.StudyNotesEngine.searchTheory(studyQuery, state.studyNotes)
    }
    val flashcards = remember(state.studyNotes) {
        vn.ehutech.pro.domain.StudyNotesEngine.generateFlashcards(state.studyNotes)
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 108.dp + navBarBottom),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Học tập & GPA", style = MaterialTheme.typography.headlineMedium)
                if (state.academicsSubTab == AcademicsSubTab.GRADES && state.grades.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .clickable(onClick = onExportGradesCsv),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Xuất Excel", color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Segmented Tabs
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AcadSegButton("GPA", state.academicsSubTab == AcademicsSubTab.GPA, Modifier.weight(1f)) {
                    onSelectSubTab(AcademicsSubTab.GPA)
                }
                AcadSegButton("Điểm", state.academicsSubTab == AcademicsSubTab.GRADES, Modifier.weight(1f)) {
                    onSelectSubTab(AcademicsSubTab.GRADES)
                }
                AcadSegButton("Học phần", state.academicsSubTab == AcademicsSubTab.COURSES, Modifier.weight(1f)) {
                    onSelectSubTab(AcademicsSubTab.COURSES)
                }
                AcadSegButton("Ôn tập", state.academicsSubTab == AcademicsSubTab.STUDY, Modifier.weight(1f)) {
                    onSelectSubTab(AcademicsSubTab.STUDY)
                }
            }
        }

        when (state.academicsSubTab) {
            AcademicsSubTab.GPA -> {
                val gpa = state.gpaAnalysis
                if (gpa == null) {
                    item {
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Chưa có dữ liệu điểm để phân tích GPA", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                } else {
                    // GPA Summary Bento
                    item {
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text("GPA Tích lũy (Hệ 4)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = "%.2f".format(gpa.cumulativeGpa4),
                                        fontSize = 38.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "Hệ 10: %.2f • %d TC • %d đã có điểm%s".format(
                                            gpa.cumulativeGpa10,
                                            gpa.earnedCredits,
                                            gpa.gradedCoursesCount,
                                            if (gpa.inProgressCourses.isNotEmpty()) " • ${gpa.inProgressCourses.size} đang học" else "",
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                StatusPill(gpa.classification, HutechColors.Emerald)
                            }
                            Spacer(Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = HutechColors.GoldDark.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, HutechColors.GoldDark.copy(alpha = 0.3f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = HutechColors.GoldDark, modifier = Modifier.size(20.dp))
                                    Text(gpa.scholarshipSummary, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }

                    // Interactive What-If Calculator
                    item {
                        val target = targetGpaInput.replace(",", ".").toDoubleOrNull() ?: 3.6
                        val rem = remainingCreditsInput.toIntOrNull() ?: 30
                        val whatIf = remember(gpa.cumulativeGpa4, gpa.earnedCredits, target, rem) {
                            AcademicAnalyzer.calculateWhatIf(gpa.cumulativeGpa4, gpa.earnedCredits, target, rem)
                        }
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.AutoGraph, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Dự báo mục tiêu (What-If Calculator)", style = MaterialTheme.typography.titleMedium)
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = targetGpaInput,
                                    onValueChange = { targetGpaInput = it },
                                    label = { Text("GPA mục tiêu") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = remainingCreditsInput,
                                    onValueChange = { remainingCreditsInput = it },
                                    label = { Text("TC còn lại") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            val tint = if (whatIf.feasible) HutechColors.Emerald else HutechColors.Crimson
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = tint.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = whatIf.message,
                                    color = tint,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }
                    }

                    // Retake ROI Ranking
                    if (gpa.retakeRoi.isNotEmpty()) {
                        item {
                            SectionHeader("Gợi ý học cải thiện (ROI cao nhất)")
                        }
                        items(gpa.retakeRoi.take(5)) { item ->
                            BentoCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.subjectName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${item.credits} TC • Hiện tại: ${item.letterGrade} (${item.currentScore4})",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    StatusPill("+%.3f GPA nếu A".format(item.gpaGainIfA), HutechColors.Emerald)
                                }
                            }
                        }
                    }

                    // Môn đang học / chưa có điểm thi (tách riêng, không đánh giá nhầm)
                    if (gpa.inProgressCourses.isNotEmpty()) {
                        item {
                            BentoCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Đang học / Chưa có điểm (${gpa.inProgressCourses.size})", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(6.dp))
                                gpa.inProgressCourses.forEach { c ->
                                    Text(
                                        text = "• ${c.subjectName} (${c.credits} TC)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    // Low Courses Warning
                    if (gpa.lowCourses.isNotEmpty()) {
                        item {
                            BentoCard(
                                modifier = Modifier.fillMaxWidth(),
                                borderColor = HutechColors.Amber.copy(alpha = 0.5f),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = HutechColors.Amber)
                                    Text("Môn điểm thấp cần lưu ý (${gpa.lowCourses.size})", style = MaterialTheme.typography.titleMedium)
                                }
                                Spacer(Modifier.height(8.dp))
                                gpa.lowCourses.forEach { c ->
                                    Text(
                                        text = "• ${c.subjectName} (${c.credits} TC) — ${c.letterGrade} (${c.score10 ?: "—"})",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AcademicsSubTab.GRADES -> {
                if (state.grades.isEmpty()) {
                    item {
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Chưa có dữ liệu bảng điểm", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                } else {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.grades) { sem ->
                                val active = sem.semesterKey == selectedGradeSemKey
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .clickable { selectedGradeSemKey = sem.semesterKey },
                                ) {
                                    Text(
                                        text = sem.semesterName,
                                        color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }

                    val activeSem = state.grades.firstOrNull { it.semesterKey == selectedGradeSemKey } ?: state.grades.first()
                    val gradedInSem = activeSem.courses.filter { AcademicAnalyzer.isCourseGraded(it, activeCodes) }
                    val hasInProgressInSem = gradedInSem.size < activeSem.courses.size
                    val displaySemGpa = if (hasInProgressInSem) {
                        val validG = gradedInSem.filter { it.credits > 0 && it.score4 != null }
                        val tcSum = validG.sumOf { it.credits }
                        if (tcSum > 0) validG.sumOf { (it.score4 ?: 0.0) * it.credits } / tcSum else null
                    } else {
                        activeSem.semesterGpa4
                    }
                    val displaySemCredits = if (hasInProgressInSem) {
                        gradedInSem.filter { (it.score4 ?: 0.0) > 0.0 }.sumOf { it.credits }
                    } else {
                        activeSem.earnedCredits
                    }
                    item {
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text(
                                        text = if (hasInProgressInSem) "GPA tạm tính (${gradedInSem.size}/${activeSem.courses.size} môn)" else "GPA Học kỳ",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = displaySemGpa?.let { "%.2f".format(it) } ?: "—",
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Tín chỉ đạt", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("$displaySemCredits TC", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }

                    items(activeSem.courses) { course ->
                        val graded = AcademicAnalyzer.isCourseGraded(course, activeCodes)
                        val gradeColor = when {
                            !graded -> MaterialTheme.colorScheme.onSurfaceVariant
                            (course.score4 ?: 0.0) >= 3.5 -> HutechColors.Emerald
                            (course.score4 ?: 0.0) >= 2.5 -> HutechColors.Sky
                            (course.score4 ?: 0.0) >= 2.0 -> HutechColors.Amber
                            else -> HutechColors.Crimson
                        }
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(course.subjectName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "${course.subjectCode} • ${course.credits} TC",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "KT1: ${course.kt1.ifBlank { "—" }}  |  KT2: ${course.kt2.ifBlank { "—" }}  |  Thi: ${course.finalExam.ifBlank { "—" }}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    StatusPill(if (graded) course.letterGrade else "Đang học", gradeColor)
                                    Spacer(Modifier.height(4.dp))
                                    if (graded) {
                                        Text(
                                            text = "${course.score10 ?: "—"} điểm",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "Hệ 4: ${course.score4 ?: "—"}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        Text(
                                            text = "Chưa có điểm",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AcademicsSubTab.COURSES -> {
                val selectedSec = state.selectedSection
                if (selectedSec != null) {
                    item {
                        val detailGv = selectedSec.lecturer.takeIf { it.isNotBlank() && it != "—" }
                            ?: scheduleByCode[selectedSec.subjectCode.trim().uppercase()]?.lecturer.orEmpty()
                        val detailSub = buildList {
                            if (selectedSec.subjectCode.isNotBlank() && selectedSec.subjectCode != "—") add(selectedSec.subjectCode)
                            if (detailGv.isNotBlank()) add("GV: $detailGv")
                        }.joinToString(" • ")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onSelectSection(null) }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(selectedSec.subjectName, style = MaterialTheme.typography.titleMedium)
                                if (detailSub.isNotBlank()) {
                                    Text(detailSub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    if (state.isLoadingSectionDetail) {
                        item {
                            Row(modifier = Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                                CircularProgressIndicator()
                            }
                        }
                    } else {
                        item {
                            val present = state.sectionAttendance.count { it.isPresent }
                            val absent = state.sectionAttendance.count { it.isAbsent }
                            val total = state.sectionAttendance.size
                            val maxAllowedAbsent = (total * 0.20).toInt()
                            val remainingAllowed = (maxAllowedAbsent - absent).coerceAtLeast(0)
                            BentoCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Lịch sử điểm danh", style = MaterialTheme.typography.titleMedium)
                                    StatusPill("$present/$total buổi có mặt", HutechColors.Emerald)
                                }
                                if (total > 0) {
                                    Spacer(Modifier.height(8.dp))
                                    val (warnColor, warnText) = when {
                                        absent > maxAllowedAbsent -> HutechColors.Crimson to "Nguy cơ cấm thi: Đã vắng $absent/$total buổi (vượt ngưỡng 20%)"
                                        absent > 0 && remainingAllowed == 0 -> HutechColors.Amber to "Đã vắng $absent/$maxAllowedAbsent buổi tối đa — không nên nghỉ thêm!"
                                        else -> HutechColors.Emerald to "Đã vắng $absent buổi • Còn được nghỉ tối đa $remainingAllowed/$maxAllowedAbsent buổi (20%)"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = warnColor.copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, warnColor.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = warnText,
                                            color = warnColor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                if (state.sectionAttendance.isEmpty()) {
                                    Text("Chưa có dữ liệu điểm danh.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    state.sectionAttendance.forEachIndexed { idx, log ->
                                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outline)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column {
                                                Text(log.date, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                                if (log.period.isNotBlank()) Text(log.period, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            StatusPill(
                                                text = log.status,
                                                color = when {
                                                    log.isPresent -> HutechColors.Emerald
                                                    log.isAbsent -> HutechColors.Crimson
                                                    else -> HutechColors.Amber
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            BentoCard(modifier = Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Danh sách sinh viên (${state.sectionStudents.size})", style = MaterialTheme.typography.titleMedium)
                                }
                                Spacer(Modifier.height(8.dp))
                                state.sectionStudents.take(30).forEach { stu ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(stu.fullName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Text("${stu.mssv} • ${stu.classCode}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (state.semesters.isNotEmpty()) {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(state.semesters) { sem ->
                                    val active = sem.code == state.selectedSemesterCode
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(7.dp))
                                            .clickable { onSelectSemester(sem.code) },
                                    ) {
                                        Text(
                                            text = sem.name,
                                            color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    items(state.courseSections) { sec ->
                        val codeKey = sec.subjectCode.trim().uppercase()
                        val tkbMatch = scheduleByCode[codeKey]
                        val groupClean = sec.group.takeIf { it.isNotBlank() && it != "—" } ?: tkbMatch?.group.orEmpty()
                        val creditsClean = sec.credits.takeIf { it.isNotBlank() && it != "—" } ?: tkbMatch?.credits?.takeIf { it.isNotBlank() } ?: creditsByCode[codeKey].orEmpty()
                        val lecturerClean = sec.lecturer.takeIf { it.isNotBlank() && it != "—" } ?: tkbMatch?.lecturer.orEmpty()
                        val roomClean = sec.room.takeIf { it.isNotBlank() && it != "—" } ?: tkbMatch?.room?.takeIf { it != "—" }.orEmpty()

                        val line1 = buildList {
                            if (sec.subjectCode.isNotBlank() && sec.subjectCode != "—") add(sec.subjectCode)
                            if (groupClean.isNotBlank()) add("Nhóm $groupClean")
                            if (creditsClean.isNotBlank()) add("$creditsClean TC")
                        }.joinToString(" • ")

                        val line2 = buildList {
                            if (lecturerClean.isNotBlank()) add("GV: $lecturerClean")
                            if (roomClean.isNotBlank()) add("Phòng: $roomClean")
                        }.joinToString(" • ")

                        BentoCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onSelectSection(sec) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(sec.subjectName, style = MaterialTheme.typography.titleMedium)
                                    if (line1.isNotBlank()) {
                                        Text(
                                            text = line1,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (line2.isNotBlank()) {
                                        Text(
                                            text = line2,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Icon(
                                    Icons.Rounded.ChevronRight,
                                    contentDescription = "Xem chi tiết",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            AcademicsSubTab.STUDY -> {
                // Hỏi đáp & Tra cứu lý thuyết từ ghi chú đã nạp
                item {
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = studyQuery,
                            onValueChange = { studyQuery = it },
                            placeholder = { Text("Hỏi khái niệm hoặc tìm trong tài liệu...") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { if(!showAddNoteBox)onOpenStudyEditor();showAddNoteBox = !showAddNoteBox },
                                shape = RoundedCornerShape(7.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (showAddNoteBox) "Đóng" else "Dán lý thuyết", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = onImportStudyFile,
                                enabled = !state.studyImportInProgress && !state.studyImportPending,
                                shape = RoundedCornerShape(7.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Nạp file .txt/.md", fontSize = 12.sp)
                            }
                        }

                        if (showAddNoteBox && editor!=null) {
                            if(state.studyEditorCount>1) TextButton(onClick=onNextStudyEditor) {
                                Text("Bản nháp khác (${state.studyEditorCount})")
                            }
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = editor.draft.subject,
                                onValueChange = { onEditStudySubject(editor.id,it) },
                                label = { Text("Tên môn / Chương") },
                                singleLine = true,
                                shape = RoundedCornerShape(7.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = editor.draft.content,
                                onValueChange = { onEditStudyContent(editor.id,it) },
                                label = { Text("Nội dung lý thuyết") },
                                minLines = 4,
                                maxLines = 8,
                                shape = RoundedCornerShape(7.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    if(!state.studyEditorSaving)onAddStudyNote(editor,state.studyNoteRevision)
                                },
                                enabled = editor.draft.content.isNotBlank()&&!state.studyEditorSaving,
                                shape = RoundedCornerShape(7.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Lưu tài liệu", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Kết quả trả lời lý thuyết
                if (studyQuery.isNotBlank()) {
                    if (studyAnswers.isEmpty()) {
                        item {
                            BentoCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Không tìm thấy đoạn lý thuyết khớp trong tài liệu đã nạp.", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    } else {
                        items(studyAnswers) { ans ->
                            BentoCard(
                                modifier = Modifier.fillMaxWidth(),
                                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                            ) {
                                StatusPill(ans.subject, MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(6.dp))
                                Text(ans.excerpt, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }

                // Flashcard tự ôn (bấm để lật xem giải thích)
                if (flashcards.isNotEmpty() && studyQuery.isBlank()) {
                    item { SectionHeader("Thẻ tự ôn (${flashcards.size})") }
                    items(flashcards.indices.toList()) { idx ->
                        val card = flashcards[idx]
                        val flipped = flippedCardIdx == idx
                        BentoCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { flippedCardIdx = if (flipped) null else idx },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusPill(card.subject, HutechColors.GoldDark)
                                Text(
                                    text = if (flipped) "Ẩn" else "Lật thẻ",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (flipped) card.back else card.front,
                                style = if (flipped) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                }

                // Danh sách tài liệu đã nạp + tóm tắt nhanh
                if (state.studyNotes.isNotEmpty()) {
                    item { SectionHeader("Tài liệu đã nạp (${state.studyNotes.size})") }
                    items(state.studyNotes) { note ->
                        val summary = remember(note.id, note.content) {
                            vn.ehutech.pro.domain.StudyNotesEngine.summarizeNote(note.content, maxPoints = 3)
                        }
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(note.subject, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                IconButton(enabled=!noteSaving,onClick = { if(!noteSaving){noteSaving=true;noteScope.launch {try{onRemoveStudyNote(note.id,state.studyNoteRevision)}finally{noteSaving=false}}} }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Xóa", tint = HutechColors.Crimson)
                                }
                            }
                            summary.forEach { bullet ->
                                Text(
                                    text = "• $bullet",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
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
private fun AcadSegButton(
    label: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.clip(RoundedCornerShape(7.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(7.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
    ) {
        Text(
            text = label,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 12.sp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 10.dp).fillMaxWidth(),
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
